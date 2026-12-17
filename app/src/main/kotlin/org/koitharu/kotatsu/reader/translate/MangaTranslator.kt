package org.koitharu.kotatsu.reader.translate

import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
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
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Pluggable multi-engine manga/manhwa translator supporting:
 * 1. Google Translate (Free gtx endpoint — zero API key, batched per page)
 * 2. On-Device ML Kit Translate (100% offline, auto-downloads ~30 MB language pack)
 * 3. BYOK Gemini API (whole-page contextual JSON + per-series glossary)
 * 4. BYOK OpenAI / Groq / Custom OpenAI-compatible API (whole-page JSON + glossary)
 */
@Singleton
class MangaTranslator @Inject constructor(
	private val glossaryStore: TranslationGlossaryStore,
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
		customEndpoint: String,
		customModel: String,
		mangaId: Long,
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

		// Skip translation if already in target language
		if (effectiveGoogleSl.startsWith(targetLang.mlKitCode, ignoreCase = true)) {
			return@withContext texts
		}

		val rawTranslated = when (engine) {
			TranslationEngine.GOOGLE_FREE -> translateGoogleFree(texts, effectiveGoogleSl, targetLang.googleCode)
			TranslationEngine.MLKIT_OFFLINE -> translateMlKitOffline(texts, detectedScript, sourceLang, targetLang)
			TranslationEngine.GEMINI -> {
				if (apiKey.isBlank()) {
					Log.w(TAG, "Gemini API key empty; falling back to Google Translate (Free)")
					translateGoogleFree(texts, effectiveGoogleSl, targetLang.googleCode)
				} else {
					runCatching {
						translateGemini(texts, effectiveGoogleSl, targetLang, apiKey.trim(), glossary)
					}.getOrElse { ex ->
						Log.w(TAG, "Gemini failed, falling back to Google Translate", ex)
						translateGoogleFree(texts, effectiveGoogleSl, targetLang.googleCode)
					}
				}
			}
			TranslationEngine.OPENAI_COMPAT -> {
				if (apiKey.isBlank()) {
					Log.w(TAG, "OpenAI/Groq API key empty; falling back to Google Translate (Free)")
					translateGoogleFree(texts, effectiveGoogleSl, targetLang.googleCode)
				} else {
					runCatching {
						translateOpenAiCompat(
							texts = texts,
							sourceCode = effectiveGoogleSl,
							targetLang = targetLang,
							apiKey = apiKey.trim(),
							endpoint = customEndpoint.trim().ifBlank { DEFAULT_GROQ_ENDPOINT },
							model = customModel.trim().ifBlank { DEFAULT_GROQ_MODEL },
							glossary = glossary,
						)
					}.getOrElse { ex ->
						Log.w(TAG, "OpenAI-compat failed, falling back to Google Translate", ex)
						translateGoogleFree(texts, effectiveGoogleSl, targetLang.googleCode)
					}
				}
			}
		}

		rawTranslated.mapIndexed { idx, translated ->
			val base = translated.ifBlank { texts[idx] }
			glossaryStore.applyPostProcessing(base, glossary)
		}
	}

	private fun translateGoogleFree(
		texts: List<String>,
		sl: String,
		tl: String,
	): List<String> {
		// Batch all bubbles into one request separated by a rare token; fallback per-item if split mismatches
		if (texts.size == 1) {
			return listOf(callGoogleSingle(texts[0], sl, tl))
		}
		val joined = texts.joinToString("\n$BATCH_SEP\n")
		val batchOut = runCatching { callGoogleSingle(joined, sl, tl) }.getOrNull()
		if (batchOut != null) {
			val parts = batchOut.split(Regex("\\s*===\\s*KSEP\\s*===\\s*")).map { it.trim() }
			if (parts.size == texts.size && parts.all { it.isNotEmpty() }) {
				return parts
			}
		}
		return texts.map { item ->
			runCatching { callGoogleSingle(item, sl, tl) }.getOrDefault(item)
		}
	}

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

	private suspend fun translateMlKitOffline(
		texts: List<String>,
		detectedScript: String,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
	): List<String> {
		val srcCode = sourceLang.mlKitCode ?: when (detectedScript) {
			"ja" -> TranslateLanguage.JAPANESE
			"ko" -> TranslateLanguage.KOREAN
			"zh" -> TranslateLanguage.CHINESE
			else -> TranslateLanguage.JAPANESE
		}
		val dstCode = TranslateLanguage.fromLanguageTag(targetLang.mlKitCode) ?: TranslateLanguage.ENGLISH
		val options = TranslatorOptions.Builder()
			.setSourceLanguage(srcCode)
			.setTargetLanguage(dstCode)
			.build()
		val translator = Translation.getClient(options)
		try {
			val conditions = DownloadConditions.Builder().build()
			translator.downloadModelIfNeeded(conditions).awaitResult()
			return texts.map { item ->
				runCatching { translator.translate(item).awaitResult().trim() }
					.getOrDefault(item)
			}
		} finally {
			translator.close()
		}
	}

	private fun translateGemini(
		texts: List<String>,
		sourceCode: String,
		targetLang: TranslationTargetLang,
		apiKey: String,
		glossary: Map<String, String>,
	): List<String> {
		val prompt = buildWholePagePrompt(texts, sourceCode, targetLang.label, glossary)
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
		val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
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
	): List<String> {
		val prompt = buildWholePagePrompt(texts, sourceCode, targetLang.label, glossary)
		val payload = JSONObject().apply {
			put("model", model)
			put("temperature", 0.2)
			put(
				"messages",
				JSONArray()
					.put(
						JSONObject()
							.put("role", "system")
							.put("content", "You are a professional manga and manhwa scanlation localizer. Return ONLY a valid JSON object mapping string index keys to concise natural dialogue."),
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
	): String {
		val inputMap = JSONObject()
		texts.forEachIndexed { i, t -> inputMap.put((i + 1).toString(), t) }
		val glossarySection = if (glossary.isNotEmpty()) {
			"\nConsistent series glossary (use these exact names/terms):\n" +
				glossary.entries.joinToString("\n") { "${it.key} -> ${it.value}" }
		} else {
			""
		}
		return """
			Translate the following manga/manhwa speech bubbles from $sourceCode into natural, punchy $targetLabel dialogue that fits inside comic speech bubbles.
			Keep each translation concise and faithful to tone/character voice.$glossarySection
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
		const val BATCH_SEP = "===KSEP==="
		const val DEFAULT_GROQ_ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"
		const val DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile"
		val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
	}
}
