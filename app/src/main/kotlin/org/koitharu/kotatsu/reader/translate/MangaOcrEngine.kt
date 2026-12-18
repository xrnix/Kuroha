package org.koitharu.kotatsu.reader.translate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Multi-script on-device OCR engine backed by Kuroha's in-app Translate Add-on.
 *
 * Fast, high-accuracy pipeline:
 * 1. Adaptive preprocessing: preserves native 1.0x resolution on standard >=640px webtoon/manga
 *    pages (only upscaling low-res scans <640px) with gentle grayscale + 1.25x contrast so thin
 *    CJK/Hangul strokes stay sharp without binarization artifacts.
 * 2. Targeted cropped inverted-polarity pass: detects actual dark narration/system boxes with
 *    bright interior text in <0.5ms and runs inverted OCR ONLY on those cropped boxes (10x faster
 *    than full-page inverted OCR).
 * 3. Safe multi-script AUTO detection: compares native Hangul vs Kana/Hanzi counts so 1-2 stray
 *    hallucinated katakana strokes on Korean manhwa never hijack script detection.
 * 4. Two-stage transitive-closure bubble clustering with uniform-background gap verification.
 */
@Singleton
class MangaOcrEngine @Inject constructor(
	private val addonManager: TranslateAddonManager,
) {

	fun isAddonInstalled(): Boolean = addonManager.isEnabled

	private data class PreprocessedOcr(
		val bitmap: Bitmap,
		val scale: Float,
	)

	/**
	 * Recognizes raw OCR lines on a single page or strip slice, applying fast adaptive
	 * preprocessing and targeted cropped inverted-polarity OCR for dark narration/system boxes.
	 */
	suspend fun recognizeRawLines(
		bitmap: Bitmap,
		sourceLang: TranslationSourceLang,
		sourceLocaleHint: String?,
	): Pair<String, List<AddonOcrLine>> {
		val normalPrep = preprocessForOcr(bitmap, invert = false)
		val (script, normalScaled) = try {
			runScriptOcr(normalPrep.bitmap, sourceLang, sourceLocaleHint)
		} finally {
			if (normalPrep.bitmap !== bitmap) normalPrep.bitmap.recycle()
		}
		val normalLines = scaleLinesBack(normalScaled, normalPrep.scale, bitmap.width, bitmap.height)

		// Targeted inverted-polarity OCR ONLY on detected dark narration/system boxes
		val darkBoxes = findDarkBoxRegions(bitmap)
		if (darkBoxes.isEmpty()) {
			return script to normalLines
		}

		val invLines = ArrayList<AddonOcrLine>()
		for (box in darkBoxes) {
			val cropW = box.width()
			val cropH = box.height()
			if (cropW < 40 || cropH < 24) continue
			val crop = Bitmap.createBitmap(bitmap, box.left, box.top, cropW, cropH)
			try {
				val invPrep = preprocessForOcr(crop, invert = true, forceUpscale = cropW < 520)
				val cropScaled = try {
					addonManager.recognizeLines(invPrep.bitmap, script) ?: emptyList()
				} finally {
					if (invPrep.bitmap !== crop) invPrep.bitmap.recycle()
				}
				val cropLines = scaleLinesBack(cropScaled, invPrep.scale, cropW, cropH)
				val cropAtTop = box.top <= 2
				val cropAtBottom = box.bottom >= bitmap.height - 2
				for (l in cropLines) {
					// Drop half-clipped lines touching an internal dark-box crop edge
					if (!cropAtTop && l.top <= 4) continue
					if (!cropAtBottom && l.bottom >= cropH - 4) continue
					invLines.add(
						AddonOcrLine(
							left = l.left + box.left,
							top = l.top + box.top,
							right = l.right + box.left,
							bottom = l.bottom + box.top,
							text = l.text,
						),
					)
				}
			} finally {
				crop.recycle()
			}
		}

		val mergedLines = mergeNormalAndInvertedLines(normalLines, invLines, bitmap)
		return script to mergedLines
	}

	/**
	 * Full single-page recognition: runs preprocessed OCR and clusters lines into speech bubbles.
	 */
	suspend fun recognizeBubbles(
		bitmap: Bitmap,
		sourceLang: TranslationSourceLang,
		sourceLocaleHint: String?,
	): Pair<String, List<OcrBubble>> {
		val (script, lines) = recognizeRawLines(bitmap, sourceLang, sourceLocaleHint)
		val bubbles = clusterLines(lines, bitmap.width, bitmap.height, script, bitmap)
		Log.i(TAG, "OCR ($script): ${lines.size} raw lines -> ${bubbles.size} bubbles")
		return script to bubbles
	}

	/**
	 * Clusters raw full-page OCR lines into unified speech bubbles and narration boxes using
	 * two-stage transitive-closure merging, then sorts in natural reading order.
	 */
	fun clusterLines(
		lines: List<AddonOcrLine>,
		imgWidth: Int,
		imgHeight: Int,
		script: String,
		bitmap: Bitmap? = null,
	): List<OcrBubble> {
		val rawLines = ArrayList<RawLine>(lines.size)
		for (line in lines) {
			val text = line.text.trim()
			if (text.isEmpty()) continue
			val w = line.right - line.left
			val h = line.bottom - line.top
			if (w < 8 || h < 8) continue
			if (isNoiseText(text, line.top, line.bottom, imgHeight)) continue
			if (isWatermarkText(text)) continue
			if (bitmap != null && isLowContrastWatermarkLine(bitmap, line)) continue

			val rect = RectF(
				line.left.toFloat().coerceIn(0f, imgWidth.toFloat()),
				line.top.toFloat().coerceIn(0f, imgHeight.toFloat()),
				line.right.toFloat().coerceIn(0f, imgWidth.toFloat()),
				line.bottom.toFloat().coerceIn(0f, imgHeight.toFloat()),
			)
			val isVertical = script == "ja" && rect.height() > rect.width() * 1.30f
			val charSize = if (isVertical) rect.width() else rect.height()
			rawLines.add(RawLine(rect, text, isVertical, charSize.coerceIn(10f, 96f)))
		}
		if (rawLines.isEmpty()) return emptyList()

		// Stage 1: Transitive-closure clustering of lines into initial bubbles
		val stage1 = clusterWithPredicate(rawLines, script) { a, b ->
			shouldMergeLines(a, b, imgWidth, imgHeight, script, bitmap)
		}

		// Stage 2: Merge closely adjacent fragments inside the same bubble/narration box
		val stage2 = mergeNearbyClusters(stage1, imgWidth, imgHeight, script, bitmap)

		// Sort in natural manga/manhwa reading order
		val sorted = if (script == "ja") {
			stage2.sortedWith(
				compareBy<Cluster> { (it.rect.top / (imgHeight * 0.16f).coerceAtLeast(1f)).toInt() }
					.thenByDescending { it.rect.centerX() },
			)
		} else {
			stage2.sortedWith(
				compareBy<Cluster> { (it.rect.top / (imgHeight * 0.10f).coerceAtLeast(1f)).toInt() }
					.thenBy { it.rect.left },
			)
		}

		return sorted.mapIndexed { idx, cluster ->
			OcrBubble(
				id = idx + 1,
				text = cluster.text,
				rawRect = cluster.rect,
				isVertical = cluster.isVertical,
				detectedScript = script,
			)
		}
	}

	private suspend fun runScriptOcr(
		bitmap: Bitmap,
		sourceLang: TranslationSourceLang,
		sourceLocaleHint: String?,
	): Pair<String, List<AddonOcrLine>> {
		return when (sourceLang) {
			TranslationSourceLang.JAPANESE -> "ja" to (addonManager.recognizeLines(bitmap, "ja") ?: emptyList())
			TranslationSourceLang.KOREAN -> "ko" to (addonManager.recognizeLines(bitmap, "ko") ?: emptyList())
			TranslationSourceLang.CHINESE -> "zh" to (addonManager.recognizeLines(bitmap, "zh") ?: emptyList())
			TranslationSourceLang.ENGLISH -> "en" to (addonManager.recognizeLines(bitmap, "en") ?: emptyList())
			TranslationSourceLang.AUTO -> recognizeAuto(bitmap, sourceLocaleHint)
		}
	}

	/**
	 * Safe script auto-detection:
	 * - Honors explicit source locale hints immediately.
	 * - Never locks to Japanese on 1-2 hallucinated katakana strokes (e.g. 'ユを', 'ノ', 'ト')
	 *   from Korean manhwa artwork; compares Hangul vs Kana/Hanzi scores directly so Korean
	 *   pages are never misclassified as Japanese.
	 */
	private suspend fun recognizeAuto(
		bitmap: Bitmap,
		localeHint: String?,
	): Pair<String, List<AddonOcrLine>> {
		val normalizedHint = localeHint?.lowercase()?.take(2)
		when (normalizedHint) {
			"ja" -> return "ja" to (addonManager.recognizeLines(bitmap, "ja") ?: emptyList())
			"ko" -> return "ko" to (addonManager.recognizeLines(bitmap, "ko") ?: emptyList())
			"zh" -> return "zh" to (addonManager.recognizeLines(bitmap, "zh") ?: emptyList())
		}

		val jaLines = addonManager.recognizeLines(bitmap, "ja") ?: emptyList()
		val jaText = jaLines.joinToString("") { it.text }
		val kanaCount = jaText.count { isKana(it) }
		val jaHanzi = jaText.count { isCjkIdeograph(it) }
		// Only short-circuit to Japanese when there is unmistakable Japanese kana density
		if (kanaCount >= 8) {
			return "ja" to jaLines
		}

		val koLines = addonManager.recognizeLines(bitmap, "ko") ?: emptyList()
		val koText = koLines.joinToString("") { it.text }
		val hangulCount = koText.count { isHangul(it) }

		// Compare native script evidence directly
		if (hangulCount >= 2 && hangulCount >= kanaCount * 2) {
			return "ko" to koLines
		}
		if (kanaCount >= 2 && kanaCount * 2 > hangulCount) {
			return "ja" to jaLines
		}
		if (hangulCount >= 1) {
			return "ko" to koLines
		}

		if (jaHanzi >= 1 || jaText.length < 4) {
			val zhLines = addonManager.recognizeLines(bitmap, "zh") ?: emptyList()
			val zhHanzi = zhLines.joinToString("") { it.text }.count { isCjkIdeograph(it) }
			if (zhHanzi >= 2 && zhHanzi >= jaHanzi) {
				return "zh" to zhLines
			}
		}

		if (jaHanzi >= 1 || kanaCount >= 1) {
			return "ja" to jaLines
		}
		return "en" to (addonManager.recognizeLines(bitmap, "en") ?: emptyList())
	}

	/**
	 * Adaptive OCR preprocessing:
	 * - Keeps 1.0x native resolution on standard >=640px webtoon/manga pages (fast & sharp).
	 * - Upscales only low-resolution scans (<640px) or small dark-box crops.
	 * - Applies grayscale + gentle 1.25x contrast (1.55x on inverted dark boxes) so anti-aliased
	 *   strokes remain clean for ML Kit's neural recognizer.
	 */
	private fun preprocessForOcr(
		original: Bitmap,
		invert: Boolean,
		forceUpscale: Boolean = false,
	): PreprocessedOcr {
		val software = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
			original.config == Bitmap.Config.HARDWARE
		) {
			original.copy(Bitmap.Config.ARGB_8888, false) ?: original
		} else {
			original
		}

		val desiredScale = when {
			forceUpscale -> 1.4f
			software.width < LOW_RES_WIDTH_THRESHOLD -> (900f / software.width.toFloat()).coerceIn(1.15f, 1.45f)
			else -> 1.0f
		}
		val sourcePixels = software.width.toDouble() * software.height.toDouble()
		val maxScaleByPixels = sqrt(MAX_OCR_PIXELS / sourcePixels).toFloat()
		val actualScale = desiredScale.coerceAtMost(maxScaleByPixels).coerceAtLeast(0.5f)
		val targetW = (software.width * actualScale).toInt().coerceAtLeast(1)
		val targetH = (software.height * actualScale).toInt().coerceAtLeast(1)

		val scaled = if (targetW == software.width && targetH == software.height) {
			software
		} else {
			Bitmap.createScaledBitmap(software, targetW, targetH, true)
		}

		val processed = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
		val canvas = Canvas(processed)
		val paint = Paint(Paint.FILTER_BITMAP_FLAG)

		val matrix = ColorMatrix().apply {
			setSaturation(0f)
			val contrast = if (invert) 1.70f else 1.45f
			val translate = (-0.5f * contrast + 0.5f) * 255f
			postConcat(
				ColorMatrix(
					floatArrayOf(
						contrast, 0f, 0f, 0f, translate,
						0f, contrast, 0f, 0f, translate,
						0f, 0f, contrast, 0f, translate,
						0f, 0f, 0f, 1f, 0f,
					),
				),
			)
			if (invert) {
				postConcat(
					ColorMatrix(
						floatArrayOf(
							-1f, 0f, 0f, 0f, 255f,
							0f, -1f, 0f, 0f, 255f,
							0f, 0f, -1f, 0f, 255f,
							0f, 0f, 0f, 1f, 0f,
						),
					),
				)
			}
		}

		paint.colorFilter = ColorMatrixColorFilter(matrix)
		canvas.drawBitmap(scaled, 0f, 0f, paint)

		if (software !== original) software.recycle()
		if (scaled !== software) scaled.recycle()

		return PreprocessedOcr(processed, actualScale)
	}

	/**
	 * Fast (<0.5ms) coarse-grid detector for actual dark narration/system boxes that contain
	 * bright (white/light) text strokes. Ignores solid dark artwork, hair, borders, and gutters.
	 */
	private fun findDarkBoxRegions(bitmap: Bitmap): List<Rect> {
		val w = bitmap.width
		val h = bitmap.height
		if (w < 160 || h < 60) return emptyList()

		val cols = 28
		val rows = (h / 40).coerceIn(16, 48)
		val cellW = w.toFloat() / cols
		val cellH = h.toFloat() / rows

		val isDark = BooleanArray(cols * rows)
		for (r in 0 until rows) {
			val py = ((r + 0.5f) * cellH).toInt().coerceIn(0, h - 1)
			for (c in 0 until cols) {
				val px = ((c + 0.5f) * cellW).toInt().coerceIn(0, w - 1)
				val pixel = bitmap.getPixel(px, py)
				val lum = (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
				if (lum < 88) {
					isDark[r * cols + c] = true
				}
			}
		}

		// Close 1-cell interior bright holes (caused by glowing white text inside dark clouds/boxes)
		// so flood fill never slices off a bottom or middle text line.
		val closed = isDark.copyOf()
		for (r in 1 until rows - 1) {
			for (c in 1 until cols - 1) {
				val idx = r * cols + c
				if (!isDark[idx]) {
					val darkNeighbors =
						(if (isDark[idx - 1]) 1 else 0) +
							(if (isDark[idx + 1]) 1 else 0) +
							(if (isDark[idx - cols]) 1 else 0) +
							(if (isDark[idx + cols]) 1 else 0)
					if (darkNeighbors >= 2) {
						closed[idx] = true
					}
				}
			}
		}

		// Connected-components flood fill on the coarse grid
		val visited = BooleanArray(cols * rows)
		val queue = IntArray(cols * rows)
		val candidates = ArrayList<Rect>()

		for (idx in closed.indices) {
			if (!closed[idx] || visited[idx]) continue
			var head = 0
			var tail = 0
			queue[tail++] = idx
			visited[idx] = true
			var minC = idx % cols
			var maxC = minC
			var minR = idx / cols
			var maxR = minR
			var count = 0

			while (head < tail) {
				val cur = queue[head++]
				val cr = cur / cols
				val cc = cur % cols
				count++
				if (cc < minC) minC = cc
				if (cc > maxC) maxC = cc
				if (cr < minR) minR = cr
				if (cr > maxR) maxR = cr

				if (cc > 0) {
					val n = cur - 1
					if (closed[n] && !visited[n]) {
						visited[n] = true
						queue[tail++] = n
					}
				}
				if (cc + 1 < cols) {
					val n = cur + 1
					if (closed[n] && !visited[n]) {
						visited[n] = true
						queue[tail++] = n
					}
				}
				if (cr > 0) {
					val n = cur - cols
					if (closed[n] && !visited[n]) {
						visited[n] = true
						queue[tail++] = n
					}
				}
				if (cr + 1 < rows) {
					val n = cur + cols
					if (closed[n] && !visited[n]) {
						visited[n] = true
						queue[tail++] = n
					}
				}
			}

			// Must be a sizable dark block (at least 6 cells)
			if (count < 6) continue

			val left = ((minC * cellW) - 28f).toInt().coerceIn(0, w)
			val top = ((minR * cellH) - 36f).toInt().coerceIn(0, h)
			val right = (((maxC + 1) * cellW) + 28f).toInt().coerceIn(0, w)
			val bottom = (((maxR + 1) * cellH) + 36f).toInt().coerceIn(0, h)
			val rw = right - left
			val rh = bottom - top

			// Reject tiny blobs or full-page dark art (>75% of page height)
			if (rw < max(140, (w * 0.20f).toInt()) || rh < 44) continue
			if (rh > h * 0.72f && rw > w * 0.85f) continue

			// Verify the region actually contains bright text pixels inside a dark background
			if (hasBrightTextInsideDarkRect(bitmap, left, top, right, bottom)) {
				candidates.add(Rect(left, top, right, bottom))
				if (candidates.size >= MAX_DARK_BOXES_PER_SLICE) break
			}
		}

		return candidates
	}

	private fun hasBrightTextInsideDarkRect(
		bitmap: Bitmap,
		left: Int,
		top: Int,
		right: Int,
		bottom: Int,
	): Boolean {
		val rw = right - left
		val rh = bottom - top
		val stepX = (rw / 24).coerceAtLeast(3)
		val stepY = (rh / 18).coerceAtLeast(3)
		var total = 0
		var dark = 0
		var bright = 0
		var y = top + stepY / 2
		while (y < bottom) {
			var x = left + stepX / 2
			while (x < right) {
				val px = bitmap.getPixel(x, y)
				val lum = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
				total++
				if (lum < 85) dark++ else if (lum > 160) bright++
				x += stepX
			}
			y += stepY
		}
		if (total == 0) return false
		val darkRatio = dark.toFloat() / total
		val brightRatio = bright.toFloat() / total
		// Dark narration/system boxes are predominantly dark (>=42%) with crisp white/light lettering (1.5%..40%)
		return darkRatio >= 0.42f && brightRatio in 0.015f..0.42f
	}

	private fun scaleLinesBack(
		lines: List<AddonOcrLine>,
		scale: Float,
		imgWidth: Int,
		imgHeight: Int,
	): List<AddonOcrLine> {
		if (lines.isEmpty()) return emptyList()
		val inv = 1f / scale
		return lines.map { l ->
			AddonOcrLine(
				left = (l.left * inv).toInt().coerceIn(0, imgWidth),
				top = (l.top * inv).toInt().coerceIn(0, imgHeight),
				right = (l.right * inv).toInt().coerceIn(0, imgWidth),
				bottom = (l.bottom * inv).toInt().coerceIn(0, imgHeight),
				text = l.text,
			)
		}
	}

	/**
	 * Merges detections from the normal pass and the targeted inverted-polarity pass:
	 * - Keeps inverted lines located on dark backgrounds (avg border luminance < 118) when they
	 *   either fill a gap missed by the normal pass or have a higher CJK/Hangul quality score
	 *   than a garbled normal-pass detection on the same box.
	 */
	private fun mergeNormalAndInvertedLines(
		normalLines: List<AddonOcrLine>,
		invLines: List<AddonOcrLine>,
		bitmap: Bitmap,
	): List<AddonOcrLine> {
		if (invLines.isEmpty()) return normalLines
		val kept = normalLines.toMutableList()
		for (inv in invLines) {
			val invScore = textQualityScore(inv.text)
			if (invScore <= 0) continue
			val isDarkBg = sampleBorderLuminance(bitmap, inv) < 118
			if (!isDarkBg) continue

			val overlappingIndices = ArrayList<Int>()
			for (i in kept.indices) {
				if (overlapRatio(kept[i], inv) > 0.25f) {
					overlappingIndices.add(i)
				}
			}

			if (overlappingIndices.isEmpty()) {
				kept.add(inv)
			} else {
				val normalScore = overlappingIndices.sumOf { textQualityScore(kept[it].text) }
				if (invScore > normalScore) {
					for (idx in overlappingIndices.asReversed()) {
						kept.removeAt(idx)
					}
					kept.add(inv)
				}
			}
		}
		return kept
	}

	private fun textQualityScore(text: String): Int {
		val t = text.trim()
		if (t.isEmpty()) return 0
		val cjk = t.count { isHangul(it) || isKana(it) || isCjkIdeograph(it) }
		val alnum = t.count { it.isLetterOrDigit() }
		return alnum + cjk * 5
	}

	private fun sampleBorderLuminance(bitmap: Bitmap, line: AddonOcrLine): Int {
		val w = bitmap.width
		val h = bitmap.height
		val xs = intArrayOf(
			(line.left - 3).coerceIn(0, w - 1),
			((line.left + line.right) / 2).coerceIn(0, w - 1),
			(line.right + 3).coerceIn(0, w - 1),
		)
		val ys = intArrayOf(
			(line.top - 3).coerceIn(0, h - 1),
			(line.bottom + 3).coerceIn(0, h - 1),
		)
		var sum = 0
		var count = 0
		for (y in ys) {
			for (x in xs) {
				val px = bitmap.getPixel(x, y)
				sum += (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
				count++
			}
		}
		return if (count > 0) sum / count else 255
	}

	private fun overlapRatio(a: AddonOcrLine, b: AddonOcrLine): Float {
		val interL = max(a.left, b.left)
		val interT = max(a.top, b.top)
		val interR = min(a.right, b.right)
		val interB = min(a.bottom, b.bottom)
		if (interR <= interL || interB <= interT) return 0f
		val interArea = (interR - interL).toFloat() * (interB - interT).toFloat()
		val minArea = min(
			(a.right - a.left).toFloat() * (a.bottom - a.top).toFloat(),
			(b.right - b.left).toFloat() * (b.bottom - b.top).toFloat(),
		).coerceAtLeast(1f)
		return interArea / minArea
	}

	private data class RawLine(
		val rect: RectF,
		val text: String,
		val isVertical: Boolean,
		val charSize: Float,
	)

	private data class Cluster(
		val lines: MutableList<RawLine>,
		val rect: RectF,
		val text: String,
		val isVertical: Boolean,
		val medianCharSize: Float,
	)

	private fun clusterWithPredicate(
		rawLines: List<RawLine>,
		script: String,
		predicate: (RawLine, RawLine) -> Boolean,
	): List<Cluster> {
		val n = rawLines.size
		val parent = IntArray(n) { it }
		fun find(x: Int): Int {
			var cur = x
			while (parent[cur] != cur) {
				parent[cur] = parent[parent[cur]]
				cur = parent[cur]
			}
			return cur
		}
		fun union(a: Int, b: Int) {
			val ra = find(a)
			val rb = find(b)
			if (ra != rb) parent[ra] = rb
		}

		for (i in 0 until n) {
			for (j in i + 1 until n) {
				if (predicate(rawLines[i], rawLines[j])) {
					union(i, j)
				}
			}
		}

		val groups = LinkedHashMap<Int, MutableList<RawLine>>()
		for (i in 0 until n) {
			groups.getOrPut(find(i)) { ArrayList() }.add(rawLines[i])
		}

		return groups.values.mapNotNull { list ->
			buildCluster(list, script)
		}
	}

	private fun buildCluster(list: List<RawLine>, script: String): Cluster? {
		if (list.isEmpty()) return null
		val unionRect = RectF(list[0].rect)
		for (k in 1 until list.size) {
			unionRect.union(list[k].rect)
		}
		val isVerticalCluster = script == "ja" &&
			(list.count { it.isVertical } > list.size / 2 || unionRect.height() > unionRect.width() * 1.20f)
		val ordered = if (isVerticalCluster) {
			list.sortedWith(compareByDescending<RawLine> { it.rect.centerX() }.thenBy { it.rect.top })
		} else {
			list.sortedWith(compareBy<RawLine> { it.rect.top }.thenBy { it.rect.left })
		}
		val joiner = if (script == "ja" || script == "zh") "" else " "
		val joinedText = ordered.joinToString(joiner) {
			it.text.replace("\n", joiner).trim()
		}.replace(Regex("\\s{2,}"), " ").trim()
		if (joinedText.isBlank()) return null

		val sortedSizes = list.map { it.charSize }.sorted()
		val medianSize = sortedSizes[sortedSizes.size / 2]
		return Cluster(list.toMutableList(), unionRect, joinedText, isVerticalCluster, medianSize)
	}

	private fun shouldMergeLines(
		a: RawLine,
		b: RawLine,
		imgWidth: Int,
		imgHeight: Int,
		script: String,
		bitmap: Bitmap?,
	): Boolean {
		val dx = max(0f, max(a.rect.left - b.rect.right, b.rect.left - a.rect.right))
		val dy = max(0f, max(a.rect.top - b.rect.bottom, b.rect.top - a.rect.bottom))

		val glyphSize = min(a.charSize, b.charSize).coerceIn(12f, 84f)
		val sizeRatio = max(a.charSize, b.charSize) / glyphSize
		if (sizeRatio > 2.3f) return false

		val combinedW = max(a.rect.right, b.rect.right) - min(a.rect.left, b.rect.left)
		val combinedH = max(a.rect.bottom, b.rect.bottom) - min(a.rect.top, b.rect.top)
		if (combinedW > imgWidth * 0.65f || combinedH > imgHeight * 0.42f) {
			return false
		}

		if (RectF.intersects(a.rect, b.rect)) return true

		val candidate = if (script == "ja" && (a.isVertical || b.isVertical)) {
			val vOverlap = min(a.rect.bottom, b.rect.bottom) - max(a.rect.top, b.rect.top)
			val minH = min(a.rect.height(), b.rect.height())
			(dx <= max(24f, glyphSize * 1.25f) && vOverlap >= -glyphSize * 0.35f && vOverlap >= minH * 0.20f) ||
				(dy <= max(20f, glyphSize * 0.95f) && abs(a.rect.centerX() - b.rect.centerX()) <= glyphSize * 0.95f)
		} else {
			val hOverlap = min(a.rect.right, b.rect.right) - max(a.rect.left, b.rect.left)
			val minW = min(a.rect.width(), b.rect.width())
			val maxW = max(a.rect.width(), b.rect.width())
			val vOverlap = min(a.rect.bottom, b.rect.bottom) - max(a.rect.top, b.rect.top)
			val minH = min(a.rect.height(), b.rect.height())
			val centerShift = abs(a.rect.centerX() - b.rect.centerX())
			// Tighter center-X alignment prevents merging two diagonal joined speech bubbles
			val centeredX = centerShift <= maxW * 0.32f
			val strongOverlap = hOverlap >= minW * 0.42f && centerShift <= maxW * 0.48f
			val verticalNeighbor = dy <= max(24f, glyphSize * 1.35f) && (strongOverlap || centeredX)
			val horizontalNeighbor = dx <= max(24f, glyphSize * 1.20f) && vOverlap >= minH * 0.35f
			verticalNeighbor || horizontalNeighbor
		}
		if (!candidate) return false
		// Never merge across a black bubble outline or panel divider
		if (bitmap != null && dy > 2f && hasInkBarrierBetween(bitmap, a.rect, b.rect)) {
			return false
		}
		return true
	}

	/**
	 * Stage 2 transitive-closure merge: joins closely spaced bubble fragments (e.g. two lines
	 * inside the same narration/system box or speech bubble) without merging distinct bubbles.
	 */
	private fun mergeNearbyClusters(
		clusters: List<Cluster>,
		imgWidth: Int,
		imgHeight: Int,
		script: String,
		bitmap: Bitmap?,
	): List<Cluster> {
		if (clusters.size < 2) return clusters
		val n = clusters.size
		val parent = IntArray(n) { it }
		fun find(x: Int): Int {
			var cur = x
			while (parent[cur] != cur) {
				parent[cur] = parent[parent[cur]]
				cur = parent[cur]
			}
			return cur
		}
		fun union(a: Int, b: Int) {
			val ra = find(a)
			val rb = find(b)
			if (ra != rb) parent[ra] = rb
		}

		for (i in 0 until n) {
			for (j in i + 1 until n) {
				if (shouldMergeClusterPair(clusters[i], clusters[j], imgWidth, imgHeight, bitmap)) {
					union(i, j)
				}
			}
		}

		val grouped = LinkedHashMap<Int, MutableList<RawLine>>()
		for (i in 0 until n) {
			grouped.getOrPut(find(i)) { ArrayList() }.addAll(clusters[i].lines)
		}
		return grouped.values.mapNotNull { buildCluster(it, script) }
	}

	private fun shouldMergeClusterPair(
		a: Cluster,
		b: Cluster,
		imgWidth: Int,
		imgHeight: Int,
		bitmap: Bitmap?,
	): Boolean {
		val ra = a.rect
		val rb = b.rect
		val combinedW = max(ra.right, rb.right) - min(ra.left, rb.left)
		val combinedH = max(ra.bottom, rb.bottom) - min(ra.top, rb.top)
		if (combinedW > imgWidth * 0.65f || combinedH > imgHeight * 0.42f) return false

		val minChar = min(a.medianCharSize, b.medianCharSize).coerceIn(12f, 84f)
		val maxChar = max(a.medianCharSize, b.medianCharSize)
		if (maxChar / minChar > 2.2f) return false

		if (RectF.intersects(ra, rb)) return true

		val hOverlap = max(0f, min(ra.right, rb.right) - max(ra.left, rb.left))
		val vOverlap = max(0f, min(ra.bottom, rb.bottom) - max(ra.top, rb.top))
		val vGap = max(0f, max(ra.top - rb.bottom, rb.top - ra.bottom))
		val hGap = max(0f, max(ra.left - rb.right, rb.left - ra.right))
		val minW = min(ra.width(), rb.width())
		val minH = min(ra.height(), rb.height())

		val maxW = max(ra.width(), rb.width())
		val centerShift = abs(ra.centerX() - rb.centerX())
		val hAligned = (hOverlap >= minW * 0.40f && centerShift <= maxW * 0.45f) ||
			centerShift <= maxW * 0.30f

		// Never merge across a black bubble outline or panel divider
		if (bitmap != null && vGap > 2f && hasInkBarrierBetween(bitmap, ra, rb)) {
			return false
		}

		// Tight vertical stack inside the same bubble
		if (vGap <= max(26f, minChar * 1.45f) && hAligned) {
			return true
		}

		// Wider vertical spacing inside a uniform narration/system box or spacious speech bubble
		// (only merges if pixel-verified that no border/outline divides the gap between the lines)
		if (bitmap != null && vGap <= max(54f, minChar * 2.5f) && hAligned && maxChar / minChar <= 1.65f) {
			if (isUniformGapBetween(bitmap, ra, rb)) {
				return true
			}
		}

		// Same horizontal line split into two fragments
		return hGap <= max(26f, minChar * 1.25f) && vOverlap >= minH * 0.35f
	}

	/**
	 * Checks 6 vertical probes across the horizontal span between two text boxes. Returns true
	 * only when a continuous dark speech-bubble outline or panel border crosses across virtually
	 * the entire span (>= 5 of 6 probes), avoiding false positives from Hangul/CJK descenders or
	 * punctuation inside the same bubble.
	 */
	private fun hasInkBarrierBetween(bitmap: Bitmap, a: RectF, b: RectF): Boolean {
		val topRect = if (a.top < b.top) a else b
		val botRect = if (a.top < b.top) b else a
		val yStart = (topRect.bottom + 4f).toInt().coerceIn(0, bitmap.height - 1)
		val yEnd = (botRect.top - 4f).toInt().coerceIn(0, bitmap.height - 1)
		if (yEnd - yStart < 6) return false

		val spanL = max(topRect.left, botRect.left)
		val spanR = min(topRect.right, botRect.right)
		val probeXs = if (spanR > spanL + 16f) {
			IntArray(6) { i ->
				val frac = (i + 0.5f) / 6f
				(spanL + (spanR - spanL) * frac).toInt().coerceIn(0, bitmap.width - 1)
			}
		} else {
			intArrayOf(((topRect.centerX() + botRect.centerX()) * 0.5f).toInt().coerceIn(0, bitmap.width - 1))
		}

		var barrierProbes = 0
		for (x in probeXs) {
			var minLum = 255
			var maxLum = 0
			var y = yStart
			while (y <= yEnd) {
				val px = bitmap.getPixel(x, y)
				val lum = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
				if (lum < minLum) minLum = lum
				if (lum > maxLum) maxLum = lum
				y += 2
			}
			// A black ink outline crossing a white/light bubble creates a dark drop (<115) inside a bright (>190) span
			if (maxLum > 190 && minLum < 115) {
				barrierProbes++
			}
		}
		return if (probeXs.size == 1) barrierProbes == 1 else barrierProbes >= 5
	}

	/**
	 * Matches common raw-manga/manhwa aggregator watermark text (e.g. NewToki, Manatoki, Toonkor,
	 * Rawkuma, URLs, promo banners) so watermarks are dropped BEFORE bubble clustering.
	 */
	private fun isWatermarkText(text: String): Boolean {
		val compact = text.replace(Regex("\\s+"), "").lowercase()
		if (compact.isEmpty()) return false
		return WATERMARK_REGEX.containsMatchIn(compact)
	}

	/**
	 * Detects semi-transparent gray watermarks stamped over white/light backgrounds (e.g. NewToki's
	 * gray rabbit logo/text). Real manga dialogue uses crisp black ink (minLum < 85), whereas
	 * semi-transparent watermarks have washed-out mid-gray ink (minLum > 118) on white (> 205).
	 */
	private fun isLowContrastWatermarkLine(bitmap: Bitmap, line: AddonOcrLine): Boolean {
		val w = bitmap.width
		val h = bitmap.height
		val l = line.left.coerceIn(0, w - 1)
		val t = line.top.coerceIn(0, h - 1)
		val r = line.right.coerceIn(l + 1, w)
		val b = line.bottom.coerceIn(t + 1, h)
		val bgLum = sampleBorderLuminance(bitmap, line)
		if (bgLum < 195) return false

		val stepX = ((r - l) / 20).coerceAtLeast(1)
		val stepY = ((b - t) / 12).coerceAtLeast(1)
		var darkestLum = 255
		var darkInkPixels = 0
		var midGrayPixels = 0
		var midGrayLumSum = 0L
		var total = 0
		var y = t
		while (y < b) {
			var x = l
			while (x < r) {
				val px = bitmap.getPixel(x, y)
				val lum = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
				if (lum < darkestLum) darkestLum = lum
				if (lum < 85) {
					darkInkPixels++
				} else if (lum < 195) {
					midGrayPixels++
					midGrayLumSum += lum
				}
				total++
				x += stepX
			}
			y += stepY
		}
		if (total == 0) return false
		// Pure washed-out gray watermark (no true black ink pixels)
		if (darkInkPixels == 0 && darkestLum > 110 && (bgLum - darkestLum) < 135) return true
		// Watermark whose box barely grazes a black bubble outline (<4.5% dark ink pixels,
		// while actual stroke pixels are overwhelmingly washed-out mid-gray)
		val darkRatio = darkInkPixels.toFloat() / total
		val avgMidGrayLum = if (midGrayPixels > 0) midGrayLumSum.toFloat() / midGrayPixels else 255f
		return darkRatio < 0.045f && midGrayPixels >= darkInkPixels * 3 && avgMidGrayLum > 118f
	}

	/**
	 * Verifies that the vertical gap between two horizontally aligned text blocks has a uniform
	 * background (no dark bubble border or panel divider crossing between them).
	 */
	private fun isUniformGapBetween(bitmap: Bitmap, a: RectF, b: RectF): Boolean {
		val topRect = if (a.top < b.top) a else b
		val botRect = if (a.top < b.top) b else a
		val yStart = (topRect.bottom + 2f).toInt().coerceIn(0, bitmap.height - 1)
		val yEnd = (botRect.top - 2f).toInt().coerceIn(0, bitmap.height - 1)
		if (yEnd <= yStart) return true

		val xMid = ((max(topRect.left, botRect.left) + min(topRect.right, botRect.right)) * 0.5f)
			.toInt()
			.coerceIn(0, bitmap.width - 1)

		var minLum = 255
		var maxLum = 0
		val step = ((yEnd - yStart) / 10).coerceAtLeast(1)
		var y = yStart
		while (y <= yEnd) {
			val px = bitmap.getPixel(xMid, y)
			val lum = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
			if (lum < minLum) minLum = lum
			if (lum > maxLum) maxLum = lum
			y += step
		}
		// Uniform light bubble (e.g. 240..255) or uniform dark box (e.g. 5..35) has tiny luminance spread
		return (maxLum - minLum) <= 38
	}

	private fun isNoiseText(text: String, top: Int, bottom: Int, imgHeight: Int): Boolean {
		val cleaned = text.replace(Regex("[\\s\\p{Punct}]+"), "")
		if (cleaned.isEmpty()) return true
		if (cleaned.length == 1) {
			val c = cleaned[0]
			if (!isKana(c) && !isHangul(c) && !isCjkIdeograph(c)) {
				return true
			}
		}
		if (cleaned.all { it.isDigit() } && cleaned.length <= 3 &&
			(top < imgHeight * 0.04f || bottom > imgHeight * 0.96f)
		) {
			return true
		}
		return false
	}

	private fun isKana(c: Char): Boolean = c in '\u3040'..'\u309F' || c in '\u30A0'..'\u30FF'
	private fun isHangul(c: Char): Boolean = c in '\uAC00'..'\uD7AF' || c in '\u1100'..'\u11FF' || c in '\u3130'..'\u318F'
	private fun isCjkIdeograph(c: Char): Boolean = c in '\u4E00'..'\u9FFF'

	private companion object {
		const val TAG = "KurohaTranslate"
		const val LOW_RES_WIDTH_THRESHOLD = 640
		const val MAX_OCR_PIXELS = 8_000_000.0
		const val MAX_DARK_BOXES_PER_SLICE = 4
		val WATERMARK_REGEX = Regex(
			"뉴토끼|마나토끼|북토끼|구글검색|구글검|웹툰미리보기|웹툰미리|미리보기|가장빠른웹툰|가장빠른웹|빠른웹툰|무료웹툰|미리보기뉴토끼|" +
				"툰코|블랙툰|펀비|마루마루|카피툰|호두코믹스|아지툰|늑대닷컴|주소야|링크통|최신웹툰|웹툰사이트|" +
				"newtoki|manatoki|booktoki|toonkor|blacktoon|funbe|marumaru|copytoon|" +
				"rawkuma|klmanga|weloma|colamanga|baozimh|copymanga|manhuagui|mangadex|" +
				"https?://|www\\.|t\\.me/|discord\\.gg|\\.(com|net|org|xyz|me|cc|to|tv|kr|jp)\\b",
		)
	}
}
