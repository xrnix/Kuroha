package org.koitharu.kotatsu.core.parser.rust

import android.content.Context
import android.util.Log
import okhttp3.HttpUrl
import org.json.JSONObject
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import org.koitharu.kotatsu.parsers.MangaParser
import org.koitharu.kotatsu.parsers.ParsersApi
import org.koitharu.kotatsu.parsers.ParsersBundle
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.ParserMangaSource
import java.net.URI

class RustParsersBundle private constructor(
	private val rustSources: List<RustParserMangaSource>,
	private val rustById: Map<String, RustParserMangaSource>,
	private val rustByHost: Map<String, RustParserMangaSource>,
	val legacyAliases: Map<String, String>,
	private val legacyBundle: ParsersBundle,
) : ParsersBundle {

	override val apiVersion: Int
		get() = ParsersApi.VERSION

	override val version: Long
		get() = 1L

	override val revision: String
		get() = "rust-1.0.0"

	override val sources: List<ParserMangaSource>
		get() = rustSources

	override fun findSource(name: String): ParserMangaSource? {
		rustById[name]?.let { return it }
		legacyAliases[name]?.let { mappedId ->
			rustById[mappedId]?.let { return it }
		}
		// Seamless fallback for unmapped legacy Kotatsu sources still present in saved Library/History
		return legacyBundle.findSource(name)
	}

	fun resolveCanonicalRustId(name: String): String? {
		if (rustById.containsKey(name)) return name
		return legacyAliases[name]?.takeIf { rustById.containsKey(it) }
	}

	override fun newParser(source: ParserMangaSource, context: MangaLoaderContext): MangaParser {
		return when (source) {
			is RustParserMangaSource -> RustMangaParser(source, context)
			else -> legacyBundle.newParser(source, context)
		}
	}

	override suspend fun resolveLink(context: MangaLoaderContext, url: HttpUrl): Manga? {
		val host = url.host.lowercase().removePrefix("www.")
		val rustSource = rustByHost[host]
		if (rustSource != null) {
			val parser = RustMangaParser(rustSource, context)
			val stub = Manga(
				id = RustMangaParser.stableId(rustSource.name, url.toString()),
				title = "",
				altTitles = emptySet(),
				url = url.toString(),
				publicUrl = url.toString(),
				rating = -1f,
				contentRating = null,
				coverUrl = null,
				tags = emptySet(),
				state = null,
				authors = emptySet(),
				largeCoverUrl = null,
				description = null,
				chapters = null,
				source = rustSource,
			)
			return runCatching { parser.getDetails(stub) }.getOrNull()
		}
		return legacyBundle.resolveLink(context, url)
	}

	companion object {
		private const val TAG = "RustParsersBundle"
		private const val ALIASES_ASSET = "kotatsu_to_rust_aliases.json"

		fun loadOrNull(context: Context, legacyBundle: ParsersBundle): RustParsersBundle? {
			if (!RustSourcesBridge.isNativeLoaded) {
				Log.w(TAG, "Native Rust library not loaded; keeping built-in parsers bundle")
				return null
			}
			val entries = RustSourcesBridge.initCatalogFromAssets(context)
			if (entries.isEmpty()) {
				Log.w(TAG, "Rust catalog empty; keeping built-in parsers bundle")
				return null
			}
			val sources = ArrayList<RustParserMangaSource>(entries.size)
			val byId = HashMap<String, RustParserMangaSource>(entries.size * 2)
			val byHost = HashMap<String, RustParserMangaSource>(entries.size * 2)
			for (entry in entries) {
				if (entry.id.isBlank()) continue
				val src = RustParserMangaSource(entry)
				sources.add(src)
				byId[src.name] = src
				val host = runCatching { URI(entry.baseUrl).host?.lowercase()?.removePrefix("www.") }.getOrNull()
				if (!host.isNullOrBlank() && !byHost.containsKey(host)) {
					byHost[host] = src
				}
			}
			val aliases = loadAliases(context)
			Log.i(TAG, "Loaded ${sources.size} Rust sources with ${aliases.size} Kotatsu aliases")
			return RustParsersBundle(
				rustSources = sources,
				rustById = byId,
				rustByHost = byHost,
				legacyAliases = aliases,
				legacyBundle = legacyBundle,
			)
		}

		private fun loadAliases(context: Context): Map<String, String> {
			return runCatching {
				val raw = context.assets.open(ALIASES_ASSET).bufferedReader().use { it.readText() }
				val obj = JSONObject(raw)
				val map = HashMap<String, String>(obj.length() * 2)
				val keys = obj.keys()
				while (keys.hasNext()) {
					val k = keys.next()
					val v = obj.optString(k, "")
					if (v.isNotBlank()) map[k] = v
				}
				map
			}.getOrElse {
				Log.w(TAG, "Could not load $ALIASES_ASSET: ${it.message}")
				emptyMap()
			}
		}
	}
}
