package org.koitharu.kotatsu.reader.translate

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import androidx.core.graphics.ColorUtils
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import kotlin.math.max
import kotlin.math.min

/**
 * Non-destructive, zoom-locked Canvas overlay placed over SubsamplingScaleImageView.
 * Renders seamlessly cleaned speech bubbles (Rust-sampled exact RGB + feathered edges,
 * oval vs. rectangular shape awareness) and balanced binary-search fitted comic lettering
 * locked 1:1 to SSIV pan/zoom/scroll.
 */
class MangaTranslationOverlayView(
	context: Context,
) : View(context) {

	private var ssiv: SubsamplingScaleImageView? = null
	private var result: PageTranslationResult? = null
	private var isTranslating: Boolean = false
	private var useAllCaps: Boolean = true
	private var fontScale: Float = 1.0f
	private var cleaningMode: BubbleCleaningMode = BubbleCleaningMode.AUTO

	private val density = resources.displayMetrics.density
	private val comicTypeface: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

	private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		style = Paint.Style.FILL
	}
	private val featherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		style = Paint.Style.FILL
	}
	private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
		typeface = comicTypeface
		letterSpacing = 0.015f
	}
	private val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
		typeface = comicTypeface
		letterSpacing = 0.015f
		style = Paint.Style.STROKE
		strokeJoin = Paint.Join.ROUND
		strokeCap = Paint.Cap.ROUND
	}
	private val statusBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = 0xD91A1A1E.toInt()
		style = Paint.Style.FILL
	}
	private val statusTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		color = Color.WHITE
		textSize = 12f * density
		typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
		textAlign = Paint.Align.CENTER
	}

	private val ptTL = PointF()
	private val ptBR = PointF()
	private val viewRect = RectF()
	private val rawViewRect = RectF()
	private val featherRect = RectF()
	private val pillRect = RectF()

	private var lastScale = Float.NaN
	private var lastCenterX = Float.NaN
	private var lastCenterY = Float.NaN

	private val preDrawListener = android.view.ViewTreeObserver.OnPreDrawListener {
		val imageView = ssiv
		if (imageView != null && visibility == VISIBLE && imageView.isReady) {
			val s = imageView.scale
			val c = imageView.getCenter()
			val cx = c?.x ?: Float.NaN
			val cy = c?.y ?: Float.NaN
			if (s != lastScale || cx != lastCenterX || cy != lastCenterY) {
				lastScale = s
				lastCenterX = cx
				lastCenterY = cy
				invalidate()
			}
		}
		true
	}

	private val layoutListener = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
		invalidate()
	}

	init {
		isClickable = false
		isFocusable = false
		importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
	}

	fun attachTo(view: SubsamplingScaleImageView) {
		if (ssiv === view) return
		detach()
		ssiv = view
		view.viewTreeObserver.addOnPreDrawListener(preDrawListener)
		view.addOnLayoutChangeListener(layoutListener)
	}

	fun detach() {
		ssiv?.let { v ->
			if (v.viewTreeObserver.isAlive) {
				v.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
			}
			v.removeOnLayoutChangeListener(layoutListener)
		}
		ssiv = null
	}

	fun setAllCaps(allCaps: Boolean) {
		if (useAllCaps != allCaps) {
			useAllCaps = allCaps
			invalidate()
		}
	}

	fun setFontScale(scale: Float) {
		val clamped = scale.coerceIn(0.75f, 1.35f)
		if (fontScale != clamped) {
			fontScale = clamped
			invalidate()
		}
	}

	fun setCleaningMode(mode: BubbleCleaningMode) {
		if (cleaningMode != mode) {
			cleaningMode = mode
			invalidate()
		}
	}

	fun setTranslating(translating: Boolean) {
		if (isTranslating != translating) {
			isTranslating = translating
			visibility = if (translating || hasVisibleContent()) VISIBLE else GONE
			invalidate()
		}
	}

	fun setTranslationResult(newResult: PageTranslationResult?) {
		result = newResult
		isTranslating = false
		visibility = if (hasVisibleContent()) VISIBLE else GONE
		invalidate()
	}

	fun clear() {
		result = null
		isTranslating = false
		visibility = GONE
		invalidate()
	}

	private fun hasVisibleContent(): Boolean {
		val r = result ?: return false
		return r.bubbles.isNotEmpty() || !r.errorMessage.isNullOrBlank()
	}

	override fun onDraw(canvas: Canvas) {
		super.onDraw(canvas)
		val imageView = ssiv ?: return
		if (!imageView.isReady) return

		val res = result
		if (res != null && res.bubbles.isNotEmpty()) {
			val viewW = width.toFloat()
			val viewH = height.toFloat()
			for (bubble in res.bubbles) {
				drawBubble(canvas, imageView, bubble, viewW, viewH)
			}
		}

		if (isTranslating) {
			drawStatusPill(canvas, "Translating…")
		} else if (!res?.errorMessage.isNullOrBlank()) {
			drawStatusPill(canvas, res.errorMessage)
		}
	}

	private fun drawBubble(
		canvas: Canvas,
		imageView: SubsamplingScaleImageView,
		bubble: TranslatedBubble,
		viewW: Float,
		viewH: Float,
	) {
		val r = bubble.bubbleRect
		imageView.sourceToViewCoord(r.left, r.top, ptTL)
		imageView.sourceToViewCoord(r.right, r.bottom, ptBR)

		viewRect.set(
			min(ptTL.x, ptBR.x),
			min(ptTL.y, ptBR.y),
			max(ptTL.x, ptBR.x),
			max(ptTL.y, ptBR.y),
		)

		// Frustum cull off-screen bubbles
		if (viewRect.right < -20f || viewRect.left > viewW + 20f ||
			viewRect.bottom < -20f || viewRect.top > viewH + 20f
		) {
			return
		}
		val bw = viewRect.width()
		val bh = viewRect.height()
		if (bw < 14f || bh < 10f) return

		// Also map the raw OCR rect so the cleaning mask always covers original glyphs
		val rr = bubble.rawRect
		imageView.sourceToViewCoord(rr.left, rr.top, ptTL)
		imageView.sourceToViewCoord(rr.right, rr.bottom, ptBR)
		rawViewRect.set(
			min(ptTL.x, ptBR.x),
			min(ptTL.y, ptBR.y),
			max(ptTL.x, ptBR.x),
			max(ptTL.y, ptBR.y),
		)
		val pad = (min(bw, bh) * 0.06f).coerceIn(2f * density, 6f * density)
		val maskLeft = min(viewRect.left, rawViewRect.left - pad)
		val maskTop = min(viewRect.top, rawViewRect.top - pad)
		val maskRight = max(viewRect.right, rawViewRect.right + pad)
		val maskBottom = max(viewRect.bottom, rawViewRect.bottom + pad)
		val maskW = maskRight - maskLeft
		val maskH = maskBottom - maskTop

		val useSolidFill = when (cleaningMode) {
			BubbleCleaningMode.AUTO -> bubble.isSolid
			BubbleCleaningMode.SOLID -> true
			BubbleCleaningMode.SCRIM -> false
		}
		val drawOval = useSolidFill && bubble.isOval
		val radius = if (drawOval) {
			min(maskW, maskH) * 0.48f
		} else {
			(min(maskW, maskH) * 0.18f).coerceIn(4f * density, 16f * density)
		}

		if (useSolidFill) {
			// Seamless feathered solid fill matching exact Rust-sampled bubble RGB
			featherPaint.color = ColorUtils.setAlphaComponent(bubble.bgColor, 115)
			val fPad = 2.0f * density
			featherRect.set(maskLeft - fPad, maskTop - fPad, maskRight + fPad, maskBottom + fPad)
			if (drawOval) {
				canvas.drawOval(featherRect, featherPaint)
			} else {
				canvas.drawRoundRect(featherRect, radius + fPad, radius + fPad, featherPaint)
			}

			fillPaint.color = bubble.bgColor
			featherRect.set(maskLeft, maskTop, maskRight, maskBottom)
			if (drawOval) {
				canvas.drawOval(featherRect, fillPaint)
			} else {
				canvas.drawRoundRect(featherRect, radius, radius, fillPaint)
			}
		} else {
			// Textured / SFX background or user-selected scrim: translucent feathered backdrop
			fillPaint.color = ColorUtils.setAlphaComponent(bubble.bgColor, 200)
			featherRect.set(maskLeft, maskTop, maskRight, maskBottom)
			canvas.drawRoundRect(featherRect, radius, radius, fillPaint)
		}

		val displayText = if (useAllCaps) bubble.translatedText.uppercase() else bubble.translatedText
		if (displayText.isBlank()) return

		// Inscribed safe text box: tighter ellipse inset for ovals so text never touches curved walls,
		// wider rectangle inset for square narration boxes.
		val widthFactor = if (drawOval) 0.78f else 0.88f
		val heightFactor = if (drawOval) 0.80f else 0.88f
		val availW = (maskW * widthFactor).coerceAtLeast(18f).toInt()
		val availH = (maskH * heightFactor).coerceAtLeast(12f)
		val centerX = (maskLeft + maskRight) * 0.5f
		val centerY = (maskTop + maskBottom) * 0.5f

		val needsStroke = bubble.needsOutline || !useSolidFill
		val fitted = fitTextLayout(displayText, availW, availH, bubble.fgColor, needsStroke)
		val textLeft = centerX - availW * 0.5f
		val textTop = centerY - fitted.layout.height * 0.5f

		canvas.save()
		canvas.translate(textLeft, textTop)
		if (needsStroke) {
			fitted.strokeLayout?.draw(canvas)
		}
		fitted.layout.draw(canvas)
		canvas.restore()
	}

	private data class FittedLayout(
		val layout: StaticLayout,
		val strokeLayout: StaticLayout?,
	)

	private fun fitTextLayout(
		text: String,
		availW: Int,
		availH: Float,
		fgColor: Int,
		needsOutline: Boolean,
	): FittedLayout {
		val minPx = (7.0f * density * fontScale).coerceAtLeast(6.0f * density)
		val maxPx = min(availH * 0.62f, 24f * density * fontScale).coerceAtLeast(minPx + 1f)
		val longestWord = text.split(Regex("\\s+")).maxByOrNull { it.length }.orEmpty()

		var lo = minPx
		var hi = maxPx
		var bestSize = minPx

		textPaint.color = fgColor
		for (iter in 0 until 10) {
			val mid = (lo + hi) * 0.5f
			textPaint.textSize = mid
			// Check both single-word width (prevent ugly mid-word breaks) and total wrapped height
			val wordFits = longestWord.isEmpty() || textPaint.measureText(longestWord) <= availW * 0.96f
			val layout = buildStaticLayout(text, textPaint, availW)
			val heightFits = layout.height <= availH * 0.94f
			if (wordFits && heightFits) {
				bestSize = mid
				lo = mid
			} else {
				hi = mid
			}
		}

		// Apply user fontScale softly while keeping final layout inside bounds
		val targetSize = (bestSize * fontScale).coerceIn(minPx, maxPx)
		textPaint.textSize = targetSize
		var finalLayout = buildStaticLayout(text, textPaint, availW)
		if (finalLayout.height > availH * 0.98f && targetSize > bestSize) {
			textPaint.textSize = bestSize
			finalLayout = buildStaticLayout(text, textPaint, availW)
		}
		val chosenSize = textPaint.textSize

		val strokeLayout = if (needsOutline) {
			strokePaint.textSize = chosenSize
			strokePaint.strokeWidth = (chosenSize * 0.18f).coerceIn(1.8f * density, 4.5f * density)
			strokePaint.color = if (ColorUtils.calculateLuminance(fgColor) > 0.5) {
				0xE6101014.toInt()
			} else {
				0xE6FFFFFF.toInt()
			}
			buildStaticLayout(text, strokePaint, availW)
		} else {
			null
		}
		return FittedLayout(finalLayout, strokeLayout)
	}

	private fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
		return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
			.setAlignment(Layout.Alignment.ALIGN_CENTER)
			.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
			.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
			.setIncludePad(false)
			.setLineSpacing(0f, 1.05f)
			.build()
	}

	private fun drawStatusPill(canvas: Canvas, label: String) {
		val maxTextW = (width - 48f * density).coerceAtLeast(80f * density)
		val shown = if (statusTextPaint.measureText(label) > maxTextW) {
			label.take(46).trimEnd() + "…"
		} else {
			label
		}
		val textW = statusTextPaint.measureText(shown)
		val pillW = min(textW + 28f * density, width - 24f * density)
		val pillH = 30f * density
		val cx = width * 0.5f
		val top = 16f * density
		pillRect.set(cx - pillW * 0.5f, top, cx + pillW * 0.5f, top + pillH)
		canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, statusBgPaint)
		val fm = statusTextPaint.fontMetrics
		val textY = pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f
		canvas.drawText(shown, cx, textY, statusTextPaint)
	}
}
