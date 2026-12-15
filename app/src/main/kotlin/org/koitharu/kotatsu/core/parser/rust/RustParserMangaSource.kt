package org.koitharu.kotatsu.core.parser.rust

import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import java.net.URI

class RustParserMangaSource(
	val entry: RustCatalogEntry,
) : ParserMangaSource(
	name = entry.id,
	title = entry.name,
	locale = normalizeLocale(entry.lang),
	contentType = if (entry.nsfw) ContentType.HENTAI else ContentType.MANGA,
	isBroken = false,
) {

	val baseUrl: String
		get() = entry.baseUrl

	val domain: String by lazy {
		runCatching { URI(entry.baseUrl).host?.removePrefix("www.") }
			.getOrNull()
			.orEmpty()
			.ifBlank { entry.baseUrl.removePrefix("https://").removePrefix("http://").substringBefore('/') }
	}

	companion object {
		private fun normalizeLocale(raw: String): String {
			val clean = raw.trim().lowercase()
			if (clean.isEmpty() || clean == "all" || clean == "multi" || clean == "other") {
				return ""
			}
			return when {
				clean.startsWith("zh") -> "zh"
				clean.startsWith("pt") -> "pt"
				clean.startsWith("es") -> "es"
				clean.startsWith("en") -> "en"
				clean.contains('-') -> clean.substringBefore('-')
				clean.contains('_') -> clean.substringBefore('_')
				else -> clean
			}
		}
	}
}
