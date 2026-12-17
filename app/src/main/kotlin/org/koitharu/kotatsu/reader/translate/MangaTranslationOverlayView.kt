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
 * Renders seamlessly cleaned speech bubbles (Rust-sampled exact RGB + feathered edges)
 * and iterative binary-search fitted comic lettering locked 1:1 to SSIV pan/zoom/scroll.
 */
class MangaTranslationOverlayView(
	context: Context,
) : View(context) {

	private var ssiv: SubsamplingScaleImageView? = null
	private var result: PageTranslationResult? = null
	private var isTranslating: Boolean = false
	private var useAllCaps: Boolean = true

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
		letterSpacing = 0.02f
	}
	private val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
		typeface = comicTypeface
		letterSpacing = 0.02f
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

	fun setTranslating(translating: Boolean) {
		if (isTranslating != translating) {
			isTranslating = translating
			visibility = if (translating || result != null) VISIBLE else GONE
			invalidate()
		}
	}

	fun setTranslationResult(newResult: PageTranslationResult?) {
		result = newResult
		isTranslating = false
		visibility = if (newResult != null && newResult.bubbles.isNotEmpty()) VISIBLE else GONE
		invalidate()
	}

	fun clear() {
		result = null
		isTranslating = false
		visibility = GONE
		invalidate()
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
			drawStatusPill(canvas)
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

		// Also map the raw OCR rect so the cleaning mask always fully covers the original glyphs
		val rr = bubble.rawRect
		imageView.sourceToViewCoord(rr.left, rr.top, ptTL)
		imageView.sourceToViewCoord(rr.right, rr.bottom, ptBR)
		rawViewRect.set(
			min(ptTL.x, ptBR.x),
			min(ptTL.y, ptBR.y),
			max(ptTL.x, ptBR.x),
			max(ptTL.y, ptBR.y),
		)
		val pad = (min(bw, bh) * 0.08f).coerceIn(2f * density, 8f * density)
		val maskLeft = min(viewRect.left, rawViewRect.left - pad)
		val maskTop = min(viewRect.top, rawViewRect.top - pad)
		val maskRight = max(viewRect.right, rawViewRect.right + pad)
		val maskBottom = max(viewRect.bottom, rawViewRect.bottom + pad)
		val maskW = maskRight - maskLeft
		val maskH = maskBottom - maskTop
		val radius = (min(maskW, maskH) * 0.34f).coerceIn(6f * density, 28f * density)

		if (bubble.isSolid) {
			// Seamless feathered solid fill matching exact Rust-sampled bubble RGB
			featherPaint.color = ColorUtils.setAlphaComponent(bubble.bgColor, 115)
			val fPad = 2.5f * density
			featherRect.set(maskLeft - fPad, maskTop - fPad, maskRight + fPad, maskBottom + fPad)
			canvas.drawRoundRect(featherRect, radius + fPad, radius + fPad, featherPaint)

			fillPaint.color = bubble.bgColor
			featherRect.set(maskLeft, maskTop, maskRight, maskBottom)
			canvas.drawRoundRect(featherRect, radius, radius, fillPaint)
		} else {
			// Textured / SFX background: translucent feathered scrim so artwork remains visible
			fillPaint.color = ColorUtils.setAlphaComponent(bubble.bgColor, 195)
			featherRect.set(maskLeft, maskTop, maskRight, maskBottom)
			canvas.drawRoundRect(featherRect, radius, radius, fillPaint)
		}

		val displayText = if (useAllCaps) bubble.translatedText.uppercase() else bubble.translatedText
		if (displayText.isBlank()) return

		// Fit text inside the bubble with comfortable inner padding via binary search
		val innerPadX = (bw * 0.08f).coerceIn(3f * density, 12f * density)
		val innerPadY = (bh * 0.06f).coerceIn(2f * density, 10f * density)
		val availW = (bw - innerPadX * 2f).coerceAtLeast(16f).toInt()
		val availH = (bh - innerPadY * 2f).coerceAtLeast(12f)

		val fitted = fitTextLayout(displayText, availW, availH, bubble.fgColor, bubble.needsOutline)
		val textTop = viewRect.top + (bh - fitted.layout.height) * 0.5f
		val textLeft = viewRect.left + innerPadX

		canvas.save()
		canvas.translate(textLeft, textTop)
		if (bubble.needsOutline) {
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
		val minPx = 7.5f * density
		val maxPx = min(availH * 0.65f, 26f * density).coerceAtLeast(minPx + 1f)

		var lo = minPx
		var hi = maxPx
		var bestSize = minPx

		textPaint.color = fgColor
		for (iter in 0 until 7) {
			val mid = (lo + hi) * 0.5f
			textPaint.textSize = mid
			val layout = buildStaticLayout(text, textPaint, availW)
			if (layout.height <= availH * 0.94f) {
				bestSize = mid
				lo = mid
			} else {
				hi = mid
			}
		}

		textPaint.textSize = bestSize
		val finalLayout = buildStaticLayout(text, textPaint, availW)

		val strokeLayout = if (needsOutline) {
			strokePaint.textSize = bestSize
			strokePaint.strokeWidth = (bestSize * 0.20f).coerceIn(2f * density, 5f * density)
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
			.setIncludePad(false)
			.setLineSpacing(0f, 1.06f)
			.build()
	}

	private fun drawStatusPill(canvas: Canvas) {
		val label = "Translating…"
		val textW = statusTextPaint.measureText(label)
		val pillW = textW + 28f * density
		val pillH = 30f * density
		val cx = width * 0.5f
		val top = 16f * density
		pillRect.set(cx - pillW * 0.5f, top, cx + pillW * 0.5f, top + pillH)
		canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, statusBgPaint)
		val fm = statusTextPaint.fontMetrics
		val textY = pillRect.centerY() - (fm.ascent + fm.descent) * 0.5f
		canvas.drawText(label, cx, textY, statusTextPaint)
	}
}
