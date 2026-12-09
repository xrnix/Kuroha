package org.koitharu.kotatsu.core.parser.rust

import okhttp3.HttpUrl
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import org.koitharu.kotatsu.parsers.MangaParser
import org.koitharu.kotatsu.parsers.ParsersApi
import org.koitharu.kotatsu.parsers.ParsersBundle
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import java.util.Locale

object EmptyParsersBundle : ParsersBundle {
	override val apiVersion: Int = ParsersApi.VERSION
	override val version: Long = 0L
	override val revision: String = "none"
	override val sources: List<ParserMangaSource> = emptyList()

	override fun findSource(name: String): ParserMangaSource? = null

	override fun newParser(source: ParserMangaSource, context: MangaLoaderContext): MangaParser {
		return RustMangaParser(source, context)
	}

	override suspend fun resolveLink(context: MangaLoaderContext, url: HttpUrl): Manga? = null
}

class RustParsersBundle(
	summaries: List<RustSourceSummary>,
	override val version: Long = System.currentTimeMillis() / 1000L,
	override val revision: String = "kuroha-sources",
) : ParsersBundle {

	override val apiVersion: Int = ParsersApi.VERSION

	override val sources: List<ParserMangaSource> = summaries.map { summary ->
		ParserMangaSource(
			name = summary.id,
			title = summary.name,
			locale = normalizeLocale(summary.lang),
			contentType = if (summary.nsfw) ContentType.HENTAI else ContentType.MANGA,
			isBroken = false,
			baseUrl = summary.baseUrl,
			requiresWebview = summary.requiresWebview,
			engine = summary.engine,
			headers = summary.headers,
		)
	}

	private val byName: Map<String, ParserMangaSource> = sources.associateBy { it.name }

	override fun findSource(name: String): ParserMangaSource? = byName[name]

	override fun newParser(source: ParserMangaSource, context: MangaLoaderContext): MangaParser {
		val resolved = byName[source.name] ?: source
		return RustMangaParser(resolved, context)
	}

	override suspend fun resolveLink(context: MangaLoaderContext, url: HttpUrl): Manga? = null

	companion object {
		private fun normalizeLocale(raw: String): String {
			val trimmed = raw.trim().lowercase(Locale.ROOT)
			return when {
				trimmed.isEmpty() || trimmed == "all" || trimmed == "multi" -> ""
				trimmed.contains('-') -> trimmed.substringBefore('-')
				trimmed.contains('_') -> trimmed.substringBefore('_')
				else -> trimmed
			}
		}
	}
}
