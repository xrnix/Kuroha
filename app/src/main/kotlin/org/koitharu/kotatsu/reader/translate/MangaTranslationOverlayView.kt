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
 * - Pass 1 draws all soft-feathered bubble backgrounds in source coordinates using concentric
 *   hardware-accelerated alpha rings (avoiding LAYER_TYPE_SOFTWARE drawing-cache limits on tall
 *   webtoon strips).
 * - Pass 2 draws all cached, word-safe StaticLayouts on top so adjacent or joined bubbles never
 *   clip each other's lettering.
 * Layouts are computed once per translation result (zero per-frame relayout during 60fps zoom/pan).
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
		val outerHaloRect: RectF,
		val midHaloRect: RectF,
		val drawOval: Boolean,
		val cornerRadius: Float,
		val bgColor: Int,
		val outerHaloColor: Int,
		val midHaloColor: Int,
		val textColor: Int,
		val shadowColor: Int,
		val needsStroke: Boolean,
		val textSize: Float,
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
			visibility = if (translating || hasVisibleContent()) VISIBLE else GONE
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

		for (bubble in res.bubbles) {
			val raw = bubble.rawRect
			val exp = bubble.bubbleRect

			// Union raw OCR box (with small glyph safety pad) and Rust-expanded bubble interior
			val glyphPad = (min(raw.width(), raw.height()) * 0.08f).coerceIn(5f, 16f)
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

			// Proportional padding so short 1-line boxes aren't crushed by fixed pixel insets
			val paddingX = (baseRect.width() * (if (drawOval) 0.085f else 0.045f)).coerceIn(4f, 18f)
			val paddingY = (baseRect.height() * (if (drawOval) 0.075f else 0.045f)).coerceIn(3f, 16f)
			val targetW = (baseRect.width() - paddingX * 2f).coerceAtLeast(MIN_TEXT_WIDTH)
			val minBoxHeight = if (baseRect.width() > baseRect.height() * 2.5f) {
				30f * fontScale
			} else {
				24f * fontScale
			}
			val targetH = (baseRect.height() - paddingY * 2f).coerceAtLeast(minBoxHeight)

			val r = Color.red(bubble.bgColor)
			val g = Color.green(bubble.bgColor)
			val b = Color.blue(bubble.bgColor)
			val bgBrightness = r * 0.299 + g * 0.587 + b * 0.114
			val isDarkBg = bgBrightness < 128.0
			val textColor = if (isDarkBg) Color.WHITE else Color.rgb(18, 18, 22)
			val shadowColor = if (isDarkBg) Color.BLACK else Color.WHITE
			val needsStroke = bubble.needsOutline || !useSolidFill

			var fittedSize = 16f
			var mainLayout: StaticLayout? = null
			var outlineLayout: StaticLayout? = null

			if (displayText.isNotBlank()) {
				val (size, layout, stroke) = findBestFitLayout(
					text = displayText,
					targetWidth = targetW.toInt(),
					targetHeight = targetH,
					fgColor = textColor,
					shadowColor = shadowColor,
					needsStroke = needsStroke,
				)
				fittedSize = size
				mainLayout = layout
				outlineLayout = stroke
			}

			// Expand background rect symmetrically if fitted text needs extra breathing room
			val bgRect = RectF(baseRect)
			if (mainLayout != null) {
				val neededW = mainLayout.width.toFloat() + paddingX * 2f
				if (neededW > bgRect.width()) {
					val diff = neededW - bgRect.width()
					bgRect.inset(-diff * 0.5f, 0f)
				}
				val neededH = mainLayout.height.toFloat() + paddingY * 2f
				if (neededH > bgRect.height()) {
					val diff = neededH - bgRect.height()
					bgRect.inset(0f, -diff * 0.5f)
				}
			}
			// Slight bleed margin so original strokes are cleanly covered
			bgRect.inset(-3f, -3f)

			val baseAlpha = if (useSolidFill) 255 else 215
			val effectiveBgColor = ColorUtils.setAlphaComponent(bubble.bgColor, baseAlpha)
			val midHaloColor = ColorUtils.setAlphaComponent(bubble.bgColor, (baseAlpha * 0.68f).toInt())
			val outerHaloColor = ColorUtils.setAlphaComponent(bubble.bgColor, (baseAlpha * 0.30f).toInt())

			val midHaloRect = RectF(bgRect).apply { inset(-2.5f, -2.5f) }
			val outerHaloRect = RectF(bgRect).apply { inset(-5.0f, -5.0f) }
			val cornerRadius = (min(bgRect.width(), bgRect.height()) * 0.28f).coerceIn(8f, 36f)

			cachedDraws.add(
				CachedBubbleDraw(
					bgRectSource = bgRect,
					outerHaloRect = outerHaloRect,
					midHaloRect = midHaloRect,
					drawOval = drawOval,
					cornerRadius = cornerRadius,
					bgColor = effectiveBgColor,
					outerHaloColor = outerHaloColor,
					midHaloColor = midHaloColor,
					textColor = textColor,
					shadowColor = shadowColor,
					needsStroke = needsStroke,
					textSize = fittedSize,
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

				// Pass 1: Draw all feathered bubble backgrounds first (hardware-accelerated)
				for (item in cachedDraws) {
					drawBubbleShape(canvas, item.outerHaloRect, item.drawOval, item.cornerRadius + 4f, item.outerHaloColor)
					drawBubbleShape(canvas, item.midHaloRect, item.drawOval, item.cornerRadius + 2f, item.midHaloColor)
					drawBubbleShape(canvas, item.bgRectSource, item.drawOval, item.cornerRadius, item.bgColor)
				}

				// Pass 2: Draw all fitted text layers on top of all backgrounds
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

		val res = result
		if (isTranslating) {
			drawStatusPill(canvas, "Translating…")
		} else if (!res?.errorMessage.isNullOrBlank()) {
			drawStatusPill(canvas, res.errorMessage)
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
		fgColor: Int,
		shadowColor: Int,
		needsStroke: Boolean,
	): Triple<Float, StaticLayout, StaticLayout?> {
		val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
		val minSize = (MIN_TEXT_SIZE * fontScale).coerceAtLeast(11f)
		// Start from a generous natural comic size bounded by targetHeight * 0.86 (never crush 1-line boxes!)
		val maxSize = min(targetHeight * 0.86f, MAX_TEXT_SIZE * fontScale).coerceAtLeast(minSize)

		var adjustedWidth = targetWidth.coerceAtLeast(MIN_TEXT_WIDTH.toInt())
		var bestSize = minSize
		var found = false

		// Step down from largest natural size until BOTH longest word width AND total height fit cleanly
		var size = maxSize
		while (size >= minSize) {
			textPaint.textSize = size
			val longestWord = words.maxOfOrNull { textPaint.measureText(it) } ?: 0f
			if (longestWord <= adjustedWidth * WIDTH_FILL_TARGET_RATIO) {
				val testLayout = buildStaticLayout(text, textPaint, adjustedWidth)
				if (testLayout.height <= targetHeight * 1.05f) {
					bestSize = size
					found = true
					break
				}
			}
			size -= 1.5f
		}

		// If even at minSize a long word overflows, widen the layout box slightly so words never break mid-word
		if (!found) {
			bestSize = minSize
			textPaint.textSize = bestSize
			val longestWord = words.maxOfOrNull { textPaint.measureText(it) } ?: 0f
			val requiredWidth = (longestWord / WIDTH_FILL_TARGET_RATIO).toInt()
			if (requiredWidth > adjustedWidth) {
				adjustedWidth = requiredWidth
			}
		}

		val finalPaint = TextPaint(textPaint).apply {
			textSize = bestSize
			color = fgColor
			if (!needsStroke) {
				setShadowLayer(2.0f, 0f, 0f, shadowColor)
			}
		}
		val mainLayout = buildStaticLayout(text, finalPaint, adjustedWidth)

		val strokeLayout = if (needsStroke) {
			val finalStroke = TextPaint(strokePaint).apply {
				textSize = bestSize
				strokeWidth = (bestSize * 0.14f).coerceIn(2.0f, 6.0f)
				color = shadowColor
			}
			buildStaticLayout(text, finalStroke, adjustedWidth)
		} else {
			null
		}

		return Triple(bestSize, mainLayout, strokeLayout)
	}

	private fun buildStaticLayout(text: String, paint: TextPaint, width: Int): StaticLayout {
		return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
			.setAlignment(Layout.Alignment.ALIGN_CENTER)
			.setLineSpacing(0f, 1.06f)
			.setIncludePad(false)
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
		const val MIN_TEXT_SIZE = 14f
		const val MAX_TEXT_SIZE = 50f
		const val MIN_TEXT_WIDTH = 96f
		const val WIDTH_FILL_TARGET_RATIO = 0.96f
	}
}
