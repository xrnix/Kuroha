package org.koitharu.kotatsu.sync.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.viewModels
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.backups.ui.periodical.PeriodicalBackupSettingsFragment
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.dialog.showConfirmDialog
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.settings.SettingsActivity
import org.koitharu.kotatsu.settings.compose.ActionSettingsItem
import org.koitharu.kotatsu.settings.compose.CategoryPalette
import org.koitharu.kotatsu.settings.compose.ConfirmDialog
import org.koitharu.kotatsu.settings.compose.BaseComposeSettingsFragment
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.ListSettingsItem
import org.koitharu.kotatsu.settings.compose.MultiSelectSettingsItem
import org.koitharu.kotatsu.settings.compose.NavigationSettingsItem
import org.koitharu.kotatsu.settings.compose.PlainInfoSettingsItem
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SettingsScaffold
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import org.koitharu.kotatsu.sync.data.model.RInstalledExtension
import org.koitharu.kotatsu.sync.data.model.SyncContent
import org.koitharu.kotatsu.sync.domain.SyncedDevice
import javax.inject.Inject

@AndroidEntryPoint
class SyncSettingsFragment : BaseComposeSettingsFragment(R.string.google_drive_sync) {

	@Inject
	lateinit var coilImageLoader: ImageLoader

	private val viewModel by viewModels<SyncSettingsViewModel>()

	private val signInLauncher = registerForActivityResult(
		ActivityResultContracts.StartIntentSenderForResult(),
	) { result ->
		if (result.resultCode == Activity.RESULT_OK) viewModel.onSignInResult(result.data)
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				val state by viewModel.uiState.collectAsState()
				val isSyncing by viewModel.isSyncing.collectAsState(initial = false)
				val isLoading by viewModel.isLoading.collectAsState()
				SyncScreen(
					state = state,
					isSyncing = isSyncing,
					isLoading = isLoading,
					imageLoader = coilImageLoader,
					onSignIn = viewModel::signIn,
					onSignOut = viewModel::signOut,
					onSyncNow = viewModel::syncNow,
					onIntervalChange = viewModel::setInterval,
					onWifiOnlyChange = viewModel::setWifiOnly,
					onDeviceLocalLayoutChange = viewModel::setDeviceLocalLayout,
					onContentChange = viewModel::setEnabledContent,
					onToggleEmailHidden = viewModel::setEmailHidden,
					onLoadDevices = viewModel::loadConnectedDevices,
					onRemoveDevice = viewModel::removeRemoteDevice,
					onInstallExtension = viewModel::installMissingExtension,
					onInstallAllExtensions = viewModel::installAllMissingExtensions,
					onDeleteData = viewModel::deleteAllData,
				)
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.events.observeEvent(viewLifecycleOwner) { event ->
			when (event) {
				is SyncEvent.LaunchSignIn -> signInLauncher.launch(IntentSenderRequest.Builder(event.consent).build())

				is SyncEvent.Message ->
					Snackbar.make(requireView(), event.resId, Snackbar.LENGTH_SHORT).show()

				is SyncEvent.TextMessage ->
					Snackbar.make(requireView(), event.text, Snackbar.LENGTH_SHORT).show()

				is SyncEvent.Error -> showErrorDialog(event.message ?: getString(R.string.sync_error))

				is SyncEvent.OpenSourcesCatalog -> router.openSourcesCatalog()
			}
		}
	}

	private fun showErrorDialog(message: String) {
		showConfirmDialog(
			context = requireContext(),
			icon = R.drawable.ic_sync_problem,
			title = getString(R.string.sync_error),
			message = message,
			secondaryLabel = "Copy",
			onSecondary = {
				val clipboard = requireContext()
					.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
				clipboard.setPrimaryClip(ClipData.newPlainText("sync error", message))
			},
			onConfirm = {},
		)
	}
}

@Composable
private fun SyncScreen(
	state: SyncUiState,
	isSyncing: Boolean,
	isLoading: Boolean,
	imageLoader: ImageLoader,
	onSignIn: () -> Unit,
	onSignOut: () -> Unit,
	onSyncNow: () -> Unit,
	onIntervalChange: (Int) -> Unit,
	onWifiOnlyChange: (Boolean) -> Unit,
	onDeviceLocalLayoutChange: (Boolean) -> Unit,
	onContentChange: (Set<String>) -> Unit,
	onToggleEmailHidden: (Boolean) -> Unit,
	onLoadDevices: () -> Unit,
	onRemoveDevice: (String) -> Unit,
	onInstallExtension: (RInstalledExtension) -> Unit,
	onInstallAllExtensions: () -> Unit,
	onDeleteData: () -> Unit,
) {
	val colors = CategoryPalette.forKey("sync")
	var showDeleteConfirm by remember { mutableStateOf(false) }
	var showDevicesDialog by remember { mutableStateOf(false) }
	var showMissingExtDialog by remember { mutableStateOf(false) }

	val freqValues = listOf("0", "1", "5", "15", "60")
	val freqEntries = listOf(
		stringResource(R.string.sync_freq_manual),
		stringResource(R.string.sync_freq_on_change),
		stringResource(R.string.sync_freq_5m),
		stringResource(R.string.sync_freq_15m),
		stringResource(R.string.sync_freq_60m),
	)
	val contentValues = SyncContent.entries.map { it.key }
	val contentEntries = SyncContent.entries.map { stringResource(it.titleRes()) }

	SettingsScaffold {
		// Account group
		item {
			SettingsGroup {
				if (state.isSignedIn) {
					item { pos ->
						AccountRow(
							name = state.accountName,
							email = state.accountEmail,
							photoUrl = state.accountPhotoUrl,
							emailHidden = state.isEmailHidden,
							imageLoader = imageLoader,
							shape = pos.shape,
							onToggleHidden = onToggleEmailHidden,
						)
					}
					item { pos ->
						ActionSettingsItem(
							title = stringResource(R.string.sync_sign_out),
							icon = R.drawable.ic_logout,
							shape = pos.shape,
							enabled = !isLoading,
							onClick = onSignOut,
						)
					}
				} else {
					item { pos ->
						ActionSettingsItem(
							title = stringResource(R.string.sync_sign_in),
							subtitle = stringResource(R.string.sync_sign_in_summary),
							icon = R.drawable.ic_cloud_sync,
							iconColors = colors,
							shape = pos.shape,
							enabled = !isLoading,
							onClick = onSignIn,
						)
					}
				}
			}
		}

		if (state.isSignedIn) {
			if (state.isLegacyDeviceActive) {
				item { Spacer(Modifier.height(8.dp).fillMaxWidth()) }
				item {
					PlainInfoSettingsItem(
						text = stringResource(R.string.sync_legacy_device),
						icon = R.drawable.ic_info_outline,
					)
				}
			}

			item { Spacer(Modifier.height(8.dp).fillMaxWidth()) }
			// Sync: keeps every device the same, all by itself. The status row doubles as "sync now".
			item {
				SettingsGroup(title = stringResource(R.string.sync_section_sync)) {
					item { pos ->
						val title = when {
							isSyncing -> stringResource(R.string.sync_syncing)
							state.lastError != null -> stringResource(R.string.sync_error)
							state.lastSyncTimestamp > 0L -> stringResource(R.string.sync_up_to_date)
							else -> stringResource(R.string.sync_never)
						}
						val subtitle = when {
							isSyncing -> null
							state.lastError != null -> stringResource(R.string.sync_tap_retry)
							state.lastSyncTimestamp > 0L -> stringResource(
								R.string.sync_last,
								DateUtils.getRelativeTimeSpanString(state.lastSyncTimestamp).toString(),
							)

							else -> stringResource(R.string.sync_tap_to_sync)
						}
						ActionSettingsItem(
							title = title,
							subtitle = subtitle,
							icon = R.drawable.ic_sync,
							shape = pos.shape,
							enabled = !isSyncing,
							onClick = onSyncNow,
						)
					}
					item { pos ->
						MultiSelectSettingsItem(
							title = stringResource(R.string.sync_what),
							entries = contentEntries,
							entryValues = contentValues,
							selectedValues = state.enabledContent,
							onValuesChange = onContentChange,
							icon = R.drawable.ic_backup_restore,
							shape = pos.shape,
							showSelected = false,
						)
					}
					if (state.missingExtensions.isNotEmpty()) {
						item { pos ->
							ActionSettingsItem(
								title = stringResource(R.string.sync_missing_extensions),
								subtitle = stringResource(
									R.string.sync_missing_extensions_summary,
									state.missingExtensions.size,
								),
								icon = R.drawable.ic_download,
								shape = pos.shape,
								onClick = { showMissingExtDialog = true },
							)
						}
					}
					item { pos ->
						ActionSettingsItem(
							title = stringResource(R.string.sync_connected_devices),
							subtitle = stringResource(R.string.sync_connected_devices_summary),
							icon = R.drawable.ic_devices_fold,
							shape = pos.shape,
							onClick = {
								onLoadDevices()
								showDevicesDialog = true
							},
						)
					}
				}
			}
			item {
				PlainInfoSettingsItem(
					text = stringResource(R.string.sync_section_sync_info),
					icon = R.drawable.ic_info_outline,
				)
			}

			item { Spacer(Modifier.height(8.dp).fillMaxWidth()) }
			// Things that already happen by themselves — only for people who want control.
			item {
				SettingsGroup(title = stringResource(R.string.advanced)) {
					item { pos ->
						ListSettingsItem(
							title = stringResource(R.string.sync_frequency),
							entries = freqEntries,
							entryValues = freqValues,
							selectedValue = state.intervalMinutes.toString(),
							onValueChange = { onIntervalChange(it.toIntOrNull() ?: 0) },
							icon = R.drawable.ic_timelapse,
							shape = pos.shape,
						)
					}
					item { pos ->
						SwitchSettingsItem(
							title = stringResource(R.string.sync_wifi_only),
							checked = state.isWifiOnly,
							onCheckedChange = onWifiOnlyChange,
							icon = R.drawable.ic_network_cellular,
							shape = pos.shape,
						)
					}
					item { pos ->
						SwitchSettingsItem(
							title = stringResource(R.string.sync_device_local_layout),
							subtitle = stringResource(R.string.sync_device_local_layout_summary),
							checked = state.isDeviceLocalLayout,
							onCheckedChange = onDeviceLocalLayoutChange,
							icon = R.drawable.ic_devices_fold,
							shape = pos.shape,
						)
					}
					item { pos ->
						ActionSettingsItem(
							title = stringResource(R.string.sync_delete_data),
							subtitle = stringResource(R.string.sync_delete_data_summary),
							icon = R.drawable.ic_delete,
							shape = pos.shape,
							enabled = !isLoading,
							onClick = { showDeleteConfirm = true },
						)
					}
				}
			}
		}
		item { Spacer(Modifier.height(24.dp).fillMaxWidth()) }
	}

	if (showDeleteConfirm) {
		ConfirmDialog(
			title = stringResource(R.string.sync_delete_data),
			message = stringResource(R.string.sync_delete_confirm_message),
			confirmLabel = stringResource(R.string.delete),
			icon = R.drawable.ic_delete,
			destructive = true,
			onConfirm = {
				showDeleteConfirm = false
				onDeleteData()
			},
			onDismiss = { showDeleteConfirm = false },
		)
	}

	if (showDevicesDialog) {
		ConnectedDevicesDialog(
			devices = state.connectedDevices,
			isLoading = state.isLoadingDevices,
			onRemove = onRemoveDevice,
			onDismiss = { showDevicesDialog = false },
		)
	}

	if (showMissingExtDialog) {
		MissingExtensionsDialog(
			extensions = state.missingExtensions,
			installingPackages = state.installingPackages,
			isInstallingAll = state.isInstallingAll,
			onInstallOne = onInstallExtension,
			onInstallAll = onInstallAllExtensions,
			onDismiss = { showMissingExtDialog = false },
		)
	}
}

@Composable
private fun ConnectedDevicesDialog(
	devices: List<SyncedDevice>,
	isLoading: Boolean,
	onRemove: (String) -> Unit,
	onDismiss: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	AlertDialog(
		onDismissRequest = onDismiss,
		shape = RoundedCornerShape(28.dp),
		containerColor = colors.surfaceContainerHigh,
		icon = {
			Box(
				modifier = Modifier
					.size(44.dp)
					.clip(CircleShape)
					.background(colors.primaryContainer),
				contentAlignment = Alignment.Center,
			) {
				Icon(
					painter = painterResource(R.drawable.ic_devices_fold),
					contentDescription = null,
					tint = colors.onPrimaryContainer,
					modifier = Modifier.size(22.dp),
				)
			}
		},
		title = {
			Text(
				text = stringResource(R.string.sync_connected_devices),
				style = MaterialTheme.typography.headlineSmall,
			)
		},
		text = {
			when {
				isLoading -> Box(
					modifier = Modifier
						.fillMaxWidth()
						.padding(vertical = 28.dp),
					contentAlignment = Alignment.Center,
				) {
					LoadingIndicator()
				}

				devices.isEmpty() -> Surface(
					shape = RoundedCornerShape(20.dp),
					color = colors.surfaceContainer,
					modifier = Modifier.fillMaxWidth(),
				) {
					Text(
						text = stringResource(R.string.sync_no_devices),
						style = MaterialTheme.typography.bodyMedium,
						color = colors.onSurfaceVariant,
						modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
					)
				}

				else -> LazyColumn(
					modifier = Modifier
						.fillMaxWidth()
						.heightIn(max = 360.dp),
					verticalArrangement = Arrangement.spacedBy(2.dp),
				) {
					items(devices.size, key = { devices[it].fileId }) { index ->
						val device = devices[index]
						val isFirst = index == 0
						val isLast = index == devices.lastIndex
						val itemShape = RoundedCornerShape(
							topStart = if (isFirst) 20.dp else 4.dp,
							topEnd = if (isFirst) 20.dp else 4.dp,
							bottomStart = if (isLast) 20.dp else 4.dp,
							bottomEnd = if (isLast) 20.dp else 4.dp,
						)
						Surface(
							shape = itemShape,
							color = if (device.isCurrentDevice) colors.surfaceContainerHighest else colors.surfaceContainer,
							modifier = Modifier.fillMaxWidth(),
						) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 14.dp, vertical = 12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Box(
									modifier = Modifier
										.size(36.dp)
										.clip(CircleShape)
										.background(
											if (device.isCurrentDevice) colors.primaryContainer else colors.secondaryContainer,
										),
									contentAlignment = Alignment.Center,
								) {
									Icon(
										painter = painterResource(R.drawable.ic_devices_fold),
										contentDescription = null,
										tint = if (device.isCurrentDevice) colors.onPrimaryContainer else colors.onSecondaryContainer,
										modifier = Modifier.size(18.dp),
									)
								}
								Spacer(Modifier.width(12.dp))
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = device.deviceName,
										style = MaterialTheme.typography.titleSmall,
										color = colors.onSurface,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									Spacer(Modifier.height(2.dp))
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(6.dp),
									) {
										if (device.isCurrentDevice) {
											Surface(
												shape = CircleShape,
												color = colors.primaryContainer,
											) {
												Text(
													text = stringResource(R.string.sync_this_device),
													style = MaterialTheme.typography.labelSmall,
													color = colors.onPrimaryContainer,
													modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
												)
											}
										}
										if (device.modifiedAt > 0L) {
											Text(
												text = DateUtils.getRelativeTimeSpanString(device.modifiedAt).toString(),
												style = MaterialTheme.typography.bodySmall,
												color = colors.onSurfaceVariant,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
											)
										}
									}
								}
								if (!device.isCurrentDevice) {
									Spacer(Modifier.width(8.dp))
									IconButton(onClick = { onRemove(device.fileId) }) {
										Icon(
											painter = painterResource(R.drawable.ic_delete),
											contentDescription = stringResource(R.string.sync_remove_device),
											tint = colors.error,
											modifier = Modifier.size(20.dp),
										)
									}
								}
							}
						}
					}
				}
			}
		},
		confirmButton = {
			FilledTonalButton(
				onClick = onDismiss,
				shape = CircleShape,
			) {
				Text(stringResource(android.R.string.ok))
			}
		},
	)
}

@Composable
private fun MissingExtensionsDialog(
	extensions: List<RInstalledExtension>,
	installingPackages: Set<String>,
	isInstallingAll: Boolean,
	onInstallOne: (RInstalledExtension) -> Unit,
	onInstallAll: () -> Unit,
	onDismiss: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	AlertDialog(
		onDismissRequest = onDismiss,
		shape = RoundedCornerShape(28.dp),
		containerColor = colors.surfaceContainerHigh,
		icon = {
			Box(
				modifier = Modifier
					.size(44.dp)
					.clip(CircleShape)
					.background(colors.primaryContainer),
				contentAlignment = Alignment.Center,
			) {
				Icon(
					painter = painterResource(R.drawable.ic_download),
					contentDescription = null,
					tint = colors.onPrimaryContainer,
					modifier = Modifier.size(22.dp),
				)
			}
		},
		title = {
			Text(
				text = stringResource(R.string.sync_missing_extensions),
				style = MaterialTheme.typography.headlineSmall,
			)
		},
		text = {
			if (extensions.isEmpty()) {
				Surface(
					shape = RoundedCornerShape(20.dp),
					color = colors.surfaceContainer,
					modifier = Modifier.fillMaxWidth(),
				) {
					Text(
						text = stringResource(R.string.sync_up_to_date),
						style = MaterialTheme.typography.bodyMedium,
						color = colors.onSurfaceVariant,
						modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
					)
				}
			} else {
				LazyColumn(
					modifier = Modifier
						.fillMaxWidth()
						.heightIn(max = 360.dp),
					verticalArrangement = Arrangement.spacedBy(2.dp),
				) {
					items(extensions.size, key = { extensions[it].pkgName }) { index ->
						val ext = extensions[index]
						val isInstalling = ext.pkgName in installingPackages
						val isFirst = index == 0
						val isLast = index == extensions.lastIndex
						val itemShape = RoundedCornerShape(
							topStart = if (isFirst) 20.dp else 4.dp,
							topEnd = if (isFirst) 20.dp else 4.dp,
							bottomStart = if (isLast) 20.dp else 4.dp,
							bottomEnd = if (isLast) 20.dp else 4.dp,
						)
						Surface(
							shape = itemShape,
							color = colors.surfaceContainer,
							modifier = Modifier.fillMaxWidth(),
						) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 14.dp, vertical = 10.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = ext.name.ifBlank { ext.pkgName },
										style = MaterialTheme.typography.titleSmall,
										color = colors.onSurface,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									val sub = listOfNotNull(
										ext.lang.takeIf { it.isNotBlank() }?.uppercase(),
										ext.pkgName,
									).joinToString(" · ")
									Text(
										text = sub,
										style = MaterialTheme.typography.bodySmall,
										color = colors.onSurfaceVariant,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
								}
								Spacer(Modifier.width(8.dp))
								if (isInstalling) {
									LoadingIndicator(modifier = Modifier.size(28.dp))
								} else {
									FilledTonalButton(
										onClick = { onInstallOne(ext) },
										enabled = !isInstallingAll,
										shape = CircleShape,
										contentPadding = ButtonDefaults.TextButtonContentPadding,
									) {
										Text(stringResource(R.string.sync_install_extension))
									}
								}
							}
						}
					}
				}
			}
		},
		dismissButton = {
			TextButton(onClick = onDismiss) {
				Text(stringResource(android.R.string.cancel))
			}
		},
		confirmButton = {
			if (extensions.isNotEmpty()) {
				FilledTonalButton(
					onClick = onInstallAll,
					enabled = !isInstallingAll,
					shape = CircleShape,
				) {
					Text(
						stringResource(
							if (isInstallingAll) R.string.sync_installing else R.string.sync_install_all,
						),
					)
				}
			}
		},
	)
}

@Composable
private fun AccountRow(
	name: String?,
	email: String?,
	photoUrl: String?,
	emailHidden: Boolean,
	imageLoader: ImageLoader,
	shape: androidx.compose.ui.graphics.Shape,
	onToggleHidden: (Boolean) -> Unit,
) {
	Surface(
		modifier = Modifier.fillMaxWidth(),
		shape = shape,
		color = MaterialTheme.colorScheme.surfaceContainer,
		contentColor = MaterialTheme.colorScheme.onSurface,
	) {
		Row(
			modifier = Modifier
				.heightIn(min = 72.dp)
				.padding(horizontal = 12.dp, vertical = 10.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			AccountAvatar(photoUrl = photoUrl, imageLoader = imageLoader)
			Spacer(Modifier.width(14.dp))
			Column(modifier = Modifier.weight(1f)) {
				Text(
					text = name ?: stringResource(R.string.sync_account),
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
					modifier = if (emailHidden) Modifier.blur(7.dp) else Modifier,
				)
				if (!email.isNullOrBlank()) {
					Text(
						text = email,
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
						modifier = if (emailHidden) Modifier.blur(7.dp) else Modifier,
					)
				}
			}
			Spacer(Modifier.width(8.dp))
			IconButton(onClick = { onToggleHidden(!emailHidden) }) {
				Icon(
					painter = painterResource(
						if (emailHidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
					),
					contentDescription = stringResource(
						if (emailHidden) R.string.sync_show_email else R.string.sync_hide_email,
					),
				)
			}
		}
	}
}

@Composable
private fun AccountAvatar(photoUrl: String?, imageLoader: ImageLoader) {
	Box(
		modifier = Modifier
			.size(44.dp)
			.clip(CircleShape)
			.background(MaterialTheme.colorScheme.surfaceContainerHighest),
		contentAlignment = Alignment.Center,
	) {
		if (photoUrl.isNullOrBlank()) {
			Icon(
				painter = painterResource(R.drawable.ic_account_circle),
				contentDescription = null,
				tint = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.size(30.dp),
			)
		} else {
			AsyncImage(
				model = photoUrl,
				imageLoader = imageLoader,
				contentDescription = null,
				contentScale = ContentScale.Crop,
				modifier = Modifier.fillMaxSize(),
			)
		}
	}
}

private fun SyncContent.titleRes(): Int = when (this) {
	SyncContent.FAVOURITES -> R.string.sync_content_favourites
	SyncContent.HISTORY -> R.string.sync_content_history
	SyncContent.BOOKMARKS -> R.string.sync_content_bookmarks
	SyncContent.FEED -> R.string.sync_content_feed
	SyncContent.TRACKING -> R.string.sync_content_tracking
	SyncContent.STATS -> R.string.sync_content_stats
	SyncContent.SETTINGS -> R.string.sync_content_settings
	SyncContent.CUSTOM_COVERS -> R.string.sync_content_covers
}
