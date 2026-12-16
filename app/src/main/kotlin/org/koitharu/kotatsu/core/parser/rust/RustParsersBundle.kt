package org.koitharu.kotatsu.core.parser.rust

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import org.koitharu.kotatsu.parsers.MangaParser
import org.koitharu.kotatsu.parsers.ParsersApi
import org.koitharu.kotatsu.parsers.ParsersBundle
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import org.koitharu.kotatsu.parsers.model.SourceVariant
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

	override val sources: List<ParserMangaSource>
	private val byName: Map<String, ParserMangaSource>

	init {
		val grouped = LinkedHashMap<String, MutableList<RustSourceSummary>>()
		val hostToKey = HashMap<String, String>(summaries.size)
		for (summary in summaries) {
			val rawKey = brandKey(summary.name.ifBlank { summary.id }, summary.baseUrl)
			val host = extractDomain(summary.baseUrl).removePrefix("www.").lowercase(Locale.ROOT)
			val key = if (host.isNotEmpty()) {
				hostToKey.getOrPut(host) { rawKey }
			} else {
				rawKey
			}
			grouped.getOrPut(key) { ArrayList() }.add(summary)
		}

		val builtSources = ArrayList<ParserMangaSource>(grouped.size)
		val lookup = HashMap<String, ParserMangaSource>(summaries.size * 3)
		val usedBrandNames = HashSet<String>(grouped.size)

		for ((_, group) in grouped) {
			val variants = group.map { s ->
				val lang = normalizeLocale(s.lang).ifEmpty { "all" }
				val domain = extractDomain(s.baseUrl).ifEmpty { s.id }
				val rating = s.contentRating?.lowercase(Locale.ROOT)?.takeIf {
					it == "sfw" || it == "mixed" || it == "nsfw"
				} ?: if (s.nsfw) "nsfw" else "sfw"
				SourceVariant(
					id = s.id,
					lang = lang,
					baseUrl = s.baseUrl,
					domain = domain,
					nsfw = s.nsfw || rating == "nsfw",
					contentRating = rating,
					requiresWebview = s.requiresWebview,
					engine = s.engine,
					headers = s.headers,
					iconUrl = s.iconUrl?.takeIf { it.isNotBlank() },
				)
			}.sortedWith(
				compareBy<SourceVariant>(
					{ langPriority(it.lang) },
					{ it.lang },
					{ it.domain },
					{ it.id },
				),
			)

			val defaultVariant = variants.first()
			val displayTitle = pickCanonicalTitle(group)
			val brandIconUrl = defaultVariant.iconUrl
				?: variants.firstNotNullOfOrNull { it.iconUrl }

			val brandName = if (variants.size == 1) {
				defaultVariant.id
			} else {
				var candidate = "brand_${slugify(displayTitle)}"
				if (!usedBrandNames.add(candidate)) {
					var suffix = 2
					while (!usedBrandNames.add("${candidate}_$suffix")) {
						suffix++
					}
					candidate = "${candidate}_$suffix"
				}
				candidate
			}
			usedBrandNames.add(brandName)

			val distinctRealLangs = variants
				.map { it.lang }
				.filter { it.isNotEmpty() && it != "all" }
				.distinct()
			val sourceLocale = if (distinctRealLangs.size == 1) distinctRealLangs.first() else ""
			val groupRating = when {
				variants.all { it.contentRating == "nsfw" } -> "nsfw"
				variants.any { it.contentRating == "nsfw" || it.contentRating == "mixed" } -> "mixed"
				else -> "sfw"
			}

			val brandSource = ParserMangaSource(
				name = brandName,
				title = displayTitle,
				locale = sourceLocale,
				contentType = if (groupRating == "nsfw") ContentType.HENTAI else ContentType.MANGA,
				isBroken = false,
				baseUrl = defaultVariant.baseUrl,
				requiresWebview = defaultVariant.requiresWebview,
				engine = defaultVariant.engine,
				headers = defaultVariant.headers,
				variants = variants,
				iconUrl = brandIconUrl,
				contentRating = groupRating,
			)

			builtSources.add(brandSource)
			lookup[brandSource.name] = brandSource
			for (v in variants) {
				lookup.putIfAbsent(v.id, brandSource)
			}
			for (s in group) {
				val legacyBrandKey = "brand_${slugify(s.name)}"
				if (legacyBrandKey != brandSource.name) {
					lookup.putIfAbsent(legacyBrandKey, brandSource)
				}
			}
		}

		sources = builtSources
		byName = lookup
	}

	override fun findSource(name: String): ParserMangaSource? =
		byName[name] ?: KotatsuSourceMigrationMap.resolveKurohaId(name)?.let { byName[it] }

	override fun newParser(source: ParserMangaSource, context: MangaLoaderContext): MangaParser {
		val resolved = findSource(source.name) ?: source
		return RustMangaParser(resolved, context)
	}

	override suspend fun resolveLink(context: MangaLoaderContext, url: HttpUrl): Manga? = null

	companion object {
		private val KNOWN_TLDS = setOf(
			"com", "net", "org", "io", "to", "me", "tv", "gg", "cc", "art", "mobi", "xyz", "club",
			"live", "app", "info", "biz", "top", "vip", "pro", "site", "online", "fun", "co", "id",
			"ru", "fr", "es", "jp", "uk", "sh", "ws", "sx", "ac", "ai", "la", "ch", "bz", "re", "li",
			"eu", "de", "br", "in", "tw", "kr", "vn", "th", "tr", "pl", "cz", "ro", "nl", "se", "no",
			"fi", "dk", "it", "pt", "ar", "mx", "cl", "pe", "one", "moe", "ink", "lol", "pics", "xxx",
			"uno", "world", "space", "cloud", "rocks", "tube", "city", "life", "best", "click", "link",
			"dev", "page", "blog", "store", "shop", "wiki", "today", "zone", "team", "news", "su", "im",
			"pw", "sc", "is", "fm", "ag", "so", "st", "gs", "vg", "ms", "tc", "vc", "gd", "lc", "dm",
			"as", "tk", "ml", "ga", "cf", "gq", "asia", "lat", "cfd", "sbs", "icu", "buzz", "cam",
		)

		private fun stripTrailingTld(raw: String): String {
			var s = raw.trim()
			while (true) {
				val dot = s.lastIndexOf('.')
				if (dot >= 3) {
					val prefix = s.substring(0, dot).trim()
					val suffix = s.substring(dot + 1).trim().lowercase(Locale.ROOT)
					if (suffix in KNOWN_TLDS) {
						s = prefix
						continue
					}
				}
				break
			}
			return s
		}

		private fun cleanBrandName(raw: String): String {
			var s = raw.trim()
			while (s.endsWith(')')) {
				val open = s.lastIndexOf('(')
				if (open <= 0) break
				val inside = s.substring(open + 1, s.length - 1).trim().lowercase(Locale.ROOT)
				if (
					inside.length <= 14 ||
					inside.contains("unoriginal") ||
					inside.contains("clone") ||
					inside.contains("mirror") ||
					inside.contains("official") ||
					inside.contains("free chapters")
				) {
					s = s.substring(0, open).trim()
				} else {
					break
				}
			}
			s = stripTrailingTld(s)
			return s.ifEmpty { raw.trim() }
		}

		private fun brandKey(name: String, baseUrl: String): String {
			val cleaned = cleanBrandName(name)
			val collapsed = buildString(cleaned.length) {
				for (ch in cleaned.lowercase(Locale.ROOT)) {
					if (ch in 'a'..'z' || ch in '0'..'9') append(ch)
				}
			}
			if (collapsed.isNotEmpty()) return collapsed
			return extractDomain(baseUrl).removePrefix("www.").lowercase(Locale.ROOT)
				.ifEmpty { name.trim().lowercase(Locale.ROOT) }
		}

		private fun pickCanonicalTitle(group: List<RustSourceSummary>): String {
			val enOrAll = group.firstOrNull {
				val l = normalizeLocale(it.lang)
				l == "en" || l.isEmpty()
			}
			val chosen = (enOrAll ?: group.first()).name.trim().ifEmpty { group.first().id }
			return cleanBrandName(chosen)
		}

		private fun slugify(name: String): String {
			val cleaned = name.lowercase(Locale.ROOT)
				.replace(Regex("[^a-z0-9]+"), "_")
				.trim('_')
			return cleaned.ifEmpty { "source" }
		}

		private fun langPriority(lang: String): Int = when (lang) {
			"en" -> 0
			"all" -> 1
			else -> 2
		}

		private fun extractDomain(baseUrl: String): String {
			val trimmed = baseUrl.trim()
			if (trimmed.isEmpty()) return ""
			return trimmed.toHttpUrlOrNull()?.host
				?: trimmed.removePrefix("https://").removePrefix("http://").substringBefore('/')
		}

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
