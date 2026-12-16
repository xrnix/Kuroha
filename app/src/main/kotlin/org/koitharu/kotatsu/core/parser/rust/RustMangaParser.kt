package org.koitharu.kotatsu.core.parser.rust

import android.webkit.CookieManager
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
import org.koitharu.kotatsu.parsers.exception.NotFoundException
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
import org.koitharu.kotatsu.parsers.model.SourceVariant
import org.koitharu.kotatsu.parsers.model.search.MangaSearchQuery
import org.koitharu.kotatsu.parsers.model.search.MangaSearchQueryCapabilities
import org.koitharu.kotatsu.parsers.util.longHashCode
import org.koitharu.kotatsu.parsers.util.toAbsoluteUrl
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

class RustMangaParser(
	override val source: ParserMangaSource,
	private val context: MangaLoaderContext,
) : MangaParser {

	private data class PageCursor(
		val lastOffset: Int,
		val lastPage: Int,
		val seenKeys: MutableSet<String> = HashSet(),
		val exhausted: Boolean = false,
	)

	private val paginationCursors = ConcurrentHashMap<String, PageCursor>()

	private val fallbackVariant: SourceVariant by lazy {
		val host = source.baseUrl.toHttpUrlOrNull()?.host
			?: source.baseUrl.removePrefix("https://").removePrefix("http://").substringBefore('/')
		SourceVariant(
			id = source.name,
			lang = source.locale.ifEmpty { "all" },
			baseUrl = source.baseUrl,
			domain = host.ifEmpty { source.name },
			nsfw = source.contentType == ContentType.HENTAI,
			requiresWebview = source.requiresWebview,
			engine = source.engine,
			headers = source.headers,
			iconUrl = source.iconUrl,
		)
	}

	private val variants: List<SourceVariant>
		get() = source.variants.ifEmpty { listOf(fallbackVariant) }

	override val availableSortOrders: Set<SortOrder> = setOf(SortOrder.POPULARITY, SortOrder.UPDATED)

	override val searchQueryCapabilities: MangaSearchQueryCapabilities = MangaSearchQueryCapabilities()

	override val filterCapabilities: MangaListFilterCapabilities = MangaListFilterCapabilities(
		isSearchSupported = true,
	)

	override val config: MangaSourceConfig by lazy {
		context.getConfig(source)
	}

	override val authorizationProvider: MangaParserAuthProvider? = null

	private val configKeyLanguage: ConfigKey.Language? by lazy {
		val langs = source.availableLanguages
		if (langs.size <= 1) {
			null
		} else {
			val map = LinkedHashMap<String, String>(langs.size)
			for (lang in langs) {
				map[lang] = formatLanguageName(lang)
			}
			ConfigKey.Language(
				presetValues = map,
				defaultValue = langs.first(),
			)
		}
	}

	override val configKeyDomain: ConfigKey.Domain by lazy {
		val domains = source.availableDomains
		if (domains.isNotEmpty()) {
			ConfigKey.Domain(*domains.toTypedArray())
		} else {
			ConfigKey.Domain(fallbackVariant.domain)
		}
	}

	fun activeVariant(): SourceVariant {
		val all = variants
		if (all.size == 1) return all.first()

		val selectedLang = configKeyLanguage?.let { config[it] }
		val selectedDomain = config[configKeyDomain].ifEmpty { null }

		if (selectedLang != null && selectedDomain != null) {
			all.firstOrNull {
				it.lang.equals(selectedLang, ignoreCase = true) &&
					it.domain.equals(selectedDomain, ignoreCase = true)
			}?.let { return it }
		}
		if (selectedLang != null) {
			all.firstOrNull { it.lang.equals(selectedLang, ignoreCase = true) }?.let { return it }
		}
		if (selectedDomain != null) {
			all.firstOrNull { it.domain.equals(selectedDomain, ignoreCase = true) }?.let { return it }
		}
		return all.first()
	}

	override val domain: String
		get() = activeVariant().domain.ifEmpty { configKeyDomain.defaultValue }

	override fun onCreateConfig(keys: MutableCollection<ConfigKey<*>>) {
		configKeyLanguage?.let { keys.add(it) }
		keys.add(configKeyDomain)
	}

	override fun getRequestHeaders(): Headers {
		val variant = activeVariant()
		val builder = Headers.Builder()
		for ((k, v) in variant.headers) {
			runCatching { builder.set(k, v) }
		}
		if (builder["Referer"] == null && variant.baseUrl.isNotEmpty()) {
			runCatching { builder.set("Referer", variant.baseUrl.trimEnd('/') + "/") }
		}
		return builder.build()
	}

	private fun syncCookiesToRust(variant: SourceVariant, targetUrl: String) {
		val urls = LinkedHashSet<String>(2)
		if (variant.baseUrl.isNotEmpty()) urls.add(variant.baseUrl)
		if (targetUrl.isNotEmpty()) urls.add(targetUrl)

		var ua: String? = null
		var cookieManager: CookieManager? = null
		var cookieManagerResolved = false

		for (u in urls) {
			val httpUrl = u.toHttpUrlOrNull() ?: continue
			val host = httpUrl.host
			if (!KurohaRustBridge.needsCookieSync(host)) continue
			if (!cookieManagerResolved) {
				cookieManager = runCatching { CookieManager.getInstance() }.getOrNull()
				cookieManagerResolved = true
			}
			val rawWebViewCookies = runCatching { cookieManager?.getCookie(u) }.getOrNull()?.trim().orEmpty()
			val merged = if (rawWebViewCookies.isNotEmpty()) {
				rawWebViewCookies
			} else {
				val jarCookies = context.cookieJar.loadForRequest(httpUrl)
				if (jarCookies.isNotEmpty()) {
					jarCookies.joinToString("; ") { "${it.name}=${it.value}" }
				} else {
					""
				}
			}
			if (merged.isNotEmpty()) {
				val cfUa = (config as? SourceSettings)?.cloudFlareUserAgent?.trim().orEmpty()
				val hasCfCookie = merged.contains("cf_clearance=", ignoreCase = true)
				val resolvedUa = when {
					cfUa.isNotEmpty() -> cfUa
					hasCfCookie -> ua ?: context.getDefaultUserAgent().also { ua = it }
					else -> ""
				}
				KurohaRustBridge.injectCookies(host, merged, resolvedUa)
			} else {
				KurohaRustBridge.markCookiesChecked(host)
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
		val variant = activeVariant()
		syncCookiesToRust(variant, variant.baseUrl)
		val headers = getRequestHeaders()
		val q = filter.query?.trim().orEmpty()
		val queryKey = buildString {
			append(variant.id).append('|')
			append(order.name).append('|')
			append(q).append('|')
			append(filter.tags.joinToString(",") { it.key }).append('|')
			append(filter.states.firstOrNull()?.name.orEmpty())
		}

		val prevCursor = if (offset <= 0) {
			paginationCursors.remove(queryKey)
			null
		} else {
			paginationCursors[queryKey]
		}
		if (offset > 0 && prevCursor?.exhausted == true) {
			return@withContext emptyList()
		}

		val page = if (offset <= 0) {
			1
		} else {
			when {
				prevCursor == null -> (offset / 20) + 1
				offset > prevCursor.lastOffset -> prevCursor.lastPage + 1
				offset == prevCursor.lastOffset -> prevCursor.lastPage
				else -> (offset / 20) + 1
			}
		}

		val isSearchOrLatest = q.isNotEmpty() || filter.hasNonSearchOptions() || order == SortOrder.UPDATED
		val fetchPage: (Int) -> List<RustManga> = { targetPage ->
			if (isSearchOrLatest) {
				val sortKey = when (order) {
					SortOrder.UPDATED -> "latest"
					SortOrder.POPULARITY -> "popular"
					else -> order.name.lowercase(Locale.ROOT)
				}
				val filters = RustSearchFilters(
					genres = filter.tags.map { it.key },
					status = filter.states.firstOrNull()?.name?.lowercase(Locale.ROOT),
					sort = sortKey,
				)
				KurohaRustBridge.search(source, variant.id, q, targetPage, filters, headers, variant.baseUrl)
			} else {
				KurohaRustBridge.popular(source, variant.id, targetPage, headers, variant.baseUrl)
			}
		}

		var items = if (offset > 0) {
			try {
				fetchPage(page)
			} catch (e: NotFoundException) {
				paginationCursors[queryKey] = (prevCursor ?: PageCursor(offset, page)).copy(exhausted = true)
				return@withContext emptyList()
			} catch (e: java.io.IOException) {
				if (isEndOfListError(e)) {
					paginationCursors[queryKey] = (prevCursor ?: PageCursor(offset, page)).copy(exhausted = true)
					return@withContext emptyList()
				}
				throw e
			}
		} else {
			fetchPage(page)
		}
		var loadedPage = page
		val seen = prevCursor?.seenKeys?.toMutableSet() ?: HashSet(items.size * 2)

		if (offset <= 0) {
			val deduped = ArrayList<RustManga>(items.size)
			for (m in items) {
				if (seen.add(m.url.ifEmpty { m.id })) deduped.add(m)
			}
			items = deduped
		} else {
			val fresh = ArrayList<RustManga>(items.size)
			for (m in items) {
				if (seen.add(m.url.ifEmpty { m.id })) fresh.add(m)
			}
			items = fresh
		}

		// Some sources return a tiny page 1 (e.g. 4–10 items) that fits on a tall Android screen
		// without overflowing the grid, preventing scroll-triggered pagination. Prefetch page 2
		// transparently on the initial load so the catalog fills cleanly.
		if (offset <= 0 && items.size in 1 until 12) {
			val page2 = runCatching { fetchPage(2) }.getOrDefault(emptyList())
			if (page2.isNotEmpty()) {
				val merged = ArrayList<RustManga>(items.size + page2.size)
				merged.addAll(items)
				val beforeP2 = merged.size
				for (m in page2) {
					if (seen.add(m.url.ifEmpty { m.id })) merged.add(m)
				}
				if (merged.size > beforeP2) {
					items = merged
					loadedPage = 2
				}
			}
		}

		if (items.isNotEmpty()) {
			paginationCursors[queryKey] = PageCursor(offset, loadedPage, seen, exhausted = false)
		} else if (offset > 0) {
			paginationCursors[queryKey] = PageCursor(offset, loadedPage, seen, exhausted = true)
		}

		items.map { it.toAppManga(variant) }
	}

	private fun resolveSourceUrl(rawUrl: String, variant: SourceVariant): String {
		val decoded = decodeUrl(rawUrl).trim()
		if (decoded.isEmpty()) return decoded
		if (decoded.startsWith("http://", ignoreCase = true) || decoded.startsWith("https://", ignoreCase = true)) {
			return decoded
		}
		if (decoded.startsWith("//")) {
			return "https:$decoded"
		}
		val base = variant.baseUrl.trimEnd('/')
		if (decoded.startsWith("/") && base.isNotEmpty()) {
			return "$base$decoded"
		}
		return decoded
	}

	override suspend fun getDetails(manga: Manga): Manga = withContext(Dispatchers.IO) {
		val variant = activeVariant()
		val mangaUrl = resolveSourceUrl(manga.url, variant)
		syncCookiesToRust(variant, mangaUrl)
		val headers = getRequestHeaders()
		val fallbackUrl = resolveSourceUrl(manga.publicUrl.ifEmpty { variant.baseUrl }, variant)
		val combined = KurohaRustBridge.detailsAndChapters(source, variant.id, mangaUrl, headers, fallbackUrl)
		val details = combined.details
		val orderedChapters = normalizeChapterOrder(combined.chapters)
		val mappedChapters = orderedChapters.map { ch ->
			val cleanUrl = resolveSourceUrl(ch.url, variant)
			val branch = ch.branch?.trim()?.takeIf { it.isNotEmpty() }
			val scanlator = ch.scanlator?.trim()?.takeIf { it.isNotEmpty() }
			val cleanedName = sanitizeChapterTitle(ch.name)
			MangaChapter(
				id = "${source.name}:ch:${ch.id.ifEmpty { cleanUrl }}".longHashCode(),
				title = cleanedName.ifBlank { null },
				number = ch.number?.takeIf { it.isFinite() && it >= 0f } ?: 0f,
				volume = 0,
				url = cleanUrl,
				scanlator = scanlator,
				uploadDate = parseDate(ch.dateUpload),
				branch = branch,
				source = source,
			)
		}
		val base = details?.toAppManga(variant) ?: manga
		base.copy(
			id = manga.id,
			url = manga.url,
			publicUrl = base.publicUrl.ifEmpty { manga.publicUrl },
			coverUrl = base.coverUrl ?: manga.coverUrl,
			largeCoverUrl = base.largeCoverUrl ?: base.coverUrl ?: manga.coverUrl,
			description = base.description?.takeIf { it.isNotBlank() } ?: manga.description,
			authors = base.authors.ifEmpty { manga.authors },
			tags = base.tags.ifEmpty { manga.tags },
			state = base.state ?: manga.state,
			chapters = mappedChapters,
		)
	}

	override suspend fun getPages(chapter: MangaChapter): List<MangaPage> = withContext(Dispatchers.IO) {
		val variant = activeVariant()
		val chapterUrl = resolveSourceUrl(chapter.url, variant)
		syncCookiesToRust(variant, chapterUrl)
		val headers = getRequestHeaders()
		val rustPages = KurohaRustBridge.pages(source, variant.id, chapterUrl, headers, variant.baseUrl)
		rustPages.mapIndexed { idx, rp ->
			val decodedUrl = resolveSourceUrl(rp.imageUrl, variant)
			val normalizedPage = rp.copy(
				index = idx,
				imageUrl = decodedUrl,
				referer = rp.referer?.let { resolveSourceUrl(it, variant) } ?: variant.baseUrl.ifEmpty { null },
			)
			cachePageMeta(decodedUrl, normalizedPage, chapterUrl, idx)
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
		val variant = activeVariant()
		val base = variant.baseUrl.trimEnd('/')
		val iconUrl = variant.iconUrl?.takeIf { it.isNotBlank() }
			?: source.iconUrl?.takeIf { it.isNotBlank() }
		val list = ArrayList<Favicon>(2)
		if (iconUrl != null) {
			list.add(Favicon(iconUrl, 192, "png"))
		}
		if (base.isNotEmpty()) {
			list.add(Favicon("$base/favicon.ico", 32, "icon"))
		}
		if (list.isEmpty()) return Favicons.EMPTY
		return Favicons(
			list,
			referer = if (iconUrl != null) "" else "$base/",
		)
	}

	override suspend fun getRelatedManga(seed: Manga): List<Manga> = emptyList()

	suspend fun fetchImageResponse(imageUrl: String, page: MangaPage? = null): Response =
		withContext(Dispatchers.IO) {
			val variant = activeVariant()
			val cleanUrl = decodeUrl(imageUrl)
			syncCookiesToRust(variant, cleanUrl)
			val cachedMeta = lookupPageMeta(cleanUrl) ?: page?.url?.let { lookupPageMeta(decodeUrl(it)) }
			val cached = cachedMeta?.page
			val effectiveImageUrl = when {
				cached != null && cached.imageUrl.contains('#') && !cleanUrl.contains('#') -> cached.imageUrl
				else -> cleanUrl
			}
			val rustPage = cached?.copy(imageUrl = effectiveImageUrl) ?: RustPage(
				index = 0,
				imageUrl = effectiveImageUrl,
				referer = variant.baseUrl.ifEmpty { null },
				headers = variant.headers,
			)
			val headers = getRequestHeaders()
			val bytes = try {
				KurohaRustBridge.fetchImage(source, variant.id, rustPage, headers, variant.baseUrl)
			} catch (e: Throwable) {
				val chapterUrl = cachedMeta?.chapterUrl
				val pageIdx = cachedMeta?.pageIndex ?: -1
				if (!chapterUrl.isNullOrBlank() && pageIdx >= 0 && isRefreshableImageError(e)) {
					val refreshed = runCatching {
						KurohaRustBridge.pages(source, variant.id, chapterUrl, headers, variant.baseUrl)
					}.getOrNull()
					val refreshedPage = refreshed?.getOrNull(pageIdx)?.let { rp ->
						val decodedUrl = resolveSourceUrl(rp.imageUrl, variant)
						rp.copy(
							index = pageIdx,
							imageUrl = decodedUrl,
							referer = rp.referer?.let { resolveSourceUrl(it, variant) } ?: variant.baseUrl.ifEmpty { null },
						)
					}
					if (refreshedPage != null) {
						cachePageMeta(cleanUrl, refreshedPage, chapterUrl, pageIdx)
						cachePageMeta(refreshedPage.imageUrl, refreshedPage, chapterUrl, pageIdx)
						KurohaRustBridge.fetchImage(source, variant.id, refreshedPage, headers, variant.baseUrl)
					} else {
						throw e
					}
				} else {
					throw e
				}
			}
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
		if (req.url.host.endsWith("githubusercontent.com", ignoreCase = true)) {
			return chain.proceed(req)
		}
		val url = decodeUrl(req.url.toString())
		if (req.method.equals("GET", ignoreCase = true) && KurohaRustBridge.isLoaded) {
			val isExplicitNonImage = url.endsWith(".ico", ignoreCase = true) ||
				url.endsWith(".html", ignoreCase = true) ||
				url.endsWith(".json", ignoreCase = true)
			if (!isExplicitNonImage) {
				try {
					val variant = activeVariant()
					syncCookiesToRust(variant, url)
					val cached = lookupPageMeta(url)?.page
					val effectiveImageUrl = when {
						cached != null && cached.imageUrl.contains('#') && !url.contains('#') -> cached.imageUrl
						else -> url
					}
					val rustPage = cached?.copy(imageUrl = effectiveImageUrl) ?: RustPage(
						index = 0,
						imageUrl = effectiveImageUrl,
						referer = req.header("Referer") ?: variant.baseUrl.ifEmpty { null },
						headers = variant.headers,
					)
					val bytes = KurohaRustBridge.fetchImage(source, variant.id, rustPage, getRequestHeaders(), variant.baseUrl)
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
					// Fall through to OkHttp chain for non-image auxiliary requests
				}
			}
		}
		return chain.proceed(req)
	}

	private fun RustManga.toAppManga(variant: SourceVariant): Manga {
		val rawUrl = decodeUrl(url)
		val publicUrl = when {
			rawUrl.startsWith("http://") || rawUrl.startsWith("https://") -> rawUrl
			rawUrl.isNotEmpty() && variant.domain.isNotEmpty() -> rawUrl.toAbsoluteUrl(variant.domain)
			else -> variant.baseUrl
		}
		val cleanCover = coverUrl?.takeIf { it.isNotBlank() }?.let { c ->
			val decoded = decodeUrl(c)
			when {
				decoded.startsWith("http://") || decoded.startsWith("https://") -> decoded
				decoded.startsWith("//") -> "https:$decoded"
				variant.domain.isNotEmpty() -> decoded.toAbsoluteUrl(variant.domain)
				else -> decoded
			}
		}
		val rating = if (variant.nsfw || source.contentType == ContentType.HENTAI) {
			ContentRating.ADULT
		} else {
			ContentRating.SAFE
		}
		return Manga(
			id = "${source.name}:${id.ifEmpty { rawUrl }}".longHashCode(),
			title = title.ifBlank { rawUrl.substringAfterLast('/') },
			altTitles = emptySet(),
			url = rawUrl,
			publicUrl = publicUrl,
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
		private const val MAX_PAGE_META_CACHE = 4096

		private data class CachedPageMeta(
			val page: RustPage,
			val chapterUrl: String?,
			val pageIndex: Int,
		)

		private val pageMetaCache = object : LinkedHashMap<String, CachedPageMeta>(512, 0.75f, true) {
			override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedPageMeta>?): Boolean {
				return size > MAX_PAGE_META_CACHE
			}
		}

		private fun cachePageMeta(url: String, page: RustPage, chapterUrl: String?, pageIndex: Int) {
			val entry = CachedPageMeta(page, chapterUrl, pageIndex)
			synchronized(pageMetaCache) {
				pageMetaCache[url] = entry
				val bare = url.substringBefore('#')
				if (bare != url) {
					pageMetaCache[bare] = entry
				}
			}
		}

		private fun lookupPageMeta(url: String): CachedPageMeta? {
			synchronized(pageMetaCache) {
				return pageMetaCache[url] ?: pageMetaCache[url.substringBefore('#')]
			}
		}

		private fun isRefreshableImageError(e: Throwable): Boolean {
			if (e is NotFoundException) return true
			val msg = e.message?.lowercase(Locale.ROOT) ?: return false
			return msg.contains("http|400|") ||
				msg.contains("http|401|") ||
				msg.contains("http|403|") ||
				msg.contains("http|404|") ||
				msg.contains("http|410|") ||
				msg.contains("http 400") ||
				msg.contains("http 403") ||
				msg.contains("invalid image")
		}

		private fun isEndOfListError(e: java.io.IOException): Boolean {
			val msg = e.message?.lowercase(Locale.ROOT) ?: return false
			return msg.contains("0 items") ||
				msg.contains("0 titles") ||
				msg.contains("0 results") ||
				msg.contains("no results") ||
				msg.contains("empty") ||
				msg.contains("404") ||
				msg.contains("410")
		}

		private val dateFormats = ThreadLocal.withInitial {
			val utc = TimeZone.getTimeZone("UTC")
			listOf(
				"yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
				"yyyy-MM-dd'T'HH:mm:ssXXX",
				"yyyy-MM-dd'T'HH:mm:ss'Z'",
				"yyyy-MM-dd'T'HH:mm:ss",
				"yyyy-MM-dd HH:mm:ss",
				"yyyy-MM-dd",
				"yyyy/MM/dd",
				"MMM d, yyyy",
				"MMMM d, yyyy",
				"d MMM yyyy",
				"d MMMM yyyy",
				"dd/MM/yyyy",
				"MM/dd/yyyy",
				"dd.MM.yyyy",
			).map { pattern ->
				SimpleDateFormat(pattern, Locale.US).apply {
					timeZone = utc
					isLenient = true
				}
			}
		}

		private val relativeDateRegex = Regex(
			"""(\d+)\s*(s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days|w|wk|wks|week|weeks|mo|mon|month|months|y|yr|yrs|year|years)\b""",
			RegexOption.IGNORE_CASE,
		)

		private val chapterNoisePatterns = listOf(
			// Relative times ("2 hours ago", "3 days ago", "1 mo ago", "just now", "yesterday", "today")
			Regex("""(?i)(?:[\s|•·\-–—,/]+|^)(?:\d+\s*(?:s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days|w|wk|wks|week|weeks|mo|mon|month|months|y|yr|yrs|year|years)\s+ago|just\s+now|yesterday|today)(?:\b|$)"""),
			// ISO / numeric dates ("2026-12-12", "12/12/2026", "12.12.2026", "2026/12/12")
			Regex("""(?:[\s|•·\-–—,/]+|^)(?:\d{4}[-/.]\d{1,2}[-/.]\d{1,2}|\d{1,2}[-/.]\d{1,2}[-/.]\d{2,4})(?:\b|$)"""),
			// Month-name dates ("Dec 12, 2026", "December 12 2026", "12 Dec 2026", "Dec 12")
			Regex("""(?i)(?:[\s|•·\-–—,/]+|^)(?:(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s+\d{1,2}(?:st|nd|rd|th)?(?:,?\s+\d{2,4})?|\d{1,2}(?:st|nd|rd|th)?\s+(?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?(?:,?\s+\d{2,4})?)(?:\b|$)"""),
			// View / read / comment counters ("1.2K views", "345 views", "12,345 reads", "👁 123", "45 comments")
			Regex("""(?i)(?:[\s|•·\-–—,/]+|^)(?:[👁👀💬]\s*)?\d[\d,.]*\s*[kmb]?\s*(?:views?|reads?|comments?|likes?)\b"""),
			Regex("""(?:[\s|•·\-–—,/]+|^)[👁👀💬]\s*\d[\d,.]*\s*[kmb]?\b"""),
			// Trailing/leading badge tokens ("NEW", "HOT", "UP", "RAW", "FREE", "LOCKED")
			Regex("""(?i)(?:[\s|•·\-–—]+)(?:new|hot|up|raw|free|locked|vip)\s*$"""),
			Regex("""(?i)^(?:new|hot|up)\s+"""),
		)

		fun sanitizeChapterTitle(raw: String): String {
			val normalized = raw.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ')
				.replace(Regex("""\s+"""), " ")
				.trim()
			if (normalized.isEmpty()) return ""
			var cleaned = normalized
			for (pattern in chapterNoisePatterns) {
				cleaned = pattern.replace(cleaned, " ")
			}
			cleaned = cleaned
				.replace(Regex("""\s+"""), " ")
				.trim()
				.trimEnd('-', '–', '—', '|', '•', '·', ',', ':', '/')
				.trimStart('|', '•', '·', ',', '/')
				.trim()
			return cleaned.ifEmpty { normalized }
		}

		fun decodeUrl(url: String): String = url.trim().replace("&amp;", "&")

		private fun formatLanguageName(code: String): String {
			if (code.equals("all", ignoreCase = true) || code.isBlank()) return "All"
			val locale = Locale.forLanguageTag(code)
			val display = locale.getDisplayName(Locale.getDefault())
			return if (display.isNullOrBlank() || display.equals(code, ignoreCase = true)) {
				code.uppercase(Locale.ROOT)
			} else {
				display.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
			}
		}

		/**
		 * kuroha-sources scrapers typically return chapters newest-first (CMS/Mihon convention),
		 * whereas Kotatsu expects oldest-first (chapter 1 at index 0, latest last).
		 * When chapters belong to multiple branches (sub-sources/scanlators), normalize each branch independently.
		 */
		private fun normalizeChapterOrder(chapters: List<RustChapter>): List<RustChapter> {
			if (chapters.size <= 1) return chapters
			val hasBranches = chapters.any { !it.branch.isNullOrBlank() }
			if (!hasBranches) {
				return normalizeSingleBranchOrder(chapters)
			}
			val byBranch = LinkedHashMap<String?, MutableList<RustChapter>>()
			for (ch in chapters) {
				val key = ch.branch?.trim()?.takeIf { it.isNotEmpty() }
				byBranch.getOrPut(key) { ArrayList() }.add(ch)
			}
			val result = ArrayList<RustChapter>(chapters.size)
			for (group in byBranch.values) {
				result.addAll(normalizeSingleBranchOrder(group))
			}
			return result
		}

		private fun normalizeSingleBranchOrder(chapters: List<RustChapter>): List<RustChapter> {
			if (chapters.size <= 1) return chapters
			val firstNum = chapters.firstOrNull { it.number != null }?.number
			val lastNum = chapters.lastOrNull { it.number != null }?.number
			if (firstNum != null && lastNum != null && firstNum != lastNum) {
				return if (firstNum > lastNum) chapters.asReversed() else chapters
			}
			// No distinct chapter numbers: CMS scrapers default to newest-first
			return chapters.asReversed()
		}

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
			val trimmed = raw.trim()
			trimmed.toLongOrNull()?.let { n ->
				return if (n > 10_000_000_000L) n else n * 1000L
			}
			val lower = trimmed.lowercase(Locale.ROOT)
			val now = System.currentTimeMillis()
			when {
				lower == "just now" || lower == "now" || lower == "today" || lower == "new" -> return now
				lower == "yesterday" -> return now - 86_400_000L
			}
			if (lower.contains("ago") || lower.startsWith("a ") || lower.startsWith("an ")) {
				val m = relativeDateRegex.find(lower)
				if (m != null) {
					val amount = m.groupValues[1].toLongOrNull() ?: 1L
					val unitMs = when (m.groupValues[2].lowercase(Locale.ROOT)) {
						"s", "sec", "secs", "second", "seconds" -> 1_000L
						"m", "min", "mins", "minute", "minutes" -> 60_000L
						"h", "hr", "hrs", "hour", "hours" -> 3_600_000L
						"d", "day", "days" -> 86_400_000L
						"w", "wk", "wks", "week", "weeks" -> 7L * 86_400_000L
						"mo", "mon", "month", "months" -> 30L * 86_400_000L
						"y", "yr", "yrs", "year", "years" -> 365L * 86_400_000L
						else -> 0L
					}
					if (unitMs > 0L) return (now - amount * unitMs).coerceAtLeast(1L)
				}
			}
			val formats = dateFormats.get() ?: return 0L
			for (sdf in formats) {
				try {
					sdf.parse(trimmed)?.time?.let { return it }
				} catch (_: Throwable) {
				}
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
