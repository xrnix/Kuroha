package org.koitharu.kotatsu.reader.translate

import android.graphics.Bitmap
import android.graphics.RectF
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Multi-script on-device OCR engine backed by ML Kit Text Recognition V2
 * (Japanese, Korean, Chinese, and Latin) with speech-bubble spatial clustering
 * and manga/manhwa reading-order sorting.
 */
@Singleton
class MangaOcrEngine @Inject constructor() {

	private val japaneseRecognizer: TextRecognizer by lazy {
		TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
	}
	private val koreanRecognizer: TextRecognizer by lazy {
		TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
	}
	private val chineseRecognizer: TextRecognizer by lazy {
		TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
	}
	private val latinRecognizer: TextRecognizer by lazy {
		TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
	}

	suspend fun recognizeBubbles(
		bitmap: Bitmap,
		sourceLang: TranslationSourceLang,
		sourceLocaleHint: String?,
	): Pair<String, List<OcrBubble>> {
		val image = InputImage.fromBitmap(bitmap, 0)
		val (script, visionText) = when (sourceLang) {
			TranslationSourceLang.JAPANESE -> "ja" to japaneseRecognizer.process(image).awaitResult()
			TranslationSourceLang.KOREAN -> "ko" to koreanRecognizer.process(image).awaitResult()
			TranslationSourceLang.CHINESE -> "zh" to chineseRecognizer.process(image).awaitResult()
			TranslationSourceLang.ENGLISH -> "en" to latinRecognizer.process(image).awaitResult()
			TranslationSourceLang.AUTO -> recognizeAuto(image, sourceLocaleHint)
		}
		val bubbles = clusterBlocks(visionText, bitmap.width, bitmap.height, script)
		Log.i(TAG, "OCR ($script): ${visionText.textBlocks.size} raw blocks -> ${bubbles.size} bubbles")
		return script to bubbles
	}

	private suspend fun recognizeAuto(
		image: InputImage,
		localeHint: String?,
	): Pair<String, Text> {
		val normalizedHint = localeHint?.lowercase()?.take(2)
		when (normalizedHint) {
			"ja" -> return "ja" to japaneseRecognizer.process(image).awaitResult()
			"ko" -> return "ko" to koreanRecognizer.process(image).awaitResult()
			"zh" -> return "zh" to chineseRecognizer.process(image).awaitResult()
		}

		// Unknown or multi-language source: probe Japanese first (covers Kana + Kanji + Latin),
		// then verify if Korean or Chinese yields stronger script coverage.
		val jaRes = japaneseRecognizer.process(image).awaitResult()
		val jaText = jaRes.text
		val kanaCount = jaText.count { isKana(it) }
		val hanziCount = jaText.count { isCjkIdeograph(it) }
		if (kanaCount >= 3) {
			return "ja" to jaRes
		}

		val koRes = koreanRecognizer.process(image).awaitResult()
		val hangulCount = koRes.text.count { isHangul(it) }
		if (hangulCount >= 3 && hangulCount >= hanziCount) {
			return "ko" to koRes
		}

		if (hanziCount >= 2 || jaText.length < 4) {
			val zhRes = chineseRecognizer.process(image).awaitResult()
			val zhHanzi = zhRes.text.count { isCjkIdeograph(it) }
			if (zhHanzi > hanziCount || (zhHanzi >= 2 && kanaCount == 0)) {
				return "zh" to zhRes
			}
		}

		return if (hangulCount > 0) {
			"ko" to koRes
		} else if (hanziCount > 0) {
			"ja" to jaRes
		} else {
			"en" to latinRecognizer.process(image).awaitResult()
		}
	}

	private data class RawBlock(
		val rect: RectF,
		val text: String,
		val isVertical: Boolean,
	)

	private fun clusterBlocks(
		visionText: Text,
		imgWidth: Int,
		imgHeight: Int,
		script: String,
	): List<OcrBubble> {
		val rawBlocks = ArrayList<RawBlock>()
		for (block in visionText.textBlocks) {
			val box = block.boundingBox ?: continue
			val text = block.text.trim()
			if (text.isEmpty()) continue
			if (box.width() < 10 || box.height() < 10) continue
			// Skip isolated single-character punctuation or page numbers at extreme margins
			if (isNoiseText(text, box, imgHeight)) continue

			val rect = RectF(
				box.left.toFloat().coerceIn(0f, imgWidth.toFloat()),
				box.top.toFloat().coerceIn(0f, imgHeight.toFloat()),
				box.right.toFloat().coerceIn(0f, imgWidth.toFloat()),
				box.bottom.toFloat().coerceIn(0f, imgHeight.toFloat()),
			)
			val isVertical = script == "ja" && rect.height() > rect.width() * 1.25f
			rawBlocks.add(RawBlock(rect, text, isVertical))
		}
		if (rawBlocks.isEmpty()) return emptyList()

		// Union-Find spatial clustering for lines belonging to the same speech bubble
		val n = rawBlocks.size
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
				if (shouldMerge(rawBlocks[i], rawBlocks[j], imgWidth, imgHeight, script)) {
					union(i, j)
				}
			}
		}

		val groups = LinkedHashMap<Int, MutableList<RawBlock>>()
		for (i in 0 until n) {
			groups.getOrPut(find(i)) { ArrayList() }.add(rawBlocks[i])
		}

		val merged = groups.values.map { list ->
			val unionRect = RectF(list[0].rect)
			for (k in 1 until list.size) {
				unionRect.union(list[k].rect)
			}
			val isVerticalCluster = script == "ja" &&
				(list.count { it.isVertical } > list.size / 2 || unionRect.height() > unionRect.width() * 1.15f)
			val ordered = if (isVerticalCluster) {
				list.sortedWith(compareByDescending<RawBlock> { it.rect.centerX() }.thenBy { it.rect.top })
			} else {
				list.sortedWith(compareBy<RawBlock> { it.rect.top }.thenBy { it.rect.left })
			}
			val joinedText = ordered.joinToString(if (script == "ja" || script == "zh") "" else " ") {
				it.text.replace("\n", if (script == "ja" || script == "zh") "" else " ").trim()
			}.replace(Regex("\\s{2,}"), " ").trim()
			Triple(unionRect, joinedText, isVerticalCluster)
		}.filter { it.second.isNotBlank() }

		// Sort in natural manga/manhwa reading order
		val sorted = if (script == "ja") {
			// Japanese manga: top bands first, right-to-left within each vertical band
			merged.sortedWith(
				compareBy<Triple<RectF, String, Boolean>> { (it.first.top / (imgHeight * 0.18f).coerceAtLeast(1f)).toInt() }
					.thenByDescending { it.first.centerX() },
			)
		} else {
			// Korean / Chinese / English: top-to-bottom, left-to-right
			merged.sortedWith(
				compareBy<Triple<RectF, String, Boolean>> { (it.first.top / (imgHeight * 0.12f).coerceAtLeast(1f)).toInt() }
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
		a: RawBlock,
		b: RawBlock,
		imgWidth: Int,
		imgHeight: Int,
		script: String,
	): Boolean {
		val dx = max(0f, max(a.rect.left - b.rect.right, b.rect.left - a.rect.right))
		val dy = max(0f, max(a.rect.top - b.rect.bottom, b.rect.top - a.rect.bottom))

		val refSize = min(
			max(a.rect.width(), a.rect.height()),
			max(b.rect.width(), b.rect.height()),
		).coerceIn(16f, 120f)

		// Prevent merging two separate bubbles into one giant box covering half the page
		val combinedW = max(a.rect.right, b.rect.right) - min(a.rect.left, b.rect.left)
		val combinedH = max(a.rect.bottom, b.rect.bottom) - min(a.rect.top, b.rect.top)
		if (combinedW > imgWidth * 0.62f || combinedH > imgHeight * 0.42f) {
			return false
		}

		return if (script == "ja" && (a.isVertical || b.isVertical)) {
			// Adjacent vertical columns in the same Japanese speech bubble
			val vOverlap = min(a.rect.bottom, b.rect.bottom) - max(a.rect.top, b.rect.top)
			val minH = min(a.rect.height(), b.rect.height())
			(dx <= refSize * 0.42f && vOverlap >= -refSize * 0.15f && vOverlap >= minH * 0.25f) ||
				(dy <= refSize * 0.30f && abs(a.rect.centerX() - b.rect.centerX()) <= refSize * 0.45f)
		} else {
			// Adjacent horizontal lines in Korean / Chinese / English bubbles
			val hOverlap = min(a.rect.right, b.rect.right) - max(a.rect.left, b.rect.left)
			val minW = min(a.rect.width(), b.rect.width())
			(dy <= refSize * 0.42f && hOverlap >= minW * 0.25f) ||
				(dx <= refSize * 0.30f && abs(a.rect.centerY() - b.rect.centerY()) <= refSize * 0.45f)
		}
	}

	private fun isNoiseText(text: String, box: android.graphics.Rect, imgHeight: Int): Boolean {
		val cleaned = text.replace(Regex("[\\s\\p{Punct}]+"), "")
		if (cleaned.isEmpty()) return true
		// Pure short page number near very top/bottom edge
		if (cleaned.all { it.isDigit() } && cleaned.length <= 3 &&
			(box.top < imgHeight * 0.04f || box.bottom > imgHeight * 0.96f)
		) {
			return true
		}
		return false
	}

	private fun isKana(c: Char): Boolean = c in '\u3040'..'\u309F' || c in '\u30A0'..'\u30FF'
	private fun isHangul(c: Char): Boolean = c in '\uAC00'..'\uD7AF' || c in '\u1100'..'\u11FF' || c in '\u3130'..'\u318F'
	private fun isCjkIdeograph(c: Char): Boolean = c in '\u4E00'..'\u9FFF'

	private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
		addOnSuccessListener { result ->
			if (cont.isActive) cont.resume(result)
		}
		addOnFailureListener { ex ->
			if (cont.isActive) cont.resumeWithException(ex)
		}
		addOnCanceledListener {
			cont.cancel()
		}
	}

	private companion object {
		const val TAG = "KurohaTranslate"
	}
}
