package org.koitharu.kotatsu.reader.translate

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pluggable multi-engine manga/manhwa translator supporting:
 * 1. Google Translate (Free gtx endpoint — parallel chunked numbered framing + auto-retry)
 * 2. On-Device ML Kit Translate via Kuroha Translate Add-on (100% offline)
 * 3. Google Cloud Translation API v2 (official key-based batch translation)
 * 4. BYOK Gemini API (whole-page contextual JSON + per-series glossary + configurable model)
 * 5. BYOK OpenAI / Groq / Custom OpenAI-compatible API (whole-page JSON + glossary)
 */
@Singleton
class MangaTranslator @Inject constructor(
	private val glossaryStore: TranslationGlossaryStore,
	private val addonManager: TranslateAddonManager,
) {

	private val httpClient = OkHttpClient.Builder()
		.connectTimeout(15, TimeUnit.SECONDS)
		.readTimeout(25, TimeUnit.SECONDS)
		.writeTimeout(15, TimeUnit.SECONDS)
		.build()

	suspend fun translateBatch(
		texts: List<String>,
		detectedScript: String,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
		engine: TranslationEngine,
		apiKey: String,
		cloudApiKey: String,
		geminiModel: String,
		customEndpoint: String,
		customModel: String,
		mangaId: Long,
		style: String = "NATURAL",
	): List<String> = withContext(Dispatchers.IO) {
		if (texts.isEmpty()) return@withContext emptyList()
		val glossary = glossaryStore.getEntries(mangaId)
		val effectiveGoogleSl = if (sourceLang == TranslationSourceLang.AUTO) {
			when (detectedScript) {
				"ja" -> "ja"
				"ko" -> "ko"
				"zh" -> "zh-CN"
				else -> "auto"
			}
		} else {
			sourceLang.googleCode
		}

		// Clean OCR noise (broken CJK lines, stray symbols, fullwidth punctuation) before NMT/LLM
		val normalizedInputs = texts.map { normalizeOcrInput(it, effectiveGoogleSl) }

		// Skip translation if already in target language
		if (effectiveGoogleSl.startsWith(targetLang.mlKitCode, ignoreCase = true)) {
			return@withContext normalizedInputs.map { polishTranslatedDialogue(it) }
		}

		val rawTranslated = when (engine) {
			TranslationEngine.GOOGLE_FREE -> translateGoogleFreeParallel(normalizedInputs, effectiveGoogleSl, targetLang.googleCode)
			TranslationEngine.MLKIT_OFFLINE -> translateMlKitOffline(normalizedInputs, detectedScript, sourceLang, targetLang)
			TranslationEngine.GOOGLE_CLOUD -> {
				val key = cloudApiKey.trim().ifBlank { apiKey.trim() }
				if (key.isBlank()) {
					Log.w(TAG, "Google Cloud API key empty; falling back to Google Translate (Free)")
					translateGoogleFreeParallel(normalizedInputs, effectiveGoogleSl, targetLang.googleCode)
				} else {
					runCatching {
						translateGoogleCloudV2(normalizedInputs, effectiveGoogleSl, targetLang.googleCode, key)
					}.getOrElse { ex ->
						Log.w(TAG, "Google Cloud failed, falling back to Google Translate", ex)
						translateGoogleFreeParallel(normalizedInputs, effectiveGoogleSl, targetLang.googleCode)
					}
				}
			}
			TranslationEngine.GEMINI -> {
				if (apiKey.isBlank()) {
					Log.w(TAG, "Gemini API key empty; falling back to Google Translate (Free)")
					translateGoogleFreeParallel(normalizedInputs, effectiveGoogleSl, targetLang.googleCode)
				} else {
					runCatching {
						translateGemini(
							texts = normalizedInputs,
							sourceCode = effectiveGoogleSl,
							targetLang = targetLang,
							apiKey = apiKey.trim(),
							model = geminiModel.trim().ifBlank { DEFAULT_GEMINI_MODEL },
							glossary = glossary,
							style = style,
						)
					}.getOrElse { ex ->
						Log.w(TAG, "Gemini failed, falling back to Google Translate", ex)
						translateGoogleFreeParallel(normalizedInputs, effectiveGoogleSl, targetLang.googleCode)
					}
				}
			}
			TranslationEngine.OPENAI_COMPAT -> {
				if (apiKey.isBlank()) {
					Log.w(TAG, "OpenAI/Groq API key empty; falling back to Google Translate (Free)")
					translateGoogleFreeParallel(normalizedInputs, effectiveGoogleSl, targetLang.googleCode)
				} else {
					runCatching {
						translateOpenAiCompat(
							texts = normalizedInputs,
							sourceCode = effectiveGoogleSl,
							targetLang = targetLang,
							apiKey = apiKey.trim(),
							endpoint = customEndpoint.trim().ifBlank { DEFAULT_GROQ_ENDPOINT },
							model = customModel.trim().ifBlank { DEFAULT_GROQ_MODEL },
							glossary = glossary,
							style = style,
						)
					}.getOrElse { ex ->
						Log.w(TAG, "OpenAI-compat failed, falling back to Google Translate", ex)
						translateGoogleFreeParallel(normalizedInputs, effectiveGoogleSl, targetLang.googleCode)
					}
				}
			}
		}

		rawTranslated.mapIndexed { idx, translated ->
			val base = translated.ifBlank { normalizedInputs[idx] }
			polishTranslatedDialogue(glossaryStore.applyPostProcessing(base, glossary))
		}
	}

	private fun normalizeOcrInput(raw: String, sourceCode: String): String {
		val isNoSpaceScript = sourceCode.startsWith("ja") || sourceCode.startsWith("zh")
		val joined = if (isNoSpaceScript) {
			raw.replace(Regex("\\s*\\n+\\s*"), "")
		} else {
			raw.replace(Regex("\\s*\\n+\\s*"), " ")
		}
		return joined
			.replace('！', '!')
			.replace('？', '?')
			.replace('～', '~')
			.replace('…', '.')
			.replace("。。。", "...")
			.replace(Regex("[|¦•·_]{2,}"), " ")
			.replace(Regex("\\s{2,}"), " ")
			.trim()
	}

	private fun polishTranslatedDialogue(raw: String): String {
		var s = raw.trim()
		// Strip accidental batch-index prefixes if an engine echoed them
		s = s.replace(Regex("^\\[\\[\\s*\\d+\\s*]]\\s*"), "")
		// Safety net: strip any translated scanlator watermark fragments that slipped past OCR filtering
		s = s.replace(
			Regex(
				"(?i)\\b(?:see\\s+what\\s+)?(?:the\\s+)?fastest\\s+web(?:toon)?(?:\\s+is)?(?:\\s+preview)?\\b.*$",
			),
			"",
		)
		s = s.replace(
			Regex(
				"(?i)\\b(?:preview\\s+of\\s+the\\s+(?:best|fastest)\\s+webt\\w*|google\\s+search\\s+(?:new\\s*toki|mana\\s*toki|book\\s*toki|rabbit))\\b.*$",
			),
			"",
		)
		// Fix awkward NMT spacing before punctuation
		s = s.replace(Regex("\\s+([!?.,;:])"), "$1")
		// Normalize repeated ellipsis dots
		s = s.replace(Regex("\\.{4,}"), "...")
		// Collapse stray spaces
		s = s.replace(Regex("\\s{2,}"), " ")
		return s.trim()
	}

	private val googleFreeSemaphore = kotlinx.coroutines.sync.Semaphore(6)

	private suspend fun translateGoogleFreeParallel(
		texts: List<String>,
		sl: String,
		tl: String,
	): List<String> = coroutineScope {
		// Translate each bubble individually in parallel (over OkHttp HTTP/2) so NMT never
		// bleeds clauses across unrelated bubbles or mangles [[n]] batch delimiters.
		texts.map { text ->
			async(Dispatchers.IO) {
				googleFreeSemaphore.acquire()
				try {
					translateSingleWithRetry(text, sl, tl)
				} finally {
					googleFreeSemaphore.release()
				}
			}
		}.awaitAll()
	}

	private suspend fun translateGoogleFreeChunk(
		chunk: List<String>,
		sl: String,
		tl: String,
	): List<String> = coroutineScope {
		val numbered = chunk.mapIndexed { i, t ->
			val clean = t.replace("\n", " ").trim()
			"[[${i + 1}]] $clean"
		}.joinToString("\n")

		val batchOut = runCatching { callGoogleSingle(numbered, sl, tl) }.getOrNull()
		if (batchOut != null) {
			val parsed = parseNumberedLines(batchOut, chunk.size)
			if (parsed != null) {
				// Retry any bubble that still came back untranslated in the source script
				return@coroutineScope parsed.mapIndexed { idx, out ->
					async(Dispatchers.IO) {
						if (needsRetry(chunk[idx], out, tl)) {
							translateSingleWithRetry(chunk[idx], sl, tl)
						} else {
							out
						}
					}
				}.awaitAll()
			}
		}

		// Fallback: translate each bubble in this chunk in parallel
		chunk.map { item ->
			async(Dispatchers.IO) {
				translateSingleWithRetry(item, sl, tl)
			}
		}.awaitAll()
	}

	private fun translateSingleWithRetry(text: String, sl: String, tl: String): String {
		val first = runCatching { callGoogleSingle(text, sl, tl) }.getOrDefault(text)
		if (!needsRetry(text, first, tl)) return first
		// Retry with sl=auto in case the script hint was mismatched (e.g. Korean manhwa with Japanese SFX)
		return if (sl != "auto") {
			runCatching { callGoogleSingle(text, "auto", tl) }.getOrDefault(first)
		} else {
			first
		}
	}

	private fun parseNumberedLines(raw: String, expected: Int): List<String>? {
		val regex = Regex("\\[\\[\\s*(\\d+)\\s*]]\\s*")
		val matches = regex.findAll(raw).toList()
		if (matches.size != expected) return null
		val results = MutableList(expected) { "" }
		for (i in matches.indices) {
			val num = matches[i].groupValues[1].toIntOrNull() ?: return null
			if (num !in 1..expected) return null
			val start = matches[i].range.last + 1
			val end = if (i + 1 < matches.size) matches[i + 1].range.first else raw.length
			val piece = raw.substring(start, end).trim()
			if (piece.isEmpty()) return null
			results[num - 1] = piece
		}
		return if (results.all { it.isNotEmpty() }) results else null
	}

	private fun needsRetry(src: String, out: String, tl: String): Boolean {
		if (out.isBlank()) return true
		val targetIsCjk = tl.startsWith("ja") || tl.startsWith("ko") || tl.startsWith("zh")
		if (!targetIsCjk) {
			val srcHasCjk = src.any { isCjkOrHangul(it) }
			val outHasCjk = out.any { isCjkOrHangul(it) }
			if (srcHasCjk && outHasCjk) return true
		}
		return false
	}

	private fun isCjkOrHangul(c: Char): Boolean =
		c in '\u3040'..'\u30FF' || c in '\u4E00'..'\u9FFF' || c in '\uAC00'..'\uD7AF'

	private fun callGoogleSingle(text: String, sl: String, tl: String): String {
		val encoded = URLEncoder.encode(text, "UTF-8")
		val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$encoded"
		val request = Request.Builder()
			.url(url)
			.header("User-Agent", "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36")
			.get()
			.build()
		httpClient.newCall(request).execute().use { response ->
			if (!response.isSuccessful) {
				throw IllegalStateException("Google Translate HTTP ${response.code}")
			}
			val body = response.body.string()
			val root = JSONArray(body)
			val segments = root.optJSONArray(0) ?: return text
			val sb = StringBuilder()
			for (i in 0 until segments.length()) {
				val seg = segments.optJSONArray(i) ?: continue
				val piece = seg.optString(0, "")
				sb.append(piece)
			}
			return sb.toString().trim().ifEmpty { text }
		}
	}

	private fun translateGoogleCloudV2(
		texts: List<String>,
		sl: String,
		tl: String,
		apiKey: String,
	): List<String> {
		val payload = JSONObject().apply {
			put("q", JSONArray(texts))
			if (sl != "auto") {
				put("source", sl)
			}
			put("target", tl)
			put("format", "text")
		}
		val url = "https://translation.googleapis.com/language/translate/v2?key=$apiKey"
		val request = Request.Builder()
			.url(url)
			.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
			.build()
		httpClient.newCall(request).execute().use { response ->
			if (!response.isSuccessful) {
				throw IllegalStateException("Google Cloud Translate HTTP ${response.code}")
			}
			val root = JSONObject(response.body.string())
			val translations = root.optJSONObject("data")?.optJSONArray("translations")
				?: throw IllegalStateException("Empty Google Cloud Translate response")
			return List(texts.size) { i ->
				translations.optJSONObject(i)?.optString("translatedText", texts[i])
					?.trim()?.ifEmpty { texts[i] } ?: texts[i]
			}
		}
	}

	private suspend fun translateMlKitOffline(
		texts: List<String>,
		detectedScript: String,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
	): List<String> {
		val srcCode = sourceLang.mlKitCode ?: when (detectedScript) {
			"ja" -> "ja"
			"ko" -> "ko"
			"zh" -> "zh"
			else -> "ja"
		}
		return addonManager.translateOffline(texts, srcCode, targetLang.mlKitCode) ?: texts
	}

	private fun translateGemini(
		texts: List<String>,
		sourceCode: String,
		targetLang: TranslationTargetLang,
		apiKey: String,
		model: String,
		glossary: Map<String, String>,
		style: String,
	): List<String> {
		val prompt = buildWholePagePrompt(texts, sourceCode, targetLang.label, glossary, style)
		val payload = JSONObject().apply {
			put(
				"contents",
				JSONArray().put(
					JSONObject().put(
						"parts",
						JSONArray().put(JSONObject().put("text", prompt)),
					),
				),
			)
			put(
				"generationConfig",
				JSONObject().apply {
					put("temperature", 0.2)
					put("responseMimeType", "application/json")
				},
			)
		}
		val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
		val request = Request.Builder()
			.url(url)
			.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
			.build()
		httpClient.newCall(request).execute().use { response ->
			if (!response.isSuccessful) {
				throw IllegalStateException("Gemini HTTP ${response.code}")
			}
			val root = JSONObject(response.body.string())
			val text = root.optJSONArray("candidates")
				?.optJSONObject(0)
				?.optJSONObject("content")
				?.optJSONArray("parts")
				?.optJSONObject(0)
				?.optString("text", "")
				.orEmpty()
			return parseNumberedJson(text, texts)
		}
	}

	private fun translateOpenAiCompat(
		texts: List<String>,
		sourceCode: String,
		targetLang: TranslationTargetLang,
		apiKey: String,
		endpoint: String,
		model: String,
		glossary: Map<String, String>,
		style: String,
	): List<String> {
		val prompt = buildWholePagePrompt(texts, sourceCode, targetLang.label, glossary, style)
		val payload = JSONObject().apply {
			put("model", model)
			put("temperature", 0.2)
			put(
				"messages",
				JSONArray()
					.put(
						JSONObject()
							.put("role", "system")
							.put("content", "You are an expert manga and manhwa scanlation localizer. Return ONLY a valid JSON object mapping string index keys to idiomatic, natural comic dialogue."),
					)
					.put(
						JSONObject()
							.put("role", "user")
							.put("content", prompt),
					),
			)
		}
		val request = Request.Builder()
			.url(endpoint)
			.header("Authorization", "Bearer $apiKey")
			.post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
			.build()
		httpClient.newCall(request).execute().use { response ->
			if (!response.isSuccessful) {
				throw IllegalStateException("OpenAI-compat HTTP ${response.code}")
			}
			val root = JSONObject(response.body.string())
			val content = root.optJSONArray("choices")
				?.optJSONObject(0)
				?.optJSONObject("message")
				?.optString("content", "")
				.orEmpty()
			return parseNumberedJson(content, texts)
		}
	}

	private fun buildWholePagePrompt(
		texts: List<String>,
		sourceCode: String,
		targetLabel: String,
		glossary: Map<String, String>,
		style: String,
	): String {
		val inputMap = JSONObject()
		texts.forEachIndexed { i, t -> inputMap.put((i + 1).toString(), t) }
		val styleNote = when (style.uppercase()) {
			"LITERAL" -> "Stay close to the original wording and preserve honorifics and literal nuances."
			"CONCISE" -> "Keep every line extra short and punchy so it fits effortlessly inside small speech bubbles."
			else -> "Localize into idiomatic, natural comic dialogue like a top scanlation group—never stiff or machine-literal."
		}
		val glossarySection = if (glossary.isNotEmpty()) {
			"\nConsistent series glossary (use these exact names/terms):\n" +
				glossary.entries.joinToString("\n") { "${it.key} -> ${it.value}" }
		} else {
			""
		}
		return """
			Translate the following manga/manhwa speech bubbles from $sourceCode into $targetLabel.
			$styleNote
			Use page context across all bubbles so speaker tone, pronouns, and continuity match seamlessly.
			Do not add translator notes, brackets, or explanations.$glossarySection
			Return ONLY a JSON object with the exact same numeric string keys ("1", "2", ...).
			Input:
			$inputMap
		""".trimIndent()
	}

	private fun parseNumberedJson(raw: String, fallback: List<String>): List<String> {
		val cleaned = raw.trim()
			.removePrefix("```json")
			.removePrefix("```")
			.removeSuffix("```")
			.trim()
		val obj = JSONObject(cleaned)
		return fallback.mapIndexed { idx, orig ->
			obj.optString((idx + 1).toString(), orig).trim().ifEmpty { orig }
		}
	}

	private companion object {
		const val TAG = "KurohaTranslate"
		const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
		const val DEFAULT_GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
		const val DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile"
		val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
	}
}
