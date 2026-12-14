package org.koitharu.kotatsu.settings.addons

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
import java.util.Locale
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
		val initialTab = arguments?.getInt(ARG_START_TAB, TAB_GENERAL) ?: TAB_GENERAL
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				NovelSettingsScreen(
					initialTab = initialTab,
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

	companion object {
		const val ACTION_NOVEL_READER = "org.koitharu.kotatsu.settings.NOVEL_READER"
		const val ARG_START_TAB = "start_tab"
		const val TAB_GENERAL = 0
		const val TAB_READER = 1

		fun newInstance(startTab: Int = TAB_GENERAL): NovelSettingsFragment = NovelSettingsFragment().apply {
			arguments = Bundle(1).apply {
				putInt(ARG_START_TAB, startTab)
			}
		}
	}
}

private data class NovelReaderPrefsModel(
	val fontSizeSp: Float = 18f,
	val lineHeightMultiplier: Float = 1.65f,
	val paragraphSpacingDp: Float = 14f,
	val horizontalPaddingDp: Float = 20f,
	val verticalPaddingDp: Float = 24f,
	val paragraphIndentDp: Float = 0f,
	val fontFamily: String = "serif",
	val customFontPath: String? = null,
	val theme: String = "system",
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
) {
	fun save(file: File) {
		runCatching {
			file.parentFile?.mkdirs()
			val obj = if (file.isFile) runCatching { JSONObject(file.readText()) }.getOrElse { JSONObject() } else JSONObject()
			obj.put("fontSizeSp", fontSizeSp.toDouble())
			obj.put("lineHeightMultiplier", lineHeightMultiplier.toDouble())
			obj.put("paragraphSpacingDp", paragraphSpacingDp.toDouble())
			obj.put("horizontalPaddingDp", horizontalPaddingDp.toDouble())
			obj.put("verticalPaddingDp", verticalPaddingDp.toDouble())
			obj.put("paragraphIndentDp", paragraphIndentDp.toDouble())
			obj.put("fontFamily", fontFamily)
			obj.put("customFontPath", customFontPath ?: "")
			obj.put("theme", theme)
			obj.put("textAlign", textAlign)
			obj.put("justify", textAlign == "justify")
			obj.put("isRtl", isRtl)
			obj.put("bionicReading", bionicReading)
			obj.put("pagedMode", pagedMode)
			obj.put("pagedTapGestures", pagedTapGestures)
			obj.put("chapterDivider", chapterDivider)
			obj.put("keepScreenOn", keepScreenOn)
			obj.put("volumeKeyNav", volumeKeyNav)
			obj.put("showInfoBar", showInfoBar)
			obj.put("autoScrollSpeed", autoScrollSpeed.toDouble())
			obj.put("ttsSpeed", ttsSpeed.toDouble())
			obj.put("ttsPitch", ttsPitch.toDouble())
			file.writeText(obj.toString())
		}
	}

	companion object {
		fun load(file: File): NovelReaderPrefsModel {
			if (!file.exists()) return NovelReaderPrefsModel()
			return runCatching {
				val obj = JSONObject(file.readText())
				val justifyFallback = obj.optBoolean("justify", false)
				val textAlign = obj.optString("textAlign", "").ifBlank { if (justifyFallback) "justify" else "left" }
				NovelReaderPrefsModel(
					fontSizeSp = obj.optDouble("fontSizeSp", 18.0).toFloat().coerceIn(12f, 34f),
					lineHeightMultiplier = obj.optDouble("lineHeightMultiplier", 1.65).toFloat().coerceIn(1.1f, 2.4f),
					paragraphSpacingDp = obj.optDouble("paragraphSpacingDp", 14.0).toFloat().coerceIn(0f, 36f),
					horizontalPaddingDp = obj.optDouble("horizontalPaddingDp", 20.0).toFloat().coerceIn(8f, 56f),
					verticalPaddingDp = obj.optDouble("verticalPaddingDp", 24.0).toFloat().coerceIn(12f, 96f),
					paragraphIndentDp = obj.optDouble("paragraphIndentDp", 0.0).toFloat().coerceIn(0f, 32f),
					fontFamily = obj.optString("fontFamily", "serif"),
					customFontPath = obj.optString("customFontPath").takeIf { it.isNotBlank() && File(it).exists() },
					theme = obj.optString("theme", "system"),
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
				)
			}.getOrDefault(NovelReaderPrefsModel())
		}
	}
}

@Composable
private fun NovelSettingsScreen(
	initialTab: Int,
	onPickCustomFont: ((String) -> Unit) -> Unit,
	onImportEpub: () -> Unit,
) {
	val context = LocalContext.current
	val cs = MaterialTheme.colorScheme
	val prefsFile = remember { File(context.filesDir, "novel_addon_data/reader_prefs.json") }
	var prefs by remember { mutableStateOf(NovelReaderPrefsModel.load(prefsFile)) }
	var selectedTab by remember { mutableIntStateOf(initialTab.coerceIn(0, 1)) }

	fun update(block: (NovelReaderPrefsModel) -> NovelReaderPrefsModel) {
		val next = block(prefs)
		prefs = next
		next.save(prefsFile)
	}

	val themeKeys = listOf("system", "light", "sepia", "dark", "oled")
	val themeLabels = listOf("App", "Paper", "Sepia", "Night", "OLED")
	val fontKeys = listOf("serif", "sans", "mono", "custom")
	val fontLabels = listOf("Serif", "Sans", "Mono", "Custom")
	val readerPalette = CategoryPalette.forKey("reader")

	SettingsScaffold {
		// M3E 2-tab segmented switcher: General | Reader Settings
		item {
			Surface(
				shape = RoundedCornerShape(20.dp),
				color = cs.surfaceContainer,
				modifier = Modifier.fillMaxWidth(),
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(4.dp),
					horizontalArrangement = Arrangement.spacedBy(4.dp),
				) {
					listOf(
						Triple(NovelSettingsFragment.TAB_GENERAL, "General", R.drawable.ic_auto_stories),
						Triple(NovelSettingsFragment.TAB_READER, "Reader Settings", R.drawable.ic_settings),
					).forEach { (tabId, label, iconRes) ->
						val active = selectedTab == tabId
						Surface(
							onClick = { selectedTab = tabId },
							shape = CircleShape,
							color = if (active) cs.secondaryContainer else Color.Transparent,
							modifier = Modifier.weight(1f),
						) {
							Row(
								modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
								horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Icon(
									painter = painterResource(iconRes),
									contentDescription = null,
									tint = if (active) cs.onSecondaryContainer else cs.onSurfaceVariant,
									modifier = Modifier.size(18.dp),
								)
								Text(
									text = label,
									style = MaterialTheme.typography.labelLarge,
									fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
									color = if (active) cs.onSecondaryContainer else cs.onSurfaceVariant,
								)
							}
						}
					}
				}
			}
		}

		item { Spacer(Modifier.height(12.dp)) }

		if (selectedTab == NovelSettingsFragment.TAB_GENERAL) {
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

			item { Spacer(Modifier.height(12.dp)) }

			item {
				SettingsGroup(title = "Reader") {
					item { pos ->
						ActionSettingsItem(
							title = "Novel reader settings",
							subtitle = "Theme, typography, margins, reading aids & TTS",
							icon = R.drawable.ic_book_page,
							iconColors = readerPalette,
							shape = pos.shape,
							onClick = { selectedTab = NovelSettingsFragment.TAB_READER },
						)
					}
				}
			}
		} else {
			item {
				SettingsGroup(title = "Appearance") {
					item { pos ->
						SegmentedSettingsItem(
							title = "Reading theme",
							labels = themeLabels,
							selectedIndex = themeKeys.indexOf(prefs.theme).coerceAtLeast(0),
							onSelected = { idx -> update { it.copy(theme = themeKeys[idx]) } },
							icon = R.drawable.ic_appearance,
							shape = pos.shape,
						)
					}
					item { pos ->
						SegmentedSettingsItem(
							title = "Font family",
							labels = fontLabels,
							selectedIndex = fontKeys.indexOf(prefs.fontFamily).coerceAtLeast(0),
							onSelected = { idx ->
								val key = fontKeys[idx]
								if (key == "custom" && prefs.customFontPath == null) {
									onPickCustomFont { path ->
										update { it.copy(fontFamily = "custom", customFontPath = path) }
									}
								} else {
									update { it.copy(fontFamily = key) }
								}
							},
							icon = R.drawable.ic_title,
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
									update { it.copy(fontFamily = "custom", customFontPath = path) }
								}
							},
						)
					}
				}
			}

			item { Spacer(Modifier.height(12.dp)) }

			item {
				SettingsGroup(title = "Layout & Typography") {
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
						SegmentedSettingsItem(
							title = "Reading direction",
							labels = listOf("Left to right", "Right to left"),
							selectedIndex = if (prefs.isRtl) 1 else 0,
							onSelected = { idx -> update { it.copy(isRtl = idx == 1) } },
							icon = R.drawable.ic_screen_rotation,
							shape = pos.shape,
						)
					}
					item { pos ->
						SegmentedSettingsItem(
							title = "Text alignment",
							labels = listOf("Justified", "Side"),
							selectedIndex = if (prefs.textAlign == "justify") 0 else 1,
							onSelected = { idx ->
								update {
									it.copy(textAlign = if (idx == 0) "justify" else if (it.isRtl) "right" else "left")
								}
							},
							icon = R.drawable.ic_list_detailed,
							shape = pos.shape,
						)
					}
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
							value = (prefs.lineHeightMultiplier * 100f).roundToInt(),
							valueFrom = 110,
							valueTo = 240,
							stepSize = 10,
							unitSuffix = "%",
							valueLabel = { v -> String.format(Locale.US, "%.1f×", v / 100f) },
							onValueChange = { v -> update { it.copy(lineHeightMultiplier = v / 100f) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						InlineSliderSettingsRow(
							title = "Paragraph spacing",
							value = prefs.paragraphSpacingDp.roundToInt(),
							valueFrom = 0,
							valueTo = 36,
							stepSize = 2,
							unitSuffix = " dp",
							onValueChange = { v -> update { it.copy(paragraphSpacingDp = v.toFloat()) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						InlineSliderSettingsRow(
							title = "Paragraph indent",
							value = prefs.paragraphIndentDp.roundToInt(),
							valueFrom = 0,
							valueTo = 32,
							stepSize = 4,
							unitSuffix = " dp",
							onValueChange = { v -> update { it.copy(paragraphIndentDp = v.toFloat()) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						InlineSliderSettingsRow(
							title = "Horizontal margin",
							value = prefs.horizontalPaddingDp.roundToInt(),
							valueFrom = 8,
							valueTo = 56,
							stepSize = 4,
							unitSuffix = " dp",
							onValueChange = { v -> update { it.copy(horizontalPaddingDp = v.toFloat()) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						InlineSliderSettingsRow(
							title = "Vertical margin",
							value = prefs.verticalPaddingDp.roundToInt(),
							valueFrom = 12,
							valueTo = 96,
							stepSize = 4,
							unitSuffix = " dp",
							onValueChange = { v -> update { it.copy(verticalPaddingDp = v.toFloat()) } },
							shape = pos.shape,
						)
					}
				}
			}

			item { Spacer(Modifier.height(12.dp)) }

			item {
				SettingsGroup(title = "Reading Aids") {
					item { pos ->
						SwitchSettingsItem(
							title = "Bionic reading",
							subtitle = "Bold word beginnings to guide eye focus",
							icon = R.drawable.ic_bolt,
							checked = prefs.bionicReading,
							onCheckedChange = { checked -> update { it.copy(bionicReading = checked) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						SwitchSettingsItem(
							title = "Paged tap gestures",
							subtitle = "Tap left or right edges to turn pages in Paged mode",
							icon = R.drawable.ic_tap,
							checked = prefs.pagedTapGestures,
							onCheckedChange = { checked -> update { it.copy(pagedTapGestures = checked) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						SwitchSettingsItem(
							title = "Chapter dividers",
							subtitle = "Show subtle dividers under titles and scene breaks",
							icon = R.drawable.ic_auto_fix,
							checked = prefs.chapterDivider,
							onCheckedChange = { checked -> update { it.copy(chapterDivider = checked) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						SwitchSettingsItem(
							title = "Volume keys page turn",
							subtitle = "Use volume buttons to scroll up or down",
							icon = R.drawable.ic_tap_reorder,
							checked = prefs.volumeKeyNav,
							onCheckedChange = { checked -> update { it.copy(volumeKeyNav = checked) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						SwitchSettingsItem(
							title = "Keep screen on",
							subtitle = "Prevent screen sleep while reading novels",
							icon = R.drawable.ic_eye,
							checked = prefs.keepScreenOn,
							onCheckedChange = { checked -> update { it.copy(keepScreenOn = checked) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						SwitchSettingsItem(
							title = "Reading info bar",
							subtitle = "Show chapter progress and time remaining at bottom",
							icon = R.drawable.ic_info_outline,
							checked = prefs.showInfoBar,
							onCheckedChange = { checked -> update { it.copy(showInfoBar = checked) } },
							shape = pos.shape,
						)
					}
				}
			}

			item { Spacer(Modifier.height(12.dp)) }

			item {
				SettingsGroup(title = "Auto-Scroll & Audio (TTS)") {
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
							value = (prefs.ttsSpeed * 100f).roundToInt(),
							valueFrom = 50,
							valueTo = 300,
							stepSize = 10,
							unitSuffix = "%",
							valueLabel = { v -> String.format(Locale.US, "%.2g×", v / 100f) },
							onValueChange = { v -> update { it.copy(ttsSpeed = v / 100f) } },
							shape = pos.shape,
						)
					}
					item { pos ->
						InlineSliderSettingsRow(
							title = "TTS pitch",
							value = (prefs.ttsPitch * 100f).roundToInt(),
							valueFrom = 50,
							valueTo = 200,
							stepSize = 10,
							unitSuffix = "%",
							valueLabel = { v -> String.format(Locale.US, "%.1f×", v / 100f) },
							onValueChange = { v -> update { it.copy(ttsPitch = v / 100f) } },
							shape = pos.shape,
						)
					}
				}
			}
		}

		item { Spacer(Modifier.height(24.dp)) }
	}
}
