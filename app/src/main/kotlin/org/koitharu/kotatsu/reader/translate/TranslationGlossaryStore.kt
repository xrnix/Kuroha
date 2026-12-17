package org.koitharu.kotatsu.reader.translate

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-series contextual glossary store (`term=translation`, one per line).
 * Injected into LLM prompts (Gemini / OpenAI-compatible) and used as a fast
 * post-processing replacement pass for free/offline translation engines.
 */
@Singleton
class TranslationGlossaryStore @Inject constructor(
	@ApplicationContext context: Context,
) {
	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

	fun getRawGlossary(mangaId: Long): String {
		if (mangaId == 0L) return ""
		return prefs.getString(keyFor(mangaId), "").orEmpty()
	}

	fun setRawGlossary(mangaId: Long, raw: String) {
		if (mangaId == 0L) return
		val normalized = raw.lines()
			.map { it.trim() }
			.filter { it.isNotEmpty() && it.contains('=') }
			.joinToString("\n")
		prefs.edit {
			if (normalized.isEmpty()) remove(keyFor(mangaId))
			else putString(keyFor(mangaId), normalized)
		}
	}

	fun getEntries(mangaId: Long): Map<String, String> {
		val raw = getRawGlossary(mangaId)
		if (raw.isBlank()) return emptyMap()
		val result = LinkedHashMap<String, String>()
		for (line in raw.lines()) {
			val idx = line.indexOf('=')
			if (idx <= 0 || idx >= line.lastIndex) continue
			val src = line.substring(0, idx).trim()
			val dst = line.substring(idx + 1).trim()
			if (src.isNotEmpty() && dst.isNotEmpty()) {
				result[src] = dst
			}
		}
		return result
	}

	fun applyPostProcessing(text: String, glossary: Map<String, String>): String {
		if (glossary.isEmpty() || text.isBlank()) return text
		var out = text
		for ((src, dst) in glossary) {
			if (out.contains(src, ignoreCase = true)) {
				out = out.replace(src, dst, ignoreCase = true)
			}
		}
		return out
	}

	private fun keyFor(mangaId: Long): String = "glossary_$mangaId"

	private companion object {
		const val PREFS_NAME = "kuroha_translation_glossary"
	}
}
