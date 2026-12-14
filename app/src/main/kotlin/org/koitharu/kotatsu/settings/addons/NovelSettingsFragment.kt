package org.koitharu.kotatsu.settings.addons

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.novel.LocalEpubImporter
import org.koitharu.kotatsu.settings.compose.ActionSettingsItem
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.CategoryPalette
import org.koitharu.kotatsu.settings.compose.InlineSliderSettingsRow
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.SegmentedSettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import java.io.File
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class NovelSettingsFragment : BaseComposeSettingsFragment(R.string.novel_settings) {

	@Inject
	lateinit var epubImporter: LocalEpubImporter

	private var onCustomFontPicked: ((String) -> Unit)? = null

	private val fontPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		val cb = onCustomFontPicked
		onCustomFontPicked = null
		if (uri == null || cb == null) return@registerForActivityResult
		lifecycleScope.launch {
			val path = withContext(Dispatchers.IO) {
				runCatching {
					val dir = File(requireContext().filesDir, "novel_addon_data/fonts").apply { mkdirs() }
					val dest = File(dir, "custom_${System.currentTimeMillis()}.ttf")
					requireContext().contentResolver.openInputStream(uri)?.use { input ->
						dest.outputStream().use { output -> input.copyTo(output) }
					} ?: return@runCatching null
					dest.absolutePath
				}.getOrNull()
			}
			if (!path.isNullOrBlank()) cb(path)
		}
	}

	private val epubPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		if (uri == null) return@registerForActivityResult
		lifecycleScope.launch {
			epubImporter.importEpub(uri).onSuccess { manga ->
				Toast.makeText(requireContext(), "Imported \"${manga.title}\" to Library", Toast.LENGTH_SHORT).show()
				router.openReader(manga)
			}.onFailure { err ->
				Toast.makeText(requireContext(), err.message ?: "EPUB import failed", Toast.LENGTH_LONG).show()
			}
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				NovelSettingsScreen(
					onPickCustomFont = { cb ->
						onCustomFontPicked = cb
						fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*"))
					},
					onImportEpub = {
						epubPicker.launch(arrayOf("application/epub+zip", "application/octet-stream", "*/*"))
					},
				)
			}
		}
	}
}

private data class NovelReaderPrefsModel(
	val fontSizeSp: Float = 18f,
	val lineHeightMult: Float = 1.6f,
	val paragraphSpacingDp: Float = 12f,
	val sideMarginDp: Float = 20f,
	val fontFamilyKey: String = "serif",
	val customFontPath: String? = null,
	val justify: Boolean = false,
	val bionicReading: Boolean = false,
	val paragraphIndent: Boolean = false,
	val pagedMode: Boolean = false,
	val keepScreenOn: Boolean = true,
	val autoScrollSpeed: Float = 3f,
	val ttsSpeed: Float = 1.0f,
	val ttsPitch: Float = 1.0f,
	val themeName: String = "SYSTEM",
) {
	fun save(file: File) {
		runCatching {
			file.parentFile?.mkdirs()
			val obj = JSONObject().apply {
				put("fontSizeSp", fontSizeSp.toDouble())
				put("lineHeightMult", lineHeightMult.toDouble())
				put("paragraphSpacingDp", paragraphSpacingDp.toDouble())
				put("sideMarginDp", sideMarginDp.toDouble())
				put("fontFamilyKey", fontFamilyKey)
				put("customFontPath", customFontPath ?: "")
				put("justify", justify)
				put("bionicReading", bionicReading)
				put("paragraphIndent", paragraphIndent)
				put("pagedMode", pagedMode)
				put("keepScreenOn", keepScreenOn)
				put("autoScrollSpeed", autoScrollSpeed.toDouble())
				put("ttsSpeed", ttsSpeed.toDouble())
				put("ttsPitch", ttsPitch.toDouble())
				put("themeName", themeName)
			}
			file.writeText(obj.toString())
		}
	}

	companion object {
		fun load(file: File): NovelReaderPrefsModel {
			if (!file.exists()) return NovelReaderPrefsModel()
			return runCatching {
				val obj = JSONObject(file.readText())
				NovelReaderPrefsModel(
					fontSizeSp = obj.optDouble("fontSizeSp", 18.0).toFloat().coerceIn(12f, 34f),
					lineHeightMult = obj.optDouble("lineHeightMult", 1.6).toFloat().coerceIn(1.1f, 2.4f),
					paragraphSpacingDp = obj.optDouble("paragraphSpacingDp", 12.0).toFloat().coerceIn(0f, 32f),
					sideMarginDp = obj.optDouble("sideMarginDp", 20.0).toFloat().coerceIn(8f, 48f),
					fontFamilyKey = obj.optString("fontFamilyKey", "serif"),
					customFontPath = obj.optString("customFontPath").takeIf { it.isNotBlank() && File(it).exists() },
					justify = obj.optBoolean("justify", false),
					bionicReading = obj.optBoolean("bionicReading", false),
					paragraphIndent = obj.optBoolean("paragraphIndent", false),
					pagedMode = obj.optBoolean("pagedMode", false),
					keepScreenOn = obj.optBoolean("keepScreenOn", true),
					autoScrollSpeed = obj.optDouble("autoScrollSpeed", 3.0).toFloat().coerceIn(1f, 10f),
					ttsSpeed = obj.optDouble("ttsSpeed", 1.0).toFloat().coerceIn(0.5f, 2.5f),
					ttsPitch = obj.optDouble("ttsPitch", 1.0).toFloat().coerceIn(0.5f, 2.0f),
					themeName = obj.optString("themeName", "SYSTEM"),
				)
			}.getOrDefault(NovelReaderPrefsModel())
		}
	}
}

@Composable
private fun NovelSettingsScreen(
	onPickCustomFont: ((String) -> Unit) -> Unit,
	onImportEpub: () -> Unit,
) {
	val context = LocalContext.current
	val prefsFile = remember { File(context.filesDir, "novel_addon_data/reader_prefs.json") }
	var prefs by remember { mutableStateOf(NovelReaderPrefsModel.load(prefsFile)) }

	fun update(block: (NovelReaderPrefsModel) -> NovelReaderPrefsModel) {
		val next = block(prefs)
		prefs = next
		next.save(prefsFile)
	}

	val themeKeys = listOf("SYSTEM", "PAPER", "SEPIA", "DARK", "OLED")
	val themeLabels = listOf("System", "Paper", "Sepia", "Dark", "OLED")
	val fontKeys = listOf("serif", "sans", "mono", "custom")
	val fontLabels = listOf("Serif", "Sans", "Mono", "Custom")
	val readerPalette = CategoryPalette.forKey("reader")

	SettingsScaffold {
		item {
			SettingsGroup(title = "Appearance") {
				item { pos ->
					SegmentedSettingsItem(
						title = "Reading theme",
						labels = themeLabels,
						selectedIndex = themeKeys.indexOf(prefs.themeName).coerceAtLeast(0),
						onSelected = { idx -> update { it.copy(themeName = themeKeys[idx]) } },
						icon = R.drawable.ic_appearance,
						shape = pos.shape,
					)
				}
				item { pos ->
					SegmentedSettingsItem(
						title = "Font family",
						labels = fontLabels,
						selectedIndex = fontKeys.indexOf(prefs.fontFamilyKey).coerceAtLeast(0),
						onSelected = { idx ->
							val key = fontKeys[idx]
							if (key == "custom" && prefs.customFontPath == null) {
								onPickCustomFont { path ->
									update { it.copy(fontFamilyKey = "custom", customFontPath = path) }
								}
							} else {
								update { it.copy(fontFamilyKey = key) }
							}
						},
						icon = R.drawable.ic_auto_stories,
						shape = pos.shape,
					)
				}
				item { pos ->
					val fontSummary = prefs.customFontPath?.let { File(it).name } ?: "Pick a .ttf or .otf file"
					ActionSettingsItem(
						title = "Custom font file",
						subtitle = fontSummary,
						icon = R.drawable.ic_storage,
						iconColors = readerPalette,
						shape = pos.shape,
						onClick = {
							onPickCustomFont { path ->
								update { it.copy(fontFamilyKey = "custom", customFontPath = path) }
							}
						},
					)
				}
			}
		}

		item { Spacer(Modifier.height(12.dp)) }

		item {
			SettingsGroup(title = "Typography & Layout") {
				item { pos ->
					InlineSliderSettingsRow(
						title = "Font size",
						value = prefs.fontSizeSp.roundToInt(),
						valueFrom = 12,
						valueTo = 34,
						stepSize = 1,
						unitSuffix = " sp",
						onValueChange = { v -> update { it.copy(fontSizeSp = v.toFloat()) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					InlineSliderSettingsRow(
						title = "Line height",
						value = (prefs.lineHeightMult * 10f).roundToInt(),
						valueFrom = 12,
						valueTo = 22,
						stepSize = 1,
						unitSuffix = "",
						valueLabel = { v -> String.format("%.1fx", v / 10f) },
						onValueChange = { v -> update { it.copy(lineHeightMult = v / 10f) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					InlineSliderSettingsRow(
						title = "Paragraph spacing",
						value = prefs.paragraphSpacingDp.roundToInt(),
						valueFrom = 4,
						valueTo = 28,
						stepSize = 2,
						unitSuffix = " dp",
						onValueChange = { v -> update { it.copy(paragraphSpacingDp = v.toFloat()) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					InlineSliderSettingsRow(
						title = "Side margins",
						value = prefs.sideMarginDp.roundToInt(),
						valueFrom = 8,
						valueTo = 48,
						stepSize = 4,
						unitSuffix = " dp",
						onValueChange = { v -> update { it.copy(sideMarginDp = v.toFloat()) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					SwitchSettingsItem(
						title = "Justify text",
						subtitle = "Align paragraphs evenly across both edges",
						checked = prefs.justify,
						onCheckedChange = { checked -> update { it.copy(justify = checked) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					SwitchSettingsItem(
						title = "Bionic reading",
						subtitle = "Emphasize opening letters of each word for faster scanning",
						checked = prefs.bionicReading,
						onCheckedChange = { checked -> update { it.copy(bionicReading = checked) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					SwitchSettingsItem(
						title = "Paragraph indent",
						subtitle = "Add classic book first-line indentation",
						checked = prefs.paragraphIndent,
						onCheckedChange = { checked -> update { it.copy(paragraphIndent = checked) } },
						shape = pos.shape,
					)
				}
			}
		}

		item { Spacer(Modifier.height(12.dp)) }

		item {
			SettingsGroup(title = "Reading & Audio (TTS)") {
				item { pos ->
					SegmentedSettingsItem(
						title = "Navigation mode",
						labels = listOf("Scroll", "Paged"),
						selectedIndex = if (prefs.pagedMode) 1 else 0,
						onSelected = { idx -> update { it.copy(pagedMode = idx == 1) } },
						icon = R.drawable.ic_book_page,
						shape = pos.shape,
					)
				}
				item { pos ->
					SwitchSettingsItem(
						title = "Keep screen on",
						subtitle = "Prevent screen sleep while reading novels",
						checked = prefs.keepScreenOn,
						onCheckedChange = { checked -> update { it.copy(keepScreenOn = checked) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					InlineSliderSettingsRow(
						title = "Auto-scroll speed",
						value = prefs.autoScrollSpeed.roundToInt(),
						valueFrom = 1,
						valueTo = 10,
						stepSize = 1,
						unitSuffix = "/10",
						onValueChange = { v -> update { it.copy(autoScrollSpeed = v.toFloat()) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					InlineSliderSettingsRow(
						title = "TTS speech rate",
						value = (prefs.ttsSpeed * 20f).roundToInt(),
						valueFrom = 10,
						valueTo = 50,
						stepSize = 5,
						unitSuffix = "",
						valueLabel = { v -> String.format("%.2gx", v / 20f) },
						onValueChange = { v -> update { it.copy(ttsSpeed = v / 20f) } },
						shape = pos.shape,
					)
				}
				item { pos ->
					InlineSliderSettingsRow(
						title = "TTS pitch",
						value = (prefs.ttsPitch * 10f).roundToInt(),
						valueFrom = 5,
						valueTo = 20,
						stepSize = 1,
						unitSuffix = "",
						valueLabel = { v -> String.format("%.1fx", v / 10f) },
						onValueChange = { v -> update { it.copy(ttsPitch = v / 10f) } },
						shape = pos.shape,
					)
				}
			}
		}

		item { Spacer(Modifier.height(12.dp)) }

		item {
			SettingsGroup(title = "Offline EPUB") {
				item { pos ->
					ActionSettingsItem(
						title = "Import EPUB to library",
						subtitle = "Adds cover, metadata & chapters to Library and History",
						icon = R.drawable.ic_download,
						iconColors = CategoryPalette.forKey("downloads"),
						shape = pos.shape,
						onClick = onImportEpub,
					)
				}
			}
		}

		item { Spacer(Modifier.height(24.dp)) }
	}
}
