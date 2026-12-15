package org.koitharu.kotatsu.core.parser.rust

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import org.koitharu.kotatsu.parsers.MangaParser
import org.koitharu.kotatsu.parsers.MangaParserAuthProvider
import org.koitharu.kotatsu.parsers.config.ConfigKey
import org.koitharu.kotatsu.parsers.config.MangaSourceConfig
import org.koitharu.kotatsu.parsers.model.ContentRating
import org.koitharu.kotatsu.parsers.model.Favicon
import org.koitharu.kotatsu.parsers.model.Favicons
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.MangaListFilterCapabilities
import org.koitharu.kotatsu.parsers.model.MangaListFilterOptions
import org.koitharu.kotatsu.parsers.model.MangaPage
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.model.SortOrder
import org.koitharu.kotatsu.parsers.model.search.MangaSearchQuery
import org.koitharu.kotatsu.parsers.model.search.MangaSearchQueryCapabilities
import org.koitharu.kotatsu.parsers.model.search.QueryCriteria
import org.koitharu.kotatsu.parsers.model.search.SearchCapability
import org.koitharu.kotatsu.parsers.model.search.SearchableField
import java.util.Collections
import java.util.EnumSet
import java.util.LinkedHashMap

class RustMangaParser(
	override val source: RustParserMangaSource,
	private val context: MangaLoaderContext,
) : MangaParser {

	override val availableSortOrders: Set<SortOrder> = EnumSet.of(
		SortOrder.POPULARITY,
		SortOrder.UPDATED,
	)

	override val filterCapabilities: MangaListFilterCapabilities = MangaListFilterCapabilities(
		isSearchSupported = true,
		isSearchWithFiltersSupported = false,
		isMultipleTagsSupported = false,
		isTagsExclusionSupported = false,
		isYearSupported = false,
		isYearRangeSupported = false,
		isOriginalLocaleSupported = false,
		isAuthorSearchSupported = false,
	)

	override val searchQueryCapabilities: MangaSearchQueryCapabilities = MangaSearchQueryCapabilities(
		SearchCapability(
			field = SearchableField.TITLE_NAME,
			criteriaTypes = setOf(QueryCriteria.Match::class),
			isMultiple = false,
			isExclusive = false,
		),
	)

	override val config: MangaSourceConfig by lazy { context.getConfig(source) }

	override val authorizationProvider: MangaParserAuthProvider? = null

	override val configKeyDomain: ConfigKey.Domain = ConfigKey.Domain(source.domain)

	override val domain: String
		get() = config[configKeyDomain].ifBlank { source.domain }

	@Volatile
	private var detectedPageSize: Int = DEFAULT_PAGE_SIZE

	private val pageHeadersCache: MutableMap<String, Map<String, String>> =
		Collections.synchronizedMap(
			object : LinkedHashMap<String, Map<String, String>>(64, 0.75f, true) {
				override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean {
					return size > MAX_CACHED_PAGE_HEADERS
				}
			},
		)

	override fun getRequestHeaders(): Headers {
		val builder = Headers.Builder()
		builder.set("Referer", ensureTrailingSlash(source.baseUrl))
		builder.set("User-Agent", context.getDefaultUserAgent())
		for ((k, v) in source.entry.headers) {
			if (k.isNotBlank() && v.isNotBlank()) {
				builder.set(k, v)
			}
		}
		return builder.build()
	}

	override fun onCreateConfig(keys: MutableCollection<ConfigKey<*>>) {
		keys.add(configKeyDomain)
	}

	override suspend fun getList(query: MangaSearchQuery): List<Manga> {
		var textQuery: String? = null
		for (c in query.criteria) {
			if (c is QueryCriteria.Match<*> && c.field == SearchableField.TITLE_NAME) {
				textQuery = c.value?.toString()
			}
		}
		val filter = MangaListFilter(query = textQuery)
		return getList(query.offset, query.order ?: SortOrder.POPULARITY, filter)
	}

	override suspend fun getList(offset: Int, order: SortOrder, filter: MangaListFilter): List<Manga> {
		val page = if (offset <= 0) 1 else (offset / detectedPageSize.coerceAtLeast(1)) + 1
		val queryText = filter.query?.trim().orEmpty()
		val items = runRustCall(source.baseUrl) {
			if (queryText.isNotEmpty()) {
				RustSourcesBridge.search(source.entry.id, queryText, page, "", source.baseUrl)
			} else {
				RustSourcesBridge.popular(source.entry.id, page, source.baseUrl)
			}
		}
		if (offset <= 0 && items.size >= 5) {
			detectedPageSize = items.size
		}
		return items.map { it.toKotatsuManga(existing = null) }
	}

	override suspend fun getDetails(manga: Manga): Manga {
		val targetUrl = resolveAbsoluteUrl(manga.url)
		val resolved = try {
			val dto = runRustCall(targetUrl) {
				RustSourcesBridge.details(source.entry.id, targetUrl)
			}
			val chs = runRustCall(targetUrl) {
				RustSourcesBridge.chapters(source.entry.id, targetUrl)
			}
			dto to chs
		} catch (e: RustCloudflareException) {
			context.requestCloudflareVerification(this, e.url.ifBlank { targetUrl })
		} catch (primaryErr: Exception) {
			// Seamless transition for migrated Kotatsu manga whose stored URL differs from the Rust source
			val fallbackUrl = findMigratedMangaUrl(manga.title) ?: throw primaryErr
			val dto = runRustCall(fallbackUrl) {
				RustSourcesBridge.details(source.entry.id, fallbackUrl)
			}
			val chs = runRustCall(fallbackUrl) {
				RustSourcesBridge.chapters(source.entry.id, fallbackUrl)
			}
			dto to chs
		}

		val (dto, chaptersDto) = resolved
		val chapters = chaptersDto.mapIndexed { idx, ch ->
			val chUrl = resolveAbsoluteUrl(ch.url)
			MangaChapter(
				id = stableId(source.name, ch.id.ifBlank { chUrl }),
				title = ch.title.ifBlank { null },
				number = ch.number ?: (idx + 1).toFloat(),
				volume = ch.volume ?: 0,
				url = chUrl,
				scanlator = ch.scanlator,
				uploadDate = ch.publishedAt?.let { if (it < 10_000_000_000L) it * 1000L else it } ?: 0L,
				branch = null,
				source = manga.source,
			)
		}
		return dto.toKotatsuManga(existing = manga).copy(
			chapters = chapters,
		)
	}

	override suspend fun getPages(chapter: MangaChapter): List<MangaPage> {
		val chapterUrl = resolveAbsoluteUrl(chapter.url)
		val rustPages = runRustCall(chapterUrl) {
			RustSourcesBridge.pages(source.entry.id, chapterUrl)
		}
		return rustPages.mapIndexed { idx, page ->
			val imgUrl = resolveAbsoluteUrl(page.imageUrl)
			if (page.referer != null || page.headers.isNotEmpty()) {
				val merged = HashMap<String, String>(page.headers)
				if (!page.referer.isNullOrBlank()) {
					merged["Referer"] = page.referer
				}
				pageHeadersCache[imgUrl] = merged
			}
			MangaPage(
				id = stableId(source.name, "$chapterUrl#$idx#$imgUrl"),
				url = imgUrl,
				preview = null,
				source = chapter.source,
			)
		}
	}

	override suspend fun getPageUrl(page: MangaPage): String = page.url

	override suspend fun getFilterOptions(): MangaListFilterOptions = MangaListFilterOptions()

	override suspend fun getFavicons(): Favicons {
		val base = source.baseUrl.trimEnd('/')
		return Favicons(
			favicons = listOf(Favicon("$base/favicon.ico", 32, null)),
			referer = ensureTrailingSlash(source.baseUrl),
		)
	}

	override suspend fun getRelatedManga(seed: Manga): List<Manga> = emptyList()

	override fun intercept(chain: Interceptor.Chain): Response {
		val req = chain.request()
		val builder = req.newBuilder()
		val urlStr = req.url.toString()
		val perPageHeaders = pageHeadersCache[urlStr]
		if (perPageHeaders != null) {
			for ((k, v) in perPageHeaders) {
				if (k.isNotBlank() && v.isNotBlank()) {
					builder.header(k, v)
				}
			}
		}
		for ((k, v) in source.entry.headers) {
			if (k.isNotBlank() && v.isNotBlank() && req.header(k) == null && perPageHeaders?.containsKey(k) != true) {
				builder.header(k, v)
			}
		}
		if (req.header("Referer") == null && perPageHeaders?.containsKey("Referer") != true) {
			builder.header("Referer", ensureTrailingSlash(source.baseUrl))
		}
		return chain.proceed(builder.build())
	}

	private suspend fun <T> runRustCall(targetUrl: String, block: () -> T): T {
		syncClearanceFor(source.baseUrl)
		if (targetUrl != source.baseUrl) {
			syncClearanceFor(targetUrl)
		}
		return try {
			withContext(Dispatchers.IO) { block() }
		} catch (e: RustCloudflareException) {
			context.requestCloudflareVerification(this, e.url.ifBlank { targetUrl })
		}
	}

	private suspend fun findMigratedMangaUrl(title: String): String? {
		val cleanTitle = title.trim()
		if (cleanTitle.isEmpty()) return null
		val results = runCatching {
			runRustCall(source.baseUrl) {
				RustSourcesBridge.search(source.entry.id, cleanTitle, 1, "", source.baseUrl)
			}
		}.getOrNull().orEmpty()
		if (results.isEmpty()) return null
		val targetNorm = normalizeTitle(cleanTitle)
		val exact = results.firstOrNull { normalizeTitle(it.title) == targetNorm }
		val match = exact ?: results.first()
		return resolveAbsoluteUrl(match.url)
	}

	private fun syncClearanceFor(url: String) {
		val httpUrl = url.toHttpUrlOrNull() ?: return
		val cookies = runCatching { context.cookieJar.loadForRequest(httpUrl) }.getOrNull().orEmpty()
		if (cookies.isEmpty()) return
		val header = cookies.joinToString("; ") { "${it.name}=${it.value}" }
		RustSourcesBridge.setClearance(httpUrl.host, header, context.getDefaultUserAgent())
	}

	private fun RustMangaDto.toKotatsuManga(existing: Manga?): Manga {
		val absUrl = resolveAbsoluteUrl(url)
		val mangaSource = existing?.source ?: source
		val id = existing?.id ?: stableId(source.name, absUrl)
		val cover = coverUrl?.let { resolveAbsoluteUrl(it) } ?: existing?.coverUrl
		val authorsSet = buildSet {
			author?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
			artist?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
		}.ifEmpty { existing?.authors.orEmpty() }
		val tagsSet = genres.mapTo(LinkedHashSet()) { g ->
			MangaTag(title = g, key = g.lowercase(), source = mangaSource)
		}.ifEmpty { existing?.tags.orEmpty() }
		val rating = if (source.entry.nsfw) ContentRating.ADULT else (existing?.contentRating ?: ContentRating.SAFE)
		return Manga(
			id = id,
			title = title.ifBlank { existing?.title.orEmpty() },
			altTitles = existing?.altTitles.orEmpty(),
			url = absUrl,
			publicUrl = absUrl,
			rating = existing?.rating ?: -1f,
			contentRating = rating,
			coverUrl = cover,
			tags = tagsSet,
			state = parseState(status) ?: existing?.state,
			authors = authorsSet,
			largeCoverUrl = cover ?: existing?.largeCoverUrl,
			description = description ?: existing?.description,
			chapters = existing?.chapters,
			source = mangaSource,
		)
	}

	private fun resolveAbsoluteUrl(raw: String): String {
		val trimmed = raw.trim()
		if (trimmed.isEmpty()) return source.baseUrl
		if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return trimmed
		if (trimmed.startsWith("//")) return "https:$trimmed"
		val base = source.baseUrl.trimEnd('/')
		return if (trimmed.startsWith("/")) "$base$trimmed" else "$base/$trimmed"
	}

	companion object {
		private const val DEFAULT_PAGE_SIZE = 20
		private const val MAX_CACHED_PAGE_HEADERS = 256

		private fun ensureTrailingSlash(url: String): String {
			return if (url.endsWith("/")) url else "$url/"
		}

		private fun normalizeTitle(t: String): String {
			return t.lowercase().replace(Regex("[^a-z0-9]+"), "")
		}

		private fun parseState(raw: String?): MangaState? {
			return when (raw?.trim()?.lowercase()) {
				"ongoing", "publishing", "releasing" -> MangaState.ONGOING
				"completed", "finished" -> MangaState.FINISHED
				"hiatus", "paused", "on_hold" -> MangaState.PAUSED
				"cancelled", "canceled", "abandoned", "dropped" -> MangaState.ABANDONED
				"upcoming", "not_yet_released" -> MangaState.UPCOMING
				else -> null
			}
		}

		fun stableId(sourceName: String, key: String): Long {
			var hash = -0x340d631b7bdddcdbL // FNV-1a 64-bit offset basis
			for (ch in sourceName) {
				hash = hash xor ch.code.toLong()
				hash *= 0x100000001b3L
			}
			hash = hash xor 0xFFL
			hash *= 0x100000001b3L
			for (ch in key) {
				hash = hash xor ch.code.toLong()
				hash *= 0x100000001b3L
			}
			return hash
		}
	}
}
