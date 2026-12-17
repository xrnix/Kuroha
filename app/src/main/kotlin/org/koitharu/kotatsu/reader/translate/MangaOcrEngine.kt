package org.koitharu.kotatsu.reader.translate

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Multi-script on-device OCR engine backed by Kuroha's companion Translate Add-on
 * (line-level Japanese, Korean, Chinese, and Latin OCR) with glyph-scaled spatial
 * bubble clustering and manga/manhwa reading-order sorting.
 */
@Singleton
class MangaOcrEngine @Inject constructor(
	private val addonManager: TranslateAddonManager,
) {

	fun isAddonInstalled(): Boolean = addonManager.isEnabled

	suspend fun recognizeBubbles(
		bitmap: Bitmap,
		sourceLang: TranslationSourceLang,
		sourceLocaleHint: String?,
	): Pair<String, List<OcrBubble>> {
		val (script, lines) = when (sourceLang) {
			TranslationSourceLang.JAPANESE -> "ja" to (addonManager.recognizeLines(bitmap, "ja") ?: emptyList())
			TranslationSourceLang.KOREAN -> "ko" to (addonManager.recognizeLines(bitmap, "ko") ?: emptyList())
			TranslationSourceLang.CHINESE -> "zh" to (addonManager.recognizeLines(bitmap, "zh") ?: emptyList())
			TranslationSourceLang.ENGLISH -> "en" to (addonManager.recognizeLines(bitmap, "en") ?: emptyList())
			TranslationSourceLang.AUTO -> recognizeAuto(bitmap, sourceLocaleHint)
		}
		val bubbles = clusterLines(lines, bitmap.width, bitmap.height, script)
		Log.i(TAG, "OCR ($script): ${lines.size} raw lines -> ${bubbles.size} bubbles")
		return script to bubbles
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

		// Probe Korean first when Hangul is present, or Japanese when Kana is present;
		// even a single Hangul or Kana character uniquely identifies the script on sparse Webtoon strips.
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

	private data class RawLine(
		val rect: RectF,
		val text: String,
		val isVertical: Boolean,
		val charSize: Float,
	)

	private fun clusterLines(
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

		// Union-Find spatial clustering for lines belonging to the same speech bubble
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
				if (shouldMerge(rawLines[i], rawLines[j], imgWidth, imgHeight, script)) {
					union(i, j)
				}
			}
		}

		val groups = LinkedHashMap<Int, MutableList<RawLine>>()
		for (i in 0 until n) {
			groups.getOrPut(find(i)) { ArrayList() }.add(rawLines[i])
		}

		val merged = groups.values.map { list ->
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
			Triple(unionRect, joinedText, isVerticalCluster)
		}.filter { it.second.isNotBlank() }

		// Sort in natural manga/manhwa reading order
		val sorted = if (script == "ja") {
			merged.sortedWith(
				compareBy<Triple<RectF, String, Boolean>> { (it.first.top / (imgHeight * 0.16f).coerceAtLeast(1f)).toInt() }
					.thenByDescending { it.first.centerX() },
			)
		} else {
			merged.sortedWith(
				compareBy<Triple<RectF, String, Boolean>> { (it.first.top / (imgHeight * 0.10f).coerceAtLeast(1f)).toInt() }
					.thenBy { it.first.left },
			)
		}

		return sorted.mapIndexed { idx, (rect, text, isVert) ->
			OcrBubble(
				id = idx + 1,
				text = text,
				rawRect = rect,
				isVertical = isVert,
				detectedScript = script,
			)
		}
	}

	private fun shouldMerge(
		a: RawLine,
		b: RawLine,
		imgWidth: Int,
		imgHeight: Int,
		script: String,
	): Boolean {
		val dx = max(0f, max(a.rect.left - b.rect.right, b.rect.left - a.rect.right))
		val dy = max(0f, max(a.rect.top - b.rect.bottom, b.rect.top - a.rect.bottom))

		// Use actual glyph size (line height for horizontal, column width for vertical)
		// so wide Korean/English lines never accidentally bridge across separate bubbles.
		val glyphSize = min(a.charSize, b.charSize).coerceIn(12f, 80f)

		// Do not merge lines with wildly different font sizes (e.g. SFX + dialogue)
		val sizeRatio = max(a.charSize, b.charSize) / glyphSize
		if (sizeRatio > 2.2f) return false

		// Guard against merging separate bubbles into one giant box
		val combinedW = max(a.rect.right, b.rect.right) - min(a.rect.left, b.rect.left)
		val combinedH = max(a.rect.bottom, b.rect.bottom) - min(a.rect.top, b.rect.top)
		if (combinedW > imgWidth * 0.58f || combinedH > imgHeight * 0.36f) {
			return false
		}

		return if (script == "ja" && (a.isVertical || b.isVertical)) {
			// Adjacent vertical columns in the same Japanese speech bubble
			val vOverlap = min(a.rect.bottom, b.rect.bottom) - max(a.rect.top, b.rect.top)
			val minH = min(a.rect.height(), b.rect.height())
			(dx <= glyphSize * 1.15f && vOverlap >= -glyphSize * 0.35f && vOverlap >= minH * 0.20f) ||
				(dy <= glyphSize * 0.85f && abs(a.rect.centerX() - b.rect.centerX()) <= glyphSize * 0.85f)
		} else {
			// Adjacent horizontal lines in Korean / Chinese / English bubbles
			val hOverlap = min(a.rect.right, b.rect.right) - max(a.rect.left, b.rect.left)
			val minW = min(a.rect.width(), b.rect.width())
			val centeredX = abs(a.rect.centerX() - b.rect.centerX()) <= max(a.rect.width(), b.rect.width()) * 0.48f
			(dy <= glyphSize * 1.10f && (hOverlap >= minW * 0.20f || centeredX)) ||
				(dx <= glyphSize * 0.90f && abs(a.rect.centerY() - b.rect.centerY()) <= glyphSize * 0.55f)
		}
	}

	private fun isNoiseText(text: String, top: Int, bottom: Int, imgHeight: Int): Boolean {
		val cleaned = text.replace(Regex("[\\s\\p{Punct}]+"), "")
		if (cleaned.isEmpty()) return true
		// Keep single-character CJK/Hangul exclamations (e.g., "뭐", "え", "啊"), drop lone ASCII noise
		if (cleaned.length == 1) {
			val c = cleaned[0]
			if (!isKana(c) && !isHangul(c) && !isCjkIdeograph(c)) {
				return true
			}
		}
		// Pure short page number near extreme top/bottom margin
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
	}
}
