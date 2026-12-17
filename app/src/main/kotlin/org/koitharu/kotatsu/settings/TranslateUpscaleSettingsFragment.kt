package org.koitharu.kotatsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.reader.domain.ReaderDownsamplingKernel
import org.koitharu.kotatsu.reader.domain.ReaderUpsamplingMode
import org.koitharu.kotatsu.reader.translate.BubbleCleaningMode
import org.koitharu.kotatsu.reader.translate.PageTranslationManager
import org.koitharu.kotatsu.reader.translate.TranslateAddonManager
import org.koitharu.kotatsu.reader.translate.TranslateAddonStatus
import org.koitharu.kotatsu.reader.translate.TranslationEngine
import org.koitharu.kotatsu.reader.translate.TranslationSourceLang
import org.koitharu.kotatsu.reader.translate.TranslationTargetLang
import org.koitharu.kotatsu.settings.compose.ActionSettingsItem
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.CategoryPalette
import org.koitharu.kotatsu.settings.compose.EditTextSettingsItem
import org.koitharu.kotatsu.settings.compose.InlineSliderSettingsRow
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.ListSettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class TranslateUpscaleSettingsFragment : BaseComposeSettingsFragment(R.string.translate_and_upscale) {

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var translateAddonManager: TranslateAddonManager

	@Inject
	lateinit var pageTranslationManager: PageTranslationManager

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				TranslateUpscaleScreen(
					settings = settings,
					addonManager = translateAddonManager,
					pageTranslationManager = pageTranslationManager,
				)
			}
		}
	}
}

@Composable
private fun TranslateUpscaleScreen(
	settings: AppSettings,
	addonManager: TranslateAddonManager,
	pageTranslationManager: PageTranslationManager,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val lifecycleOwner = LocalLifecycleOwner.current
	val addonStatus by addonManager.status.collectAsState()

	DisposableEffect(lifecycleOwner) {
		val observer = LifecycleEventObserver { _, event ->
			if (event == Lifecycle.Event.ON_RESUME) {
				addonManager.refreshStatus()
			}
		}
		lifecycleOwner.lifecycle.addObserver(observer)
		onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
	}

	// Translation state
	var translateEnabled by remember { mutableStateOf(settings.isReaderTranslateEnabled) }
	var engine by remember { mutableStateOf(settings.readerTranslateEngine) }
	var sourceLang by remember { mutableStateOf(settings.readerTranslateSourceLang) }
	var targetLang by remember { mutableStateOf(settings.readerTranslateTargetLang) }
	var cloudApiKey by remember { mutableStateOf(settings.readerTranslateCloudApiKey) }
	var llmApiKey by remember { mutableStateOf(settings.readerTranslateApiKey) }
	var geminiModel by remember { mutableStateOf(settings.readerTranslateGeminiModel) }
	var customEndpoint by remember { mutableStateOf(settings.readerTranslateCustomEndpoint) }
	var customModel by remember { mutableStateOf(settings.readerTranslateCustomModel) }
	var allCaps by remember { mutableStateOf(settings.isReaderTranslateAllCaps) }
	var fontScale by remember { mutableFloatStateOf(settings.readerTranslateFontScale) }
	var cleaningMode by remember { mutableStateOf(settings.readerTranslateCleaningMode) }

	// Upscaling & resampling state
	var aiUpscale by remember { mutableStateOf(settings.isReaderUpscaleEnabled) }
	var upsamplingMode by remember { mutableStateOf(settings.readerUpsamplingMode) }
	var downsamplingKernel by remember { mutableStateOf(settings.readerDownsamplingKernel) }
	var linearLight by remember { mutableStateOf(settings.isReaderLinearLightDownsampling) }
	var stretchSmall by remember { mutableStateOf(settings.isReaderStretchSmallImages) }

	val cs = MaterialTheme.colorScheme
	val translatePalette = CategoryPalette.forKey("translate")
	val readerPalette = CategoryPalette.forKey("reader")
	val servicesPalette = CategoryPalette.forKey("services")

	val apiKeyMask: (String) -> String = { key ->
		when {
			key.isBlank() -> "Not set"
			key.length <= 6 -> "••••••"
			else -> "••••••••${key.takeLast(4)}"
		}
	}

	SettingsScaffold {
		item {
			SettingsGroup(title = "Translate Add-on") {
				when (val st = addonStatus) {
					TranslateAddonStatus.NotInstalled -> {
						item { pos ->
							SettingsItem(
								title = "Translate & OCR Add-on",
								subtitle = "On-device JP/KR/ZH/EN OCR & offline ML Kit models (keeps Kuroha APK under 30 MB)",
								icon = R.drawable.ic_language,
								iconColors = translatePalette,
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
								onClick = { scope.launch { addonManager.downloadAndPromptInstall() } },
							)
						}
					}

					is TranslateAddonStatus.Downloading -> {
						item { pos ->
							val pct = (st.progress * 100).toInt().coerceIn(0, 100)
							SettingsItem(
								title = "Downloading Translate Add-on…",
								subtitle = "Fetching companion package from GitHub Releases",
								icon = R.drawable.ic_download,
								iconColors = translatePalette,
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

					is TranslateAddonStatus.Installed -> {
						item { pos ->
							SettingsItem(
								title = "Translate & OCR Add-on",
								subtitle = "Version ${st.versionName} • Active (On-device OCR & Offline ML Kit ready)",
								icon = R.drawable.ic_language,
								iconColors = translatePalette,
								shape = pos.shape,
								trailing = {
									Surface(
										shape = CircleShape,
										color = cs.secondaryContainer,
										contentColor = cs.onSecondaryContainer,
									) {
										Text(
											text = "Installed",
											style = MaterialTheme.typography.labelLarge,
											modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
										)
									}
								},
							)
						}
						item { pos ->
							ActionSettingsItem(
								title = "Uninstall Translate Add-on",
								subtitle = "Remove the companion OCR & offline translation package",
								icon = R.drawable.ic_delete,
								shape = pos.shape,
								onClick = { addonManager.promptUninstall() },
							)
						}
					}

					is TranslateAddonStatus.Error -> {
						item { pos ->
							SettingsItem(
								title = "Translate & OCR Add-on",
								subtitle = st.message,
								icon = R.drawable.ic_language,
								iconColors = translatePalette,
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
								onClick = { scope.launch { addonManager.downloadAndPromptInstall() } },
							)
						}
					}
				}
			}
		}

		item { Spacer(Modifier.height(12.dp).fillMaxWidth()) }

		item {
			SettingsGroup(title = "Translation") {
				item { pos ->
					SwitchSettingsItem(
						title = "Auto-translate manga pages",
						subtitle = "Automatically detect and typeset speech bubbles while reading",
						checked = translateEnabled,
						onCheckedChange = {
							translateEnabled = it
							settings.isReaderTranslateEnabled = it
						},
						icon = R.drawable.ic_language,
						iconColors = translatePalette,
						shape = pos.shape,
					)
				}
				item { pos ->
					ListSettingsItem(
						title = "Translation engine",
						entries = TranslationEngine.entries.map { it.label },
						entryValues = TranslationEngine.entries.map { it.name },
						selectedValue = engine.name,
						onValueChange = { raw ->
							val chosen = TranslationEngine.entries.find { it.name == raw } ?: return@ListSettingsItem
							engine = chosen
							settings.readerTranslateEngine = chosen
						},
						icon = R.drawable.ic_extension_settings,
						iconColors = translatePalette,
						shape = pos.shape,
					)
				}
				item { pos ->
					ListSettingsItem(
						title = "Source language",
						entries = TranslationSourceLang.entries.map { it.label },
						entryValues = TranslationSourceLang.entries.map { it.name },
						selectedValue = sourceLang.name,
						onValueChange = { raw ->
							val chosen = TranslationSourceLang.entries.find { it.name == raw } ?: return@ListSettingsItem
							sourceLang = chosen
							settings.readerTranslateSourceLang = chosen
						},
						shape = pos.shape,
					)
				}
				item { pos ->
					ListSettingsItem(
						title = "Target language",
						entries = TranslationTargetLang.entries.map { it.label },
						entryValues = TranslationTargetLang.entries.map { it.name },
						selectedValue = targetLang.name,
						onValueChange = { raw ->
							val chosen = TranslationTargetLang.entries.find { it.name == raw } ?: return@ListSettingsItem
							targetLang = chosen
							settings.readerTranslateTargetLang = chosen
						},
						shape = pos.shape,
					)
				}
			}
		}

		item { Spacer(Modifier.height(12.dp).fillMaxWidth()) }

		item {
			SettingsGroup(title = "API Keys & Models") {
				item { pos ->
					EditTextSettingsItem(
						title = "Google Cloud Translate API key",
						value = cloudApiKey,
						hint = "AIzaSy...",
						mask = apiKeyMask,
						dialogMessage = "Used by Google Cloud Translation API v2 for fast, high-quota batch translation.",
						onValueChange = {
							cloudApiKey = it.trim()
							settings.readerTranslateCloudApiKey = cloudApiKey
						},
						icon = R.drawable.ic_auth_key_large,
						iconColors = servicesPalette,
						shape = pos.shape,
					)
				}
				item { pos ->
					EditTextSettingsItem(
						title = "Gemini / OpenAI / Groq API key",
						value = llmApiKey,
						hint = "Paste your API key",
						mask = apiKeyMask,
						dialogMessage = "Used for whole-page contextual LLM translation with per-series glossary support.",
						onValueChange = {
							llmApiKey = it.trim()
							settings.readerTranslateApiKey = llmApiKey
						},
						icon = R.drawable.ic_auth_key_large,
						iconColors = servicesPalette,
						shape = pos.shape,
					)
				}
				item { pos ->
					EditTextSettingsItem(
						title = "Gemini model",
						value = geminiModel,
						hint = "gemini-2.5-flash",
						dialogMessage = "Google AI Studio model ID (e.g. gemini-2.5-flash, gemini-2.5-flash-lite).",
						onValueChange = {
							geminiModel = it.trim().ifBlank { "gemini-2.5-flash" }
							settings.readerTranslateGeminiModel = geminiModel
						},
						shape = pos.shape,
					)
				}
				item { pos ->
					EditTextSettingsItem(
						title = "OpenAI-compatible endpoint",
						value = customEndpoint,
						hint = "https://api.groq.com/openai/v1/chat/completions",
						dialogMessage = "Leave blank to use Groq's default endpoint, or set any OpenAI-compatible URL.",
						onValueChange = {
							customEndpoint = it.trim()
							settings.readerTranslateCustomEndpoint = customEndpoint
						},
						shape = pos.shape,
					)
				}
				item { pos ->
					EditTextSettingsItem(
						title = "OpenAI-compatible model",
						value = customModel,
						hint = "llama-3.3-70b-versatile",
						dialogMessage = "Model name for OpenAI, Groq, DeepSeek, or local Ollama endpoints.",
						onValueChange = {
							customModel = it.trim()
							settings.readerTranslateCustomModel = customModel
						},
						shape = pos.shape,
					)
				}
			}
		}

		item { Spacer(Modifier.height(12.dp).fillMaxWidth()) }

		item {
			SettingsGroup(title = "Bubble Typography & Cleaning") {
				item { pos ->
					SwitchSettingsItem(
						title = "Comic uppercase lettering",
						subtitle = "Render translated speech bubbles in classic manga uppercase",
						checked = allCaps,
						onCheckedChange = {
							allCaps = it
							settings.isReaderTranslateAllCaps = it
						},
						shape = pos.shape,
					)
				}
				item { pos ->
					InlineSliderSettingsRow(
						title = "Bubble font scale",
						value = (fontScale * 100f).roundToInt(),
						valueFrom = 75,
						valueTo = 135,
						stepSize = 5,
						unitSuffix = "%",
						onValueChange = { pct ->
							val scale = pct / 100f
							fontScale = scale
							settings.readerTranslateFontScale = scale
						},
						shape = pos.shape,
					)
				}
				item { pos ->
					ListSettingsItem(
						title = "Bubble cleaning style",
						entries = BubbleCleaningMode.entries.map { it.label },
						entryValues = BubbleCleaningMode.entries.map { it.name },
						selectedValue = cleaningMode.name,
						onValueChange = { raw ->
							val chosen = BubbleCleaningMode.entries.find { it.name == raw } ?: return@ListSettingsItem
							cleaningMode = chosen
							settings.readerTranslateCleaningMode = chosen
						},
						shape = pos.shape,
					)
				}
				item { pos ->
					ActionSettingsItem(
						title = "Clear translation cache",
						subtitle = "Re-run OCR and translation on previously viewed pages",
						icon = R.drawable.ic_delete,
						shape = pos.shape,
						onClick = {
							pageTranslationManager.clearCache()
							Toast.makeText(context, "Translation cache cleared", Toast.LENGTH_SHORT).show()
						},
					)
				}
			}
		}

		item { Spacer(Modifier.height(12.dp).fillMaxWidth()) }

		item {
			SettingsGroup(title = "Upscaling & Resampling") {
				item { pos ->
					SwitchSettingsItem(
						title = "AI Upscale (Anime4K GPU)",
						subtitle = "3-pass real-time AGSL line thinning & sharpen shader (Android 13+)",
						checked = aiUpscale,
						onCheckedChange = {
							aiUpscale = it
							settings.isReaderUpscaleEnabled = it
						},
						icon = R.drawable.ic_sparkles,
						iconColors = readerPalette,
						shape = pos.shape,
					)
				}
				item { pos ->
					ListSettingsItem(
						title = "Upsampling mode",
						entries = listOf(
							"Bilinear (Default)",
							"Lanczos3",
							"Bicubic Mitchell",
							"Nearest neighbour",
						),
						entryValues = listOf(
							ReaderUpsamplingMode.BILINEAR.name,
							ReaderUpsamplingMode.LANCZOS3.name,
							ReaderUpsamplingMode.MITCHELL.name,
							ReaderUpsamplingMode.NEAREST.name,
						),
						selectedValue = upsamplingMode.name,
						onValueChange = { raw ->
							val chosen = ReaderUpsamplingMode.entries.find { it.name == raw } ?: return@ListSettingsItem
							upsamplingMode = chosen
							settings.readerUpsamplingMode = chosen
						},
						icon = R.drawable.ic_images,
						iconColors = readerPalette,
						shape = pos.shape,
					)
				}
				item { pos ->
					ListSettingsItem(
						title = "Downsampling kernel",
						entries = listOf(
							"Default (Android)",
							"Lanczos3",
							"Lanczos2",
							"Mitchell",
						),
						entryValues = listOf(
							ReaderDownsamplingKernel.DEFAULT.name,
							ReaderDownsamplingKernel.LANCZOS3.name,
							ReaderDownsamplingKernel.LANCZOS2.name,
							ReaderDownsamplingKernel.MITCHELL.name,
						),
						selectedValue = downsamplingKernel.name,
						onValueChange = { raw ->
							val chosen = ReaderDownsamplingKernel.entries.find { it.name == raw } ?: return@ListSettingsItem
							downsamplingKernel = chosen
							settings.readerDownsamplingKernel = chosen
						},
						shape = pos.shape,
					)
				}
				item { pos ->
					SwitchSettingsItem(
						title = "Linear-light downsampling",
						subtitle = "Slower, prevents dark banding and moiré on B&W screentones",
						checked = linearLight,
						onCheckedChange = {
							linearLight = it
							settings.isReaderLinearLightDownsampling = it
						},
						shape = pos.shape,
					)
				}
				item { pos ->
					SwitchSettingsItem(
						title = "Stretch small images",
						subtitle = "Scale low-resolution pages up to fill the screen width",
						checked = stretchSmall,
						onCheckedChange = {
							stretchSmall = it
							settings.isReaderStretchSmallImages = it
						},
						shape = pos.shape,
					)
				}
			}
		}

		item { Spacer(Modifier.height(24.dp).fillMaxWidth()) }
	}
}
