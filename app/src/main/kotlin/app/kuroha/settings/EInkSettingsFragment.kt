package app.kuroha.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import app.kuroha.settings.compose.KurohaTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.EInkFlashColor
import app.kuroha.settings.compose.BaseComposeSettingsFragment
import app.kuroha.settings.compose.ChoiceDialog
import app.kuroha.settings.compose.InlineSliderSettingsRow
import app.kuroha.settings.compose.NavigationSettingsItem
import app.kuroha.settings.compose.SettingsGroup
import app.kuroha.settings.compose.SettingsScaffold
import app.kuroha.settings.compose.SwitchSettingsItem
import javax.inject.Inject

@AndroidEntryPoint
class EInkSettingsFragment : BaseComposeSettingsFragment(R.string.e_ink) {

	@Inject
	lateinit var settings: AppSettings

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme { SettingsContent() }
		}
	}

	@Composable
	private fun SettingsContent() {
		var flashEnabled by remember { mutableStateOf(settings.isEInkFlashEnabled) }
		var flashDuration by remember { mutableIntStateOf(settings.eInkFlashDuration) }
		var flashEvery by remember { mutableIntStateOf(settings.eInkFlashEvery) }
		var flashColor by remember { mutableStateOf(settings.eInkFlashColor) }
		var showColorDialog by remember { mutableStateOf(false) }

		val colorLabels = listOf(
			stringResource(R.string.color_white),
			stringResource(R.string.color_black),
		)

		if (showColorDialog) {
			ChoiceDialog(
				title = stringResource(R.string.flash_with),
				entries = colorLabels,
				selectedIndex = EInkFlashColor.entries.indexOf(flashColor).coerceAtLeast(0),
				onSelect = { idx ->
					val chosen = EInkFlashColor.entries.getOrElse(idx) { EInkFlashColor.WHITE }
					flashColor = chosen
					settings.eInkFlashColor = chosen
				},
				onDismiss = { showColorDialog = false },
				icon = R.drawable.ic_appearance,
			)
		}

		SettingsScaffold {
			item {
				SettingsGroup {
					item { pos ->
						SwitchSettingsItem(
							title = stringResource(R.string.flash_on_page_change),
							subtitle = stringResource(R.string.flash_on_page_change_summary),
							icon = R.drawable.ic_flash,
							checked = flashEnabled,
							onCheckedChange = {
								flashEnabled = it
								settings.isEInkFlashEnabled = it
							},
							shape = pos.shape,
						)
					}
					if (flashEnabled) {
						item { pos ->
							InlineSliderSettingsRow(
								title = stringResource(R.string.flash_duration),
								value = flashDuration,
								valueFrom = 100,
								valueTo = 1000,
								stepSize = 50,
								unitSuffix = " ms",
								shape = pos.shape,
								onValueChange = {
									flashDuration = it
									settings.eInkFlashDuration = it
								},
							)
						}
						item { pos ->
							InlineSliderSettingsRow(
								title = stringResource(R.string.flash_every),
								value = flashEvery,
								valueFrom = 1,
								valueTo = 10,
								stepSize = 1,
								unitSuffix = "",
								shape = pos.shape,
								onValueChange = {
									flashEvery = it
									settings.eInkFlashEvery = it
								},
							)
						}
						item { pos ->
							NavigationSettingsItem(
								title = stringResource(R.string.flash_with),
								subtitle = colorLabels.getOrElse(EInkFlashColor.entries.indexOf(flashColor)) { colorLabels.first() },
								icon = R.drawable.ic_appearance,
								onClick = { showColorDialog = true },
								shape = pos.shape,
							)
						}
					}
				}
			}
		}
	}
}
