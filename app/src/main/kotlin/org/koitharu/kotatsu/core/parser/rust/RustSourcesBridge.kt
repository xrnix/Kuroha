package org.koitharu.kotatsu.core.parser.rust

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.zip.GZIPInputStream

data class RustCatalogEntry(
	val id: String,
	val name: String,
	val lang: String,
	val baseUrl: String,
	val nsfw: Boolean,
	val headers: Map<String, String>,
)

data class RustMangaDto(
	val id: String,
	val title: String,
	val url: String,
	val coverUrl: String?,
	val description: String?,
	val author: String?,
	val artist: String?,
	val status: String?,
	val genres: List<String>,
)

data class RustChapterDto(
	val id: String,
	val title: String,
	val url: String,
	val number: Float?,
	val volume: Int?,
	val scanlator: String?,
	val publishedAt: Long?,
)

data class RustPageDto(
	val index: Int,
	val imageUrl: String,
	val referer: String?,
	val headers: Map<String, String>,
)

class RustCloudflareException(
	val url: String,
	message: String,
) : IOException(message)

class RustParserException(
	val category: String,
	message: String,
) : IOException(message)

object RustSourcesBridge {

	private const val TAG = "RustSourcesBridge"
	private const val CATALOG_ASSET = "kuroha_sources_catalog.json.gz"

	@Volatile
	var isNativeLoaded: Boolean = false
		private set

	init {
		isNativeLoaded = try {
			runCatching { System.loadLibrary("c++_shared") }
			System.loadLibrary("kuroha_sources_jni")
			true
		} catch (e: UnsatisfiedLinkError) {
			Log.w(TAG, "Native libkuroha_sources_jni.so not available in this build: ${e.message}")
			false
		}
	}

	@JvmStatic
	private external fun nativeInitCatalog(catalogJsonBytes: ByteArray): String

	@JvmStatic
	private external fun nativeSetClearance(host: String, cookieHeader: String, userAgent: String)

	@JvmStatic
	private external fun nativePopular(sourceId: String, page: Int): String

	@JvmStatic
	private external fun nativeSearch(sourceId: String, query: String, page: Int, filtersJson: String): String

	@JvmStatic
	private external fun nativeDetails(sourceId: String, url: String): String

	@JvmStatic
	private external fun nativeChapters(sourceId: String, url: String): String

	@JvmStatic
	private external fun nativePages(sourceId: String, url: String): String

	fun initCatalogFromAssets(context: Context): List<RustCatalogEntry> {
		if (!isNativeLoaded) return emptyList()
		val jsonBytes = try {
			context.assets.open(CATALOG_ASSET).use { raw ->
				GZIPInputStream(raw).use { it.readBytes() }
			}
		} catch (e: Exception) {
			Log.e(TAG, "Failed to read $CATALOG_ASSET", e)
			return emptyList()
		}
		val resp = nativeInitCatalog(jsonBytes)
		val data = unwrapArray(resp, "")
		val result = ArrayList<RustCatalogEntry>(data.length())
		for (i in 0 until data.length()) {
			val obj = data.optJSONObject(i) ?: continue
			val headersMap = HashMap<String, String>()
			val hObj = obj.optJSONObject("headers")
			if (hObj != null) {
				val keys = hObj.keys()
				while (keys.hasNext()) {
					val k = keys.next()
					headersMap[k] = hObj.optString(k, "")
				}
			}
			result.add(
				RustCatalogEntry(
					id = obj.optString("id"),
					name = obj.optString("name"),
					lang = obj.optString("lang", "en"),
					baseUrl = obj.optString("base_url"),
					nsfw = obj.optBoolean("nsfw", false),
					headers = headersMap,
				),
			)
		}
		return result
	}

	fun setClearance(host: String, cookieHeader: String, userAgent: String) {
		if (!isNativeLoaded) return
		if (host.isBlank() || cookieHeader.isBlank()) return
		runCatching { nativeSetClearance(host, cookieHeader, userAgent) }
	}

	fun popular(sourceId: String, page: Int, fallbackUrl: String): List<RustMangaDto> {
		val resp = nativePopular(sourceId, page.coerceAtLeast(1))
		return parseMangaList(unwrapArray(resp, fallbackUrl))
	}

	fun search(
		sourceId: String,
		query: String,
		page: Int,
		filtersJson: String,
		fallbackUrl: String,
	): List<RustMangaDto> {
		val resp = nativeSearch(sourceId, query, page.coerceAtLeast(1), filtersJson)
		return parseMangaList(unwrapArray(resp, fallbackUrl))
	}

	fun details(sourceId: String, url: String): RustMangaDto {
		val resp = nativeDetails(sourceId, url)
		return parseManga(unwrapObject(resp, url))
	}

	fun chapters(sourceId: String, url: String): List<RustChapterDto> {
		val resp = nativeChapters(sourceId, url)
		val arr = unwrapArray(resp, url)
		val list = ArrayList<RustChapterDto>(arr.length())
		for (i in 0 until arr.length()) {
			val obj = arr.optJSONObject(i) ?: continue
			list.add(
				RustChapterDto(
					id = obj.optString("id"),
					title = obj.optString("title"),
					url = obj.optString("url"),
					number = if (obj.isNull("number")) null else obj.optDouble("number", Double.NaN).takeIf { !it.isNaN() }?.toFloat(),
					volume = if (obj.isNull("volume")) null else obj.optInt("volume"),
					scanlator = obj.optString("scanlator", "").ifBlank { null },
					publishedAt = if (obj.isNull("published_at")) null else obj.optLong("published_at", 0L).takeIf { it > 0L },
				),
			)
		}
		return list
	}

	fun pages(sourceId: String, url: String): List<RustPageDto> {
		val resp = nativePages(sourceId, url)
		val arr = unwrapArray(resp, url)
		val list = ArrayList<RustPageDto>(arr.length())
		for (i in 0 until arr.length()) {
			val obj = arr.optJSONObject(i) ?: continue
			val headersMap = HashMap<String, String>()
			val hObj = obj.optJSONObject("headers")
			if (hObj != null) {
				val keys = hObj.keys()
				while (keys.hasNext()) {
					val k = keys.next()
					headersMap[k] = hObj.optString(k, "")
				}
			}
			list.add(
				RustPageDto(
					index = obj.optInt("index", i),
					imageUrl = obj.optString("image_url"),
					referer = obj.optString("referer", "").ifBlank { null },
					headers = headersMap,
				),
			)
		}
		return list
	}

	private fun unwrapEnvelope(rawJson: String, fallbackUrl: String): JSONObject {
		val env = JSONObject(rawJson)
		if (env.optBoolean("ok", false)) {
			return env
		}
		val category = env.optString("category", "network_or_server")
		val message = env.optString("error", "Rust parser error")
		val url = env.optString("url", "").ifBlank { fallbackUrl }
		if (category == "cloudflare_blocked") {
			throw RustCloudflareException(url, message)
		}
		throw RustParserException(category, message)
	}

	private fun unwrapArray(rawJson: String, fallbackUrl: String): JSONArray {
		val env = unwrapEnvelope(rawJson, fallbackUrl)
		return env.optJSONArray("data") ?: JSONArray()
	}

	private fun unwrapObject(rawJson: String, fallbackUrl: String): JSONObject {
		val env = unwrapEnvelope(rawJson, fallbackUrl)
		return env.optJSONObject("data") ?: JSONObject()
	}

	private fun parseMangaList(arr: JSONArray): List<RustMangaDto> {
		val list = ArrayList<RustMangaDto>(arr.length())
		for (i in 0 until arr.length()) {
			val obj = arr.optJSONObject(i) ?: continue
			list.add(parseManga(obj))
		}
		return list
	}

	private fun parseManga(obj: JSONObject): RustMangaDto {
		val genres = ArrayList<String>()
		val gArr = obj.optJSONArray("genres")
		if (gArr != null) {
			for (i in 0 until gArr.length()) {
				val g = gArr.optString(i, "").trim()
				if (g.isNotEmpty()) genres.add(g)
			}
		}
		return RustMangaDto(
			id = obj.optString("id"),
			title = obj.optString("title"),
			url = obj.optString("url"),
			coverUrl = obj.optString("cover_url", "").ifBlank { null },
			description = obj.optString("description", "").ifBlank { null },
			author = obj.optString("author", "").ifBlank { null },
			artist = obj.optString("artist", "").ifBlank { null },
			status = obj.optString("status", "").ifBlank { null },
			genres = genres,
		)
	}
}
