package org.koitharu.kotatsu.core.parser.rust

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Headers
import org.koitharu.kotatsu.core.exceptions.CloudFlareProtectedException
import org.koitharu.kotatsu.parsers.exception.NotFoundException
import org.koitharu.kotatsu.parsers.exception.TooManyRequestExceptions
import org.koitharu.kotatsu.parsers.model.MangaSource
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

object KurohaRustBridge {

	private const val COOKIE_SYNC_TTL_MS = 10_000L

	private data class CookieSyncEntry(
		val syncedAtMs: Long,
		val fingerprint: Int,
	)

	private val cookieSyncCache = ConcurrentHashMap<String, CookieSyncEntry>()

	private val json = Json {
		ignoreUnknownKeys = true
		isLenient = true
		coerceInputValues = true
		encodeDefaults = true
	}

	@Volatile
	var isLoaded: Boolean = false
		private set

	@Volatile
	var loadError: String? = null
		private set

	init {
		try {
			System.loadLibrary("kuroha_sources")
			isLoaded = true
		} catch (e: UnsatisfiedLinkError) {
			isLoaded = false
			loadError = e.message ?: "Native library libkuroha_sources.so not found"
		}
	}

	private fun requireLoaded() {
		if (!isLoaded) {
			throw IOException("Kuroha Rust engine unavailable: ${loadError ?: "library not loaded"}")
		}
	}

	@JvmStatic
	private external fun nativeLoadSignedIndex(
		signedJson: String,
		publicKeyB64: String,
		timeoutSecs: Long,
	): String

	@JvmStatic
	private external fun nativeLoadSignedIndexFromFile(
		filePath: String,
		publicKeyB64: String,
		timeoutSecs: Long,
	): String

	@JvmStatic
	private external fun nativeClearIndex()

	@JvmStatic
	private external fun nativeInjectCookies(
		host: String,
		cookieHeader: String,
		userAgent: String,
	)

	@JvmStatic
	private external fun nativePopular(sourceId: String, page: Int): String

	@JvmStatic
	private external fun nativeSearch(
		sourceId: String,
		query: String,
		page: Int,
		filtersJson: String,
	): String

	@JvmStatic
	private external fun nativeDetails(sourceId: String, url: String): String

	@JvmStatic
	private external fun nativeChapters(sourceId: String, url: String): String

	@JvmStatic
	private external fun nativeDetailsAndChapters(sourceId: String, url: String): String

	@JvmStatic
	private external fun nativePages(sourceId: String, url: String): String

	@JvmStatic
	@Throws(IOException::class)
	private external fun nativeFetchImage(sourceId: String, pageJson: String): ByteArray

	@JvmStatic
	private external fun nativeResizeRgba(
		srcRgba: ByteArray,
		srcWidth: Int,
		srcHeight: Int,
		dstWidth: Int,
		dstHeight: Int,
		kernelId: Int,
		linearLight: Boolean,
	): ByteArray?
	@JvmStatic
	private external fun nativeJpegOpen(jpegBytes: ByteArray): Long

	@JvmStatic
	private external fun nativeJpegDimensions(handle: Long): IntArray?

	@JvmStatic
	private external fun nativeJpegCropResize(
		handle: Long,
		left: Int,
		top: Int,
		width: Int,
		height: Int,
		dstWidth: Int,
		dstHeight: Int,
		kernelId: Int,
		linearLight: Boolean,
	): ByteArray?

	@JvmStatic
	private external fun nativeJpegClose(handle: Long)

	@JvmStatic
	private external fun nativeDetectTrimBounds(
		rgba: ByteArray,
		width: Int,
		height: Int,
		tolerance: Int,
	): IntArray?

	@JvmStatic
	private external fun nativeParseNovelHtml(html: String): String?

	@JvmStatic
	private external fun nativeAnalyzeBubbles(
		rgba: ByteArray,
		width: Int,
		height: Int,
		rects: IntArray,
	): IntArray?

	fun analyzeBubbles(
		rgba: ByteArray,
		width: Int,
		height: Int,
		rects: IntArray,
	): IntArray? {
		if (!isLoaded || rects.isEmpty()) return null
		return runCatching {
			nativeAnalyzeBubbles(rgba, width, height, rects)
		}.getOrNull()
	}

	fun resizeRgba(
		srcRgba: ByteArray,
		srcWidth: Int,
		srcHeight: Int,
		dstWidth: Int,
		dstHeight: Int,
		kernelId: Int,
		linearLight: Boolean,
	): ByteArray? {
		if (!isLoaded) return null
		return runCatching {
			nativeResizeRgba(srcRgba, srcWidth, srcHeight, dstWidth, dstHeight, kernelId, linearLight)
		}.getOrNull()
	}

	fun jpegOpen(jpegBytes: ByteArray): Long {
		if (!isLoaded || jpegBytes.size < 4) return 0L
		return runCatching { nativeJpegOpen(jpegBytes) }.getOrDefault(0L)
	}

	fun jpegDimensions(handle: Long): IntArray? {
		if (!isLoaded || handle == 0L) return null
		return runCatching { nativeJpegDimensions(handle) }.getOrNull()
	}

	fun jpegCropResize(
		handle: Long,
		left: Int,
		top: Int,
		width: Int,
		height: Int,
		dstWidth: Int,
		dstHeight: Int,
		kernelId: Int,
		linearLight: Boolean,
	): ByteArray? {
		if (!isLoaded || handle == 0L) return null
		return runCatching {
			nativeJpegCropResize(handle, left, top, width, height, dstWidth, dstHeight, kernelId, linearLight)
		}.getOrNull()
	}

	fun jpegClose(handle: Long) {
		if (!isLoaded || handle == 0L) return
		runCatching { nativeJpegClose(handle) }
	}

	fun detectTrimBounds(
		rgba: ByteArray,
		width: Int,
		height: Int,
		tolerance: Int,
	): IntArray? {
		if (!isLoaded) return null
		return runCatching {
			nativeDetectTrimBounds(rgba, width, height, tolerance)
		}.getOrNull()
	}

	fun parseNovelHtml(html: String): String? {
		if (!isLoaded) return null
		return runCatching {
			nativeParseNovelHtml(html)
		}.getOrNull()
	}

	fun loadSignedIndex(
		signedJson: String,
		publicKeyB64: String,
		timeoutSecs: Long = 30L,
	): List<RustSourceSummary> {
		requireLoaded()
		val raw = nativeLoadSignedIndex(signedJson, publicKeyB64, timeoutSecs)
		return decodeEnvelope(raw, source = null, headers = Headers.EMPTY, fallbackUrl = "")
	}

	fun loadSignedIndexFromFile(
		filePath: String,
		publicKeyB64: String,
		timeoutSecs: Long = 30L,
	): List<RustSourceSummary> {
		requireLoaded()
		val raw = nativeLoadSignedIndexFromFile(filePath, publicKeyB64, timeoutSecs)
		return decodeEnvelope(raw, source = null, headers = Headers.EMPTY, fallbackUrl = "")
	}

	fun clearIndex() {
		cookieSyncCache.clear()
		if (isLoaded) {
			nativeClearIndex()
		}
	}

	fun needsCookieSync(host: String): Boolean {
		val key = host.lowercase()
		val entry = cookieSyncCache[key] ?: return true
		return (System.currentTimeMillis() - entry.syncedAtMs) >= COOKIE_SYNC_TTL_MS
	}

	fun markCookiesChecked(host: String) {
		val key = host.lowercase()
		val now = System.currentTimeMillis()
		val existing = cookieSyncCache[key]
		cookieSyncCache[key] = CookieSyncEntry(now, existing?.fingerprint ?: 0)
	}

	fun invalidateCookieSync(host: String) {
		if (host.isNotBlank()) {
			cookieSyncCache.remove(host.lowercase())
		}
	}

	fun injectCookies(host: String, cookieHeader: String, userAgent: String) {
		if (!isLoaded || host.isBlank() || cookieHeader.isBlank()) return
		val key = host.lowercase()
		val now = System.currentTimeMillis()
		val fp = (cookieHeader.hashCode() * 31) + userAgent.hashCode()
		val prev = cookieSyncCache[key]
		if (prev != null && prev.fingerprint == fp && (now - prev.syncedAtMs) < COOKIE_SYNC_TTL_MS) {
			return
		}
		nativeInjectCookies(host, cookieHeader, userAgent)
		cookieSyncCache[key] = CookieSyncEntry(now, fp)
	}

	fun popular(
		source: MangaSource,
		sourceId: String,
		page: Int,
		headers: Headers,
		fallbackUrl: String = "",
	): List<RustManga> {
		requireLoaded()
		val raw = nativePopular(sourceId, page.coerceAtLeast(1))
		return decodeEnvelope(raw, source, headers, fallbackUrl)
	}

	fun search(
		source: MangaSource,
		sourceId: String,
		query: String,
		page: Int,
		filters: RustSearchFilters,
		headers: Headers,
		fallbackUrl: String = "",
	): List<RustManga> {
		requireLoaded()
		val filtersJson = json.encodeToString(filters)
		val raw = nativeSearch(sourceId, query, page.coerceAtLeast(1), filtersJson)
		return decodeEnvelope(raw, source, headers, fallbackUrl)
	}

	fun details(
		source: MangaSource,
		sourceId: String,
		url: String,
		headers: Headers,
		fallbackUrl: String = url,
	): RustManga {
		requireLoaded()
		val raw = nativeDetails(sourceId, url)
		return decodeEnvelope(raw, source, headers, fallbackUrl)
	}

	fun chapters(
		source: MangaSource,
		sourceId: String,
		url: String,
		headers: Headers,
		fallbackUrl: String = url,
	): List<RustChapter> {
		requireLoaded()
		val raw = nativeChapters(sourceId, url)
		return decodeEnvelope(raw, source, headers, fallbackUrl)
	}

	fun detailsAndChapters(
		source: MangaSource,
		sourceId: String,
		url: String,
		headers: Headers,
		fallbackUrl: String = url,
	): RustDetailsAndChapters {
		requireLoaded()
		val raw = nativeDetailsAndChapters(sourceId, url)
		return decodeEnvelope(raw, source, headers, fallbackUrl)
	}

	fun pages(
		source: MangaSource,
		sourceId: String,
		url: String,
		headers: Headers,
		fallbackUrl: String = url,
	): List<RustPage> {
		requireLoaded()
		val raw = nativePages(sourceId, url)
		return decodeEnvelope(raw, source, headers, fallbackUrl)
	}

	fun fetchImage(
		source: MangaSource,
		sourceId: String,
		page: RustPage,
		headers: Headers,
		fallbackUrl: String = "",
	): ByteArray {
		requireLoaded()
		val pageJson = json.encodeToString(page)
		return try {
			nativeFetchImage(sourceId, pageJson)
		} catch (e: IOException) {
			val msg = e.message.orEmpty()
			if (msg.startsWith("CLOUDFLARE|")) {
				val parts = msg.split('|', limit = 3)
				val url = resolveChallengeUrl(parts.getOrNull(1), fallbackUrl.ifEmpty { page.referer.orEmpty() }.ifEmpty { page.imageUrl })
				url.removePrefix("https://").removePrefix("http://").substringBefore('/').let {
					invalidateCookieSync(it)
				}
				throw CloudFlareProtectedException(url, source, headers)
			}
			if (msg.startsWith("HTTP|")) {
				val parts = msg.split('|', limit = 4)
				val status = parts.getOrNull(1)?.toIntOrNull() ?: 500
				val url = parts.getOrNull(2).orEmpty().ifEmpty { page.imageUrl }
				if (status == 404 || status == 410) {
					throw NotFoundException("HTTP $status", url)
				}
				if (status == 429) {
					throw TooManyRequestExceptions(url, 5000L)
				}
			}
			throw e
		}
	}

	private fun resolveChallengeUrl(envUrl: String?, fallbackUrl: String): String {
		val candidate = envUrl?.trim().orEmpty()
		val fallback = fallbackUrl.trim()
		if (candidate.isEmpty()) return fallback
		if (fallback.isEmpty() || (!fallback.startsWith("http://") && !fallback.startsWith("https://"))) {
			return candidate
		}
		val lower = candidate.lowercase()
		val host = lower.removePrefix("https://").removePrefix("http://").substringBefore('/')
		val path = lower.substringAfter(host, "")
		val isNonBrowsable =
			host.startsWith("api.") ||
				host.startsWith("cdn.") ||
				host.startsWith("img.") ||
				host.startsWith("static.") ||
				host.startsWith("media.") ||
				path.contains("/api/") ||
				path.endsWith("/api") ||
				path.contains("/wp-json/") ||
				path.contains("/wp-admin/") ||
				path.contains("admin-ajax.php") ||
				path.contains("/graphql") ||
				path.contains("/ajax/") ||
				path.endsWith(".json") ||
				path.endsWith(".xml") ||
				path.endsWith(".jpg") ||
				path.endsWith(".jpeg") ||
				path.endsWith(".png") ||
				path.endsWith(".webp") ||
				path.endsWith(".avif") ||
				path.endsWith(".gif")
		return if (isNonBrowsable) fallback else candidate
	}

	private inline fun <reified T> decodeEnvelope(
		raw: String,
		source: MangaSource?,
		headers: Headers,
		fallbackUrl: String,
	): T {
		val env = json.decodeFromString<RustEnvelope<T>>(raw)
		if (env.ok && env.data != null) {
			return env.data
		}
		val errMsg = env.error ?: "Unknown Rust engine error"
		val errUrl = env.url.orEmpty().ifEmpty { fallbackUrl }
		if (source != null && (env.cloudflare || env.category == "cloudflare_blocked")) {
			val challengeUrl = resolveChallengeUrl(env.url, fallbackUrl)
			challengeUrl.removePrefix("https://").removePrefix("http://").substringBefore('/').let {
				invalidateCookieSync(it)
			}
			throw CloudFlareProtectedException(challengeUrl, source, headers)
		}
		if (env.status == 404 || env.status == 410) {
			throw NotFoundException(errMsg, errUrl)
		}
		if (env.status == 429) {
			throw TooManyRequestExceptions(errUrl, 5000L)
		}
		throw IOException(errMsg)
	}
}

@Serializable
data class RustDetailsAndChapters(
	val details: RustManga? = null,
	val chapters: List<RustChapter> = emptyList(),
)

@Serializable
private data class RustEnvelope<T>(
	val ok: Boolean = false,
	val data: T? = null,
	val error: String? = null,
	val category: String? = null,
	val status: Int? = null,
	val url: String? = null,
	val cloudflare: Boolean = false,
)

@Serializable
data class RustSourceSummary(
	val id: String,
	val name: String,
	val lang: String = "en",
	@SerialName("base_url") val baseUrl: String = "",
	val nsfw: Boolean = false,
	@SerialName("content_rating") val contentRating: String? = null,
	@SerialName("requires_webview") val requiresWebview: Boolean = false,
	val engine: String? = null,
	val headers: Map<String, String> = emptyMap(),
	@SerialName("icon_url") val iconUrl: String? = null,
)

@Serializable
data class RustManga(
	val id: String = "",
	val title: String = "",
	val url: String = "",
	@SerialName("cover_url") val coverUrl: String? = null,
	val author: String? = null,
	val description: String? = null,
	val genres: List<String> = emptyList(),
	val status: String? = null,
)

@Serializable
data class RustChapter(
	val id: String = "",
	val name: String = "",
	val url: String = "",
	val number: Float? = null,
	@SerialName("date_upload") val dateUpload: String? = null,
	val scanlator: String? = null,
	val branch: String? = null,
)

@Serializable
data class RustPage(
	val index: Int = 0,
	@SerialName("image_url") val imageUrl: String,
	val referer: String? = null,
	val headers: Map<String, String> = emptyMap(),
)

@Serializable
data class RustSearchFilters(
	val genres: List<String> = emptyList(),
	val status: String? = null,
	val sort: String? = null,
)
