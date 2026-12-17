package org.koitharu.kotatsu.settings.addons

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.novel.addon.NovelAddonStatus
import org.koitharu.kotatsu.reader.translate.TranslateAddonManager
import org.koitharu.kotatsu.reader.translate.TranslateAddonStatus
import org.koitharu.kotatsu.settings.compose.ActionSettingsItem
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.CategoryPalette
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import javax.inject.Inject

@AndroidEntryPoint
class AddonsSettingsFragment : BaseComposeSettingsFragment(R.string.addons) {

	@Inject
	lateinit var addonManager: NovelAddonManager

	@Inject
	lateinit var translateAddonManager: TranslateAddonManager

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				AddonsScreen(
					addonManager = addonManager,
					translateAddonManager = translateAddonManager,
				)
			}
		}
	}
}

@Composable
private fun AddonsScreen(
	addonManager: NovelAddonManager,
	translateAddonManager: TranslateAddonManager,
) {
	val scope = rememberCoroutineScope()
	val lifecycleOwner = LocalLifecycleOwner.current
	val status by addonManager.status.collectAsState()
	val translateStatus by translateAddonManager.status.collectAsState()
	var confirmUninstall by remember { mutableStateOf(false) }

	DisposableEffect(lifecycleOwner) {
		val observer = LifecycleEventObserver { _, event ->
			if (event == Lifecycle.Event.ON_RESUME) {
				translateAddonManager.refreshStatus()
			}
		}
		lifecycleOwner.lifecycle.addObserver(observer)
		onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
	}

	LaunchedEffect(status) {
		if (status is NovelAddonStatus.Installed && (status as NovelAddonStatus.Installed).loaded) {
			addonManager.checkForUpdate()
		}
	}

	if (confirmUninstall) {
		AlertDialog(
			onDismissRequest = { confirmUninstall = false },
			title = { Text("Uninstall Novel Reader?") },
			text = {
				Text("Removes the downloaded Novel Reader add-on. Your library entries and sync progress stay intact.")
			},
			confirmButton = {
				Button(
					onClick = {
						confirmUninstall = false
						addonManager.uninstall()
					},
				) { Text("Uninstall") }
			},
			dismissButton = {
				TextButton(onClick = { confirmUninstall = false }) { Text("Cancel") }
			},
		)
	}

	val cs = MaterialTheme.colorScheme
	val iconPalette = CategoryPalette.forKey("services")

	SettingsScaffold {
		item {
			SettingsGroup(title = "Novel Reader") {
				when (val st = status) {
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
								onClick = { confirmUninstall = true },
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
		}

		item { Spacer(Modifier.height(12.dp)) }

		item {
			val translatePalette = CategoryPalette.forKey("translate")
			SettingsGroup(title = "Translate & Upscale") {
				when (val st = translateStatus) {
					TranslateAddonStatus.NotInstalled -> {
						item { pos ->
							SettingsItem(
								title = "Translate & OCR Add-on",
								subtitle = "On-device JP/KR/ZH/EN OCR & offline ML Kit models",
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
								onClick = { scope.launch { translateAddonManager.downloadAndPromptInstall() } },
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
								subtitle = "Version ${st.versionName} • Active",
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
								onClick = { translateAddonManager.promptUninstall() },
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
								onClick = { scope.launch { translateAddonManager.downloadAndPromptInstall() } },
							)
						}
					}
				}
			}
		}

		item { Spacer(Modifier.height(24.dp)) }
	}
}
