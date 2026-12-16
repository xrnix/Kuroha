package org.koitharu.kotatsu.settings.addons

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.novel.ExpressiveChoiceRow
import org.koitharu.kotatsu.novel.LocalEpubImporter
import org.koitharu.kotatsu.novel.NovelBarControl
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.novel.addon.NovelAddonStatus
import org.koitharu.kotatsu.settings.SettingsActivity
import org.koitharu.kotatsu.settings.compose.ActionSettingsItem
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.CategoryPalette
import org.koitharu.kotatsu.settings.compose.ConfirmDialog
import org.koitharu.kotatsu.settings.compose.InlineSliderSettingsRow
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.LocalSettingsItemColor
import org.koitharu.kotatsu.settings.compose.NavigationSettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreManager
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreState
import org.koitharu.kotatsu.settings.sources.catalog.StoreHealth
import org.koitharu.kotatsu.settings.sources.catalog.isNovelStore
import java.io.File
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class NovelSettingsFragment : BaseComposeSettingsFragment(R.string.novel_settings) {

	@Inject
	lateinit var epubImporter: LocalEpubImporter

	@Inject
	lateinit var addonManager: NovelAddonManager

	@Inject
	lateinit var extensionStoreManager: ExtensionStoreManager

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
					addonManager = addonManager,
					extensionStoreManager = extensionStoreManager,
					onTitleChange = { title ->
						(activity as? SettingsActivity)?.setSectionTitle(title)
					},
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
	val bottomBarLayout: List<Pair<NovelBarControl, Boolean>> = NovelBarControl.DEFAULT_LAYOUT,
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
			obj.put("bottomBarControls", NovelBarControl.serializeLayout(bottomBarLayout))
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
					bottomBarLayout = NovelBarControl.parseLayout(obj.optString("bottomBarControls", "")),
				)
			}.getOrDefault(NovelReaderPrefsModel())
		}
	}
}

private fun countJsonArrayFile(file: File): Int {
	if (!file.isFile) return 0
	return runCatching { JSONArray(file.readText()).length() }.getOrDefault(0)
}

private enum class NovelSettingsPage(val title: String) {
	MENU("Novels"),
	EXTENSIONS("Novel extensions"),
	READER("Novel reader settings"),
	BAR_CONTROLS("Bottom bar controls"),
}

@Composable
private fun NovelSettingsScreen(
	initialTab: Int,
	addonManager: NovelAddonManager,
	extensionStoreManager: ExtensionStoreManager,
	onTitleChange: (String) -> Unit,
	onPickCustomFont: ((String) -> Unit) -> Unit,
	onImportEpub: () -> Unit,
) {
	val context = LocalContext.current
	val cs = MaterialTheme.colorScheme
	val scope = rememberCoroutineScope()
	val dataDir = remember { File(context.filesDir, "novel_addon_data") }
	val prefsFile = remember { File(dataDir, "reader_prefs.json") }
	val highlightsFile = remember { File(dataDir, "novel_highlights.json") }
	val bookmarksFile = remember { File(dataDir, "novel_bookmarks.json") }
	var prefs by remember { mutableStateOf(NovelReaderPrefsModel.load(prefsFile)) }
	var currentPage by remember {
		mutableStateOf(
			if (initialTab == NovelSettingsFragment.TAB_READER) NovelSettingsPage.READER else NovelSettingsPage.MENU,
		)
	}
	var barControlsParent by remember { mutableStateOf(NovelSettingsPage.MENU) }
	var confirmResetDefaults by remember { mutableStateOf(false) }
	var confirmClearHighlights by remember { mutableStateOf(false) }
	var confirmClearBookmarks by remember { mutableStateOf(false) }
	var confirmUninstallAddon by remember { mutableStateOf(false) }
	var showAddNovelRepoDialog by remember { mutableStateOf(false) }
	var pendingRemoveStore by remember { mutableStateOf<ExtensionStoreState?>(null) }
	var dataReloadTick by remember { mutableIntStateOf(0) }

	val addonStatus by addonManager.status.collectAsState()
	val allStores by extensionStoreManager.states.collectAsState()
	val novelStores = remember(allStores) { allStores.filter { it.isNovelStore() } }

	LaunchedEffect(Unit) {
		withContext(Dispatchers.IO) {
			extensionStoreManager.initialize()
		}
	}

	LaunchedEffect(addonStatus) {
		val st = addonStatus
		if (st is NovelAddonStatus.Installed && st.loaded) {
			addonManager.checkForUpdate()
		}
	}

	LaunchedEffect(currentPage) {
		onTitleChange(currentPage.title)
	}

	BackHandler(enabled = currentPage != NovelSettingsPage.MENU) {
		currentPage = if (currentPage == NovelSettingsPage.BAR_CONTROLS) {
			barControlsParent
		} else {
			NovelSettingsPage.MENU
		}
	}

	val highlightsCount = remember(dataReloadTick) { countJsonArrayFile(highlightsFile) }
	val bookmarksCount = remember(dataReloadTick) { countJsonArrayFile(bookmarksFile) }

	fun update(block: (NovelReaderPrefsModel) -> NovelReaderPrefsModel) {
		val next = block(prefs)
		prefs = next
		next.save(prefsFile)
	}

	val themeKeys = listOf("system", "light", "sepia", "dark", "oled")
	val themeLabels = listOf("App", "Paper", "Sepia", "Night", "OLED")
	val fontKeys = listOf("serif", "sans", "mono", "custom")
	val fontLabels = listOf("Serif", "Sans", "Mono", "Custom")

	if (confirmUninstallAddon) {
		ConfirmDialog(
			title = "Uninstall Novel Reader?",
			message = "Removes the downloaded Novel Reader add-on. Your library entries and sync progress stay intact.",
			confirmLabel = "Uninstall",
			icon = R.drawable.ic_delete,
			onConfirm = {
				confirmUninstallAddon = false
				addonManager.uninstall()
			},
			onDismiss = { confirmUninstallAddon = false },
		)
	}

	if (showAddNovelRepoDialog) {
		var repoUrl by remember { mutableStateOf("") }
		var isValidating by remember { mutableStateOf(false) }
		var errorText by remember { mutableStateOf<String?>(null) }
		AlertDialog(
			onDismissRequest = { if (!isValidating) showAddNovelRepoDialog = false },
			title = { Text("Add novel repository") },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					Text(
						text = "Enter an LNReader plugin index URL (plugins.min.json) or novel extension repository URL.",
						style = MaterialTheme.typography.bodySmall,
						color = cs.onSurfaceVariant,
					)
					OutlinedTextField(
						value = repoUrl,
						onValueChange = {
							repoUrl = it
							errorText = null
						},
						label = { Text("Repository URL") },
						singleLine = true,
						enabled = !isValidating,
						isError = errorText != null,
						modifier = Modifier.fillMaxWidth(),
					)
					if (errorText != null) {
						Text(
							text = errorText!!,
							style = MaterialTheme.typography.bodySmall,
							color = cs.error,
						)
					}
				}
			},
			confirmButton = {
				Button(
					enabled = !isValidating && repoUrl.isNotBlank(),
					onClick = {
						val trimmed = repoUrl.trim()
						isValidating = true
						errorText = null
						scope.launch {
							val result = withContext(Dispatchers.IO) {
								extensionStoreManager.validateAndAdd(trimmed)
							}
							isValidating = false
							result.onSuccess { record ->
								showAddNovelRepoDialog = false
								Toast.makeText(context, "Added ${record.displayName}", Toast.LENGTH_SHORT).show()
							}.onFailure { err ->
								errorText = err.message ?: "Could not add repository"
							}
						}
					},
				) {
					Text(if (isValidating) "Adding…" else "Add")
				}
			},
			dismissButton = {
				TextButton(
					enabled = !isValidating,
					onClick = { showAddNovelRepoDialog = false },
				) {
					Text("Cancel")
				}
			},
		)
	}

	pendingRemoveStore?.let { storeToRemove ->
		ConfirmDialog(
			title = "Remove novel repository?",
			message = "Remove \"${storeToRemove.store.displayName}\" from novel extensions?",
			confirmLabel = "Remove",
			icon = R.drawable.ic_delete,
			onConfirm = {
				pendingRemoveStore = null
				extensionStoreManager.removeStore(storeToRemove.store.id)
				Toast.makeText(context, "Repository removed", Toast.LENGTH_SHORT).show()
			},
			onDismiss = { pendingRemoveStore = null },
		)
	}

	if (confirmResetDefaults) {
		ConfirmDialog(
			title = "Reset novel reader settings",
			message = "Restore typography, theme, layout, bottom bar controls, and TTS settings to their defaults?",
			confirmLabel = "Reset",
			icon = R.drawable.ic_restart,
			onConfirm = {
				confirmResetDefaults = false
				val defaults = NovelReaderPrefsModel()
				prefs = defaults
				defaults.save(prefsFile)
				Toast.makeText(context, "Novel reader settings reset", Toast.LENGTH_SHORT).show()
			},
			onDismiss = { confirmResetDefaults = false },
		)
	}

	if (confirmClearHighlights) {
		ConfirmDialog(
			title = "Clear all highlights",
			message = "Remove all $highlightsCount saved novel highlights? This cannot be undone.",
			confirmLabel = "Clear",
			icon = R.drawable.ic_delete,
			onConfirm = {
				confirmClearHighlights = false
				runCatching { highlightsFile.delete() }
				dataReloadTick++
				Toast.makeText(context, "Highlights cleared", Toast.LENGTH_SHORT).show()
			},
			onDismiss = { confirmClearHighlights = false },
		)
	}

	if (confirmClearBookmarks) {
		ConfirmDialog(
			title = "Clear all novel bookmarks",
			message = "Remove all $bookmarksCount saved novel bookmarks? This cannot be undone.",
			confirmLabel = "Clear",
			icon = R.drawable.ic_delete,
			onConfirm = {
				confirmClearBookmarks = false
				runCatching { bookmarksFile.delete() }
				dataReloadTick++
				Toast.makeText(context, "Bookmarks cleared", Toast.LENGTH_SHORT).show()
			},
			onDismiss = { confirmClearBookmarks = false },
		)
	}

	CompositionLocalProvider(LocalSettingsItemColor provides cs.surfaceContainer) {
		SettingsScaffold {
			item {
				AnimatedContent(
					targetState = currentPage,
					transitionSpec = {
						val forward = targetState.ordinal > initialState.ordinal
						val spec = tween<androidx.compose.ui.unit.IntOffset>(240, easing = FastOutSlowInEasing)
						val fadeSpec = tween<Float>(200)
						if (forward) {
							(slideInHorizontally(spec) { it / 4 } + fadeIn(fadeSpec)) togetherWith
								(slideOutHorizontally(spec) { -it / 4 } + fadeOut(fadeSpec))
						} else {
							(slideInHorizontally(spec) { -it / 4 } + fadeIn(fadeSpec)) togetherWith
								(slideOutHorizontally(spec) { it / 4 } + fadeOut(fadeSpec))
						}
					},
					label = "novel_settings_page",
				) { page ->
					Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
						when (page) {
							NovelSettingsPage.MENU -> {
								val iconPalette = CategoryPalette.forKey("services")
								SettingsGroup(title = "Novel Reader Add-on") {
									when (val st = addonStatus) {
										NovelAddonStatus.NotInstalled -> {
											item { pos ->
												SettingsItem(
													title = "Novel Reader Add-on",
													subtitle = "LNReader JS plugins & local EPUB support",
													icon = R.drawable.ic_auto_stories,
													iconColors = iconPalette,
													shape = pos.shape,
													trailing = {
														Surface(
															shape = CircleShape,
															color = cs.primaryContainer,
															contentColor = cs.onPrimaryContainer,
														) {
															Text(
																text = "Install",
																style = MaterialTheme.typography.labelLarge,
																modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
															)
														}
													},
													onClick = { scope.launch { addonManager.downloadAndInstall() } },
												)
											}
										}

										is NovelAddonStatus.Downloading -> {
											item { pos ->
												val pct = (st.progress * 100).toInt().coerceIn(0, 100)
												SettingsItem(
													title = "Downloading Novel Reader…",
													subtitle = "Verifying package from GitHub Releases",
													icon = R.drawable.ic_download,
													iconColors = iconPalette,
													shape = pos.shape,
													trailing = {
														Surface(
															shape = CircleShape,
															color = cs.secondaryContainer,
															contentColor = cs.onSecondaryContainer,
														) {
															Text(
																text = "$pct%",
																style = MaterialTheme.typography.labelLarge,
																modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
															)
														}
													},
													below = {
														LinearProgressIndicator(
															progress = { st.progress },
															modifier = Modifier
																.fillMaxWidth()
																.padding(start = 58.dp, top = 8.dp),
														)
													},
												)
											}
										}

										is NovelAddonStatus.Installed -> {
											item { pos ->
												SwitchSettingsItem(
													title = "Novel Reader Add-on",
													subtitle = buildString {
														append("Version ${st.version}")
														if (!st.enabled) append(" • Disabled")
														else if (st.loaded) append(" • Active")
														else append(" • Failed to load")
													},
													checked = st.enabled,
													onCheckedChange = { addonManager.setEnabled(it) },
													icon = R.drawable.ic_auto_stories,
													iconColors = iconPalette,
													shape = pos.shape,
												)
											}
											if (st.updateAvailable != null) {
												item { pos ->
													ActionSettingsItem(
														title = "Update to ${st.updateAvailable}",
														subtitle = "Download the latest Novel Reader add-on release",
														icon = R.drawable.ic_download,
														iconColors = CategoryPalette.forKey("downloads"),
														shape = pos.shape,
														onClick = { scope.launch { addonManager.downloadAndInstall() } },
													)
												}
											}
											item { pos ->
												ActionSettingsItem(
													title = "Uninstall Novel Reader",
													subtitle = "Remove the downloaded add-on package",
													icon = R.drawable.ic_delete,
													shape = pos.shape,
													onClick = { confirmUninstallAddon = true },
												)
											}
										}

										is NovelAddonStatus.Error -> {
											item { pos ->
												SettingsItem(
													title = "Novel Reader Add-on",
													subtitle = st.message,
													icon = R.drawable.ic_auto_stories,
													iconColors = iconPalette,
													shape = pos.shape,
													trailing = {
														Surface(
															shape = CircleShape,
															color = cs.errorContainer,
															contentColor = cs.onErrorContainer,
														) {
															Text(
																text = "Retry",
																style = MaterialTheme.typography.labelLarge,
																modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
															)
														}
													},
													onClick = { scope.launch { addonManager.downloadAndInstall() } },
												)
											}
										}
									}
								}

								val totalNovelPlugins = novelStores.sumOf { it.catalog.size }
								SettingsGroup(title = "Extensions") {
									item { pos ->
										NavigationSettingsItem(
											title = "Novel extension repositories",
											subtitle = if (novelStores.isEmpty()) {
												"Add LNReader or novel extension repositories"
											} else {
												"${novelStores.size} ${if (novelStores.size == 1) "repository" else "repositories"} · $totalNovelPlugins plugins"
											},
											icon = R.drawable.ic_extension_settings,
											shape = pos.shape,
											onClick = { currentPage = NovelSettingsPage.EXTENSIONS },
										)
									}
								}

								val enabledControlsCount = prefs.bottomBarLayout.count { it.second }
								SettingsGroup(title = "Reader") {
									item { pos ->
										NavigationSettingsItem(
											title = "Novel reader settings",
											subtitle = "Theme, typography, margins, reading aids & TTS",
											icon = R.drawable.ic_book_page,
											shape = pos.shape,
											onClick = { currentPage = NovelSettingsPage.READER },
										)
									}
									item { pos ->
										NavigationSettingsItem(
											title = "Reader controls in bottom bar",
											subtitle = "$enabledControlsCount controls active · Choose and reorder buttons",
											icon = R.drawable.ic_slider,
											shape = pos.shape,
											onClick = {
												barControlsParent = NovelSettingsPage.MENU
												currentPage = NovelSettingsPage.BAR_CONTROLS
											},
										)
									}
									item { pos ->
										NavigationSettingsItem(
											title = "Reset reader defaults",
											subtitle = "Restore typography, theme, controls & TTS to defaults",
											icon = R.drawable.ic_restart,
											shape = pos.shape,
											onClick = { confirmResetDefaults = true },
										)
									}
								}

								SettingsGroup(title = "Offline EPUB") {
									item { pos ->
										NavigationSettingsItem(
											title = "Import EPUB to library",
											subtitle = "Adds cover, metadata & chapters to Library and History",
											icon = R.drawable.ic_download,
											shape = pos.shape,
											onClick = onImportEpub,
										)
									}
								}

								SettingsGroup(title = "Reading Data") {
									item { pos ->
										NavigationSettingsItem(
											title = "Saved highlights",
											subtitle = if (highlightsCount == 0) {
												"No highlights saved"
											} else {
												"$highlightsCount highlights across novels · Tap to clear"
											},
											icon = R.drawable.ic_edit,
											shape = pos.shape,
											enabled = highlightsCount > 0,
											onClick = { confirmClearHighlights = true },
										)
									}
									item { pos ->
										NavigationSettingsItem(
											title = "Novel bookmarks",
											subtitle = if (bookmarksCount == 0) {
												"No bookmarks saved"
											} else {
												"$bookmarksCount bookmarks across novels · Tap to clear"
											},
											icon = R.drawable.ic_bookmark,
											shape = pos.shape,
											enabled = bookmarksCount > 0,
											onClick = { confirmClearBookmarks = true },
										)
									}
								}
							}

							NovelSettingsPage.EXTENSIONS -> {
								NovelSubPageHeader(
									title = "Novel extensions",
									onBack = { currentPage = NovelSettingsPage.MENU },
								)
								SettingsGroup(title = "Manage") {
									item { pos ->
										ActionSettingsItem(
											title = "Add novel repository",
											subtitle = "Add an LNReader plugins.min.json or novel extension repo",
											icon = R.drawable.ic_add,
											shape = pos.shape,
											onClick = { showAddNovelRepoDialog = true },
										)
									}
									item { pos ->
										ActionSettingsItem(
											title = "Refresh repositories",
											subtitle = "Check novel extension indexes for updates",
											icon = R.drawable.ic_sync,
											shape = pos.shape,
											onClick = {
												scope.launch {
													withContext(Dispatchers.IO) {
														extensionStoreManager.refresh(forceRefresh = true)
													}
													Toast.makeText(context, "Novel repositories refreshed", Toast.LENGTH_SHORT).show()
												}
											},
										)
									}
								}
								SettingsGroup(title = "Repositories") {
									if (novelStores.isEmpty()) {
										item { pos ->
											SettingsItem(
												title = "No novel repositories added",
												subtitle = "Tap \"Add novel repository\" above to add an LNReader plugin index.",
												icon = R.drawable.ic_extension_settings,
												shape = pos.shape,
											)
										}
									} else {
										novelStores.forEach { storeState ->
											val statusText = when (storeState.health) {
												StoreHealth.CHECKING -> "Checking…"
												StoreHealth.AVAILABLE -> "${storeState.catalog.size} plugins"
												StoreHealth.UNAVAILABLE -> "Unavailable"
											}
											item { pos ->
												SettingsItem(
													title = storeState.store.displayName,
													subtitle = "$statusText · ${storeState.store.indexUrl}",
													icon = R.drawable.ic_extension_settings,
													shape = pos.shape,
													trailing = {
														IconButton(onClick = { pendingRemoveStore = storeState }) {
															Icon(
																painter = painterResource(R.drawable.ic_delete),
																contentDescription = "Remove repository",
																tint = cs.onSurfaceVariant,
															)
														}
													},
												)
											}
										}
									}
								}
							}

							NovelSettingsPage.BAR_CONTROLS -> {
								NovelBarControlsEditor(
									layout = prefs.bottomBarLayout,
									onChange = { next -> update { it.copy(bottomBarLayout = next) } },
									onBack = { currentPage = barControlsParent },
								)
							}

							NovelSettingsPage.READER -> {
								NovelSubPageHeader(
									title = "Novel reader settings",
									onBack = { currentPage = NovelSettingsPage.MENU },
								)
								val enabledCount = prefs.bottomBarLayout.count { it.second }
								SettingsGroup(title = "Controls") {
									item { pos ->
										NavigationSettingsItem(
											title = "Reader controls in bottom bar",
											subtitle = "$enabledCount controls active · Choose and reorder buttons",
											icon = R.drawable.ic_slider,
											shape = pos.shape,
											onClick = {
												barControlsParent = NovelSettingsPage.READER
												currentPage = NovelSettingsPage.BAR_CONTROLS
											},
										)
									}
								}

								SettingsGroup(title = "Theme") {
									item { pos ->
										ExpressiveChoiceRow(
											title = "Reading theme",
											icon = R.drawable.ic_appearance,
											choices = listOf(
												"system" to "App",
												"light" to "Paper",
												"sepia" to "Sepia",
												"dark" to "Night",
												"amoled" to "OLED",
											),
											selected = prefs.theme,
											shape = pos.shape,
											onSelect = { id -> update { it.copy(theme = id) } },
										)
									}
								}

								SettingsGroup(title = "Layout") {
									item { pos ->
										ExpressiveChoiceRow(
											title = "Read mode",
											icon = R.drawable.ic_book_page,
											choices = listOf("scroll" to "Scroll", "paged" to "Paged"),
											selected = if (prefs.pagedMode) "paged" else "scroll",
											shape = pos.shape,
											onSelect = { id -> update { it.copy(pagedMode = id == "paged") } },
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
												update {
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
											onSelect = { id -> update { it.copy(textAlign = id) } },
										)
									}
								}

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
											onSelect = { id -> update { it.copy(fontFamily = id) } },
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
											onClick = {
												onPickCustomFont { path ->
													update { it.copy(fontFamily = "custom", customFontPath = path) }
												}
											},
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
											unitSuffix = "dp",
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
											unitSuffix = "dp",
											onValueChange = { v -> update { it.copy(paragraphIndentDp = v.toFloat()) } },
											shape = pos.shape,
										)
									}
								}

								SettingsGroup(title = "Margins & Speed") {
									item { pos ->
										InlineSliderSettingsRow(
											title = "Horizontal margin",
											value = prefs.horizontalPaddingDp.roundToInt(),
											valueFrom = 8,
											valueTo = 56,
											stepSize = 4,
											unitSuffix = "dp",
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
											unitSuffix = "dp",
											onValueChange = { v -> update { it.copy(verticalPaddingDp = v.toFloat()) } },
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
											unitSuffix = "",
											valueLabel = { v -> "$v / 10" },
											onValueChange = { v -> update { it.copy(autoScrollSpeed = v.toFloat()) } },
											shape = pos.shape,
										)
									}
								}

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
											subtitle = if (prefs.pagedMode) "Tap left or right edges to turn pages" else "Available in Paged mode",
											icon = R.drawable.ic_tap,
											checked = prefs.pagedTapGestures,
											onCheckedChange = { checked -> update { it.copy(pagedTapGestures = checked) } },
											shape = pos.shape,
											enabled = prefs.pagedMode,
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
											subtitle = "Prevent display sleep while reading",
											icon = R.drawable.ic_eye,
											checked = prefs.keepScreenOn,
											onCheckedChange = { checked -> update { it.copy(keepScreenOn = checked) } },
											shape = pos.shape,
										)
									}
									item { pos ->
										SwitchSettingsItem(
											title = "Top reading info bar",
											subtitle = "Show chapter progress, time and battery at top",
											icon = R.drawable.ic_info_outline,
											checked = prefs.showInfoBar,
											onCheckedChange = { checked -> update { it.copy(showInfoBar = checked) } },
											shape = pos.shape,
										)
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
											valueLabel = { v -> String.format(Locale.US, "%.2g×", v / 100f) },
											onValueChange = { v -> update { it.copy(ttsSpeed = v / 100f) } },
											shape = pos.shape,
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
											valueLabel = { v -> String.format(Locale.US, "%.2g×", v / 100f) },
											onValueChange = { v -> update { it.copy(ttsPitch = v / 100f) } },
											shape = pos.shape,
										)
									}
								}
							}
						}
					}
				}
			}

			item { Spacer(Modifier.height(24.dp)) }
		}
	}
}

@Composable
private fun NovelSubPageHeader(
	title: String,
	onBack: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	Row(
		modifier = Modifier.fillMaxWidth(),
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
			text = title,
			style = MaterialTheme.typography.titleMedium,
			fontWeight = FontWeight.SemiBold,
			color = cs.onSurface,
		)
	}
}

@Composable
private fun NovelBarControlsEditor(
	layout: List<Pair<NovelBarControl, Boolean>>,
	onChange: (List<Pair<NovelBarControl, Boolean>>) -> Unit,
	onBack: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val activeControls = layout.filter { it.second }.map { it.first }

	Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
		Row(
			modifier = Modifier.fillMaxWidth(),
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
				text = "Reader controls in bottom bar",
				style = MaterialTheme.typography.titleMedium,
				fontWeight = FontWeight.SemiBold,
				color = cs.onSurface,
				modifier = Modifier.weight(1f),
			)
			if (layout != NovelBarControl.DEFAULT_LAYOUT) {
				TextButton(onClick = { onChange(NovelBarControl.DEFAULT_LAYOUT) }) {
					Text("Reset")
				}
			}
		}

		// Live floating toolbar preview (exact Manga Reader FloatingToolbarLayout proportions)
		Surface(
			shape = CircleShape,
			color = cs.surfaceContainer,
			shadowElevation = 4.dp,
			modifier = Modifier.fillMaxWidth(),
		) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(min = 76.dp)
					.padding(horizontal = 16.dp, vertical = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (activeControls.isEmpty()) {
					Text(
						text = "No controls selected",
						style = MaterialTheme.typography.bodySmall,
						color = cs.onSurfaceVariant,
						modifier = Modifier.padding(horizontal = 12.dp),
					)
				} else {
					activeControls.forEach { ctrl ->
						if (ctrl == NovelBarControl.SLIDER) {
							Box(
								modifier = Modifier
									.weight(1f)
									.height(10.dp)
									.padding(horizontal = 8.dp)
									.clip(CircleShape)
									.background(cs.surfaceContainerHighest),
							) {
								Box(
									modifier = Modifier
										.fillMaxWidth(0.35f)
										.height(10.dp)
										.clip(CircleShape)
										.background(cs.primary),
								)
							}
						} else {
							Box(
								modifier = Modifier.size(44.dp),
								contentAlignment = Alignment.Center,
							) {
								Icon(
									painter = painterResource(ctrl.iconRes),
									contentDescription = ctrl.label,
									tint = cs.onSurface,
									modifier = Modifier.size(22.dp),
								)
							}
						}
					}
				}
			}
		}

		// Reorderable + toggleable M3E grouped list (monochrome glyphs only)
		Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
			layout.forEachIndexed { index, (control, enabled) ->
				val outer = 24.dp
				val inner = 4.dp
				val shape = when {
					layout.size <= 1 -> RoundedCornerShape(outer)
					index == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
					index == layout.lastIndex -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
					else -> RoundedCornerShape(inner)
				}
				Surface(
					shape = shape,
					color = cs.surfaceContainer,
					modifier = Modifier.fillMaxWidth(),
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Icon(
							painter = painterResource(control.iconRes),
							contentDescription = null,
							tint = if (enabled) cs.onSurface else cs.onSurfaceVariant.copy(alpha = 0.5f),
							modifier = Modifier.size(22.dp),
						)
						Spacer(Modifier.width(14.dp))
						Text(
							text = control.label,
							style = MaterialTheme.typography.bodyLarge,
							color = if (enabled) cs.onSurface else cs.onSurfaceVariant,
							modifier = Modifier.weight(1f),
						)
						IconButton(
							onClick = {
								if (index > 0) {
									val next = layout.toMutableList()
									val item = next.removeAt(index)
									next.add(index - 1, item)
									onChange(next)
								}
							},
							enabled = index > 0,
							modifier = Modifier.size(36.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_sort_asc),
								contentDescription = "Move up",
								tint = if (index > 0) cs.onSurfaceVariant else cs.onSurfaceVariant.copy(alpha = 0.28f),
								modifier = Modifier.size(18.dp),
							)
						}
						IconButton(
							onClick = {
								if (index < layout.lastIndex) {
									val next = layout.toMutableList()
									val item = next.removeAt(index)
									next.add(index + 1, item)
									onChange(next)
								}
							},
							enabled = index < layout.lastIndex,
							modifier = Modifier.size(36.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_sort_desc),
								contentDescription = "Move down",
								tint = if (index < layout.lastIndex) cs.onSurfaceVariant else cs.onSurfaceVariant.copy(alpha = 0.28f),
								modifier = Modifier.size(18.dp),
							)
						}
						Spacer(Modifier.width(4.dp))
						Switch(
							checked = enabled,
							onCheckedChange = { checked ->
								val next = layout.toMutableList()
								next[index] = control to checked
								onChange(next)
							},
						)
					}
				}
			}
		}
	}
}
