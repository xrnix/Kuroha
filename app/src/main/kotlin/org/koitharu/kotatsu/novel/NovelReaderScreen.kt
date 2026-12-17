package org.koitharu.kotatsu.novel

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Typeface
import android.os.BatteryManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.WindowManager
import android.widget.Toast
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.sheet.SheetAction
import org.koitharu.kotatsu.core.ui.sheet.SheetActionGrid
import org.koitharu.kotatsu.core.ui.sheet.SheetContentPadding
import org.koitharu.kotatsu.core.ui.sheet.SheetRows
import org.koitharu.kotatsu.novel.addon.NovelChapterItem
import org.koitharu.kotatsu.novel.addon.NovelReaderCallbacks
import org.koitharu.kotatsu.novel.addon.NovelReaderState
import org.koitharu.kotatsu.settings.SettingsActivity
import org.koitharu.kotatsu.settings.addons.NovelSettingsFragment
import org.koitharu.kotatsu.settings.compose.InlineSliderSettingsRow
import org.koitharu.kotatsu.settings.compose.LocalSettingsItemColor
import org.koitharu.kotatsu.settings.compose.NavigationSettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import java.io.File
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private const val PREFS_FILE = "reader_prefs.json"
private const val BOOKMARKS_FILE = "novel_bookmarks.json"
private const val HIGHLIGHTS_FILE = "novel_highlights.json"

private data class NovelPrefs(
	val fontSizeSp: Float = 18f,
	val lineHeightMultiplier: Float = 1.65f,
	val paragraphSpacingDp: Float = 14f,
	val horizontalPaddingDp: Float = 20f,
	val verticalPaddingDp: Float = 24f,
	val paragraphIndentDp: Float = 0f,
	val fontFamily: String = "serif",
	val customFontPath: String? = null,
	val theme: String = "system",
	val customBgArgb: Int = 0xFF141218.toInt(),
	val customTextArgb: Int = 0xFFE6E0E9.toInt(),
	val textAlign: String = "left",
	val isRtl: Boolean = false,
	val bionicReading: Boolean = false,
	val pagedMode: Boolean = false,
	val pagedTapGestures: Boolean = true,
	val chapterDivider: Boolean = true,
	val keepScreenOn: Boolean = true,
	val volumeKeyNav: Boolean = false,
	val showInfoBar: Boolean = true,
	val autoScrollSpeed: Float = 3f,
	val ttsSpeed: Float = 1.0f,
	val ttsPitch: Float = 1.0f,
	val ttsLanguageTag: String? = null,
	val ttsVoiceName: String? = null,
	val bottomBarLayout: List<Pair<NovelBarControl, Boolean>> = NovelBarControl.DEFAULT_LAYOUT,
)

internal data class TtsVoiceOption(
	val name: String,
	val localeTag: String,
	val languageLabel: String,
	val displayLabel: String,
	val isNetwork: Boolean,
	val quality: Int,
)

private data class NovelBookmark(
	val id: String,
	val bookTitle: String,
	val chapterIndex: Int,
	val chapterTitle: String,
	val blockIndex: Int,
	val excerpt: String,
	val createdAt: Long,
)

private data class NovelHighlight(
	val id: String,
	val bookTitle: String,
	val chapterIndex: Int,
	val chapterTitle: String,
	val blockIndex: Int,
	val excerpt: String,
	val createdAt: Long,
)

private data class NovelThemePalette(
	val id: String,
	val label: String,
	val bg: Color,
	val text: Color,
	val secondary: Color,
	val isDark: Boolean,
)

private val PRESET_THEMES = listOf(
	NovelThemePalette("system", "App", Color.Unspecified, Color.Unspecified, Color.Unspecified, true),
	NovelThemePalette("light", "Paper", Color(0xFFFAF8F5), Color(0xFF1C1B1F), Color(0xFF5F5B63), false),
	NovelThemePalette("sepia", "Sepia", Color(0xFFF4ECD8), Color(0xFF3E2F1C), Color(0xFF7B6345), false),
	NovelThemePalette("warm", "Dusk", Color(0xFF211C18), Color(0xFFE9DFD3), Color(0xFFA99888), true),
	NovelThemePalette("dark", "Night", Color(0xFF141218), Color(0xFFE6E0E9), Color(0xFFA098A8), true),
	NovelThemePalette("oled", "OLED", Color(0xFF000000), Color(0xFFE4E4E8), Color(0xFF8E8E96), true),
	NovelThemePalette("custom", "Custom", Color(0xFF141218), Color(0xFFE6E0E9), Color(0xFFA098A8), true),
)

private val CUSTOM_BG_SWATCHES = listOf(
	0xFF000000.toInt(),
	0xFF121212.toInt(),
	0xFF1A1C23.toInt(),
	0xFF211C18.toInt(),
	0xFF16211D.toInt(),
	0xFFF4ECD8.toInt(),
	0xFFFAF8F5.toInt(),
	0xFFFFFFFF.toInt(),
)

private val CUSTOM_TEXT_SWATCHES = listOf(
	0xFFE6E0E9.toInt(),
	0xFFFFFFFF.toInt(),
	0xFFE9DFD3.toInt(),
	0xFFC8E6C9.toInt(),
	0xFFBBDEFB.toInt(),
	0xFF3E2F1C.toInt(),
	0xFF1C1B1F.toInt(),
	0xFF000000.toInt(),
)

private fun loadNovelPrefs(dir: File): NovelPrefs {
	val file = File(dir, PREFS_FILE)
	if (!file.isFile) return NovelPrefs()
	return runCatching {
		val obj = JSONObject(file.readText())
		val justifyFallback = obj.optBoolean("justify", false)
		val textAlign = obj.optString("textAlign", "").ifBlank { if (justifyFallback) "justify" else "left" }
		NovelPrefs(
			fontSizeSp = obj.optDouble("fontSizeSp", 18.0).toFloat().coerceIn(12f, 34f),
			lineHeightMultiplier = obj.optDouble("lineHeightMultiplier", 1.65).toFloat().coerceIn(1.1f, 2.4f),
			paragraphSpacingDp = obj.optDouble("paragraphSpacingDp", 14.0).toFloat().coerceIn(0f, 36f),
			horizontalPaddingDp = obj.optDouble("horizontalPaddingDp", 20.0).toFloat().coerceIn(8f, 56f),
			verticalPaddingDp = obj.optDouble("verticalPaddingDp", 24.0).toFloat().coerceIn(12f, 96f),
			paragraphIndentDp = obj.optDouble("paragraphIndentDp", 0.0).toFloat().coerceIn(0f, 32f),
			fontFamily = obj.optString("fontFamily", "serif"),
			customFontPath = obj.optString("customFontPath", "").ifBlank { null },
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
			bottomBarLayout = NovelBarControl.parseLayout(obj.optString("bottomBarControls", "")),
		)
	}.getOrElse { NovelPrefs() }
}

private fun saveNovelPrefs(dir: File, prefs: NovelPrefs) {
	runCatching {
		dir.mkdirs()
		val obj = JSONObject().apply {
			put("fontSizeSp", prefs.fontSizeSp.toDouble())
			put("lineHeightMultiplier", prefs.lineHeightMultiplier.toDouble())
			put("paragraphSpacingDp", prefs.paragraphSpacingDp.toDouble())
			put("horizontalPaddingDp", prefs.horizontalPaddingDp.toDouble())
			put("verticalPaddingDp", prefs.verticalPaddingDp.toDouble())
			put("paragraphIndentDp", prefs.paragraphIndentDp.toDouble())
			put("fontFamily", prefs.fontFamily)
			put("customFontPath", prefs.customFontPath ?: "")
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
			put("autoScrollSpeed", prefs.autoScrollSpeed.toDouble())
			put("ttsSpeed", prefs.ttsSpeed.toDouble())
			put("ttsPitch", prefs.ttsPitch.toDouble())
			put("ttsLanguageTag", prefs.ttsLanguageTag ?: "")
			put("ttsVoiceName", prefs.ttsVoiceName ?: "")
			put("bottomBarControls", NovelBarControl.serializeLayout(prefs.bottomBarLayout))
			put("updatedAt", System.currentTimeMillis())
		}
		File(dir, PREFS_FILE).writeText(obj.toString())
	}
}

private fun loadNovelBookmarks(dir: File, bookTitle: String): List<NovelBookmark> {
	val file = File(dir, BOOKMARKS_FILE)
	if (!file.isFile) return emptyList()
	return runCatching {
		val arr = JSONArray(file.readText())
		buildList {
			for (i in 0 until arr.length()) {
				val o = arr.optJSONObject(i) ?: continue
				if (bookTitle.isNotBlank() && o.optString("bookTitle") != bookTitle) continue
				add(
					NovelBookmark(
						id = o.optString("id"),
						bookTitle = o.optString("bookTitle"),
						chapterIndex = o.optInt("chapterIndex"),
						chapterTitle = o.optString("chapterTitle"),
						blockIndex = o.optInt("blockIndex"),
						excerpt = o.optString("excerpt"),
						createdAt = o.optLong("createdAt"),
					),
				)
			}
		}.sortedByDescending { it.createdAt }
	}.getOrElse { emptyList() }
}

private fun persistNovelBookmarkChange(dir: File, transform: (MutableList<NovelBookmark>) -> Unit) {
	runCatching {
		dir.mkdirs()
		val file = File(dir, BOOKMARKS_FILE)
		val all = if (file.isFile) {
			runCatching {
				val arr = JSONArray(file.readText())
				MutableList(arr.length()) { i ->
					val o = arr.getJSONObject(i)
					NovelBookmark(
						id = o.optString("id"),
						bookTitle = o.optString("bookTitle"),
						chapterIndex = o.optInt("chapterIndex"),
						chapterTitle = o.optString("chapterTitle"),
						blockIndex = o.optInt("blockIndex"),
						excerpt = o.optString("excerpt"),
						createdAt = o.optLong("createdAt"),
					)
				}
			}.getOrElse { mutableListOf() }
		} else {
			mutableListOf()
		}
		transform(all)
		val out = JSONArray()
		all.forEach { b ->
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
		file.writeText(out.toString())
	}
}

private fun loadNovelHighlights(dir: File, bookTitle: String): List<NovelHighlight> {
	val file = File(dir, HIGHLIGHTS_FILE)
	if (!file.isFile) return emptyList()
	return runCatching {
		val arr = JSONArray(file.readText())
		buildList {
			for (i in 0 until arr.length()) {
				val o = arr.optJSONObject(i) ?: continue
				if (bookTitle.isNotBlank() && o.optString("bookTitle") != bookTitle) continue
				add(
					NovelHighlight(
						id = o.optString("id"),
						bookTitle = o.optString("bookTitle"),
						chapterIndex = o.optInt("chapterIndex"),
						chapterTitle = o.optString("chapterTitle"),
						blockIndex = o.optInt("blockIndex"),
						excerpt = o.optString("excerpt"),
						createdAt = o.optLong("createdAt"),
					),
				)
			}
		}.sortedByDescending { it.createdAt }
	}.getOrElse { emptyList() }
}

private fun persistNovelHighlightChange(dir: File, transform: (MutableList<NovelHighlight>) -> Unit) {
	runCatching {
		dir.mkdirs()
		val file = File(dir, HIGHLIGHTS_FILE)
		val all = if (file.isFile) {
			runCatching {
				val arr = JSONArray(file.readText())
				MutableList(arr.length()) { i ->
					val o = arr.getJSONObject(i)
					NovelHighlight(
						id = o.optString("id"),
						bookTitle = o.optString("bookTitle"),
						chapterIndex = o.optInt("chapterIndex"),
						chapterTitle = o.optString("chapterTitle"),
						blockIndex = o.optInt("blockIndex"),
						excerpt = o.optString("excerpt"),
						createdAt = o.optLong("createdAt"),
					)
				}
			}.getOrElse { mutableListOf() }
		} else {
			mutableListOf()
		}
		transform(all)
		val out = JSONArray()
		all.forEach { h ->
			out.put(
				JSONObject().apply {
					put("id", h.id)
					put("bookTitle", h.bookTitle)
					put("chapterIndex", h.chapterIndex)
					put("chapterTitle", h.chapterTitle)
					put("blockIndex", h.blockIndex)
					put("excerpt", h.excerpt)
					put("createdAt", h.createdAt)
				},
			)
		}
		file.writeText(out.toString())
	}
}

private fun Context.findActivity(): Activity? {
	var cur = this
	while (cur is ContextWrapper) {
		if (cur is Activity) return cur
		cur = cur.baseContext
	}
	return null
}

private fun isColorDark(color: Color): Boolean {
	val r = color.red
	val g = color.green
	val b = color.blue
	return (0.299f * r + 0.587f * g + 0.114f * b) < 0.5f
}

private data class ContinuousChapter(
	val chapterIndex: Int,
	val chapterTitle: String,
	val blocks: List<NovelBlock>,
	val blockStartOffsets: List<Int>,
	val totalChars: Int,
	val totalWords: Int,
)

private sealed interface StreamItem {
	val key: String
	val chapterIndex: Int
	val chapterTitle: String

	data class ChapterHeader(
		override val chapterIndex: Int,
		override val chapterTitle: String,
		val isFirstInStream: Boolean,
	) : StreamItem {
		override val key: String = "hdr_$chapterIndex"
	}

	data class BlockItem(
		override val chapterIndex: Int,
		override val chapterTitle: String,
		val blockIndexInChapter: Int,
		val block: NovelBlock,
	) : StreamItem {
		override val key: String = "blk_${chapterIndex}_$blockIndexInChapter"
	}
}

private fun buildContinuousChapter(index: Int, title: String, html: String): ContinuousChapter {
	val blocks = NovelHtmlParser.parse(html, bionicReading = false)
	var acc = 0
	val starts = blocks.map { block ->
		val start = acc
		acc += blockPlainText(block).length + 1
		start
	}
	val totalChars = blocks.sumOf { blockPlainText(it).length }.coerceAtLeast(1)
	val totalWords = blocks.sumOf { blockPlainText(it).split(' ', '\n', '\t').count { w -> w.isNotBlank() } }
	return ContinuousChapter(
		chapterIndex = index,
		chapterTitle = title,
		blocks = blocks,
		blockStartOffsets = starts,
		totalChars = totalChars,
		totalWords = totalWords,
	)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun KurohaNovelReaderScreen(
	addonDataDir: File,
	state: NovelReaderState,
	callbacks: NovelReaderCallbacks,
	volumeKeyEvents: Flow<Int> = emptyFlow(),
	onVolumeKeyNavChanged: (Boolean) -> Unit = {},
	onFetchChapterHtml: suspend (Int) -> Result<String> = { Result.failure(UnsupportedOperationException()) },
	onActiveChapterChanged: (Int, String) -> Unit = { _, _ -> },
) {
	val context = LocalContext.current
	val view = LocalView.current
	val scope = rememberCoroutineScope()
	val cs = MaterialTheme.colorScheme

	var prefs by remember { mutableStateOf(loadNovelPrefs(addonDataDir)) }
	fun updatePrefs(transform: (NovelPrefs) -> NovelPrefs) {
		val updated = transform(prefs)
		prefs = updated
		saveNovelPrefs(addonDataDir, updated)
	}

	// Reload reader preferences when returning from Settings -> Novels -> Reader Settings
	DisposableEffect(context, addonDataDir) {
		val lifecycle = (context.findActivity() as? androidx.lifecycle.LifecycleOwner)?.lifecycle
		val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
			if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
				prefs = loadNovelPrefs(addonDataDir)
			}
		}
		lifecycle?.addObserver(observer)
		onDispose { lifecycle?.removeObserver(observer) }
	}

	LaunchedEffect(prefs.volumeKeyNav) {
		onVolumeKeyNavChanged(prefs.volumeKeyNav)
	}

	val palette = remember(prefs.theme, prefs.customBgArgb, prefs.customTextArgb, cs) {
		when (prefs.theme) {
			"system" -> NovelThemePalette(
				id = "system",
				label = "App",
				bg = cs.background,
				text = cs.onBackground,
				secondary = cs.onSurfaceVariant,
				isDark = isColorDark(cs.background),
			)
			"custom" -> {
				val bg = Color(prefs.customBgArgb)
				val fg = Color(prefs.customTextArgb)
				NovelThemePalette(
					id = "custom",
					label = "Custom",
					bg = bg,
					text = fg,
					secondary = fg.copy(alpha = 0.65f),
					isDark = isColorDark(bg),
				)
			}
			else -> PRESET_THEMES.firstOrNull { it.id == prefs.theme } ?: NovelThemePalette(
				id = "system",
				label = "App",
				bg = cs.background,
				text = cs.onBackground,
				secondary = cs.onSurfaceVariant,
				isDark = isColorDark(cs.background),
			)
		}
	}

	val fontFamily = remember(prefs.fontFamily, prefs.customFontPath) {
		when (prefs.fontFamily) {
			"sans" -> FontFamily.SansSerif
			"mono" -> FontFamily.Monospace
			"system" -> FontFamily.Default
			"custom" -> prefs.customFontPath
				?.let { File(it) }
				?.takeIf { it.isFile }
				?.let { runCatching { FontFamily(Typeface.createFromFile(it)) }.getOrNull() }
				?: FontFamily.Serif
			else -> FontFamily.Serif
		}
	}

	// Keep screen on & sync status/nav bar icon contrast
	DisposableEffect(prefs.keepScreenOn, palette.isDark) {
		val activity = context.findActivity()
		val window = activity?.window
		if (window != null) {
			if (prefs.keepScreenOn) {
				window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
			} else {
				window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
			}
			val insetsController = WindowCompat.getInsetsController(window, view)
			insetsController.isAppearanceLightStatusBars = !palette.isDark
			insetsController.isAppearanceLightNavigationBars = !palette.isDark
		}
		onDispose {
			window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
		}
	}

	// Continuous multi-chapter stream (like Webtoons)
	var loadedChapters by remember { mutableStateOf<List<ContinuousChapter>>(emptyList()) }
	var appendingNext by remember { mutableStateOf(false) }
	var appendError by remember { mutableStateOf<String?>(null) }
	var streamResetCounter by remember { mutableIntStateOf(0) }

	// Reset stream only when Activity loads a new anchor chapter (explicit open, chapter picker, prev/next)
	LaunchedEffect(state.htmlContent) {
		val html = state.htmlContent
		if (html.isNullOrBlank()) {
			loadedChapters = emptyList()
		} else {
			loadedChapters = listOf(
				buildContinuousChapter(
					index = state.chapterIndex,
					title = state.chapterTitle,
					html = html,
				),
			)
			appendingNext = false
			appendError = null
			streamResetCounter++
		}
	}

	val streamItems = remember(loadedChapters) {
		buildList {
			loadedChapters.forEachIndexed { chPos, ch ->
				if (ch.chapterTitle.isNotBlank()) {
					add(StreamItem.ChapterHeader(ch.chapterIndex, ch.chapterTitle, isFirstInStream = chPos == 0))
				}
				ch.blocks.forEachIndexed { blkIdx, block ->
					add(StreamItem.BlockItem(ch.chapterIndex, ch.chapterTitle, blkIdx, block))
				}
			}
		}
	}

	// Live battery % + local time for Top Info Bar (matching Manga Reader's ReaderInfoBarView data)
	val timeFormat = remember { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) }
	var timeText by remember { mutableStateOf(timeFormat.format(LocalTime.now())) }
	var batteryPercent by remember { mutableIntStateOf(-1) }
	var isBatteryCharging by remember { mutableStateOf(false) }

	DisposableEffect(context) {
		fun updateFromIntent(intent: Intent?) {
			if (intent != null) {
				val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
				val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
				if (level >= 0 && scale > 0) {
					batteryPercent = (level * 100) / scale
				}
				val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
				isBatteryCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
					status == BatteryManager.BATTERY_STATUS_FULL
			}
			timeText = timeFormat.format(LocalTime.now())
		}
		updateFromIntent(context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
		val receiver = object : BroadcastReceiver() {
			override fun onReceive(ctx: Context?, intent: Intent?) {
				updateFromIntent(intent)
			}
		}
		val filter = IntentFilter().apply {
			addAction(Intent.ACTION_TIME_TICK)
			addAction(Intent.ACTION_BATTERY_CHANGED)
		}
		context.registerReceiver(receiver, filter)
		onDispose {
			runCatching { context.unregisterReceiver(receiver) }
		}
	}

	var chromeVisible by remember { mutableStateOf(false) }

	// Match Manga Reader fullscreen behavior: hide system status & navigation bars while reading,
	// since the Novel Reader Info Bar already displays time, battery, and progress.
	DisposableEffect(chromeVisible) {
		val window = context.findActivity()?.window
		if (window != null) {
			org.koitharu.kotatsu.core.ui.util.SystemUiController(window).setSystemUiVisible(chromeVisible)
		}
		onDispose { }
	}
	DisposableEffect(Unit) {
		val window = context.findActivity()?.window
		onDispose {
			if (window != null) {
				org.koitharu.kotatsu.core.ui.util.SystemUiController(window).setSystemUiVisible(true)
			}
		}
	}
	var showConfigSheet by remember { mutableStateOf(false) }
	var showChaptersSheet by remember { mutableStateOf(false) }
	var chaptersInitialTab by remember { mutableIntStateOf(0) }
	var showSearchBar by remember { mutableStateOf(false) }
	var searchQuery by remember { mutableStateOf("") }
	var autoScrollActive by remember { mutableStateOf(false) }

	val listState = rememberLazyListState()

	// Derive currently active chapter from scroll position
	val activeItem by remember(streamItems) {
		derivedStateOf {
			streamItems.getOrNull(listState.firstVisibleItemIndex.coerceIn(0, max(0, streamItems.lastIndex)))
		}
	}
	val activeChapterIndex by remember(state.chapterIndex, activeItem) {
		derivedStateOf { activeItem?.chapterIndex ?: state.chapterIndex }
	}
	val activeChapterTitle by remember(state.chapterTitle, activeItem) {
		derivedStateOf { activeItem?.chapterTitle ?: state.chapterTitle }
	}
	val activeChapter by remember(loadedChapters, activeChapterIndex) {
		derivedStateOf {
			loadedChapters.firstOrNull { it.chapterIndex == activeChapterIndex } ?: loadedChapters.firstOrNull()
		}
	}

	LaunchedEffect(activeChapterIndex, activeChapterTitle) {
		if (loadedChapters.isNotEmpty()) {
			onActiveChapterChanged(activeChapterIndex, activeChapterTitle)
		}
	}

	// Bookmarks & highlights for current book
	var bookmarks by remember(state.bookTitle) {
		mutableStateOf(loadNovelBookmarks(addonDataDir, state.bookTitle))
	}
	var highlights by remember(state.bookTitle) {
		mutableStateOf(loadNovelHighlights(addonDataDir, state.bookTitle))
	}
	val highlightedKeys = remember(highlights) {
		highlights.map { it.chapterIndex to it.blockIndex }.toSet()
	}

	fun toggleHighlight(chapterIndex: Int, chapterTitle: String, blockIdx: Int, block: NovelBlock) {
		val text = blockPlainText(block).trim()
		if (text.isBlank()) return
		val existing = highlights.firstOrNull {
			it.bookTitle == state.bookTitle && it.chapterIndex == chapterIndex && it.blockIndex == blockIdx
		}
		if (existing != null) {
			persistNovelHighlightChange(addonDataDir) { list ->
				list.removeAll { it.id == existing.id }
			}
			Toast.makeText(context, "Highlight removed", Toast.LENGTH_SHORT).show()
		} else {
			persistNovelHighlightChange(addonDataDir) { list ->
				list.add(
					NovelHighlight(
						id = "hl_${chapterIndex}_${blockIdx}_${System.currentTimeMillis()}",
						bookTitle = state.bookTitle,
						chapterIndex = chapterIndex,
						chapterTitle = chapterTitle.ifBlank { "Chapter ${chapterIndex + 1}" },
						blockIndex = blockIdx,
						excerpt = text.take(160),
						createdAt = System.currentTimeMillis(),
					),
				)
			}
			Toast.makeText(context, "Paragraph highlighted", Toast.LENGTH_SHORT).show()
		}
		highlights = loadNovelHighlights(addonDataDir, state.bookTitle)
	}

	fun openFullReaderSettings() {
		runCatching {
			context.startActivity(
				Intent(context, SettingsActivity::class.java).apply {
					action = NovelSettingsFragment.ACTION_NOVEL_READER
				},
			)
		}
	}

	// Android TextToSpeech with language & voice selection
	var ttsActive by remember { mutableStateOf(false) }
	var ttsPaused by remember { mutableStateOf(false) }
	var ttsStreamIndex by remember { mutableIntStateOf(-1) }
	var ttsReady by remember { mutableStateOf(false) }
	var ttsEngine by remember { mutableStateOf<TextToSpeech?>(null) }
	var availableVoices by remember { mutableStateOf<List<TtsVoiceOption>>(emptyList()) }

	DisposableEffect(context) {
		var engine: TextToSpeech? = null
		engine = TextToSpeech(context.applicationContext) { status ->
			if (status == TextToSpeech.SUCCESS) {
				val initialLocale = prefs.ttsLanguageTag
					?.let { runCatching { Locale.forLanguageTag(it) }.getOrNull() }
					?: Locale.getDefault()
				runCatching { engine?.language = initialLocale }
				val voices = runCatching {
					val rawVoices = engine?.voices.orEmpty()
						.filter { !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
					val byLangCounts = HashMap<String, Int>()
					rawVoices
						.sortedWith(
							compareBy<android.speech.tts.Voice>(
								{ it.locale?.getDisplayName(Locale.getDefault()).orEmpty() },
								{ it.isNetworkConnectionRequired },
								{ -it.quality },
								{ it.name },
							),
						)
						.map { v ->
							val loc = v.locale ?: Locale.getDefault()
							val tag = loc.toLanguageTag()
							val langLabel = loc.getDisplayName(Locale.getDefault())
								.ifBlank { tag }
								.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
							val idx = (byLangCounts[tag] ?: 0) + 1
							byLangCounts[tag] = idx
							val modeTag = if (v.isNetworkConnectionRequired) "Online" else "Offline"
							val qualityTag = when {
								v.quality >= android.speech.tts.Voice.QUALITY_VERY_HIGH -> "HD"
								v.quality >= android.speech.tts.Voice.QUALITY_HIGH -> "High"
								else -> null
							}
							val suffix = if (qualityTag != null) "$modeTag · $qualityTag" else modeTag
							TtsVoiceOption(
								name = v.name,
								localeTag = tag,
								languageLabel = langLabel,
								displayLabel = "Voice $idx ($suffix)",
								isNetwork = v.isNetworkConnectionRequired,
								quality = v.quality,
							)
						}
				}.getOrElse { emptyList() }
				availableVoices = voices
				ttsReady = true
			}
		}
		ttsEngine = engine
		onDispose {
			engine.stop()
			engine.shutdown()
			ttsEngine = null
		}
	}

	// Restore initial offset when anchor chapter loads
	LaunchedEffect(streamResetCounter) {
		val firstChapter = loadedChapters.firstOrNull() ?: return@LaunchedEffect
		if (firstChapter.blocks.isNotEmpty()) {
			val target = state.initialCharOffset
			val blockIdx = if (target > 0) {
				firstChapter.blockStartOffsets.indexOfLast { it <= target }.coerceAtLeast(0)
			} else {
				0
			}
			val headerOffset = if (firstChapter.chapterTitle.isNotBlank()) 1 else 0
			val targetStreamIdx = if (target > 0) blockIdx + headerOffset else 0
			listState.scrollToItem(targetStreamIdx.coerceIn(0, max(0, streamItems.lastIndex)))
		}
	}

	// Seamless continuous chapter appending (like Webtoons) when approaching end of loaded stream
	LaunchedEffect(loadedChapters, state.chapters.size, appendError) {
		if (loadedChapters.isEmpty() || appendError != null) return@LaunchedEffect
		snapshotFlow {
			val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
			val total = streamItems.size
			total > 0 && (lastVisible >= total - 8 || !listState.canScrollForward)
		}.collect { nearEnd ->
			val lastLoadedIdx = loadedChapters.lastOrNull()?.chapterIndex ?: return@collect
			val nextIdx = lastLoadedIdx + 1
			if (nearEnd && !appendingNext && nextIdx < state.chapters.size) {
				appendingNext = true
				appendError = null
				val result = onFetchChapterHtml(nextIdx)
				result.onSuccess { html ->
					if (loadedChapters.none { it.chapterIndex == nextIdx }) {
						val nextTitle = state.chapters.getOrNull(nextIdx)?.name ?: "Chapter ${nextIdx + 1}"
						loadedChapters = loadedChapters + buildContinuousChapter(nextIdx, nextTitle, html)
					}
					appendingNext = false
				}.onFailure { err ->
					appendError = err.message ?: "Failed to load next chapter"
					appendingNext = false
				}
			}
		}
	}

	val progressFraction by remember(activeChapter, activeItem, streamItems) {
		derivedStateOf {
			val ch = activeChapter ?: return@derivedStateOf 0f
			if (ch.blocks.isEmpty()) return@derivedStateOf 0f
			val layout = listState.layoutInfo
			val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
			if (loadedChapters.lastOrNull()?.chapterIndex == ch.chapterIndex &&
				lastVisible >= streamItems.lastIndex && !listState.canScrollForward
			) {
				1f
			} else {
				val blockIdx = when (val item = activeItem) {
					is StreamItem.BlockItem -> item.blockIndexInChapter.coerceIn(0, ch.blocks.lastIndex)
					else -> 0
				}
				val off = ch.blockStartOffsets.getOrElse(blockIdx) { 0 }
				(off.toFloat() / ch.totalChars.toFloat()).coerceIn(0f, 1f)
			}
		}
	}

	val isCurrentBookmarked by remember(bookmarks, activeChapterIndex) {
		derivedStateOf {
			bookmarks.any { it.chapterIndex == activeChapterIndex }
		}
	}

	// Persist progress on scroll across continuous chapters
	LaunchedEffect(activeChapterIndex, listState.firstVisibleItemIndex, loadedChapters) {
		val ch = activeChapter ?: return@LaunchedEffect
		if (ch.blocks.isEmpty()) return@LaunchedEffect
		val blockIdx = when (val item = activeItem) {
			is StreamItem.BlockItem -> item.blockIndexInChapter.coerceIn(0, ch.blocks.lastIndex)
			else -> 0
		}
		val charOffset = ch.blockStartOffsets.getOrElse(blockIdx) { 0 }
		callbacks.onCharOffsetChanged(ch.chapterIndex, charOffset, progressFraction)
	}

	// Auto-scroll loop (flows seamlessly across chapters as they auto-append)
	LaunchedEffect(autoScrollActive, prefs.autoScrollSpeed) {
		if (!autoScrollActive) return@LaunchedEffect
		while (autoScrollActive) {
			val pxPerFrame = prefs.autoScrollSpeed * 0.9f
			val consumed = listState.scrollBy(pxPerFrame)
			val hasMoreChapters = (loadedChapters.lastOrNull()?.chapterIndex ?: 0) < state.chapters.lastIndex
			if (consumed == 0f && !listState.canScrollForward && !appendingNext && !hasMoreChapters) {
				autoScrollActive = false
			}
			delay(16L)
		}
	}

	// Volume key page turn handler
	LaunchedEffect(volumeKeyEvents, prefs.isRtl, streamItems) {
		volumeKeyEvents.collect { dir ->
			val step = (listState.layoutInfo.viewportSize.height * 0.85f).coerceAtLeast(300f)
			if (dir > 0) {
				listState.scrollBy(step)
			} else {
				val scrolled = listState.scrollBy(-step)
				if (scrolled == 0f && !listState.canScrollBackward && activeChapterIndex > 0) {
					callbacks.onSelectChapter(activeChapterIndex - 1)
				}
			}
		}
	}

	fun speakFrom(streamIdx: Int) {
		val engine = ttsEngine ?: return
		if (!ttsReady || streamItems.isEmpty()) return
		var nextIdx = streamIdx.coerceAtLeast(0)
		while (nextIdx < streamItems.size) {
			val item = streamItems[nextIdx]
			if (item is StreamItem.BlockItem && blockPlainText(item.block).isNotBlank()) break
			nextIdx++
		}
		if (nextIdx >= streamItems.size) {
			ttsActive = false
			ttsPaused = false
			ttsStreamIndex = -1
			return
		}
		val item = streamItems[nextIdx] as StreamItem.BlockItem
		ttsStreamIndex = nextIdx
		ttsActive = true
		ttsPaused = false
		val targetLocale = prefs.ttsLanguageTag
			?.let { runCatching { Locale.forLanguageTag(it) }.getOrNull() }
			?: Locale.getDefault()
		runCatching { engine.language = targetLocale }
		val wantedVoice = prefs.ttsVoiceName
		if (wantedVoice != null) {
			runCatching {
				engine.voices?.firstOrNull { it.name == wantedVoice }?.let { engine.voice = it }
			}
		} else {
			runCatching {
				val defaultForLang = engine.voices
					?.filter { it.locale?.toLanguageTag().equals(targetLocale.toLanguageTag(), ignoreCase = true) }
					?.sortedWith(compareBy<android.speech.tts.Voice>({ it.isNetworkConnectionRequired }, { -it.quality }))
					?.firstOrNull()
				if (defaultForLang != null) {
					engine.voice = defaultForLang
				}
			}
		}
		engine.setSpeechRate(prefs.ttsSpeed)
		engine.setPitch(prefs.ttsPitch)
		engine.setOnUtteranceProgressListener(
			object : UtteranceProgressListener() {
				override fun onStart(utteranceId: String?) = Unit
				override fun onDone(utteranceId: String?) {
					if (ttsActive && !ttsPaused && utteranceId == "blk_$nextIdx") {
						scope.launch { speakFrom(nextIdx + 1) }
					}
				}
				@Deprecated("Deprecated in Java")
				override fun onError(utteranceId: String?) {
					scope.launch {
						ttsActive = false
						ttsPaused = false
					}
				}
			},
		)
		scope.launch {
			listState.animateScrollToItem((nextIdx - 1).coerceAtLeast(0))
		}
		engine.speak(blockPlainText(item.block), TextToSpeech.QUEUE_FLUSH, null, "blk_$nextIdx")
	}

	fun stopTts() {
		ttsEngine?.stop()
		ttsActive = false
		ttsPaused = false
		ttsStreamIndex = -1
	}

	LaunchedEffect(streamResetCounter) {
		if (ttsActive) stopTts()
	}

	val searchMatchIndices = remember(streamItems, searchQuery) {
		val q = searchQuery.trim()
		if (q.isEmpty()) emptyList()
		else streamItems.mapIndexedNotNull { idx, item ->
			if (item is StreamItem.BlockItem && blockPlainText(item.block).contains(q, ignoreCase = true)) idx else null
		}
	}
	var currentMatchCursor by remember(searchQuery, streamResetCounter) { mutableIntStateOf(0) }

	val minutesRemaining = remember(activeChapter, progressFraction) {
		val words = activeChapter?.totalWords ?: 0
		val wordsLeft = (words * (1f - progressFraction)).roundToInt().coerceAtLeast(0)
		ceil(wordsLeft / 230.0).toInt().coerceAtLeast(1)
	}

	val layoutDir = if (prefs.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

	CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
		Box(
			modifier = Modifier
				.fillMaxSize()
				.background(palette.bg),
		) {
			when {
				state.isLoading -> {
					// Matches Kuroha's activity_reader.xml layout_loading: M3E surfaceContainer card + LoadingIndicator
					Surface(
						modifier = Modifier.align(Alignment.Center),
						shape = MaterialTheme.shapes.large,
						color = cs.surfaceContainer,
						tonalElevation = 2.dp,
					) {
						Column(
							modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
							horizontalAlignment = Alignment.CenterHorizontally,
							verticalArrangement = Arrangement.spacedBy(10.dp),
						) {
							LoadingIndicator()
							Text(
								text = "Loading…",
								style = MaterialTheme.typography.titleMedium,
								color = cs.onSurface,
							)
						}
					}
				}

				state.errorMessage != null -> {
					Surface(
						modifier = Modifier
							.align(Alignment.Center)
							.padding(24.dp),
						shape = MaterialTheme.shapes.extraLarge,
						color = cs.surfaceContainerHigh,
						tonalElevation = 2.dp,
					) {
						Column(
							modifier = Modifier.padding(24.dp),
							horizontalAlignment = Alignment.CenterHorizontally,
							verticalArrangement = Arrangement.spacedBy(12.dp),
						) {
							Text(
								text = "Couldn't load chapter",
								style = MaterialTheme.typography.titleLarge,
								fontWeight = FontWeight.SemiBold,
								color = cs.onSurface,
							)
							Text(
								text = state.errorMessage.orEmpty(),
								style = MaterialTheme.typography.bodyMedium,
								color = cs.onSurfaceVariant,
								textAlign = TextAlign.Center,
							)
							Spacer(Modifier.height(4.dp))
							Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
								OutlinedButton(onClick = callbacks::onBack) {
									Text("Back")
								}
								Button(onClick = callbacks::onRetry) {
									Text("Try again")
								}
							}
						}
					}
				}

				else -> {
					val pageHorizontal = prefs.horizontalPaddingDp.dp
					val pageVertical = prefs.verticalPaddingDp.dp
					val bodyTextAlign = when (prefs.textAlign) {
						"justify" -> TextAlign.Justify
						"right" -> TextAlign.End
						else -> TextAlign.Start
					}

					fun handleTap(offsetX: Float, width: Float, height: Float) {
						if (prefs.pagedMode && prefs.pagedTapGestures && width > 0f) {
							val forward = if (prefs.isRtl) offsetX < width * 0.25f else offsetX > width * 0.75f
							val backward = if (prefs.isRtl) offsetX > width * 0.75f else offsetX < width * 0.25f
							val step = (height * 0.85f).coerceAtLeast(300f)
							when {
								backward -> scope.launch { listState.scrollBy(-step) }
								forward -> scope.launch { listState.scrollBy(step) }
								else -> chromeVisible = !chromeVisible
							}
						} else {
							chromeVisible = !chromeVisible
						}
					}

					val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
					LazyColumn(
						state = listState,
						modifier = Modifier
							.fillMaxSize()
							.pointerInput(prefs.pagedMode, prefs.pagedTapGestures, prefs.isRtl) {
								detectTapGestures(
									onTap = { offset ->
										handleTap(offset.x, size.width.toFloat(), size.height.toFloat())
									},
								)
							},
						contentPadding = PaddingValues(
							start = pageHorizontal,
							end = pageHorizontal,
							top = statusBarTop + (if (prefs.showInfoBar) 36.dp else 12.dp) + pageVertical,
							bottom = pageVertical + 128.dp,
						),
					) {
						itemsIndexed(
							items = streamItems,
							key = { _, item -> item.key },
						) { streamIdx, item ->
							when (item) {
								is StreamItem.ChapterHeader -> {
									Column(
										modifier = Modifier
											.fillMaxWidth()
											.padding(
												top = if (item.isFirstInStream) 0.dp else 44.dp,
												bottom = 22.dp,
											),
									) {
										if (!item.isFirstInStream && prefs.chapterDivider) {
											HorizontalDivider(
												thickness = 1.dp,
												color = palette.secondary.copy(alpha = 0.22f),
											)
											Spacer(Modifier.height(28.dp))
										}
										Text(
											text = item.chapterTitle,
											fontSize = (prefs.fontSizeSp + 5f).sp,
											lineHeight = ((prefs.fontSizeSp + 5f) * 1.25f).sp,
											fontFamily = fontFamily,
											fontWeight = FontWeight.Bold,
											color = palette.text,
										)
										if (prefs.chapterDivider) {
											Spacer(Modifier.height(14.dp))
											HorizontalDivider(
												thickness = 1.dp,
												color = palette.secondary.copy(alpha = 0.25f),
											)
										}
									}
								}

								is StreamItem.BlockItem -> {
									val isSpoken = ttsActive && ttsStreamIndex == streamIdx
									val isHighlighted = (item.chapterIndex to item.blockIndexInChapter) in highlightedKeys
									val blockModifier = when {
										isSpoken -> Modifier
											.fillMaxWidth()
											.clip(MaterialTheme.shapes.small)
											.background(cs.primaryContainer.copy(alpha = 0.35f))
											.padding(horizontal = 8.dp, vertical = 4.dp)
										isHighlighted -> Modifier
											.fillMaxWidth()
											.clip(MaterialTheme.shapes.small)
											.background(cs.tertiaryContainer.copy(alpha = 0.30f))
											.padding(horizontal = 8.dp, vertical = 4.dp)
										else -> Modifier.fillMaxWidth()
									}.pointerInput(item.key, prefs.pagedMode, prefs.pagedTapGestures, prefs.isRtl) {
										detectTapGestures(
											onTap = { offset ->
												val vp = listState.layoutInfo.viewportSize
												handleTap(offset.x, vp.width.toFloat(), vp.height.toFloat())
											},
											onLongPress = {
												toggleHighlight(
													chapterIndex = item.chapterIndex,
													chapterTitle = item.chapterTitle,
													blockIdx = item.blockIndexInChapter,
													block = item.block,
												)
											},
										)
									}
									NovelBlockView(
										block = item.block,
										prefs = prefs,
										palette = palette,
										fontFamily = fontFamily,
										bodyTextAlign = bodyTextAlign,
										highlightQuery = searchQuery.trim(),
										highlightColor = cs.tertiaryContainer,
										modifier = blockModifier,
									)
								}
							}
						}

						if (appendingNext) {
							item(key = "continuous_loading") {
								Box(
									modifier = Modifier
										.fillMaxWidth()
										.padding(vertical = 28.dp),
									contentAlignment = Alignment.Center,
								) {
									LoadingIndicator(modifier = Modifier.size(32.dp))
								}
							}
						} else if (appendError != null) {
							item(key = "continuous_retry") {
								Box(
									modifier = Modifier
										.fillMaxWidth()
										.padding(vertical = 20.dp),
									contentAlignment = Alignment.Center,
								) {
									OutlinedButton(onClick = { appendError = null }) {
										Text("Retry loading next chapter")
									}
								}
							}
						}
					}
				}
			}

			// Thin Top Reading Info Bar matching the active novel background (App, Paper, Sepia, Dusk, Night, OLED, Custom)
			AnimatedVisibility(
				visible = !chromeVisible && !state.isLoading && state.errorMessage == null && prefs.showInfoBar,
				enter = fadeIn(tween(180)),
				exit = fadeOut(tween(140)),
				modifier = Modifier.align(Alignment.TopCenter),
			) {
				Surface(
					modifier = Modifier.fillMaxWidth(),
					color = palette.bg,
					tonalElevation = 0.dp,
					shadowElevation = 0.dp,
				) {
					val density = LocalDensity.current
					val layoutDir = LocalLayoutDirection.current
					val infoBarFont = remember { FontFamily(Font(R.font.google_sans_medium)) }
					val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
					val cutoutPadding = WindowInsets.displayCutout.asPaddingValues()
					val startCutout = cutoutPadding.calculateStartPadding(layoutDir)
					val endCutout = cutoutPadding.calculateEndPadding(layoutDir)
					val viewportSize = listState.layoutInfo.viewportSize
					val totalPagesInChapter = remember(activeChapter, viewportSize, prefs.fontSizeSp, prefs.lineHeightMultiplier, prefs.horizontalPaddingDp) {
						val ch = activeChapter ?: return@remember 1
						val totalChars = ch.totalChars.coerceAtLeast(1)
						val vpH = with(density) { viewportSize.height.toDp().value }.takeIf { it > 100f } ?: 680f
						val vpW = with(density) { viewportSize.width.toDp().value }.takeIf { it > 100f } ?: 360f
						val linesPerPage = ((vpH - 56f) / (prefs.fontSizeSp * prefs.lineHeightMultiplier)).coerceAtLeast(6f)
						val charsPerLine = ((vpW - prefs.horizontalPaddingDp * 2f) / (prefs.fontSizeSp * 0.52f)).coerceAtLeast(20f)
						val charsPerPage = (linesPerPage * charsPerLine * 0.85f).toInt().coerceAtLeast(250)
						max(1, ceil(totalChars.toDouble() / charsPerPage).toInt())
					}
					val currentPageInChapter = if (progressFraction >= 0.99f) {
						totalPagesInChapter
					} else {
						(kotlin.math.floor(progressFraction * totalPagesInChapter).toInt() + 1).coerceIn(1, totalPagesInChapter)
					}
					val infoTextStyle = MaterialTheme.typography.labelMedium.copy(fontFamily = infoBarFont)
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.padding(top = statusTop),
					) {
						val infoTint = palette.secondary.copy(alpha = 0.82f)
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(
									start = maxOf(16.dp, startCutout + 8.dp),
									end = maxOf(16.dp, endCutout + 8.dp),
									top = 6.dp,
									bottom = 6.dp,
								),
							horizontalArrangement = Arrangement.SpaceBetween,
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = "${activeChapterIndex + 1}/${max(1, state.chapters.size)}   ${currentPageInChapter}/${totalPagesInChapter}   ${(progressFraction * 100f).roundToInt()}%",
								style = infoTextStyle,
								color = infoTint,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								Text(
									text = "${minutesRemaining}m",
									style = infoTextStyle,
									color = infoTint,
								)
								if (batteryPercent >= 0) {
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(4.dp),
									) {
										Canvas(modifier = Modifier.size(width = 23.dp, height = 11.dp)) {
											val h = size.height
											val bodyW = h * 1.82f
											val nubGap = h * 0.10f
											val nubW = (size.width - bodyW - nubGap).coerceAtLeast(1.5f)
											val nubH = h * 0.42f
											val cornerR = CornerRadius(h * 0.30f, h * 0.30f)
											val fillFrac = batteryPercent.coerceIn(0, 100) / 100f
											val trackColor = infoTint.copy(alpha = infoTint.alpha * 0.34f)
											val fillColor = when {
												batteryPercent in 0..15 && !isBatteryCharging -> Color(0xFFEF5350)
												else -> infoTint
											}
											val bodyPath = Path().apply {
												addRoundRect(
													RoundRect(
														left = 0f,
														top = 0f,
														right = bodyW,
														bottom = h,
														cornerRadius = cornerR,
													),
												)
											}
											// Material 3 Expressive translucent capsule track
											drawPath(bodyPath, color = trackColor)
											// Clipped full-height interior fill hugging the capsule corners
											if (fillFrac > 0f) {
												clipPath(bodyPath) {
													drawRect(
														color = fillColor,
														topLeft = Offset.Zero,
														size = Size(bodyW * fillFrac, h),
													)
												}
											}
											// Integrated right-side positive terminal nub
											drawRoundRect(
												color = if (batteryPercent >= 98) fillColor else trackColor,
												topLeft = Offset(bodyW + nubGap, (h - nubH) / 2f),
												size = Size(nubW, nubH),
												cornerRadius = CornerRadius(nubW * 0.5f, nubW * 0.5f),
											)
											// Material charging bolt centered over capsule
											if (isBatteryCharging) {
												val cx = bodyW / 2f
												val cy = h / 2f
												val bh = h * 0.72f
												val bw = h * 0.44f
												val bolt = Path().apply {
													moveTo(cx + bw * 0.12f, cy - bh * 0.50f)
													lineTo(cx - bw * 0.46f, cy + bh * 0.08f)
													lineTo(cx - bw * 0.04f, cy + bh * 0.08f)
													lineTo(cx - bw * 0.14f, cy + bh * 0.50f)
													lineTo(cx + bw * 0.46f, cy - bh * 0.08f)
													lineTo(cx + bw * 0.04f, cy - bh * 0.08f)
													close()
												}
												drawPath(bolt, color = palette.bg, style = Stroke(width = h * 0.16f))
												drawPath(bolt, color = if (fillFrac >= 0.5f) palette.bg else infoTint)
											}
										}
										Text(
											text = "$batteryPercent%",
											style = infoTextStyle,
											color = infoTint,
										)
									}
								}
								Text(
									text = timeText,
									style = infoTextStyle,
									color = infoTint,
								)
							}
						}
						HorizontalDivider(
							thickness = 0.5.dp,
							color = palette.secondary.copy(alpha = 0.14f),
						)
					}
				}
			}

			// Edge-to-edge Kuroha M3E Top App Bar (exact Manga Reader MaterialToolbar 64.dp proportions)
			AnimatedVisibility(
				visible = chromeVisible,
				enter = slideInVertically(tween(220, easing = FastOutSlowInEasing)) { -it } + fadeIn(tween(180)),
				exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -it } + fadeOut(tween(160)),
				modifier = Modifier.align(Alignment.TopCenter),
			) {
				Surface(
					modifier = Modifier.fillMaxWidth(),
					color = cs.surfaceContainer,
					tonalElevation = 0.dp,
					shadowElevation = 0.dp,
				) {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.statusBarsPadding(),
					) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.heightIn(min = 64.dp)
								.padding(start = 4.dp, end = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							IconButton(
								onClick = callbacks::onBack,
								modifier = Modifier.size(48.dp),
							) {
								Icon(
									painter = painterResource(R.drawable.ic_arrow_back),
									contentDescription = "Back",
									tint = cs.onSurface,
								)
							}
							Spacer(Modifier.width(12.dp))
							Column(
								modifier = Modifier
									.weight(1f)
									.padding(end = 8.dp),
							) {
								Text(
									text = state.bookTitle.ifBlank { "Novel Reader" },
									style = MaterialTheme.typography.titleMedium,
									fontWeight = FontWeight.Bold,
									color = cs.onSurface,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
								if (activeChapterTitle.isNotBlank()) {
									Spacer(Modifier.height(3.dp))
									Text(
										text = activeChapterTitle,
										style = MaterialTheme.typography.bodySmall,
										color = cs.onSurfaceVariant,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
								}
							}
							IconButton(
								onClick = { showSearchBar = !showSearchBar },
								modifier = Modifier.size(48.dp),
							) {
								Icon(
									painter = painterResource(R.drawable.ic_search),
									contentDescription = "Search in chapter",
									tint = if (showSearchBar) cs.primary else cs.onSurface,
								)
							}
							// Matches Manga Reader opt_reader.xml: tapping 3-dot directly opens the M3E ReaderConfigSheet
							IconButton(
								onClick = { showConfigSheet = true },
								modifier = Modifier.size(48.dp),
							) {
								Icon(
									painter = painterResource(R.drawable.ic_more_vert),
									contentDescription = "Reader options",
									tint = cs.onSurface,
								)
							}
						}

						AnimatedVisibility(
							visible = showSearchBar,
							enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
							exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
						) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(start = 16.dp, end = 8.dp, bottom = 10.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(8.dp),
							) {
								OutlinedTextField(
									value = searchQuery,
									onValueChange = { searchQuery = it },
									placeholder = { Text("Search in chapter") },
									singleLine = true,
									shape = CircleShape,
									modifier = Modifier.weight(1f),
								)
								if (searchMatchIndices.isNotEmpty()) {
									Text(
										text = "${(currentMatchCursor % searchMatchIndices.size) + 1}/${searchMatchIndices.size}",
										style = MaterialTheme.typography.labelMedium,
										color = cs.primary,
									)
									FilledTonalIconButton(
										onClick = {
											val next = (currentMatchCursor + 1) % searchMatchIndices.size
											currentMatchCursor = next
											scope.launch { listState.animateScrollToItem(searchMatchIndices[next]) }
										},
									) {
										Icon(
											painter = painterResource(R.drawable.ic_action_skip),
											contentDescription = "Next match",
										)
									}
								}
								IconButton(
									onClick = {
										searchQuery = ""
										showSearchBar = false
									},
								) {
									Icon(
										painter = painterResource(R.drawable.ic_close),
										contentDescription = "Close search",
									)
								}
							}
						}
					}
				}
			}

			// Floating M3E TTS Player Bar (above bottom FloatingToolbar when active)
			AnimatedVisibility(
				visible = ttsActive,
				enter = slideInVertically { it } + fadeIn(),
				exit = slideOutVertically { it } + fadeOut(),
				modifier = Modifier
					.align(Alignment.BottomCenter)
					.navigationBarsPadding()
					.padding(bottom = if (chromeVisible) 104.dp else 20.dp, start = 16.dp, end = 16.dp),
			) {
				Surface(
					shape = CircleShape,
					color = cs.surfaceContainerHigh,
					tonalElevation = 4.dp,
					shadowElevation = 6.dp,
				) {
					Row(
						modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(4.dp),
					) {
						IconButton(
							onClick = { speakFrom((ttsStreamIndex - 1).coerceAtLeast(0)) },
							modifier = Modifier.size(40.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_prev),
								contentDescription = "Previous paragraph",
								tint = cs.onSurface,
							)
						}
						FilledIconButton(
							onClick = {
								if (ttsPaused) {
									speakFrom(ttsStreamIndex.coerceAtLeast(0))
								} else {
									ttsEngine?.stop()
									ttsPaused = true
								}
							},
							modifier = Modifier.size(42.dp),
						) {
							Icon(
								painter = painterResource(if (ttsPaused) R.drawable.ic_play else R.drawable.ic_pause),
								contentDescription = if (ttsPaused) "Resume" else "Pause",
							)
						}
						IconButton(
							onClick = { speakFrom(ttsStreamIndex + 1) },
							modifier = Modifier.size(40.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_action_skip),
								contentDescription = "Next paragraph",
								tint = cs.onSurface,
							)
						}
						FilledTonalButton(
							onClick = {
								val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f, 2.5f)
								val next = speeds.firstOrNull { it > prefs.ttsSpeed + 0.05f } ?: speeds.first()
								updatePrefs { it.copy(ttsSpeed = next) }
								if (!ttsPaused) speakFrom(ttsStreamIndex.coerceAtLeast(0))
							},
							contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
							modifier = Modifier.height(36.dp),
						) {
							Text("${String.format(Locale.US, "%.2g", prefs.ttsSpeed)}×", style = MaterialTheme.typography.labelMedium)
						}
						IconButton(
							onClick = { stopTts() },
							modifier = Modifier.size(40.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_stop),
								contentDescription = "Stop",
								tint = cs.error,
							)
						}
					}
				}
			}

			// Centered Kuroha M3E Floating Bottom Toolbar (exact Manga Reader FloatingToolbarLayout proportions & position)
			AnimatedVisibility(
				visible = chromeVisible,
				enter = slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(180)),
				exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(160)),
				modifier = Modifier
					.align(Alignment.BottomCenter)
					.navigationBarsPadding()
					.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
			) {
				val activeControls = remember(prefs.bottomBarLayout) {
					prefs.bottomBarLayout.filter { it.second }.map { it.first }
				}
				if (activeControls.isNotEmpty()) {
					Surface(
						shape = CircleShape,
						color = cs.surfaceContainer,
						tonalElevation = 0.dp,
						shadowElevation = 6.dp,
						modifier = Modifier.widthIn(max = 580.dp),
					) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.heightIn(min = 76.dp)
								.padding(horizontal = 16.dp, vertical = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(4.dp),
						) {
							val hasPrev = activeChapterIndex > 0
							val hasNext = activeChapterIndex < state.chapters.lastIndex

							activeControls.forEachIndexed { _, ctrl ->
								when (ctrl) {
									NovelBarControl.PREV_CHAPTER -> {
										IconButton(
											onClick = { if (hasPrev) callbacks.onSelectChapter(activeChapterIndex - 1) },
											enabled = hasPrev,
											modifier = Modifier.size(48.dp),
										) {
											Icon(
												painter = painterResource(R.drawable.ic_prev),
												contentDescription = "Previous chapter",
												tint = if (hasPrev) cs.onSurface else cs.onSurface.copy(alpha = 0.38f),
											)
										}
									}

									NovelBarControl.SLIDER -> {
										var sliderValue by remember(progressFraction) { mutableFloatStateOf(progressFraction) }
										Slider(
											value = sliderValue,
											onValueChange = { sliderValue = it },
											onValueChangeFinished = {
												val ch = activeChapter
												if (ch != null && ch.blocks.isNotEmpty()) {
													val targetChar = (sliderValue * ch.totalChars).toInt()
													val targetBlockIdx = ch.blockStartOffsets.indexOfLast { it <= targetChar }.coerceAtLeast(0)
													val targetStreamIdx = streamItems.indexOfFirst {
														it is StreamItem.BlockItem &&
															it.chapterIndex == ch.chapterIndex &&
															it.blockIndexInChapter == targetBlockIdx
													}
													if (targetStreamIdx >= 0) {
														scope.launch { listState.scrollToItem(targetStreamIdx) }
													}
												}
											},
											colors = SliderDefaults.colors(
												thumbColor = cs.primary,
												activeTrackColor = cs.primary,
												inactiveTrackColor = cs.surfaceContainerHighest,
											),
											modifier = Modifier
												.weight(1f)
												.padding(horizontal = 10.dp),
										)
									}

									NovelBarControl.NEXT_CHAPTER -> {
										IconButton(
											onClick = { if (hasNext) callbacks.onSelectChapter(activeChapterIndex + 1) },
											enabled = hasNext,
											modifier = Modifier.size(48.dp),
										) {
											Icon(
												painter = painterResource(R.drawable.ic_action_skip),
												contentDescription = "Next chapter",
												tint = if (hasNext) cs.onSurface else cs.onSurface.copy(alpha = 0.38f),
											)
										}
									}

									NovelBarControl.CHAPTERS -> {
										IconButton(
											onClick = {
												chaptersInitialTab = 0
												showChaptersSheet = true
											},
											modifier = Modifier.size(48.dp),
										) {
											Icon(
												painter = painterResource(R.drawable.ic_list),
												contentDescription = "Chapters",
												tint = cs.onSurface,
											)
										}
									}

									NovelBarControl.TIMER -> {
										IconButton(
											onClick = { autoScrollActive = !autoScrollActive },
											colors = if (autoScrollActive) {
												IconButtonDefaults.filledTonalIconButtonColors(
													containerColor = cs.primary,
													contentColor = cs.onPrimary,
												)
											} else {
												IconButtonDefaults.iconButtonColors(contentColor = cs.onSurface)
											},
											modifier = Modifier.size(48.dp),
										) {
											Icon(
												painter = painterResource(if (autoScrollActive) R.drawable.ic_timer_run else R.drawable.ic_timer),
												contentDescription = "Auto-scroll",
											)
										}
									}

									NovelBarControl.TTS -> {
										IconButton(
											onClick = {
												if (ttsActive) {
													stopTts()
												} else {
													val startIdx = listState.firstVisibleItemIndex.coerceIn(0, max(0, streamItems.lastIndex))
													speakFrom(startIdx)
												}
											},
											colors = if (ttsActive) {
												IconButtonDefaults.filledTonalIconButtonColors(
													containerColor = cs.primary,
													contentColor = cs.onPrimary,
												)
											} else {
												IconButtonDefaults.iconButtonColors(contentColor = cs.onSurface)
											},
											modifier = Modifier.size(48.dp),
										) {
											Icon(
												painter = painterResource(R.drawable.ic_read_aloud),
												contentDescription = "Read aloud",
											)
										}
									}

									NovelBarControl.BOOKMARK -> {
										IconButton(
											onClick = {
												val curItem = activeItem
												val blockIdx = (curItem as? StreamItem.BlockItem)?.blockIndexInChapter ?: 0
												val excerpt = (curItem as? StreamItem.BlockItem)?.let { blockPlainText(it.block).take(90) }
													?.ifBlank { activeChapterTitle }
													?: activeChapterTitle
												if (isCurrentBookmarked) {
													persistNovelBookmarkChange(addonDataDir) { list ->
														list.removeAll { it.bookTitle == state.bookTitle && it.chapterIndex == activeChapterIndex }
													}
												} else {
													persistNovelBookmarkChange(addonDataDir) { list ->
														list.add(
															NovelBookmark(
																id = "${activeChapterIndex}_${System.currentTimeMillis()}",
																bookTitle = state.bookTitle,
																chapterIndex = activeChapterIndex,
																chapterTitle = activeChapterTitle.ifBlank { "Chapter ${activeChapterIndex + 1}" },
																blockIndex = blockIdx,
																excerpt = excerpt,
																createdAt = System.currentTimeMillis(),
															),
														)
													}
												}
												bookmarks = loadNovelBookmarks(addonDataDir, state.bookTitle)
											},
											modifier = Modifier.size(48.dp),
										) {
											Icon(
												painter = painterResource(
													if (isCurrentBookmarked) R.drawable.ic_bookmark_checked else R.drawable.ic_bookmark,
												),
												contentDescription = "Bookmark",
												tint = if (isCurrentBookmarked) cs.primary else cs.onSurface,
											)
										}
									}

									NovelBarControl.HIGHLIGHTS -> {
										IconButton(
											onClick = {
												chaptersInitialTab = 1
												showChaptersSheet = true
											},
											modifier = Modifier.size(48.dp),
										) {
											Icon(
												painter = painterResource(R.drawable.ic_edit),
												contentDescription = "Highlights",
												tint = cs.onSurface,
											)
										}
									}

									NovelBarControl.OPTIONS -> {
										IconButton(
											onClick = { showConfigSheet = true },
											modifier = Modifier.size(48.dp),
										) {
											Icon(
												painter = painterResource(R.drawable.ic_more_vert),
												contentDescription = "Reader options",
												tint = cs.onSurface,
											)
										}
									}
								}
							}
						}
					}
				}
			}
		}
	}

	// Kuroha M3E Novel Config Sheet (opened from Top 3-dot Menu -> Reader options)
	if (showConfigSheet) {
		NovelConfigBottomSheet(
			prefs = prefs,
			isCurrentBookmarked = isCurrentBookmarked,
			autoScrollActive = autoScrollActive,
			ttsActive = ttsActive,
			availableVoices = availableVoices,
			onUpdatePrefs = ::updatePrefs,
			onToggleBookmark = {
				val curItem = activeItem
				val blockIdx = (curItem as? StreamItem.BlockItem)?.blockIndexInChapter ?: 0
				val excerpt = (curItem as? StreamItem.BlockItem)?.let { blockPlainText(it.block).take(90) }
					?.ifBlank { activeChapterTitle }
					?: activeChapterTitle
				if (isCurrentBookmarked) {
					persistNovelBookmarkChange(addonDataDir) { list ->
						list.removeAll { it.bookTitle == state.bookTitle && it.chapterIndex == activeChapterIndex }
					}
				} else {
					persistNovelBookmarkChange(addonDataDir) { list ->
						list.add(
							NovelBookmark(
								id = "${activeChapterIndex}_${System.currentTimeMillis()}",
								bookTitle = state.bookTitle,
								chapterIndex = activeChapterIndex,
								chapterTitle = activeChapterTitle.ifBlank { "Chapter ${activeChapterIndex + 1}" },
								blockIndex = blockIdx,
								excerpt = excerpt,
								createdAt = System.currentTimeMillis(),
							),
						)
					}
				}
				bookmarks = loadNovelBookmarks(addonDataDir, state.bookTitle)
			},
			onToggleAutoScroll = {
				autoScrollActive = !autoScrollActive
				showConfigSheet = false
			},
			onToggleTts = {
				if (ttsActive) {
					stopTts()
				} else {
					val startIdx = listState.firstVisibleItemIndex.coerceIn(0, max(0, streamItems.lastIndex))
					speakFrom(startIdx)
				}
				showConfigSheet = false
			},
			onPickCustomFont = {
				callbacks.onPickCustomFont { path ->
					if (!path.isNullOrBlank()) {
						updatePrefs { it.copy(fontFamily = "custom", customFontPath = path) }
					}
				}
			},
			onOpenFullSettings = {
				showConfigSheet = false
				openFullReaderSettings()
			},
			onDismiss = { showConfigSheet = false },
		)
	}

	// Kuroha M3E 3-Tab Chapters / Highlights / Bookmarks Sheet (exact Manga Reader ChaptersPagesSheet design)
	if (showChaptersSheet) {
		NovelChaptersBookmarksSheet(
			chapters = state.chapters,
			currentChapterIndex = activeChapterIndex,
			highlights = highlights,
			bookmarks = bookmarks,
			initialTab = chaptersInitialTab,
			onSelectChapter = { idx ->
				showChaptersSheet = false
				chromeVisible = false
				callbacks.onSelectChapter(idx)
			},
			onSelectHighlight = { hl ->
				showChaptersSheet = false
				chromeVisible = false
				val targetStreamIdx = streamItems.indexOfFirst {
					it is StreamItem.BlockItem && it.chapterIndex == hl.chapterIndex && it.blockIndexInChapter == hl.blockIndex
				}
				if (targetStreamIdx >= 0) {
					scope.launch { listState.animateScrollToItem(targetStreamIdx) }
				} else {
					callbacks.onSelectChapter(hl.chapterIndex)
				}
			},
			onDeleteHighlight = { hl ->
				persistNovelHighlightChange(addonDataDir) { list ->
					list.removeAll { it.id == hl.id }
				}
				highlights = loadNovelHighlights(addonDataDir, state.bookTitle)
			},
			onSelectBookmark = { bm ->
				showChaptersSheet = false
				chromeVisible = false
				val targetStreamIdx = streamItems.indexOfFirst {
					it is StreamItem.BlockItem && it.chapterIndex == bm.chapterIndex && it.blockIndexInChapter == bm.blockIndex
				}
				if (targetStreamIdx >= 0) {
					scope.launch { listState.animateScrollToItem(targetStreamIdx) }
				} else {
					callbacks.onSelectChapter(bm.chapterIndex)
				}
			},
			onDeleteBookmark = { bm ->
				persistNovelBookmarkChange(addonDataDir) { list ->
					list.removeAll { it.id == bm.id }
				}
				bookmarks = loadNovelBookmarks(addonDataDir, state.bookTitle)
			},
			onDismiss = { showChaptersSheet = false },
		)
	}
}

@Composable
private fun NovelBlockView(
	block: NovelBlock,
	prefs: NovelPrefs,
	palette: NovelThemePalette,
	fontFamily: FontFamily,
	bodyTextAlign: TextAlign,
	highlightQuery: String,
	highlightColor: Color,
	modifier: Modifier = Modifier,
) {
	when (block) {
		is NovelBlock.Paragraph -> {
			val styled = remember(block.text, prefs.bionicReading, highlightQuery, highlightColor) {
				applyBionicAndHighlight(block.text, prefs.bionicReading, highlightQuery, highlightColor)
			}
			Text(
				text = styled,
				fontSize = prefs.fontSizeSp.sp,
				lineHeight = (prefs.fontSizeSp * prefs.lineHeightMultiplier).sp,
				fontFamily = fontFamily,
				color = palette.text,
				textAlign = bodyTextAlign,
				style = MaterialTheme.typography.bodyLarge.copy(
					textIndent = if (prefs.paragraphIndentDp > 0f) {
						TextIndent(firstLine = prefs.paragraphIndentDp.sp)
					} else {
						TextIndent.None
					},
				),
				modifier = modifier.padding(bottom = prefs.paragraphSpacingDp.dp),
			)
		}

		is NovelBlock.Heading -> {
			val styled = remember(block.text, highlightQuery, highlightColor) {
				applyBionicAndHighlight(block.text, false, highlightQuery, highlightColor)
			}
			val sizeDelta = when (block.level) {
				1 -> 6f
				2 -> 4f
				else -> 2f
			}
			Text(
				text = styled,
				fontSize = (prefs.fontSizeSp + sizeDelta).sp,
				lineHeight = ((prefs.fontSizeSp + sizeDelta) * 1.3f).sp,
				fontFamily = fontFamily,
				fontWeight = FontWeight.Bold,
				color = palette.text,
				modifier = modifier.padding(top = 18.dp, bottom = 10.dp),
			)
		}

		is NovelBlock.BlockQuote -> {
			val styled = remember(block.text, prefs.bionicReading, highlightQuery, highlightColor) {
				applyBionicAndHighlight(block.text, prefs.bionicReading, highlightQuery, highlightColor)
			}
			Row(
				modifier = modifier
					.padding(vertical = 8.dp)
					.fillMaxWidth(),
			) {
				Box(
					modifier = Modifier
						.width(3.dp)
						.height(44.dp)
						.clip(CircleShape)
						.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
				)
				Spacer(Modifier.width(12.dp))
				Text(
					text = styled,
					fontSize = (prefs.fontSizeSp - 1f).sp,
					lineHeight = ((prefs.fontSizeSp - 1f) * prefs.lineHeightMultiplier).sp,
					fontFamily = fontFamily,
					fontStyle = FontStyle.Italic,
					color = palette.secondary,
					textAlign = bodyTextAlign,
					modifier = Modifier.weight(1f),
				)
			}
		}

		is NovelBlock.SceneBreak -> {
			Box(
				modifier = modifier
					.fillMaxWidth()
					.padding(vertical = 18.dp),
				contentAlignment = Alignment.Center,
			) {
				if (prefs.chapterDivider) {
					HorizontalDivider(
						modifier = Modifier.width(88.dp),
						thickness = 1.dp,
						color = palette.secondary.copy(alpha = 0.35f),
					)
				} else {
					Text(
						text = "· · ·",
						fontSize = prefs.fontSizeSp.sp,
						color = palette.secondary,
					)
				}
			}
		}
	}
}

private fun blockPlainText(block: NovelBlock): String = when (block) {
	is NovelBlock.Paragraph -> block.text.text
	is NovelBlock.Heading -> block.text.text
	is NovelBlock.BlockQuote -> block.text.text
	is NovelBlock.SceneBreak -> ""
}

private fun applyBionicAndHighlight(
	source: AnnotatedString,
	bionic: Boolean,
	query: String,
	highlightColor: Color,
): AnnotatedString {
	if (!bionic && query.isEmpty()) return source
	return buildAnnotatedString {
		append(source)
		val raw = source.text
		if (bionic) {
			var i = 0
			while (i < raw.length) {
				while (i < raw.length && !raw[i].isLetterOrDigit()) i++
				val start = i
				while (i < raw.length && raw[i].isLetterOrDigit()) i++
				val len = i - start
				if (len >= 2) {
					val boldLen = when {
						len <= 3 -> 1
						len <= 6 -> 2
						else -> (len * 0.4f).roundToInt().coerceAtLeast(3)
					}
					addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + boldLen)
				}
			}
		}
		if (query.isNotEmpty()) {
			var idx = raw.indexOf(query, ignoreCase = true)
			while (idx >= 0) {
				addStyle(
					SpanStyle(background = highlightColor),
					idx,
					idx + query.length,
				)
				idx = raw.indexOf(query, startIndex = idx + query.length, ignoreCase = true)
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NovelConfigBottomSheet(
	prefs: NovelPrefs,
	isCurrentBookmarked: Boolean,
	autoScrollActive: Boolean,
	ttsActive: Boolean,
	availableVoices: List<TtsVoiceOption>,
	onUpdatePrefs: ((NovelPrefs) -> NovelPrefs) -> Unit,
	onToggleBookmark: () -> Unit,
	onToggleAutoScroll: () -> Unit,
	onToggleTts: () -> Unit,
	onPickCustomFont: () -> Unit,
	onOpenFullSettings: () -> Unit,
	onDismiss: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
	var showThemeEditor by remember { mutableStateOf(false) }

	ModalBottomSheet(
		onDismissRequest = onDismiss,
		sheetState = sheetState,
		containerColor = cs.surface,
		contentColor = cs.onSurface,
		tonalElevation = 0.dp,
		shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
	) {
		CompositionLocalProvider(
			LocalSettingsItemColor provides cs.surfaceContainer,
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.navigationBarsPadding()
					.verticalScroll(rememberScrollState())
					.padding(horizontal = SheetContentPadding)
					.padding(top = 4.dp, bottom = 20.dp),
			) {
				if (showThemeEditor) {
					NovelThemeEditorContent(
						prefs = prefs,
						onUpdatePrefs = onUpdatePrefs,
						onBack = { showThemeEditor = false },
					)
				} else {
					// Matches Kuroha Manga Reader ReaderConfigSheet: SheetActionGrid at top + SettingsGroups
					SheetActionGrid(
						columns = 4,
						actions = listOf(
							SheetAction(
								icon = if (isCurrentBookmarked) R.drawable.ic_bookmark_checked else R.drawable.ic_bookmark,
								label = if (isCurrentBookmarked) "Bookmarked" else "Bookmark",
								checked = isCurrentBookmarked,
								onClick = onToggleBookmark,
							),
							SheetAction(
								icon = if (autoScrollActive) R.drawable.ic_timer_run else R.drawable.ic_timer,
								label = "Auto-scroll",
								checked = autoScrollActive,
								onClick = onToggleAutoScroll,
							),
							SheetAction(
								icon = R.drawable.ic_read_aloud,
								label = "Read aloud",
								checked = ttsActive,
								onClick = onToggleTts,
							),
							SheetAction(
								icon = R.drawable.ic_appearance,
								label = "Theme",
								checked = false,
								onClick = { showThemeEditor = true },
							),
						),
					)

					Spacer(Modifier.height(14.dp))

					SettingsGroup(title = "Layout") {
						item { pos ->
							ExpressiveChoiceRow(
								title = "Read mode",
								icon = R.drawable.ic_book_page,
								choices = listOf("scroll" to "Scroll", "paged" to "Paged"),
								selected = if (prefs.pagedMode) "paged" else "scroll",
								shape = pos.shape,
								onSelect = { id -> onUpdatePrefs { it.copy(pagedMode = id == "paged") } },
							)
						}
						item { pos ->
							ExpressiveChoiceRow(
								title = "Reading direction",
								icon = R.drawable.ic_screen_rotation,
								choices = listOf("ltr" to "Left to right", "rtl" to "Right to left"),
								selected = if (prefs.isRtl) "rtl" else "ltr",
								shape = pos.shape,
								onSelect = { id ->
									val rtl = id == "rtl"
									onUpdatePrefs {
										val align = when {
											rtl && it.textAlign == "left" -> "right"
											!rtl && it.textAlign == "right" -> "left"
											else -> it.textAlign
										}
										it.copy(isRtl = rtl, textAlign = align)
									}
								},
							)
						}
						item { pos ->
							ExpressiveChoiceRow(
								title = "Text alignment",
								icon = R.drawable.ic_list_detailed,
								choices = listOf(
									"justify" to "Justified",
									(if (prefs.isRtl) "right" else "left") to "Side",
								),
								selected = if (prefs.textAlign == "justify") "justify" else if (prefs.isRtl) "right" else "left",
								shape = pos.shape,
								onSelect = { id -> onUpdatePrefs { it.copy(textAlign = id) } },
							)
						}
					}

					Spacer(Modifier.height(14.dp))

					val customLabel = prefs.customFontPath?.let { File(it).nameWithoutExtension } ?: "Custom"
					SettingsGroup(title = "Typography") {
						item { pos ->
							ExpressiveChoiceRow(
								title = "Font family",
								icon = R.drawable.ic_title,
								choices = listOf(
									"serif" to "Serif",
									"sans" to "Sans",
									"mono" to "Mono",
									"system" to "System",
								),
								selected = prefs.fontFamily,
								shape = pos.shape,
								onSelect = { id -> onUpdatePrefs { it.copy(fontFamily = id) } },
							)
						}
						item { pos ->
							NavigationSettingsItem(
								title = "Custom font (.ttf / .otf)",
								subtitle = if (prefs.fontFamily == "custom" && prefs.customFontPath != null) {
									"Active: $customLabel"
								} else {
									"Import a font file from device storage"
								},
								icon = R.drawable.ic_title,
								shape = pos.shape,
								onClick = onPickCustomFont,
							)
						}
						item { pos ->
							InlineSliderSettingsRow(
								title = "Text size",
								value = prefs.fontSizeSp.roundToInt(),
								valueFrom = 12,
								valueTo = 34,
								stepSize = 1,
								unitSuffix = "sp",
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(fontSizeSp = v.toFloat()) } },
							)
						}
						item { pos ->
							InlineSliderSettingsRow(
								title = "Line height",
								value = (prefs.lineHeightMultiplier * 100f).roundToInt(),
								valueFrom = 110,
								valueTo = 240,
								stepSize = 10,
								unitSuffix = "%",
								valueLabel = { String.format(Locale.US, "%.1f×", it / 100f) },
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(lineHeightMultiplier = v / 100f) } },
							)
						}
						item { pos ->
							InlineSliderSettingsRow(
								title = "Paragraph spacing",
								value = prefs.paragraphSpacingDp.roundToInt(),
								valueFrom = 0,
								valueTo = 36,
								stepSize = 2,
								unitSuffix = "dp",
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(paragraphSpacingDp = v.toFloat()) } },
							)
						}
						item { pos ->
							InlineSliderSettingsRow(
								title = "Paragraph indent",
								value = prefs.paragraphIndentDp.roundToInt(),
								valueFrom = 0,
								valueTo = 32,
								stepSize = 4,
								unitSuffix = "dp",
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(paragraphIndentDp = v.toFloat()) } },
							)
						}
					}

					Spacer(Modifier.height(14.dp))

					SettingsGroup(title = "Margins & Speed") {
						item { pos ->
							InlineSliderSettingsRow(
								title = "Horizontal margin",
								value = prefs.horizontalPaddingDp.roundToInt(),
								valueFrom = 8,
								valueTo = 56,
								stepSize = 4,
								unitSuffix = "dp",
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(horizontalPaddingDp = v.toFloat()) } },
							)
						}
						item { pos ->
							InlineSliderSettingsRow(
								title = "Vertical margin",
								value = prefs.verticalPaddingDp.roundToInt(),
								valueFrom = 12,
								valueTo = 96,
								stepSize = 4,
								unitSuffix = "dp",
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(verticalPaddingDp = v.toFloat()) } },
							)
						}
						item { pos ->
							InlineSliderSettingsRow(
								title = "Auto-scroll speed",
								value = prefs.autoScrollSpeed.roundToInt(),
								valueFrom = 1,
								valueTo = 10,
								stepSize = 1,
								unitSuffix = "",
								valueLabel = { "$it / 10" },
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(autoScrollSpeed = v.toFloat()) } },
							)
						}
					}

					Spacer(Modifier.height(14.dp))

					SettingsGroup(title = "Reading Aids") {
						item { pos ->
							SwitchSettingsItem(
								title = "Bionic reading",
								subtitle = "Bold word beginnings to guide eye focus",
								checked = prefs.bionicReading,
								onCheckedChange = { c -> onUpdatePrefs { it.copy(bionicReading = c) } },
								icon = R.drawable.ic_bolt,
								shape = pos.shape,
							)
						}
						item { pos ->
							SwitchSettingsItem(
								title = "Paged tap gestures",
								subtitle = if (prefs.pagedMode) "Tap left or right edges to turn pages" else "Available in Paged mode",
								checked = prefs.pagedTapGestures,
								onCheckedChange = { c -> onUpdatePrefs { it.copy(pagedTapGestures = c) } },
								icon = R.drawable.ic_tap,
								shape = pos.shape,
								enabled = prefs.pagedMode,
							)
						}
						item { pos ->
							SwitchSettingsItem(
								title = "Chapter dividers",
								subtitle = "Show subtle dividers under titles and scene breaks",
								checked = prefs.chapterDivider,
								onCheckedChange = { c -> onUpdatePrefs { it.copy(chapterDivider = c) } },
								icon = R.drawable.ic_auto_fix,
								shape = pos.shape,
							)
						}
						item { pos ->
							SwitchSettingsItem(
								title = "Volume keys page turn",
								subtitle = "Use volume buttons to scroll up or down",
								checked = prefs.volumeKeyNav,
								onCheckedChange = { c -> onUpdatePrefs { it.copy(volumeKeyNav = c) } },
								icon = R.drawable.ic_tap_reorder,
								shape = pos.shape,
							)
						}
						item { pos ->
							SwitchSettingsItem(
								title = "Keep screen on",
								subtitle = "Prevent display sleep while reading",
								checked = prefs.keepScreenOn,
								onCheckedChange = { c -> onUpdatePrefs { it.copy(keepScreenOn = c) } },
								icon = R.drawable.ic_eye,
								shape = pos.shape,
							)
						}
						item { pos ->
							SwitchSettingsItem(
								title = "Top reading info bar",
								subtitle = "Show chapter progress and time remaining at top",
								checked = prefs.showInfoBar,
								onCheckedChange = { c -> onUpdatePrefs { it.copy(showInfoBar = c) } },
								icon = R.drawable.ic_info_outline,
								shape = pos.shape,
							)
						}
					}

					Spacer(Modifier.height(14.dp))

					var showLanguageDialog by remember { mutableStateOf(false) }
					var showVoiceDialog by remember { mutableStateOf(false) }

					val languageOptions = remember(availableVoices) {
						availableVoices
							.groupBy { it.localeTag }
							.map { (tag, list) ->
								Triple(tag, list.first().languageLabel, list.size)
							}
							.sortedBy { it.second }
					}

					val filteredVoices = remember(availableVoices, prefs.ttsLanguageTag) {
						val langTag = prefs.ttsLanguageTag
						if (langTag.isNullOrBlank()) {
							availableVoices
						} else {
							availableVoices.filter { it.localeTag.equals(langTag, ignoreCase = true) }
						}
					}

					val selectedLanguageLabel = remember(prefs.ttsLanguageTag, languageOptions) {
						val tag = prefs.ttsLanguageTag
						if (tag.isNullOrBlank()) {
							"System default (${Locale.getDefault().displayName})"
						} else {
							languageOptions.firstOrNull { it.first.equals(tag, ignoreCase = true) }?.second
								?: runCatching { Locale.forLanguageTag(tag).displayName }.getOrDefault(tag)
						}
					}

					val selectedVoiceLabel = remember(prefs.ttsVoiceName, filteredVoices, availableVoices) {
						val wanted = prefs.ttsVoiceName
						if (wanted.isNullOrBlank()) {
							if (filteredVoices.isEmpty()) "System default"
							else "System default (${filteredVoices.size} available)"
						} else {
							val match = availableVoices.firstOrNull { it.name == wanted }
							if (match != null) "${match.displayLabel} · ${match.languageLabel}" else wanted
						}
					}

					SettingsGroup(title = "Text-to-Speech") {
						item { pos ->
							InlineSliderSettingsRow(
								title = "Speech rate",
								value = (prefs.ttsSpeed * 100f).roundToInt(),
								valueFrom = 50,
								valueTo = 300,
								stepSize = 10,
								unitSuffix = "%",
								valueLabel = { String.format(Locale.US, "%.2g×", it / 100f) },
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(ttsSpeed = v / 100f) } },
							)
						}
						item { pos ->
							InlineSliderSettingsRow(
								title = "Pitch",
								value = (prefs.ttsPitch * 100f).roundToInt(),
								valueFrom = 50,
								valueTo = 200,
								stepSize = 10,
								unitSuffix = "%",
								valueLabel = { String.format(Locale.US, "%.2g×", it / 100f) },
								shape = pos.shape,
								onValueChange = { v -> onUpdatePrefs { it.copy(ttsPitch = v / 100f) } },
							)
						}
						if (languageOptions.isNotEmpty()) {
							item { pos ->
								NavigationSettingsItem(
									title = "Language",
									subtitle = selectedLanguageLabel,
									icon = R.drawable.ic_language,
									shape = pos.shape,
									onClick = { showLanguageDialog = true },
								)
							}
						}
						if (availableVoices.isNotEmpty()) {
							item { pos ->
								NavigationSettingsItem(
									title = "Voice",
									subtitle = selectedVoiceLabel,
									icon = R.drawable.ic_read_aloud,
									shape = pos.shape,
									onClick = { showVoiceDialog = true },
								)
							}
						}
					}

					if (showLanguageDialog) {
						AlertDialog(
							onDismissRequest = { showLanguageDialog = false },
							title = { Text("TTS Language") },
							text = {
								LazyColumn(
									modifier = Modifier.heightIn(max = 360.dp),
								) {
									item(key = "__system_default__") {
										val selected = prefs.ttsLanguageTag.isNullOrBlank()
										Row(
											modifier = Modifier
												.fillMaxWidth()
												.clickable {
													onUpdatePrefs { it.copy(ttsLanguageTag = null, ttsVoiceName = null) }
													showLanguageDialog = false
												}
												.padding(vertical = 8.dp, horizontal = 4.dp),
											verticalAlignment = Alignment.CenterVertically,
										) {
											RadioButton(
												selected = selected,
												onClick = {
													onUpdatePrefs { it.copy(ttsLanguageTag = null, ttsVoiceName = null) }
													showLanguageDialog = false
												},
											)
											Spacer(Modifier.width(8.dp))
											Column(modifier = Modifier.weight(1f)) {
												Text("System default", style = MaterialTheme.typography.bodyLarge)
												Text(
													Locale.getDefault().displayName,
													style = MaterialTheme.typography.bodySmall,
													color = MaterialTheme.colorScheme.onSurfaceVariant,
												)
											}
										}
									}
									items(languageOptions, key = { it.first }) { (tag, label, count) ->
										val selected = prefs.ttsLanguageTag.equals(tag, ignoreCase = true)
										Row(
											modifier = Modifier
												.fillMaxWidth()
												.clickable {
													onUpdatePrefs { it.copy(ttsLanguageTag = tag, ttsVoiceName = null) }
													showLanguageDialog = false
												}
												.padding(vertical = 8.dp, horizontal = 4.dp),
											verticalAlignment = Alignment.CenterVertically,
										) {
											RadioButton(
												selected = selected,
												onClick = {
													onUpdatePrefs { it.copy(ttsLanguageTag = tag, ttsVoiceName = null) }
													showLanguageDialog = false
												},
											)
											Spacer(Modifier.width(8.dp))
											Column(modifier = Modifier.weight(1f)) {
												Text(label, style = MaterialTheme.typography.bodyLarge)
												Text(
													"$count ${if (count == 1) "voice" else "voices"}",
													style = MaterialTheme.typography.bodySmall,
													color = MaterialTheme.colorScheme.onSurfaceVariant,
												)
											}
										}
									}
								}
							},
							confirmButton = {
								TextButton(onClick = { showLanguageDialog = false }) {
									Text("Close")
								}
							},
						)
					}

					if (showVoiceDialog) {
						AlertDialog(
							onDismissRequest = { showVoiceDialog = false },
							title = { Text("TTS Voice") },
							text = {
								LazyColumn(
									modifier = Modifier.heightIn(max = 360.dp),
								) {
									item(key = "__default_voice__") {
										val selected = prefs.ttsVoiceName.isNullOrBlank()
										Row(
											modifier = Modifier
												.fillMaxWidth()
												.clickable {
													onUpdatePrefs { it.copy(ttsVoiceName = null) }
													showVoiceDialog = false
												}
												.padding(vertical = 8.dp, horizontal = 4.dp),
											verticalAlignment = Alignment.CenterVertically,
										) {
											RadioButton(
												selected = selected,
												onClick = {
													onUpdatePrefs { it.copy(ttsVoiceName = null) }
													showVoiceDialog = false
												},
											)
											Spacer(Modifier.width(8.dp))
											Column(modifier = Modifier.weight(1f)) {
												Text("System default", style = MaterialTheme.typography.bodyLarge)
												Text(
													"Best matching voice for selected language",
													style = MaterialTheme.typography.bodySmall,
													color = MaterialTheme.colorScheme.onSurfaceVariant,
												)
											}
										}
									}
									items(filteredVoices, key = { it.name }) { voice ->
										val selected = prefs.ttsVoiceName == voice.name
										Row(
											modifier = Modifier
												.fillMaxWidth()
												.clickable {
													onUpdatePrefs {
														it.copy(
															ttsLanguageTag = it.ttsLanguageTag ?: voice.localeTag,
															ttsVoiceName = voice.name,
														)
													}
													showVoiceDialog = false
												}
												.padding(vertical = 8.dp, horizontal = 4.dp),
											verticalAlignment = Alignment.CenterVertically,
										) {
											RadioButton(
												selected = selected,
												onClick = {
													onUpdatePrefs {
														it.copy(
															ttsLanguageTag = it.ttsLanguageTag ?: voice.localeTag,
															ttsVoiceName = voice.name,
														)
													}
													showVoiceDialog = false
												},
											)
											Spacer(Modifier.width(8.dp))
											Column(modifier = Modifier.weight(1f)) {
												Text(voice.displayLabel, style = MaterialTheme.typography.bodyLarge)
												Text(
													voice.languageLabel,
													style = MaterialTheme.typography.bodySmall,
													color = MaterialTheme.colorScheme.onSurfaceVariant,
												)
											}
										}
									}
								}
							},
							confirmButton = {
								TextButton(onClick = { showVoiceDialog = false }) {
									Text("Close")
								}
							},
						)
					}

					Spacer(Modifier.height(14.dp))

					SettingsGroup {
						item { pos ->
							NavigationSettingsItem(
								title = "Novel reader settings",
								subtitle = "Open full reader settings in Settings → Novels",
								icon = R.drawable.ic_settings,
								shape = pos.shape,
								onClick = onOpenFullSettings,
							)
						}
					}
				}
			}
		}
	}
}

@Composable
private fun NovelThemeEditorContent(
	prefs: NovelPrefs,
	onUpdatePrefs: ((NovelPrefs) -> NovelPrefs) -> Unit,
	onBack: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(bottom = 12.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		IconButton(onClick = onBack) {
			Icon(
				painter = painterResource(R.drawable.ic_arrow_back),
				contentDescription = "Back",
				tint = cs.onSurface,
			)
		}
		Text(
			text = "Reader Theme",
			style = MaterialTheme.typography.titleMedium,
			fontWeight = FontWeight.SemiBold,
			color = cs.onSurface,
		)
	}

	Surface(
		shape = MaterialTheme.shapes.large,
		color = cs.surfaceContainer,
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier.padding(16.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			Text("Presets", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceBetween,
			) {
				PRESET_THEMES.forEach { preset ->
					val selected = prefs.theme == preset.id
					val swatchBg = when (preset.id) {
						"system" -> cs.background
						"custom" -> Color(prefs.customBgArgb)
						else -> preset.bg
					}
					val swatchFg = when (preset.id) {
						"system" -> cs.onBackground
						"custom" -> Color(prefs.customTextArgb)
						else -> preset.text
					}
					Column(
						horizontalAlignment = Alignment.CenterHorizontally,
						verticalArrangement = Arrangement.spacedBy(4.dp),
						modifier = Modifier.clickable(
							interactionSource = remember { MutableInteractionSource() },
							indication = null,
						) {
							onUpdatePrefs { it.copy(theme = preset.id) }
						},
					) {
						Box(
							modifier = Modifier
								.size(38.dp)
								.clip(CircleShape)
								.background(swatchBg)
								.border(
									width = if (selected) 2.5.dp else 1.dp,
									color = if (selected) cs.primary else cs.outlineVariant,
									shape = CircleShape,
								),
							contentAlignment = Alignment.Center,
						) {
							Text(
								text = "Aa",
								fontSize = 11.sp,
								fontWeight = FontWeight.SemiBold,
								color = swatchFg,
							)
						}
						Text(
							text = preset.label,
							style = MaterialTheme.typography.labelSmall,
							color = if (selected) cs.primary else cs.onSurfaceVariant,
							fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
						)
					}
				}
			}

			if (prefs.theme == "custom") {
				HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
				Text("Custom background", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					CUSTOM_BG_SWATCHES.forEach { argb ->
						val selected = prefs.customBgArgb == argb
						Box(
							modifier = Modifier
								.size(32.dp)
								.clip(CircleShape)
								.background(Color(argb))
								.border(
									width = if (selected) 2.5.dp else 1.dp,
									color = if (selected) cs.primary else cs.outlineVariant,
									shape = CircleShape,
								)
								.clickable { onUpdatePrefs { it.copy(theme = "custom", customBgArgb = argb) } },
						)
					}
				}
				Text("Custom text color", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					CUSTOM_TEXT_SWATCHES.forEach { argb ->
						val selected = prefs.customTextArgb == argb
						Box(
							modifier = Modifier
								.size(32.dp)
								.clip(CircleShape)
								.background(Color(argb))
								.border(
									width = if (selected) 2.5.dp else 1.dp,
									color = if (selected) cs.primary else cs.outlineVariant,
									shape = CircleShape,
								)
								.clickable { onUpdatePrefs { it.copy(theme = "custom", customTextArgb = argb) } },
						)
					}
				}
			}
		}
	}
}

@Composable
internal fun ExpressiveChoiceRow(
	title: String,
	choices: List<Pair<String, String>>,
	selected: String,
	shape: androidx.compose.ui.graphics.Shape,
	@DrawableRes icon: Int? = null,
	onSelect: (String) -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val containerColor = LocalSettingsItemColor.current ?: cs.surfaceContainer
	Surface(
		shape = shape,
		color = containerColor,
		modifier = Modifier.fillMaxWidth(),
	) {
		Column(
			modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				if (icon != null) {
					Icon(
						painter = painterResource(icon),
						contentDescription = null,
						tint = cs.onSurfaceVariant,
						modifier = Modifier.size(20.dp),
					)
				}
				Text(
					text = title,
					style = MaterialTheme.typography.bodyLarge,
					color = cs.onSurface,
				)
			}
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(2.dp),
			) {
				choices.forEachIndexed { idx, (id, label) ->
					val isSelected = selected == id
					val startCorner = if (idx == 0) 20.dp else 4.dp
					val endCorner = if (idx == choices.lastIndex) 20.dp else 4.dp
					Surface(
						onClick = { onSelect(id) },
						shape = RoundedCornerShape(
							topStart = startCorner,
							bottomStart = startCorner,
							topEnd = endCorner,
							bottomEnd = endCorner,
						),
						color = if (isSelected) cs.primary else cs.surfaceContainerLow,
						modifier = Modifier
							.weight(1f)
							.height(38.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Text(
								text = label,
								style = MaterialTheme.typography.labelLarge,
								fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
								color = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}
				}
			}
		}
	}
}

private fun groupedM3eCardShape(index: Int, totalCount: Int): RoundedCornerShape {
	val outer = 24.dp
	val inner = 4.dp
	return when {
		totalCount <= 1 -> RoundedCornerShape(outer)
		index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
		index == totalCount - 1 -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
		else -> RoundedCornerShape(inner)
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NovelChaptersBookmarksSheet(
	chapters: List<NovelChapterItem>,
	currentChapterIndex: Int,
	highlights: List<NovelHighlight>,
	bookmarks: List<NovelBookmark>,
	initialTab: Int,
	onSelectChapter: (Int) -> Unit,
	onSelectHighlight: (NovelHighlight) -> Unit,
	onDeleteHighlight: (NovelHighlight) -> Unit,
	onSelectBookmark: (NovelBookmark) -> Unit,
	onDeleteBookmark: (NovelBookmark) -> Unit,
	onDismiss: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
	val pagerState = rememberPagerState(initialPage = initialTab.coerceIn(0, 2), pageCount = { 3 })
	var showSearch by remember { mutableStateOf(false) }
	var showQuickActions by remember { mutableStateOf(false) }
	var query by remember { mutableStateOf("") }
	var reversed by remember { mutableStateOf(false) }
	val bookmarkedChapters = remember(bookmarks) { bookmarks.map { it.chapterIndex }.toSet() }
	val highlightedChapters = remember(highlights) { highlights.map { it.chapterIndex }.toSet() }

	val filteredChapters = remember(chapters, query, reversed) {
		val base = chapters.mapIndexed { idx, item -> idx to item }
		val searched = if (query.isBlank()) base else base.filter { (_, item) ->
			item.name.contains(query, ignoreCase = true)
		}
		if (reversed) searched.reversed() else searched
	}

	val chaptersListState = rememberLazyListState()
	val scope = rememberCoroutineScope()
	LaunchedEffect(currentChapterIndex, reversed, query) {
		if (query.isBlank() && filteredChapters.isNotEmpty()) {
			val pos = filteredChapters.indexOfFirst { it.first == currentChapterIndex }
			if (pos >= 0) chaptersListState.scrollToItem((pos - 2).coerceAtLeast(0))
		}
	}

	// Exact match to Kuroha Manga Reader ChaptersPagesSheet (Widget.Kotatsu.BottomSheet.Details + ThemeOverlay.Kotatsu.RaisedContainers + ChapterListItemAD)
	ModalBottomSheet(
		onDismissRequest = onDismiss,
		sheetState = sheetState,
		containerColor = cs.surfaceContainerLow,
		contentColor = cs.onSurface,
		tonalElevation = 0.dp,
		shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
	) {
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.navigationBarsPadding()
				.padding(bottom = 12.dp),
		) {
			// Top control bar: Left = 3 icon-only tabs (Chapters | Highlights | Bookmarks), Right = connected [Search][⋮]
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 6.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Row(
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					listOf(
						Triple(0, R.drawable.ic_list, "Chapters"),
						Triple(1, R.drawable.ic_edit, "Highlights"),
						Triple(2, R.drawable.ic_bookmark, "Bookmarks"),
					).forEach { (tabIdx, iconRes, desc) ->
						val active = pagerState.currentPage == tabIdx
						val pillBg by animateColorAsState(
							targetValue = if (active) cs.surfaceContainerHigh else Color.Transparent,
							animationSpec = tween(200),
							label = "chapter_tab_pill",
						)
						val iconTint by animateColorAsState(
							targetValue = if (active) cs.onSurface else cs.onSurfaceVariant,
							animationSpec = tween(200),
							label = "chapter_tab_icon",
						)
						Surface(
							onClick = { scope.launch { pagerState.animateScrollToPage(tabIdx) } },
							shape = RoundedCornerShape(14.dp),
							color = pillBg,
							modifier = Modifier.size(width = 60.dp, height = 42.dp),
						) {
							Box(contentAlignment = Alignment.Center) {
								Icon(
									painter = painterResource(iconRes),
									contentDescription = desc,
									tint = iconTint,
									modifier = Modifier.size(22.dp),
								)
							}
						}
					}
				}

				Spacer(Modifier.weight(1f))

				// Connected M3E split-shape [Search] [⋮] icon buttons
				Row(
					horizontalArrangement = Arrangement.spacedBy(2.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Surface(
						onClick = {
							showSearch = !showSearch
							if (!showSearch) query = ""
						},
						shape = RoundedCornerShape(
							topStart = 22.dp,
							bottomStart = 22.dp,
							topEnd = 6.dp,
							bottomEnd = 6.dp,
						),
						color = if (showSearch) cs.secondaryContainer else cs.surfaceContainerHigh,
						modifier = Modifier.size(44.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								painter = painterResource(if (showSearch) R.drawable.ic_close else R.drawable.ic_search),
								contentDescription = "Search",
								tint = if (showSearch) cs.onSecondaryContainer else cs.onSurface,
								modifier = Modifier.size(20.dp),
							)
						}
					}

					Surface(
						onClick = { showQuickActions = !showQuickActions },
						shape = RoundedCornerShape(
							topStart = 6.dp,
							bottomStart = 6.dp,
							topEnd = 22.dp,
							bottomEnd = 22.dp,
						),
						color = if (showQuickActions) cs.secondaryContainer else cs.surfaceContainerHigh,
						modifier = Modifier.size(44.dp),
					) {
						Box(contentAlignment = Alignment.Center) {
							Icon(
								painter = painterResource(R.drawable.ic_more_vert),
								contentDescription = "Chapter actions",
								tint = if (showQuickActions) cs.onSecondaryContainer else cs.onSurface,
								modifier = Modifier.size(20.dp),
							)
						}
					}
				}
			}

			AnimatedVisibility(
				visible = showQuickActions,
				enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
				exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 16.dp, vertical = 4.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					Surface(
						onClick = { reversed = !reversed },
						shape = CircleShape,
						color = if (reversed) cs.secondaryContainer else cs.surfaceContainerHigh,
						modifier = Modifier.weight(1f),
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
							horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(
								painter = painterResource(if (reversed) R.drawable.ic_sort_asc else R.drawable.ic_sort_desc),
								contentDescription = null,
								tint = if (reversed) cs.onSecondaryContainer else cs.onSurface,
								modifier = Modifier.size(18.dp),
							)
							Text(
								text = if (reversed) "Oldest first" else "Newest first",
								style = MaterialTheme.typography.labelLarge,
								color = if (reversed) cs.onSecondaryContainer else cs.onSurface,
							)
						}
					}
					Surface(
						onClick = {
							scope.launch {
								if (pagerState.currentPage != 0) pagerState.animateScrollToPage(0)
								val pos = filteredChapters.indexOfFirst { it.first == currentChapterIndex }
								if (pos >= 0) chaptersListState.animateScrollToItem((pos - 2).coerceAtLeast(0))
							}
						},
						shape = CircleShape,
						color = cs.surfaceContainerHigh,
						modifier = Modifier.weight(1f),
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
							horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(
								painter = painterResource(R.drawable.ic_eye),
								contentDescription = null,
								tint = cs.onSurface,
								modifier = Modifier.size(18.dp),
							)
							Text(
								text = "Current chapter",
								style = MaterialTheme.typography.labelLarge,
								color = cs.onSurface,
							)
						}
					}
				}
			}

			AnimatedVisibility(
				visible = showSearch,
				enter = expandVertically(tween(200, easing = FastOutSlowInEasing)) + fadeIn(tween(160)),
				exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(140)),
			) {
				OutlinedTextField(
					value = query,
					onValueChange = { query = it },
					placeholder = {
						Text(
							when (pagerState.currentPage) {
								0 -> "Search chapters"
								1 -> "Search highlights"
								else -> "Search bookmarks"
							},
						)
					},
					singleLine = true,
					shape = CircleShape,
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 14.dp, vertical = 6.dp),
				)
			}

			Spacer(Modifier.height(6.dp))

			// Smooth ViewPager2-equivalent HorizontalPager transition across Chapters | Highlights | Bookmarks
			HorizontalPager(
				state = pagerState,
				modifier = Modifier
					.fillMaxWidth()
					.height(460.dp),
			) { page ->
				when (page) {
					0 -> {
						LazyColumn(
							state = chaptersListState,
							modifier = Modifier.fillMaxSize(),
							verticalArrangement = Arrangement.spacedBy(2.dp),
							contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
						) {
							itemsIndexed(
								items = filteredChapters,
								key = { _, pair -> "ch_${pair.first}" },
							) { pos, (idx, item) ->
								val isCurrent = idx == currentChapterIndex
								val isRead = idx < currentChapterIndex
								val isBookmarked = idx in bookmarkedChapters
								val hasHighlight = idx in highlightedChapters
								val cardColor = when {
									isCurrent -> cs.surfaceContainerHighest
									isRead -> cs.surfaceContainerLow
									else -> cs.surfaceContainer
								}
								val titleColor = when {
									isCurrent -> cs.primary
									isRead -> cs.onSurfaceVariant
									else -> cs.onSurface
								}
								val subtitleColor = when {
									isCurrent -> cs.primary
									isRead -> cs.onSurfaceVariant.copy(alpha = 0.8f)
									else -> cs.onSurfaceVariant
								}
								Surface(
									onClick = { onSelectChapter(idx) },
									shape = groupedM3eCardShape(pos, filteredChapters.size),
									color = cardColor,
									modifier = Modifier.fillMaxWidth(),
								) {
									Row(
										modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
										verticalAlignment = Alignment.CenterVertically,
									) {
										if (isCurrent) {
											Box(
												modifier = Modifier
													.padding(end = 12.dp)
													.width(4.dp)
													.height(28.dp)
													.clip(CircleShape)
													.background(cs.primary),
											)
										}
										Column(
											modifier = Modifier
												.weight(1f)
												.padding(end = 8.dp),
										) {
											Text(
												text = item.name,
												style = MaterialTheme.typography.bodyLarge,
												fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal,
												color = titleColor,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
											)
											Spacer(Modifier.height(2.dp))
											Text(
												text = buildString {
													append("#${idx + 1}")
													item.releaseTime?.takeIf { it.isNotBlank() }?.let {
														append(" · ")
														append(it)
													}
												},
												style = MaterialTheme.typography.bodySmall,
												color = subtitleColor,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
											)
										}
										if (hasHighlight) {
											Icon(
												painter = painterResource(R.drawable.ic_edit),
												contentDescription = "Has highlights",
												tint = cs.tertiary,
												modifier = Modifier
													.padding(end = if (isBookmarked) 6.dp else 0.dp)
													.size(18.dp),
											)
										}
										if (isBookmarked) {
											Icon(
												painter = painterResource(R.drawable.ic_bookmark_added),
												contentDescription = "Bookmarked",
												tint = cs.primary,
												modifier = Modifier.size(18.dp),
											)
										}
									}
								}
							}
						}
					}

					1 -> {
						val filteredHighlights = remember(highlights, query) {
							if (query.isBlank()) highlights else highlights.filter {
								it.excerpt.contains(query, ignoreCase = true) ||
									it.chapterTitle.contains(query, ignoreCase = true)
							}
						}
						if (filteredHighlights.isEmpty()) {
							Box(
								modifier = Modifier.fillMaxSize(),
								contentAlignment = Alignment.Center,
							) {
								Column(
									horizontalAlignment = Alignment.CenterHorizontally,
									verticalArrangement = Arrangement.spacedBy(8.dp),
									modifier = Modifier.padding(24.dp),
								) {
									Icon(
										painter = painterResource(R.drawable.ic_edit),
										contentDescription = null,
										tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
										modifier = Modifier.size(32.dp),
									)
									Text(
										text = "No highlights yet. Long-press any paragraph while reading to highlight it.",
										style = MaterialTheme.typography.bodyMedium,
										color = cs.onSurfaceVariant,
										textAlign = TextAlign.Center,
									)
								}
							}
						} else {
							LazyColumn(
								modifier = Modifier.fillMaxSize(),
								verticalArrangement = Arrangement.spacedBy(2.dp),
								contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
							) {
								itemsIndexed(
									items = filteredHighlights,
									key = { _, hl -> hl.id },
								) { pos, hl ->
									Surface(
										onClick = { onSelectHighlight(hl) },
										shape = groupedM3eCardShape(pos, filteredHighlights.size),
										color = cs.surfaceContainer,
										modifier = Modifier.fillMaxWidth(),
									) {
										Row(
											modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
											verticalAlignment = Alignment.CenterVertically,
										) {
											Box(
												modifier = Modifier
													.padding(end = 12.dp)
													.width(4.dp)
													.height(36.dp)
													.clip(CircleShape)
													.background(cs.tertiary),
											)
											Column(modifier = Modifier.weight(1f)) {
												Text(
													text = hl.excerpt,
													style = MaterialTheme.typography.bodyMedium,
													color = cs.onSurface,
													maxLines = 3,
													overflow = TextOverflow.Ellipsis,
												)
												Spacer(Modifier.height(4.dp))
												Text(
													text = "${hl.chapterTitle} · #${hl.chapterIndex + 1}",
													style = MaterialTheme.typography.bodySmall,
													color = cs.onSurfaceVariant,
													maxLines = 1,
													overflow = TextOverflow.Ellipsis,
												)
											}
											IconButton(onClick = { onDeleteHighlight(hl) }) {
												Icon(
													painter = painterResource(R.drawable.ic_delete),
													contentDescription = "Remove highlight",
													tint = cs.onSurfaceVariant,
													modifier = Modifier.size(20.dp),
												)
											}
										}
									}
								}
							}
						}
					}

					else -> {
						val filteredBookmarks = remember(bookmarks, query) {
							if (query.isBlank()) bookmarks else bookmarks.filter {
								it.chapterTitle.contains(query, ignoreCase = true) ||
									it.excerpt.contains(query, ignoreCase = true)
							}
						}
						if (filteredBookmarks.isEmpty()) {
							Box(
								modifier = Modifier.fillMaxSize(),
								contentAlignment = Alignment.Center,
							) {
								Column(
									horizontalAlignment = Alignment.CenterHorizontally,
									verticalArrangement = Arrangement.spacedBy(8.dp),
									modifier = Modifier.padding(24.dp),
								) {
									Icon(
										painter = painterResource(R.drawable.ic_bookmark),
										contentDescription = null,
										tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
										modifier = Modifier.size(32.dp),
									)
									Text(
										text = "No bookmarks yet. Bookmark a chapter from Reader Options.",
										style = MaterialTheme.typography.bodyMedium,
										color = cs.onSurfaceVariant,
										textAlign = TextAlign.Center,
									)
								}
							}
						} else {
							LazyColumn(
								modifier = Modifier.fillMaxSize(),
								verticalArrangement = Arrangement.spacedBy(2.dp),
								contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
							) {
								itemsIndexed(
									items = filteredBookmarks,
									key = { _, bm -> bm.id },
								) { pos, bm ->
									Surface(
										onClick = { onSelectBookmark(bm) },
										shape = groupedM3eCardShape(pos, filteredBookmarks.size),
										color = cs.surfaceContainer,
										modifier = Modifier.fillMaxWidth(),
									) {
										Row(
											modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
											verticalAlignment = Alignment.CenterVertically,
										) {
											Column(modifier = Modifier.weight(1f)) {
												Text(
													text = bm.chapterTitle,
													style = MaterialTheme.typography.bodyLarge,
													fontWeight = FontWeight.Medium,
													color = cs.onSurface,
													maxLines = 1,
													overflow = TextOverflow.Ellipsis,
												)
												if (bm.excerpt.isNotBlank()) {
													Spacer(Modifier.height(3.dp))
													Text(
														text = bm.excerpt,
														style = MaterialTheme.typography.bodySmall,
														color = cs.onSurfaceVariant,
														maxLines = 2,
														overflow = TextOverflow.Ellipsis,
													)
												}
											}
											IconButton(onClick = { onDeleteBookmark(bm) }) {
												Icon(
													painter = painterResource(R.drawable.ic_delete),
													contentDescription = "Remove bookmark",
													tint = cs.onSurfaceVariant,
													modifier = Modifier.size(20.dp),
												)
											}
										}
									}
								}
							}
						}
					}
				}
			}
		}
	}
}
