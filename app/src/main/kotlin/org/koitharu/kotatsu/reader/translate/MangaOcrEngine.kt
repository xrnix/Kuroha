package org.koitharu.kotatsu.reader.translate

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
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
 * Pipeline:
 * 1. Pre-OCR 1.5x upscale (capped at 10 MP) + grayscale + 1.8x contrast boost so small/thin
 *    manga & manhwa lettering pops cleanly against screentones and gradients.
 * 2. Automatic inverted-polarity second pass whenever dark panels/narration boxes are present,
 *    turning white-on-dark text into crisp black-on-white and replacing low-confidence Latin
 *    misreads with high-scoring CJK/Hangul detections.
 * 3. Full-page line collection (including overlapping webtoon strip tiling without mid-bubble cuts).
 * 4. Two-stage transitive-closure bubble clustering + natural manga/manhwa reading-order sorting.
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
	 * Recognizes raw OCR lines on a single page or strip slice, applying 1.5x contrast-boosted
	 * preprocessing and an inverted-polarity pass for dark narration boxes.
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
			normalPrep.bitmap.recycle()
		}
		val normalLines = scaleLinesBack(normalScaled, normalPrep.scale, bitmap.width, bitmap.height)

		// Run inverted-polarity pass when dark regions exist (catches white-on-navy/black narration boxes)
		val mergedLines = if (hasDarkRegions(bitmap)) {
			val invPrep = preprocessForOcr(bitmap, invert = true)
			val invScaled = try {
				addonManager.recognizeLines(invPrep.bitmap, script) ?: emptyList()
			} finally {
				invPrep.bitmap.recycle()
			}
			val invLines = scaleLinesBack(invScaled, invPrep.scale, bitmap.width, bitmap.height)
			mergeNormalAndInvertedLines(normalLines, invLines, bitmap)
		} else {
			normalLines
		}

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
		val bubbles = clusterLines(lines, bitmap.width, bitmap.height, script)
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
	): List<OcrBubble> {
		val rawLines = ArrayList<RawLine>(lines.size)
		for (line in lines) {
			val text = line.text.trim()
			if (text.isEmpty()) continue
			val w = line.right - line.left
			val h = line.bottom - line.top
			if (w < 8 || h < 8) continue
			if (isNoiseText(text, line.top, line.bottom, imgHeight)) continue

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
			shouldMergeLines(a, b, imgWidth, imgHeight, script)
		}

		// Stage 2: Merge closely adjacent fragments inside the same bubble/narration box
		val stage2 = mergeNearbyClusters(stage1, imgWidth, imgHeight, script)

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
		if (kanaCount >= 1) {
			return "ja" to jaLines
		}

		val koLines = addonManager.recognizeLines(bitmap, "ko") ?: emptyList()
		val koText = koLines.joinToString("") { it.text }
		val hangulCount = koText.count { isHangul(it) }
		if (hangulCount >= 1) {
			return "ko" to koLines
		}

		if (jaHanzi >= 1 || jaText.length < 4) {
			val zhLines = addonManager.recognizeLines(bitmap, "zh") ?: emptyList()
			val zhHanzi = zhLines.joinToString("") { it.text }.count { isCjkIdeograph(it) }
			if (zhHanzi >= 1 && zhHanzi >= jaHanzi) {
				return "zh" to zhLines
			}
		}

		if (jaHanzi >= 1) {
			return "ja" to jaLines
		}
		return "en" to (addonManager.recognizeLines(bitmap, "en") ?: emptyList())
	}

	/**
	 * Upscales small/medium pages by 1.5x (capped at 10 MP), converts to grayscale, and applies
	 * a 1.8x contrast matrix (plus optional polarity inversion for white-on-dark narration boxes).
	 */
	private fun preprocessForOcr(original: Bitmap, invert: Boolean): PreprocessedOcr {
		val software = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
			original.config == Bitmap.Config.HARDWARE
		) {
			original.copy(Bitmap.Config.ARGB_8888, false) ?: original
		} else {
			original
		}

		val sourcePixels = software.width.toDouble() * software.height.toDouble()
		val maxScaleByPixels = sqrt(MAX_OCR_PIXELS / sourcePixels).toFloat()
		val actualScale = OCR_SCALE_FACTOR.coerceAtMost(maxScaleByPixels).coerceAtLeast(0.5f)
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
			val contrast = 1.8f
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
	 * Fast grid probe (~0.2ms) checking whether the bitmap contains dark regions
	 * (luminance < 85) that might hold white-on-dark narration/system boxes.
	 */
	private fun hasDarkRegions(bitmap: Bitmap): Boolean {
		val w = bitmap.width
		val h = bitmap.height
		if (w < 16 || h < 16) return false
		val stepX = (w / 16).coerceAtLeast(1)
		val stepY = (h / 24).coerceAtLeast(1)
		var darkHits = 0
		var y = stepY / 2
		while (y < h) {
			var x = stepX / 2
			while (x < w) {
				val px = bitmap.getPixel(x, y)
				val lum = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
				if (lum < 85) {
					darkHits++
					if (darkHits >= 4) return true
				}
				x += stepX
			}
			y += stepY
		}
		return false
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
	 * Merges detections from the normal pass and the inverted-polarity pass:
	 * - Keeps inverted lines located on dark backgrounds (avg border luminance < 115) when they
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

			// Find all normal-pass lines overlapping this dark-box inverted detection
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
					// Replace garbled normal-pass fragments with clean inverted detection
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

		return if (script == "ja" && (a.isVertical || b.isVertical)) {
			val vOverlap = min(a.rect.bottom, b.rect.bottom) - max(a.rect.top, b.rect.top)
			val minH = min(a.rect.height(), b.rect.height())
			(dx <= max(24f, glyphSize * 1.25f) && vOverlap >= -glyphSize * 0.35f && vOverlap >= minH * 0.20f) ||
				(dy <= max(20f, glyphSize * 0.95f) && abs(a.rect.centerX() - b.rect.centerX()) <= glyphSize * 0.95f)
		} else {
			val hOverlap = min(a.rect.right, b.rect.right) - max(a.rect.left, b.rect.left)
			val minW = min(a.rect.width(), b.rect.width())
			val vOverlap = min(a.rect.bottom, b.rect.bottom) - max(a.rect.top, b.rect.top)
			val minH = min(a.rect.height(), b.rect.height())
			val centeredX = abs(a.rect.centerX() - b.rect.centerX()) <= max(a.rect.width(), b.rect.width()) * 0.55f
			val verticalNeighbor = dy <= max(26f, glyphSize * 1.45f) && (hOverlap >= minW * 0.22f || centeredX)
			val horizontalNeighbor = dx <= max(26f, glyphSize * 1.25f) && vOverlap >= minH * 0.30f
			verticalNeighbor || horizontalNeighbor
		}
	}

	/**
	 * Stage 2 transitive-closure merge: joins closely spaced bubble fragments (e.g. a short top/bottom
	 * line inside the same speech bubble or narration box) without merging distinct bubbles.
	 */
	private fun mergeNearbyClusters(
		clusters: List<Cluster>,
		imgWidth: Int,
		imgHeight: Int,
		script: String,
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
				if (shouldMergeClusterPair(clusters[i], clusters[j], imgWidth, imgHeight)) {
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

	private fun shouldMergeClusterPair(a: Cluster, b: Cluster, imgWidth: Int, imgHeight: Int): Boolean {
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

		// Vertical stack inside the same bubble (allows slightly wider gap if horizontally aligned)
		val sameBubbleVertical = vGap <= max(28f, minChar * 1.55f) &&
			(hOverlap >= minW * 0.30f || abs(ra.centerX() - rb.centerX()) <= max(ra.width(), rb.width()) * 0.45f)
		// Same horizontal line split into two fragments
		val sameBubbleHorizontal = hGap <= max(28f, minChar * 1.30f) && vOverlap >= minH * 0.35f
		return sameBubbleVertical || sameBubbleHorizontal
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
		const val OCR_SCALE_FACTOR = 1.5f
		const val MAX_OCR_PIXELS = 10_000_000.0
	}
}
