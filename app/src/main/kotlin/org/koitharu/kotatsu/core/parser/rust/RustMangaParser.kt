package org.koitharu.kotatsu.core.parser.rust

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.koitharu.kotatsu.core.prefs.SourceSettings
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import org.koitharu.kotatsu.parsers.MangaParser
import org.koitharu.kotatsu.parsers.MangaParserAuthProvider
import org.koitharu.kotatsu.parsers.config.ConfigKey
import org.koitharu.kotatsu.parsers.config.MangaSourceConfig
import org.koitharu.kotatsu.parsers.model.ContentRating
import org.koitharu.kotatsu.parsers.model.ContentType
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
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import org.koitharu.kotatsu.parsers.model.RATING_UNKNOWN
import org.koitharu.kotatsu.parsers.model.SortOrder
import org.koitharu.kotatsu.parsers.model.search.MangaSearchQuery
import org.koitharu.kotatsu.parsers.model.search.MangaSearchQueryCapabilities
import org.koitharu.kotatsu.parsers.util.longHashCode
import org.koitharu.kotatsu.parsers.util.toAbsoluteUrl
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class RustMangaParser(
	override val source: ParserMangaSource,
	private val context: MangaLoaderContext,
) : MangaParser {

	private val pageMetaCache = ConcurrentHashMap<String, RustPage>()

	override val availableSortOrders: Set<SortOrder> = setOf(SortOrder.POPULARITY)

	override val searchQueryCapabilities: MangaSearchQueryCapabilities = MangaSearchQueryCapabilities()

	override val filterCapabilities: MangaListFilterCapabilities = MangaListFilterCapabilities(
		isSearchSupported = true,
	)

	override val config: MangaSourceConfig by lazy {
		context.getConfig(source)
	}

	override val authorizationProvider: MangaParserAuthProvider? = null

	override val configKeyDomain: ConfigKey.Domain by lazy {
		val host = source.baseUrl.toHttpUrlOrNull()?.host ?: source.baseUrl.removePrefix("https://").removePrefix("http://").substringBefore('/')
		ConfigKey.Domain(host.ifEmpty { source.name })
	}

	override val domain: String
		get() = config[configKeyDomain].ifEmpty { configKeyDomain.defaultValue }

	override fun onCreateConfig(keys: MutableCollection<ConfigKey<*>>) {
		keys.add(configKeyDomain)
	}

	override fun getRequestHeaders(): Headers {
		val builder = Headers.Builder()
		for ((k, v) in source.headers) {
			runCatching { builder.set(k, v) }
		}
		if (builder["Referer"] == null && source.baseUrl.isNotEmpty()) {
			runCatching { builder.set("Referer", source.baseUrl.trimEnd('/') + "/") }
		}
		return builder.build()
	}

	private fun syncCookiesToRust(targetUrl: String) {
		val ua = (config as? SourceSettings)?.cloudFlareUserAgent ?: context.getDefaultUserAgent()
		val urls = buildList {
			if (source.baseUrl.isNotEmpty()) add(source.baseUrl)
			if (targetUrl.isNotEmpty()) add(targetUrl)
		}
		for (u in urls) {
			val httpUrl = u.toHttpUrlOrNull() ?: continue
			val cookies = context.cookieJar.loadForRequest(httpUrl)
			if (cookies.isNotEmpty()) {
				val header = cookies.joinToString("; ") { "${it.name}=${it.value}" }
				KurohaRustBridge.injectCookies(httpUrl.host, header, ua)
			}
		}
	}

	override suspend fun getList(query: MangaSearchQuery): List<Manga> {
		return getList(query.offset, query.order ?: SortOrder.POPULARITY, MangaListFilter.EMPTY)
	}

	override suspend fun getList(
		offset: Int,
		order: SortOrder,
		filter: MangaListFilter,
	): List<Manga> = withContext(Dispatchers.IO) {
		syncCookiesToRust(source.baseUrl)
		val page = (offset / 20) + 1
		val headers = getRequestHeaders()
		val q = filter.query?.trim().orEmpty()
		val items = if (q.isNotEmpty() || filter.hasNonSearchOptions()) {
			val filters = RustSearchFilters(
				genres = filter.tags.map { it.key },
				status = filter.states.firstOrNull()?.name?.lowercase(Locale.ROOT),
				sort = order.name.lowercase(Locale.ROOT),
			)
			KurohaRustBridge.search(source, q, page, filters, headers)
		} else {
			KurohaRustBridge.popular(source, page, headers)
		}
		items.map { it.toAppManga() }
	}

	override suspend fun getDetails(manga: Manga): Manga = withContext(Dispatchers.IO) {
		syncCookiesToRust(manga.url)
		val headers = getRequestHeaders()
		val details = runCatching {
			KurohaRustBridge.details(source, manga.url, headers)
		}.getOrNull()
		val chapters = KurohaRustBridge.chapters(source, manga.url, headers)
		val mappedChapters = chapters.mapIndexed { idx, ch ->
			val cleanUrl = decodeUrl(ch.url)
			MangaChapter(
				id = "${source.name}:ch:${ch.id.ifEmpty { cleanUrl }}".longHashCode(),
				title = ch.name.ifBlank { null },
				number = ch.number ?: (idx + 1).toFloat(),
				volume = 0,
				url = cleanUrl,
				scanlator = null,
				uploadDate = parseDate(ch.dateUpload),
				branch = null,
				source = source,
			)
		}
		val base = details?.toAppManga() ?: manga
		base.copy(
			id = manga.id,
			url = manga.url,
			publicUrl = base.publicUrl.ifEmpty { manga.publicUrl },
			coverUrl = base.coverUrl ?: manga.coverUrl,
			largeCoverUrl = base.largeCoverUrl ?: base.coverUrl ?: manga.coverUrl,
			chapters = mappedChapters,
		)
	}

	override suspend fun getPages(chapter: MangaChapter): List<MangaPage> = withContext(Dispatchers.IO) {
		syncCookiesToRust(chapter.url)
		val headers = getRequestHeaders()
		val rustPages = KurohaRustBridge.pages(source, chapter.url, headers)
		rustPages.mapIndexed { idx, rp ->
			val decodedUrl = decodeUrl(rp.imageUrl)
			val normalizedPage = rp.copy(
				index = idx,
				imageUrl = decodedUrl,
				referer = rp.referer?.let(::decodeUrl) ?: source.baseUrl.ifEmpty { null },
			)
			pageMetaCache[decodedUrl] = normalizedPage
			MangaPage(
				id = "${source.name}:pg:${chapter.id}:$idx:$decodedUrl".longHashCode(),
				url = decodedUrl,
				preview = null,
				source = source,
			)
		}
	}

	override suspend fun getPageUrl(page: MangaPage): String = decodeUrl(page.url)

	override suspend fun getFilterOptions(): MangaListFilterOptions = MangaListFilterOptions()

	override suspend fun getFavicons(): Favicons {
		val base = source.baseUrl.trimEnd('/')
		if (base.isEmpty()) return Favicons.EMPTY
		return Favicons(
			listOf(Favicon("$base/favicon.ico", 32, "icon")),
			referer = "$base/",
		)
	}

	override suspend fun getRelatedManga(seed: Manga): List<Manga> = emptyList()

	suspend fun fetchImageResponse(imageUrl: String, page: MangaPage? = null): Response =
		withContext(Dispatchers.IO) {
			val cleanUrl = decodeUrl(imageUrl)
			syncCookiesToRust(cleanUrl)
			val cached = pageMetaCache[cleanUrl] ?: page?.url?.let { pageMetaCache[decodeUrl(it)] }
			val rustPage = cached?.copy(imageUrl = cleanUrl) ?: RustPage(
				index = 0,
				imageUrl = cleanUrl,
				referer = source.baseUrl.ifEmpty { null },
				headers = source.headers,
			)
			val bytes = KurohaRustBridge.fetchImage(source, rustPage, getRequestHeaders())
			val mime = detectMimeType(bytes)
			val req = Request.Builder().url(cleanUrl).build()
			Response.Builder()
				.request(req)
				.protocol(Protocol.HTTP_1_1)
				.code(200)
				.message("OK")
				.header("Content-Type", mime)
				.body(bytes.toResponseBody(mime.toMediaType()))
				.build()
		}

	override fun intercept(chain: Interceptor.Chain): Response {
		val req = chain.request()
		val url = decodeUrl(req.url.toString())
		// Route cover/image requests through Rust fetch_image so BoringSSL TLS impersonation + headers apply.
		if (req.method.equals("GET", ignoreCase = true) && KurohaRustBridge.isLoaded) {
			val isExplicitNonImage = url.endsWith(".ico", ignoreCase = true) ||
				url.endsWith(".html", ignoreCase = true) ||
				url.endsWith(".json", ignoreCase = true)
			if (!isExplicitNonImage) {
				try {
					syncCookiesToRust(url)
					val cached = pageMetaCache[url]
					val rustPage = cached?.copy(imageUrl = url) ?: RustPage(
						index = 0,
						imageUrl = url,
						referer = req.header("Referer") ?: source.baseUrl.ifEmpty { null },
						headers = source.headers,
					)
					val bytes = KurohaRustBridge.fetchImage(source, rustPage, getRequestHeaders())
					val mime = detectMimeType(bytes)
					return Response.Builder()
						.request(req)
						.protocol(Protocol.HTTP_1_1)
						.code(200)
						.message("OK")
						.header("Content-Type", mime)
						.body(bytes.toResponseBody(mime.toMediaType()))
						.build()
				} catch (_: Throwable) {
					// Fall through to OkHttp chain if not an image or if Rust fetch fails for auxiliary requests
				}
			}
		}
		return chain.proceed(req)
	}

	private fun RustManga.toAppManga(): Manga {
		val cleanUrl = decodeUrl(url).let { u ->
			if (u.startsWith("http://") || u.startsWith("https://")) u
			else u.toAbsoluteUrl(domain)
		}
		val cleanCover = coverUrl?.takeIf { it.isNotBlank() }?.let { c ->
			val decoded = decodeUrl(c)
			if (decoded.startsWith("http://") || decoded.startsWith("https://")) decoded
			else decoded.toAbsoluteUrl(domain)
		}
		val rating = if (source.contentType == ContentType.HENTAI) ContentRating.ADULT else ContentRating.SAFE
		return Manga(
			id = "${source.name}:${id.ifEmpty { cleanUrl }}".longHashCode(),
			title = title.ifBlank { cleanUrl.substringAfterLast('/') },
			altTitles = emptySet(),
			url = cleanUrl,
			publicUrl = cleanUrl,
			rating = RATING_UNKNOWN,
			contentRating = rating,
			coverUrl = cleanCover,
			largeCoverUrl = cleanCover,
			tags = genres.mapNotNull { g ->
				val trimmed = g.trim()
				if (trimmed.isEmpty()) null else MangaTag(trimmed, trimmed.lowercase(Locale.ROOT), source)
			}.toSet(),
			state = parseState(status),
			authors = author?.trim()?.takeIf { it.isNotEmpty() }?.let { setOf(it) } ?: emptySet(),
			description = description?.takeIf { it.isNotBlank() },
			chapters = null,
			source = source,
		)
	}

	companion object {
		fun decodeUrl(url: String): String = url.trim().replace("&amp;", "&")

		private fun parseState(raw: String?): MangaState? {
			val s = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
			return when {
				s.contains("ongoing") || s.contains("publishing") -> MangaState.ONGOING
				s.contains("completed") || s.contains("finished") -> MangaState.FINISHED
				s.contains("hiatus") || s.contains("paused") -> MangaState.PAUSED
				s.contains("cancel") || s.contains("drop") || s.contains("abandon") -> MangaState.ABANDONED
				s.contains("upcoming") -> MangaState.UPCOMING
				else -> null
			}
		}

		private fun parseDate(raw: String?): Long {
			if (raw.isNullOrBlank()) return 0L
			raw.trim().toLongOrNull()?.let { n ->
				return if (n > 10_000_000_000L) n else n * 1000L
			}
			return 0L
		}

		private fun detectMimeType(bytes: ByteArray): String = when {
			bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() && bytes[2] == 0xFF.toByte() ->
				"image/jpeg"
			bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() && bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte() ->
				"image/png"
			bytes.size >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() ->
				"image/webp"
			bytes.size >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() ->
				"image/gif"
			bytes.size >= 12 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() && bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte() ->
				"image/avif"
			else -> "image/jpeg"
		}
	}
}
