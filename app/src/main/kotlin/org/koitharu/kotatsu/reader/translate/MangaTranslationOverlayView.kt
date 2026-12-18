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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Non-destructive, zoom-locked, hardware-accelerated Canvas overlay placed over
 * SubsamplingScaleImageView.
 *
 * - Uses View.INVISIBLE (never View.GONE) when empty so visibility changes never trigger
 *   WebtoonFrameLayout requestLayout() / resize flashes.
 * - Separates the tight glyph erase patch (rawRect + small pad) from the text layout box
 *   (interior bubble bounds) so white fills never erase oval bubble outlines.
 * - Anchors text centering symmetrically on rawRect when flood-expansion skews on gradients
 *   (e.g. dark fantasy/system boxes).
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
		val eraseRectSource: RectF,
		val featherRect: RectF,
		val textCenterX: Float,
		val textCenterY: Float,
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
	private var lastReady = false
	private var lastViewW = -1
	private var lastViewH = -1

	// Last valid draw transform so brief SSIV state transitions (e.g. upscale swap / tile reload)
	// never blank out or flicker the translated overlay.
	private var lastValidScale = 0f
	private var lastValidAnchorX = 0f
	private var lastValidAnchorY = 0f

	val currentResult: PageTranslationResult?
		get() = result

	private val preDrawListener = android.view.ViewTreeObserver.OnPreDrawListener {
		val imageView = ssiv
		if (imageView != null && visibility == VISIBLE) {
			val ready = imageView.isReady
			val w = imageView.width
			val h = imageView.height
			val changed = if (ready) {
				val s = imageView.scale
				val c = imageView.getCenter()
				val cx = c?.x ?: Float.NaN
				val cy = c?.y ?: Float.NaN
				val diff = !lastReady ||
					s.toBits() != lastScale.toBits() ||
					cx.toBits() != lastCenterX.toBits() ||
					cy.toBits() != lastCenterY.toBits() ||
					w != lastViewW || h != lastViewH
				if (diff) {
					lastReady = true
					lastScale = s
					lastCenterX = cx
					lastCenterY = cy
					lastViewW = w
					lastViewH = h
				}
				diff
			} else {
				val diff = lastReady || w != lastViewW || h != lastViewH
				if (diff) {
					lastReady = false
					lastViewW = w
					lastViewH = h
				}
				diff
			}
			if (changed) {
				invalidate()
			}
		}
		true
	}

	private val layoutListener = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
		resetRenderTracking()
		invalidate()
	}

	init {
		isClickable = false
		isFocusable = false
		importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
	}

	private fun resetRenderTracking() {
		lastScale = Float.NaN
		lastCenterX = Float.NaN
		lastCenterY = Float.NaN
		lastReady = false
		lastViewW = -1
		lastViewH = -1
	}

	fun attachTo(view: SubsamplingScaleImageView) {
		if (ssiv === view) return
		detach()
		ssiv = view
		resetRenderTracking()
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
		resetRenderTracking()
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
			visibility = if (hasVisibleContent()) VISIBLE else INVISIBLE
			invalidate()
		}
	}

	fun setTranslationResult(newResult: PageTranslationResult?) {
		if (result === newResult && !isTranslating) {
			if (hasVisibleContent() && visibility != VISIBLE) {
				visibility = VISIBLE
				invalidate()
			}
			return
		}
		result = newResult
		isTranslating = false
		rebuildDrawCache()
		resetRenderTracking()
		visibility = if (hasVisibleContent()) VISIBLE else INVISIBLE
		invalidate()
	}

	fun clear() {
		result = null
		isTranslating = false
		cachedDraws.clear()
		lastValidScale = 0f
		lastValidAnchorX = 0f
		lastValidAnchorY = 0f
		resetRenderTracking()
		visibility = INVISIBLE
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
		val pageBaseSize = (pageRefW * 0.034f * fontScale).coerceIn(20f, 38f)

		for (bubble in res.bubbles) {
			val raw = bubble.rawRect
			val exp = bubble.bubbleRect

			val interiorRect = RectF(
				min(exp.left, raw.left),
				min(exp.top, raw.top),
				max(exp.right, raw.right),
				max(exp.bottom, raw.bottom),
			)
			if (interiorRect.width() < 12f || interiorRect.height() < 10f) continue

			val useSolidFill = when (cleaningMode) {
				BubbleCleaningMode.AUTO -> bubble.isSolid
				BubbleCleaningMode.SOLID -> true
				BubbleCleaningMode.SCRIM -> false
			}
			val drawOval = useSolidFill && bubble.isOval
			val displayText = if (useAllCaps) bubble.translatedText.uppercase() else bubble.translatedText

			// Anchor text center symmetrically: if Rust flood-fill skewed asymmetrically (e.g. on a
			// gradient dark system box or bubble tail), trust rawRect's center (original typesetter center).
			val rawCx = raw.centerX()
			val rawCy = raw.centerY()
			val expCx = interiorRect.centerX()
			val expCy = interiorRect.centerY()
			val skewX = abs(expCx - rawCx)
			val skewY = abs(expCy - rawCy)
			val textCx = if (skewX > raw.width() * 0.10f) rawCx else (rawCx * 0.65f + expCx * 0.35f)
			val textCy = if (skewY > raw.height() * 0.12f) rawCy else (rawCy * 0.65f + expCy * 0.35f)

			// Symmetric safe width/height around (textCx, textCy) strictly inside interiorRect
			val symHalfW = min(textCx - interiorRect.left, interiorRect.right - textCx).coerceAtLeast(raw.width() * 0.5f)
			val symHalfH = min(textCy - interiorRect.top, interiorRect.bottom - textCy).coerceAtLeast(raw.height() * 0.5f)
			val symW = symHalfW * 2f
			val symH = symHalfH * 2f

			val safeW = if (drawOval) {
				(symW * 0.78f).coerceAtLeast(MIN_TEXT_WIDTH)
			} else {
				(symW * 0.92f).coerceAtLeast(MIN_TEXT_WIDTH)
			}
			val safeH = if (drawOval) {
				(symH * 0.78f).coerceAtLeast(20f)
			} else {
				(symH * 0.90f).coerceAtLeast(20f)
			}

			val r = Color.red(bubble.bgColor)
			val g = Color.green(bubble.bgColor)
			val b = Color.blue(bubble.bgColor)
			val bgBrightness = r * 0.299 + g * 0.587 + b * 0.114
			val isDarkBg = bgBrightness < 128.0
			val textColor = if (isDarkBg) Color.WHITE else Color.rgb(18, 18, 22)
			val outlineColor = if (isDarkBg) Color.BLACK else Color.WHITE
			val needsStroke = bubble.needsOutline || !useSolidFill
			val isLargeCustomBox = !drawOval && symW > pageBaseSize * 9f && symH > pageBaseSize * 2.2f

			var mainLayout: StaticLayout? = null
			var outlineLayout: StaticLayout? = null

			if (displayText.isNotBlank()) {
				val (layout, stroke) = findBestFitLayout(
					text = displayText,
					targetWidth = safeW.toInt(),
					targetHeight = safeH,
					pageBaseSize = pageBaseSize,
					isLargeCustomBox = isLargeCustomBox,
					fgColor = textColor,
					outlineColor = outlineColor,
					needsStroke = needsStroke,
					allowExpandWidth = !useSolidFill,
				)
				mainLayout = layout
				outlineLayout = stroke
			}

			// CRITICAL: Erase patch ONLY needs to cover original OCR glyphs (rawRect + small pad),
			// NEVER the full axis-aligned bounding box of exp (whose 4 corners chop off oval borders!).
			// Always use a tight rounded rectangle (never an inscribed oval!) so all 4 corners of the
			// original foreign glyphs are 100% covered without peeking out underneath translated text.
			val glyphPadX = (min(raw.width(), raw.height()) * 0.12f).coerceIn(6f, 20f)
			val glyphPadY = (min(raw.width(), raw.height()) * 0.14f).coerceIn(8f, 24f)
			val eraseRect = RectF(
				raw.left - glyphPadX,
				raw.top - glyphPadY,
				raw.right + glyphPadX,
				raw.bottom + glyphPadY,
			)
			if (useSolidFill) {
				// Clamp erase patch strictly inside the detected bubble interior (with 1px safety)
				// so it NEVER paints over black speech-bubble outlines or decorative box borders.
				eraseRect.left = max(eraseRect.left, interiorRect.left + 1f).coerceAtMost(raw.left - 2f)
				eraseRect.top = max(eraseRect.top, interiorRect.top + 1f).coerceAtMost(raw.top - 2f)
				eraseRect.right = min(eraseRect.right, interiorRect.right - 1f).coerceAtLeast(raw.right + 2f)
				eraseRect.bottom = min(eraseRect.bottom, interiorRect.bottom - 1f).coerceAtLeast(raw.bottom + 2f)
			} else if (mainLayout != null) {
				// For floating text/SFX scrims, frame the translated text neatly
				val pad = 6f
				val halfW = max(eraseRect.width() * 0.5f, mainLayout.width * 0.5f + pad)
				val halfH = max(eraseRect.height() * 0.5f, mainLayout.height * 0.5f + pad)
				eraseRect.set(textCx - halfW, textCy - halfH, textCx + halfW, textCy + halfH)
			}

			val baseAlpha = if (useSolidFill) 255 else 215
			val effectiveBgColor = ColorUtils.setAlphaComponent(bubble.bgColor, baseAlpha)
			val featherColor = ColorUtils.setAlphaComponent(bubble.bgColor, (baseAlpha * 0.40f).toInt())
			val featherRect = RectF(eraseRect).apply { inset(-1.5f, -1.5f) }
			val cornerRadius = (min(eraseRect.width(), eraseRect.height()) * 0.16f).coerceIn(4f, 14f)

			cachedDraws.add(
				CachedBubbleDraw(
					eraseRectSource = eraseRect,
					featherRect = featherRect,
					textCenterX = textCx,
					textCenterY = textCy,
					drawOval = false,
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

		if (cachedDraws.isNotEmpty()) {
			val drawScale: Float
			val drawAnchorX: Float
			val drawAnchorY: Float
			if (imageView.isReady) {
				val res = result
				val coordScale = if (res != null && res.imageWidth > 0 && imageView.sWidth > 0) {
					imageView.sWidth.toFloat() / res.imageWidth.toFloat()
				} else {
					1f
				}
				val scale = imageView.scale * coordScale
				val anchor = imageView.sourceToViewCoord(0f, 0f, anchorPoint)
				if (anchor != null && scale > 0f) {
					drawScale = scale
					drawAnchorX = anchor.x
					drawAnchorY = anchor.y
					lastValidScale = scale
					lastValidAnchorX = anchor.x
					lastValidAnchorY = anchor.y
				} else {
					drawScale = 0f
					drawAnchorX = 0f
					drawAnchorY = 0f
				}
			} else if (lastValidScale > 0f) {
				// Retain the last valid transform during brief SSIV reloads (e.g. neural upscale swap)
				// so translated text stays rock-solid instead of vanishing and flickering back.
				drawScale = lastValidScale
				drawAnchorX = lastValidAnchorX
				drawAnchorY = lastValidAnchorY
			} else {
				drawScale = 0f
				drawAnchorX = 0f
				drawAnchorY = 0f
			}

			if (drawScale > 0f) {
				canvas.save()
				canvas.translate(drawAnchorX, drawAnchorY)
				canvas.scale(drawScale, drawScale)

				// Pass 1: Draw tight glyph erase patches strictly inside bubble interiors
				for (item in cachedDraws) {
					drawBubbleShape(canvas, item.featherRect, item.drawOval, item.cornerRadius + 1.5f, item.featherColor)
					drawBubbleShape(canvas, item.eraseRectSource, item.drawOval, item.cornerRadius, item.bgColor)
				}

				// Pass 2: Draw all fitted text layers centered at (textCenterX, textCenterY)
				for (item in cachedDraws) {
					val layout = item.layout ?: continue
					val left = item.textCenterX - layout.width * 0.5f
					val top = item.textCenterY - layout.height * 0.5f

					canvas.save()
					canvas.translate(left, top)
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
		isLargeCustomBox: Boolean,
		fgColor: Int,
		outlineColor: Int,
		needsStroke: Boolean,
		allowExpandWidth: Boolean,
	): Pair<StaticLayout, StaticLayout?> {
		val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
		val isShortEmphatic = words.size <= 2 && text.length <= 12

		val maxCap = when {
			isShortEmphatic -> pageBaseSize * 1.28f
			isLargeCustomBox -> pageBaseSize * 1.24f
			else -> pageBaseSize * 1.10f
		}
		val preferredMin = (pageBaseSize * 0.54f).coerceAtLeast(12f)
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
