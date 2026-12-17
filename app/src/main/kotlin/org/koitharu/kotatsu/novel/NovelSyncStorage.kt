package org.koitharu.kotatsu.novel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.sync.data.model.RNovelBookmark
import org.koitharu.kotatsu.sync.data.model.RNovelHighlight
import org.koitharu.kotatsu.sync.data.model.RNovelReaderPrefs
import java.io.File

/**
 * Pure-JSON storage bridge for syncing novel reader data (`filesDir/novel_addon_data/`).
 * Works identically whether the optional novel addon APK is installed, disabled, or uninstalled.
 */
object NovelSyncStorage {

	private const val DIR_NAME = "novel_addon_data"
	private const val PREFS_FILE = "reader_prefs.json"
	private const val BOOKMARKS_FILE = "novel_bookmarks.json"
	private const val HIGHLIGHTS_FILE = "novel_highlights.json"

	private val lock = Any()

	private fun dataDir(context: Context): File = File(context.filesDir, DIR_NAME)

	/** Lightweight change fingerprint for the sync engine; changes whenever local novel JSON files change. */
	fun fingerprint(context: Context): String {
		val dir = dataDir(context)
		if (!dir.isDirectory) return "0:0:0"
		fun stamp(name: String): String {
			val f = File(dir, name)
			return if (f.isFile) "${f.length()}.${f.lastModified()}" else "0"
		}
		return "${stamp(PREFS_FILE)}:${stamp(BOOKMARKS_FILE)}:${stamp(HIGHLIGHTS_FILE)}"
	}

	fun readBookmarks(context: Context): List<RNovelBookmark> = synchronized(lock) {
		val file = File(dataDir(context), BOOKMARKS_FILE)
		if (!file.isFile) return emptyList()
		runCatching {
			val arr = JSONArray(file.readText())
			buildList {
				for (i in 0 until arr.length()) {
					val o = arr.optJSONObject(i) ?: continue
					val id = o.optString("id").ifBlank { continue }
					add(
						RNovelBookmark(
							id = id,
							bookTitle = o.optString("bookTitle"),
							chapterIndex = o.optInt("chapterIndex"),
							chapterTitle = o.optString("chapterTitle"),
							blockIndex = o.optInt("blockIndex"),
							excerpt = o.optString("excerpt"),
							createdAt = o.optLong("createdAt"),
						),
					)
				}
			}.sortedBy { it.id }
		}.getOrDefault(emptyList())
	}

	fun mergeBookmarks(context: Context, incoming: List<RNovelBookmark>) {
		if (incoming.isEmpty()) return
		synchronized(lock) {
			val dir = dataDir(context).apply { mkdirs() }
			val byId = LinkedHashMap<String, RNovelBookmark>()
			for (existing in readBookmarks(context)) {
				byId[existing.id] = existing
			}
			for (item in incoming) {
				val prev = byId[item.id]
				if (prev == null || item.createdAt > prev.createdAt) {
					byId[item.id] = item
				}
			}
			val out = JSONArray()
			byId.values.sortedByDescending { it.createdAt }.forEach { b ->
				out.put(
					JSONObject().apply {
						put("id", b.id)
						put("bookTitle", b.bookTitle)
						put("chapterIndex", b.chapterIndex)
						put("chapterTitle", b.chapterTitle)
						put("blockIndex", b.blockIndex)
						put("excerpt", b.excerpt)
						put("createdAt", b.createdAt)
					},
				)
			}
			File(dir, BOOKMARKS_FILE).writeText(out.toString())
		}
	}

	fun readHighlights(context: Context): List<RNovelHighlight> = synchronized(lock) {
		val file = File(dataDir(context), HIGHLIGHTS_FILE)
		if (!file.isFile) return emptyList()
		runCatching {
			val arr = JSONArray(file.readText())
			buildList {
				for (i in 0 until arr.length()) {
					val o = arr.optJSONObject(i) ?: continue
					val id = o.optString("id").ifBlank { continue }
					add(
						RNovelHighlight(
							id = id,
							bookTitle = o.optString("bookTitle"),
							chapterIndex = o.optInt("chapterIndex"),
							chapterTitle = o.optString("chapterTitle"),
							blockIndex = o.optInt("blockIndex"),
							excerpt = o.optString("excerpt"),
							note = o.optString("note").ifBlank { null },
							colorKey = o.optString("colorKey").ifBlank { null },
							createdAt = o.optLong("createdAt"),
						),
					)
				}
			}.sortedBy { it.id }
		}.getOrDefault(emptyList())
	}

	fun mergeHighlights(context: Context, incoming: List<RNovelHighlight>) {
		if (incoming.isEmpty()) return
		synchronized(lock) {
			val dir = dataDir(context).apply { mkdirs() }
			val byId = LinkedHashMap<String, RNovelHighlight>()
			for (existing in readHighlights(context)) {
				byId[existing.id] = existing
			}
			for (item in incoming) {
				val prev = byId[item.id]
				if (prev == null || item.createdAt > prev.createdAt) {
					byId[item.id] = item
				}
			}
			val out = JSONArray()
			byId.values.sortedByDescending { it.createdAt }.forEach { h ->
				out.put(
					JSONObject().apply {
						put("id", h.id)
						put("bookTitle", h.bookTitle)
						put("chapterIndex", h.chapterIndex)
						put("chapterTitle", h.chapterTitle)
						put("blockIndex", h.blockIndex)
						put("excerpt", h.excerpt)
						if (!h.note.isNullOrBlank()) put("note", h.note)
						if (!h.colorKey.isNullOrBlank()) put("colorKey", h.colorKey)
						put("createdAt", h.createdAt)
					},
				)
			}
			File(dir, HIGHLIGHTS_FILE).writeText(out.toString())
		}
	}

	fun readReaderPrefs(context: Context): RNovelReaderPrefs? = synchronized(lock) {
		val file = File(dataDir(context), PREFS_FILE)
		if (!file.isFile) return null
		runCatching {
			val obj = JSONObject(file.readText())
			val justifyFallback = obj.optBoolean("justify", false)
			val textAlign = obj.optString("textAlign", "").ifBlank { if (justifyFallback) "justify" else "left" }
			val updatedAt = obj.optLong("updatedAt", 0L).takeIf { it > 0L } ?: file.lastModified()
			RNovelReaderPrefs(
				fontSizeSp = obj.optDouble("fontSizeSp", 18.0).toFloat().coerceIn(12f, 34f),
				lineHeightMultiplier = obj.optDouble("lineHeightMultiplier", 1.65).toFloat().coerceIn(1.1f, 2.4f),
				paragraphSpacingDp = obj.optDouble("paragraphSpacingDp", 14.0).toFloat().coerceIn(0f, 36f),
				horizontalPaddingDp = obj.optDouble("horizontalPaddingDp", 20.0).toFloat().coerceIn(8f, 56f),
				verticalPaddingDp = obj.optDouble("verticalPaddingDp", 24.0).toFloat().coerceIn(12f, 96f),
				paragraphIndentDp = obj.optDouble("paragraphIndentDp", 0.0).toFloat().coerceIn(0f, 32f),
				fontFamily = obj.optString("fontFamily", "serif"),
				theme = obj.optString("theme", "system"),
				customBgArgb = obj.optInt("customBgArgb", 0xFF141218.toInt()),
				customTextArgb = obj.optInt("customTextArgb", 0xFFE6E0E9.toInt()),
				textAlign = textAlign,
				isRtl = obj.optBoolean("isRtl", false),
				bionicReading = obj.optBoolean("bionicReading", false),
				pagedMode = obj.optBoolean("pagedMode", false),
				pagedTapGestures = obj.optBoolean("pagedTapGestures", true),
				chapterDivider = obj.optBoolean("chapterDivider", true),
				keepScreenOn = obj.optBoolean("keepScreenOn", true),
				volumeKeyNav = obj.optBoolean("volumeKeyNav", false),
				showInfoBar = obj.optBoolean("showInfoBar", true),
				autoScrollSpeed = obj.optDouble("autoScrollSpeed", 3.0).toFloat().coerceIn(1f, 10f),
				ttsSpeed = obj.optDouble("ttsSpeed", 1.0).toFloat().coerceIn(0.5f, 3.0f),
				ttsPitch = obj.optDouble("ttsPitch", 1.0).toFloat().coerceIn(0.5f, 2.0f),
				ttsLanguageTag = obj.optString("ttsLanguageTag", "").ifBlank { null },
				ttsVoiceName = obj.optString("ttsVoiceName", "").ifBlank { null },
				bottomBarControls = obj.optString("bottomBarControls", "").ifBlank { null },
				updatedAt = updatedAt,
			)
		}.getOrNull()
	}

	/** Writes synced reader prefs while preserving device-local `customFontPath`. */
	fun writeReaderPrefs(context: Context, prefs: RNovelReaderPrefs) {
		synchronized(lock) {
			val dir = dataDir(context).apply { mkdirs() }
			val file = File(dir, PREFS_FILE)
			val existingCustomFont = if (file.isFile) {
				runCatching { JSONObject(file.readText()).optString("customFontPath", "") }.getOrDefault("")
			} else {
				""
			}
			val obj = JSONObject().apply {
				put("fontSizeSp", prefs.fontSizeSp.coerceIn(12f, 34f).toDouble())
				put("lineHeightMultiplier", prefs.lineHeightMultiplier.coerceIn(1.1f, 2.4f).toDouble())
				put("paragraphSpacingDp", prefs.paragraphSpacingDp.coerceIn(0f, 36f).toDouble())
				put("horizontalPaddingDp", prefs.horizontalPaddingDp.coerceIn(8f, 56f).toDouble())
				put("verticalPaddingDp", prefs.verticalPaddingDp.coerceIn(12f, 96f).toDouble())
				put("paragraphIndentDp", prefs.paragraphIndentDp.coerceIn(0f, 32f).toDouble())
				put("fontFamily", prefs.fontFamily)
				put("customFontPath", existingCustomFont)
				put("theme", prefs.theme)
				put("customBgArgb", prefs.customBgArgb)
				put("customTextArgb", prefs.customTextArgb)
				put("textAlign", prefs.textAlign)
				put("justify", prefs.textAlign == "justify")
				put("isRtl", prefs.isRtl)
				put("bionicReading", prefs.bionicReading)
				put("pagedMode", prefs.pagedMode)
				put("pagedTapGestures", prefs.pagedTapGestures)
				put("chapterDivider", prefs.chapterDivider)
				put("keepScreenOn", prefs.keepScreenOn)
				put("volumeKeyNav", prefs.volumeKeyNav)
				put("showInfoBar", prefs.showInfoBar)
				put("autoScrollSpeed", prefs.autoScrollSpeed.coerceIn(1f, 10f).toDouble())
				put("ttsSpeed", prefs.ttsSpeed.coerceIn(0.5f, 3.0f).toDouble())
				put("ttsPitch", prefs.ttsPitch.coerceIn(0.5f, 2.0f).toDouble())
				put("ttsLanguageTag", prefs.ttsLanguageTag ?: "")
				put("ttsVoiceName", prefs.ttsVoiceName ?: "")
				if (!prefs.bottomBarControls.isNullOrBlank()) {
					put("bottomBarControls", prefs.bottomBarControls)
				}
				put("updatedAt", prefs.updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis())
			}
			file.writeText(obj.toString())
		}
	}
}
