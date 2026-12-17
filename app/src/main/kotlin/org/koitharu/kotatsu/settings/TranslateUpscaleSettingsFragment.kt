package org.koitharu.kotatsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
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
import org.koitharu.kotatsu.reader.upscale.UpscaleAddonManager
import org.koitharu.kotatsu.reader.upscale.UpscaleAddonStatus
import org.koitharu.kotatsu.settings.compose.ActionSettingsItem
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.EditTextSettingsItem
import org.koitharu.kotatsu.settings.compose.InlineSliderSettingsRow
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.ListSettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsGroup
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
	lateinit var upscaleAddonManager: UpscaleAddonManager

	@Inject
	lateinit var pageTranslationManager: PageTranslationManager

	override fun onResume() {
		super.onResume()
		translateAddonManager.refreshState()
		upscaleAddonManager.refreshState()
		val hasTranslate = translateAddonManager.isEnabled
		val hasUpscale = upscaleAddonManager.isEnabled
		activity?.title = when {
			hasTranslate && hasUpscale -> getString(R.string.translate_and_upscale)
			hasTranslate -> "Translate"
			hasUpscale -> "Upscaling"
			else -> getString(R.string.translate_and_upscale)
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
				val translateStatus by translateAddonManager.status.collectAsState()
				val upscaleStatus by upscaleAddonManager.status.collectAsState()
				val showTranslate = translateStatus is TranslateAddonStatus.Installed &&
					(translateStatus as TranslateAddonStatus.Installed).enabled
				val showUpscale = upscaleStatus is UpscaleAddonStatus.Installed &&
					(upscaleStatus as UpscaleAddonStatus.Installed).enabled

				TranslateUpscaleScreen(
					settings = settings,
					pageTranslationManager = pageTranslationManager,
					showTranslate = showTranslate,
					showUpscale = showUpscale,
				)
			}
		}
	}
}

@Composable
private fun TranslateUpscaleScreen(
	settings: AppSettings,
	pageTranslationManager: PageTranslationManager,
	showTranslate: Boolean,
	showUpscale: Boolean,
) {
	val context = LocalContext.current

	// Translation state
	var translateEnabled by remember { mutableStateOf(settings.isReaderTranslateEnabled) }
	var engine by remember { mutableStateOf(settings.readerTranslateEngine) }
	var sourceLang by remember { mutableStateOf(settings.readerTranslateSourceLang) }
	var targetLang by remember { mutableStateOf(settings.readerTranslateTargetLang) }
	var translateStyle by remember { mutableStateOf(settings.readerTranslateStyle) }
	var pretranslateNext by remember { mutableStateOf(settings.isReaderTranslatePretranslateNext) }
	var cloudApiKey by remember { mutableStateOf(settings.readerTranslateCloudApiKey) }
	var llmApiKey by remember { mutableStateOf(settings.readerTranslateApiKey) }
	var geminiModel by remember { mutableStateOf(settings.readerTranslateGeminiModel) }
	var customEndpoint by remember { mutableStateOf(settings.readerTranslateCustomEndpoint) }
	var customModel by remember { mutableStateOf(settings.readerTranslateCustomModel) }
	var allCaps by remember { mutableStateOf(settings.isReaderTranslateAllCaps) }
	var fontScale by remember { mutableFloatStateOf(settings.readerTranslateFontScale) }
	var cleaningMode by remember { mutableStateOf(settings.readerTranslateCleaningMode) }
	var overlayOpacity by remember { mutableIntStateOf(settings.readerTranslateOverlayOpacity) }

	// Upscaling & resampling state
	var aiUpscale by remember { mutableStateOf(settings.isReaderUpscaleEnabled) }
	var upscaleStrength by remember { mutableStateOf(settings.readerUpscaleStrength) }
	var upsamplingMode by remember { mutableStateOf(settings.readerUpsamplingMode) }
	var downsamplingKernel by remember { mutableStateOf(settings.readerDownsamplingKernel) }
	var linearLight by remember { mutableStateOf(settings.isReaderLinearLightDownsampling) }
	var stretchSmall by remember { mutableStateOf(settings.isReaderStretchSmallImages) }

	val apiKeyMask: (String) -> String = { key ->
		when {
			key.isBlank() -> "Not set"
			key.length <= 6 -> "••••••"
			else -> "••••••••${key.takeLast(4)}"
		}
	}

	SettingsScaffold {
		if (showTranslate) {
			item {
				SettingsGroup(title = "Translation") {
					item { pos ->
						SwitchSettingsItem(
							title = "Auto-translate manga pages",
							subtitle = "Automatically detect, clean, and typeset speech bubbles while reading",
							checked = translateEnabled,
							onCheckedChange = {
								translateEnabled = it
								settings.isReaderTranslateEnabled = it
							},
							icon = R.drawable.ic_language,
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
							icon = R.drawable.ic_auto_detect,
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
							icon = R.drawable.ic_book_page,
							shape = pos.shape,
						)
					}
					item { pos ->
						ListSettingsItem(
							title = "Dialogue style",
							entries = listOf("Natural localization", "Concise bubble fit", "Literal faithful"),
							entryValues = listOf("NATURAL", "CONCISE", "LITERAL"),
							selectedValue = translateStyle,
							onValueChange = {
								translateStyle = it
								settings.readerTranslateStyle = it
								pageTranslationManager.clearCache()
							},
							icon = R.drawable.ic_edit,
							shape = pos.shape,
						)
					}
					item { pos ->
						SwitchSettingsItem(
							title = "Pre-translate next page",
							subtitle = "Translate the upcoming page in the background for instant page turns",
							checked = pretranslateNext,
							onCheckedChange = {
								pretranslateNext = it
								settings.isReaderTranslatePretranslateNext = it
							},
							icon = R.drawable.ic_bolt,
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
							icon = R.drawable.ic_cloud_sync,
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
							icon = R.drawable.ic_auto_fix,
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
							icon = R.drawable.ic_link,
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
							icon = R.drawable.ic_web,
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
							icon = R.drawable.ic_size_large,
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
							icon = R.drawable.ic_slider,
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
							icon = R.drawable.ic_auto_fix,
							shape = pos.shape,
						)
					}
					item { pos ->
						InlineSliderSettingsRow(
							title = "Overlay opacity",
							value = overlayOpacity,
							valueFrom = 70,
							valueTo = 100,
							stepSize = 5,
							unitSuffix = "%",
							onValueChange = { pct ->
								overlayOpacity = pct
								settings.readerTranslateOverlayOpacity = pct
							},
							icon = R.drawable.ic_visibility,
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

			if (showUpscale) {
				item { Spacer(Modifier.height(12.dp).fillMaxWidth()) }
			}
		}

		if (showUpscale) {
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
							shape = pos.shape,
						)
					}
					item { pos ->
						ListSettingsItem(
							title = "Anime4K sharpening strength",
							entries = listOf("Subtle", "Balanced (Default)", "Crisp"),
							entryValues = listOf("SUBTLE", "BALANCED", "CRISP"),
							selectedValue = upscaleStrength,
							onValueChange = {
								upscaleStrength = it
								settings.readerUpscaleStrength = it
							},
							icon = R.drawable.ic_bolt,
							shape = pos.shape,
							enabled = aiUpscale,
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
							icon = R.drawable.ic_filter_funnel,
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
							icon = R.drawable.ic_auto_fix,
							shape = pos.shape,
							enabled = downsamplingKernel != ReaderDownsamplingKernel.DEFAULT,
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
							icon = R.drawable.ic_expand,
							shape = pos.shape,
						)
					}
				}
			}
		}

		item { Spacer(Modifier.height(24.dp).fillMaxWidth()) }
	}
}
