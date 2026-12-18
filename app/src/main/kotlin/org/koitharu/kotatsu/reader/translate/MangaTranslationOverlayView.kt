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
 * Non-destructive, zoom-locked, hardware-accelerated Canvas overlay placed over
 * SubsamplingScaleImageView.
 *
 * Uses two-pass source-space rendering:
 * - Pass 1 draws clean anti-aliased bubble fills strictly within the detected bubble interior.
 * - Pass 2 draws pre-fitted, balanced StaticLayouts on top using a page-consistent comic font
 *   scale and elliptical inscribed safe bounds so text never crosses speech bubble outlines.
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

	private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		style = Paint.Style.FILL
	}
	private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
		typeface = comicTypeface
		letterSpacing = 0.01f
	}
	private val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
		typeface = comicTypeface
		letterSpacing = 0.01f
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

	private data class CachedBubbleDraw(
		val bgRectSource: RectF,
		val featherRect: RectF,
		val drawOval: Boolean,
		val cornerRadius: Float,
		val bgColor: Int,
		val featherColor: Int,
		val needsStroke: Boolean,
		val layout: StaticLayout?,
		val strokeLayout: StaticLayout?,
	)

	private val cachedDraws = ArrayList<CachedBubbleDraw>()
	private val anchorPoint = PointF()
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
			rebuildDrawCache()
			invalidate()
		}
	}

	fun setFontScale(scale: Float) {
		val clamped = scale.coerceIn(0.75f, 1.35f)
		if (fontScale != clamped) {
			fontScale = clamped
			rebuildDrawCache()
			invalidate()
		}
	}

	fun setCleaningMode(mode: BubbleCleaningMode) {
		if (cleaningMode != mode) {
			cleaningMode = mode
			rebuildDrawCache()
			invalidate()
		}
	}

	fun setTranslating(translating: Boolean) {
		if (isTranslating != translating) {
			isTranslating = translating
			visibility = if (hasVisibleContent()) VISIBLE else GONE
			invalidate()
		}
	}

	fun setTranslationResult(newResult: PageTranslationResult?) {
		result = newResult
		isTranslating = false
		rebuildDrawCache()
		visibility = if (hasVisibleContent()) VISIBLE else GONE
		invalidate()
	}

	fun clear() {
		result = null
		isTranslating = false
		cachedDraws.clear()
		visibility = GONE
		invalidate()
	}

	private fun hasVisibleContent(): Boolean {
		val r = result ?: return false
		return r.bubbles.isNotEmpty() || !r.errorMessage.isNullOrBlank()
	}

	private fun rebuildDrawCache() {
		cachedDraws.clear()
		val res = result ?: return
		if (res.bubbles.isEmpty()) return

		// Page-level consistent scanlator base font size so bubbles share uniform typography
		val pageRefW = if (res.imageWidth > 0) res.imageWidth.toFloat() else 1080f
		val pageBaseSize = (pageRefW * 0.030f * fontScale).coerceIn(17f, 34f)

		for (bubble in res.bubbles) {
			val raw = bubble.rawRect
			val exp = bubble.bubbleRect

			// Cover original OCR glyphs tightly while staying strictly inside the Rust-expanded bubble interior
			val glyphPad = (min(raw.width(), raw.height()) * 0.04f).coerceIn(2f, 6f)
			val baseRect = RectF(
				min(exp.left, raw.left - glyphPad),
				min(exp.top, raw.top - glyphPad),
				max(exp.right, raw.right + glyphPad),
				max(exp.bottom, raw.bottom + glyphPad),
			)
			if (baseRect.width() < 12f || baseRect.height() < 10f) continue

			val useSolidFill = when (cleaningMode) {
				BubbleCleaningMode.AUTO -> bubble.isSolid
				BubbleCleaningMode.SOLID -> true
				BubbleCleaningMode.SCRIM -> false
			}
			val drawOval = useSolidFill && bubble.isOval
			val displayText = if (useAllCaps) bubble.translatedText.uppercase() else bubble.translatedText

			// True elliptical inscribed safe box (~0.76x) for oval speech bubbles so text corners
			// never poke across black outlines; tighter 0.90x/0.88x for rectangular narration boxes
			val safeW = if (drawOval) {
				(baseRect.width() * 0.76f).coerceAtLeast(MIN_TEXT_WIDTH)
			} else {
				(baseRect.width() * 0.90f).coerceAtLeast(MIN_TEXT_WIDTH)
			}
			val safeH = if (drawOval) {
				(baseRect.height() * 0.76f).coerceAtLeast(18f)
			} else {
				(baseRect.height() * 0.88f).coerceAtLeast(18f)
			}

			val r = Color.red(bubble.bgColor)
			val g = Color.green(bubble.bgColor)
			val b = Color.blue(bubble.bgColor)
			val bgBrightness = r * 0.299 + g * 0.587 + b * 0.114
			val isDarkBg = bgBrightness < 128.0
			val textColor = if (isDarkBg) Color.WHITE else Color.rgb(18, 18, 22)
			val outlineColor = if (isDarkBg) Color.BLACK else Color.WHITE
			val needsStroke = bubble.needsOutline || !useSolidFill

			var mainLayout: StaticLayout? = null
			var outlineLayout: StaticLayout? = null

			if (displayText.isNotBlank()) {
				val (layout, stroke) = findBestFitLayout(
					text = displayText,
					targetWidth = safeW.toInt(),
					targetHeight = safeH,
					pageBaseSize = pageBaseSize,
					fgColor = textColor,
					outlineColor = outlineColor,
					needsStroke = needsStroke,
					allowExpandWidth = !useSolidFill,
				)
				mainLayout = layout
				outlineLayout = stroke
			}

			// Never expand solid speech bubbles outward over their black ink outline;
			// only expand non-solid scrims slightly if needed to frame floating/SFX text
			val bgRect = RectF(baseRect)
			if (!useSolidFill && mainLayout != null) {
				val pad = 6f
				val neededW = mainLayout.width.toFloat() + pad * 2f
				if (neededW > bgRect.width()) {
					bgRect.inset(-(neededW - bgRect.width()) * 0.5f, 0f)
				}
				val neededH = mainLayout.height.toFloat() + pad * 2f
				if (neededH > bgRect.height()) {
					bgRect.inset(0f, -(neededH - bgRect.height()) * 0.5f)
				}
			}

			val baseAlpha = if (useSolidFill) 255 else 215
			val effectiveBgColor = ColorUtils.setAlphaComponent(bubble.bgColor, baseAlpha)
			val featherColor = ColorUtils.setAlphaComponent(bubble.bgColor, (baseAlpha * 0.42f).toInt())
			val featherRect = RectF(bgRect).apply { inset(-1.5f, -1.5f) }
			val cornerRadius = (min(bgRect.width(), bgRect.height()) * 0.24f).coerceIn(6f, 28f)

			cachedDraws.add(
				CachedBubbleDraw(
					bgRectSource = bgRect,
					featherRect = featherRect,
					drawOval = drawOval,
					cornerRadius = cornerRadius,
					bgColor = effectiveBgColor,
					featherColor = featherColor,
					needsStroke = needsStroke,
					layout = mainLayout,
					strokeLayout = outlineLayout,
				),
			)
		}
	}

	override fun onDraw(canvas: Canvas) {
		super.onDraw(canvas)
		val imageView = ssiv ?: return
		if (!imageView.isReady) return

		if (cachedDraws.isNotEmpty()) {
			val res = result
			val coordScale = if (res != null && res.imageWidth > 0 && imageView.sWidth > 0) {
				imageView.sWidth.toFloat() / res.imageWidth.toFloat()
			} else {
				1f
			}
			val scale = imageView.scale * coordScale
			val anchor = imageView.sourceToViewCoord(0f, 0f, anchorPoint)
			if (anchor != null && scale > 0f) {
				canvas.save()
				canvas.translate(anchor.x, anchor.y)
				canvas.scale(scale, scale)

				// Pass 1: Draw all bubble fills cleanly within bubble interiors
				for (item in cachedDraws) {
					drawBubbleShape(canvas, item.featherRect, item.drawOval, item.cornerRadius + 1.5f, item.featherColor)
					drawBubbleShape(canvas, item.bgRectSource, item.drawOval, item.cornerRadius, item.bgColor)
				}

				// Pass 2: Draw all fitted text layers centered inside their bubbles
				for (item in cachedDraws) {
					val layout = item.layout ?: continue
					val dx = (item.bgRectSource.width() - layout.width) * 0.5f
					val dy = (item.bgRectSource.height() - layout.height) * 0.5f

					canvas.save()
					canvas.translate(item.bgRectSource.left + dx, item.bgRectSource.top + dy)
					if (item.needsStroke) {
						item.strokeLayout?.draw(canvas)
					}
					layout.draw(canvas)
					canvas.restore()
				}

				canvas.restore()
			}
		}

		// Only show status pill for genuine errors (never flash a dark pill while translating)
		val errorMsg = result?.errorMessage
		if (!errorMsg.isNullOrBlank()) {
			drawStatusPill(canvas, errorMsg)
		}
	}

	private fun drawBubbleShape(
		canvas: Canvas,
		rect: RectF,
		oval: Boolean,
		radius: Float,
		color: Int,
	) {
		bgPaint.color = color
		if (oval) {
			canvas.drawOval(rect, bgPaint)
		} else {
			canvas.drawRoundRect(rect, radius, radius, bgPaint)
		}
	}

	private fun findBestFitLayout(
		text: String,
		targetWidth: Int,
		targetHeight: Float,
		pageBaseSize: Float,
		fgColor: Int,
		outlineColor: Int,
		needsStroke: Boolean,
		allowExpandWidth: Boolean,
	): Pair<StaticLayout, StaticLayout?> {
		val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
		val isShortEmphatic = words.size <= 2 && text.length <= 12

		// Cap max font size to pageBaseSize so short bubbles don't blow up to giant 50px text
		val maxCap = if (isShortEmphatic) pageBaseSize * 1.28f else pageBaseSize * 1.08f
		val preferredMin = (pageBaseSize * 0.52f).coerceAtLeast(11.5f)
		val maxSize = min(targetHeight * 0.84f, maxCap).coerceAtLeast(ABSOLUTE_MIN_TEXT_SIZE)

		var adjustedWidth = targetWidth.coerceAtLeast(MIN_TEXT_WIDTH.toInt())
		var bestSize = ABSOLUTE_MIN_TEXT_SIZE
		var found = false

		// Pass A: step down smoothly from maxSize to preferredMin
		var size = maxSize
		while (size >= preferredMin) {
			textPaint.textSize = size
			val longestWord = words.maxOfOrNull { textPaint.measureText(it) } ?: 0f
			if (longestWord <= adjustedWidth * WIDTH_FILL_TARGET_RATIO) {
				val testLayout = buildStaticLayout(text, textPaint, adjustedWidth)
				if (testLayout.height <= targetHeight) {
					bestSize = size
					found = true
					break
				}
			}
			size -= 1.0f
		}

		// Pass B: if still overflowing a cramped bubble, shrink down to ABSOLUTE_MIN_TEXT_SIZE so text stays inside
		if (!found) {
			var shrinkSize = preferredMin - 1.0f
			while (shrinkSize >= ABSOLUTE_MIN_TEXT_SIZE) {
				textPaint.textSize = shrinkSize
				val longestWord = words.maxOfOrNull { textPaint.measureText(it) } ?: 0f
				if (longestWord <= adjustedWidth * WIDTH_FILL_TARGET_RATIO) {
					val testLayout = buildStaticLayout(text, textPaint, adjustedWidth)
					if (testLayout.height <= targetHeight) {
						bestSize = shrinkSize
						found = true
						break
					}
				}
				shrinkSize -= 0.75f
			}
		}

		if (!found) {
			bestSize = ABSOLUTE_MIN_TEXT_SIZE
			if (allowExpandWidth) {
				textPaint.textSize = bestSize
				val longestWord = words.maxOfOrNull { textPaint.measureText(it) } ?: 0f
				val requiredWidth = (longestWord / WIDTH_FILL_TARGET_RATIO).toInt()
				if (requiredWidth > adjustedWidth) {
					adjustedWidth = requiredWidth
				}
			}
		}

		// No setShadowLayer() — avoids Android HWUI gray-box/glitch artifacts on scaled hardware Canvas
		val finalPaint = TextPaint(textPaint).apply {
			textSize = bestSize
			color = fgColor
		}
		val mainLayout = buildStaticLayout(text, finalPaint, adjustedWidth)

		val strokeLayout = if (needsStroke) {
			val finalStroke = TextPaint(strokePaint).apply {
				textSize = bestSize
				strokeWidth = (bestSize * 0.14f).coerceIn(2.0f, 5.5f)
				color = outlineColor
			}
			buildStaticLayout(text, finalStroke, adjustedWidth)
		} else {
			null
		}

		return mainLayout to strokeLayout
	}

	private fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
		return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
			.setAlignment(Layout.Alignment.ALIGN_CENTER)
			.setLineSpacing(0f, 1.04f)
			.setIncludePad(false)
			.setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED)
			.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
			.build()
	}

	private fun drawStatusPill(canvas: Canvas, message: String) {
		val textW = statusTextPaint.measureText(message)
		val padH = 14f * density
		val padV = 7f * density
		val pillW = textW + padH * 2f
		val pillH = statusTextPaint.textSize + padV * 2f
		val cx = width * 0.5f
		val top = 16f * density
		pillRect.set(cx - pillW * 0.5f, top, cx + pillW * 0.5f, top + pillH)
		canvas.drawRoundRect(pillRect, pillH * 0.5f, pillH * 0.5f, statusBgPaint)
		val baseline = pillRect.centerY() - (statusTextPaint.descent() + statusTextPaint.ascent()) * 0.5f
		canvas.drawText(message, cx, baseline, statusTextPaint)
	}

	private companion object {
		const val ABSOLUTE_MIN_TEXT_SIZE = 9.5f
		const val MIN_TEXT_WIDTH = 44f
		const val WIDTH_FILL_TARGET_RATIO = 0.96f
	}
}
