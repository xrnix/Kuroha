package app.kuroha.settings.sources.catalog.stores

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.dialog.DialogCornerAction
import app.kuroha.core.ui.dialog.ExpressiveDialogCard
import app.kuroha.core.ui.dialog.showComposeDialog
import app.kuroha.core.ui.dialog.showConfirmDialog
import app.kuroha.core.util.ext.copyToClipboard
import app.kuroha.settings.sources.catalog.ExtensionStoreKind
import app.kuroha.settings.sources.catalog.ExtensionStoreState
import app.kuroha.settings.sources.catalog.StoreHealth
import app.kuroha.settings.sources.catalog.extensionStoreDisplayLabels
import app.kuroha.settings.sources.catalog.extensionStoreKind

@AndroidEntryPoint
class ExtensionStoresActivity : BaseComposeActivity() {

	private val viewModel by viewModels<ExtensionStoresViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setComposeContent {
			ExtensionStoresScreen(
				viewModel = viewModel,
				onBack = { finish() },
				onRefresh = { lifecycleScope.launch { viewModel.retry() } },
				onAdd = { showStoreDialog(null) },
				onEdit = { showStoreDialog(it) },
				onCopy = { copyToClipboard(getString(R.string.store_index_url), it.store.indexUrl) },
				onOpenLink = { url ->
					if (!router.openExternalBrowser(url)) {
						Toast.makeText(this, R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
					}
				},
				onRemove = ::confirmRemove,
			)
		}
		if (savedInstanceState == null) handleAddStoreIntent(intent)
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		handleAddStoreIntent(intent)
	}

	private fun showStoreDialog(existing: ExtensionStoreState?, initialUrl: String? = null) {
		showComposeDialog(this) { dismiss ->
			var url by remember { mutableStateOf(initialUrl ?: existing?.store?.indexUrl.orEmpty()) }
			var error by remember { mutableStateOf<String?>(null) }
			var isBusy by remember { mutableStateOf(false) }
			val submit: () -> Unit = {
				val value = url.trim()
				if (!value.startsWith("https://")) {
					error = getString(R.string.invalid_url)
				} else if (existing == null && viewModel.containsStoreUrl(value)) {
					error = getString(R.string.store_already_added)
				} else if (!isBusy) {
					isBusy = true
					lifecycleScope.launch {
						val result = if (existing == null) {
							viewModel.addStore(value)
						} else {
							viewModel.editStore(existing.store.id, value)
						}
						result.fold(
							onSuccess = { dismiss() },
							onFailure = {
								error = it.message ?: getString(R.string.extensions_repo_load_error)
								isBusy = false
							},
						)
					}
				}
			}
			ExpressiveDialogCard(
				icon = painterResource(R.drawable.ic_storefront),
				title = stringResource(if (existing == null) R.string.add_store else R.string.edit_store),
				message = stringResource(R.string.add_repo_message),
				cornerAction = DialogCornerAction(
					icon = painterResource(R.drawable.ic_check),
					label = stringResource(android.R.string.ok),
					enabled = !isBusy,
					onClick = submit,
				),
			) {
				OutlinedTextField(
					value = url,
					onValueChange = {
						url = it
						error = null
					},
					placeholder = {
						Text(
							text = stringResource(R.string.add_repo_hint),
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier.padding(start = 2.dp),
						)
					},
					isError = error != null,
					supportingText = error?.let { { Text(it) } },
					singleLine = true,
					keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
					keyboardActions = KeyboardActions(onDone = { submit() }),
					shape = RoundedCornerShape(16.dp),
					modifier = Modifier.fillMaxWidth(),
				)
			}
		}
	}

	private fun handleAddStoreIntent(intent: Intent?) {
		val data = intent?.data ?: return
		val isAddStore = when {
			data.scheme == "mihon" && data.host == "extension-store" -> true
			data.host == "add-repo" && data.scheme in setOf("kotatsu", "tachiyomi") -> true
			else -> false
		}
		if (!isAddStore) return
		val url = data.getQueryParameter("url")?.trim().orEmpty()
		if (!url.startsWith("https://")) {
			Toast.makeText(this, R.string.invalid_url, Toast.LENGTH_SHORT).show()
			return
		}
		if (viewModel.containsStoreUrl(url)) {
			Toast.makeText(this, R.string.store_already_added, Toast.LENGTH_LONG).show()
			return
		}
		showStoreDialog(existing = null, initialUrl = url)
	}

	private fun confirmRemove(item: ExtensionStoreState) {
		showConfirmDialog(
			context = this,
			icon = R.drawable.ic_delete,
			title = getString(R.string.remove_store),
			message = getString(R.string.remove_store_warning),
			confirmLabel = getString(R.string.remove),
			destructive = true,
		) {
			viewModel.removeStore(item.store.id)
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExtensionStoresScreen(
	viewModel: ExtensionStoresViewModel,
	onBack: () -> Unit,
	onRefresh: () -> Unit,
	onAdd: () -> Unit,
	onEdit: (ExtensionStoreState) -> Unit,
	onCopy: (ExtensionStoreState) -> Unit,
	onOpenLink: (String) -> Unit,
	onRemove: (ExtensionStoreState) -> Unit,
) {
	val stores by viewModel.stores.collectAsState()
	val labels = remember(stores) { extensionStoreDisplayLabels(stores.map { it.store }) }

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text(text = stringResource(R.string.extension_stores)) },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(
							painter = painterResource(R.drawable.ic_arrow_back),
							contentDescription = null,
						)
					}
				},
				actions = {
					IconButton(onClick = onRefresh) {
						Icon(
							painter = painterResource(R.drawable.ic_sync),
							contentDescription = stringResource(R.string.retry),
						)
					}
				},
			)
		},
		floatingActionButton = {
			FloatingActionButton(onClick = onAdd) {
				Icon(
					painter = painterResource(R.drawable.ic_add),
					contentDescription = stringResource(R.string.add_store),
				)
			}
		},
	) { padding ->
		LazyColumn(
			contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
			modifier = Modifier
				.fillMaxSize()
				.padding(padding),
		) {
			itemsIndexed(stores, key = { _, item -> item.store.id }) { index, item ->
				val name = labels[item.store.id] ?: item.store.displayName
				val title = if (item.catalog.isEmpty()) name else "$name (${item.catalog.size})"
				val kind = item.catalog.extensionStoreKind()
				val statusColor = when (item.health) {
					StoreHealth.AVAILABLE -> colorResource(R.color.common_green)
					StoreHealth.UNAVAILABLE -> MaterialTheme.colorScheme.error
					StoreHealth.CHECKING -> MaterialTheme.colorScheme.onSurfaceVariant
				}

				Surface(
					shape = RoundedCornerShape(18.dp),
					color = MaterialTheme.colorScheme.surfaceContainerLow,
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(
						modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
					) {
						Row(verticalAlignment = Alignment.CenterVertically) {
							Box(
								modifier = Modifier
									.size(10.dp)
									.clip(CircleShape)
									.background(statusColor),
							)
							Spacer(modifier = Modifier.width(10.dp))
							Text(
								text = title,
								style = MaterialTheme.typography.bodyLarge,
								fontWeight = FontWeight.Medium,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f),
							)
							if (stores.size > 1) {
								IconButton(
									onClick = { viewModel.moveStore(index, index - 1) },
									enabled = index > 0,
									modifier = Modifier.size(34.dp),
								) {
									Icon(
										painter = painterResource(R.drawable.ic_arrow_up),
										contentDescription = null,
										modifier = Modifier.size(18.dp),
									)
								}
								IconButton(
									onClick = { viewModel.moveStore(index, index + 1) },
									enabled = index < stores.lastIndex,
									modifier = Modifier.size(34.dp),
								) {
									Icon(
										painter = painterResource(R.drawable.ic_expand_more),
										contentDescription = null,
										modifier = Modifier.size(18.dp),
									)
								}
							}
						}

						Row(
							verticalAlignment = Alignment.CenterVertically,
							modifier = Modifier.padding(start = 20.dp, top = 4.dp),
						) {
							if (kind != null) {
								Text(
									text = stringResource(
										when (kind) {
											ExtensionStoreKind.MANGA -> R.string.store_kind_manga
											ExtensionStoreKind.NOVEL -> R.string.store_kind_novel
											ExtensionStoreKind.MIXED -> R.string.store_kind_mixed
										},
									),
									style = MaterialTheme.typography.labelSmall,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
									modifier = Modifier.padding(end = 8.dp),
								)
							}
							IconButton(onClick = { onCopy(item) }, modifier = Modifier.size(36.dp)) {
								Icon(
									painter = painterResource(R.drawable.ic_content_copy),
									contentDescription = stringResource(R.string.copy_store_url),
									tint = MaterialTheme.colorScheme.onSurfaceVariant,
									modifier = Modifier.size(18.dp),
								)
							}
							IconButton(onClick = { onEdit(item) }, modifier = Modifier.size(36.dp)) {
								Icon(
									painter = painterResource(R.drawable.ic_edit),
									contentDescription = stringResource(R.string.edit_store),
									tint = MaterialTheme.colorScheme.onSurfaceVariant,
									modifier = Modifier.size(18.dp),
								)
							}
							if (item.health == StoreHealth.UNAVAILABLE) {
								IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
									Icon(
										painter = painterResource(R.drawable.ic_sync),
										contentDescription = stringResource(R.string.retry),
										tint = MaterialTheme.colorScheme.onSurfaceVariant,
										modifier = Modifier.size(18.dp),
									)
								}
							}
							if (!item.store.website.isNullOrBlank()) {
								IconButton(
									onClick = { item.store.website?.let(onOpenLink) },
									modifier = Modifier.size(36.dp),
								) {
									Icon(
										painter = painterResource(R.drawable.ic_language),
										contentDescription = stringResource(R.string.website),
										tint = MaterialTheme.colorScheme.onSurfaceVariant,
										modifier = Modifier.size(18.dp),
									)
								}
							}
							if (!item.store.discord.isNullOrBlank()) {
								IconButton(
									onClick = { item.store.discord?.let(onOpenLink) },
									modifier = Modifier.size(36.dp),
								) {
									Icon(
										painter = painterResource(R.drawable.ic_discord),
										contentDescription = stringResource(R.string.discord),
										tint = MaterialTheme.colorScheme.onSurfaceVariant,
										modifier = Modifier.size(18.dp),
									)
								}
							}
							IconButton(onClick = { onRemove(item) }, modifier = Modifier.size(36.dp)) {
								Icon(
									painter = painterResource(R.drawable.ic_delete),
									contentDescription = stringResource(R.string.remove_store),
									tint = MaterialTheme.colorScheme.onSurfaceVariant,
									modifier = Modifier.size(18.dp),
								)
							}
						}
					}
				}
			}

			item(key = "supported_kinds_note") {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 8.dp, vertical = 8.dp),
					verticalAlignment = Alignment.Top,
				) {
					Icon(
						painter = painterResource(R.drawable.ic_info_outline),
						contentDescription = null,
						tint = MaterialTheme.colorScheme.onSurfaceVariant,
						modifier = Modifier
							.padding(top = 1.dp)
							.size(18.dp),
					)
					Spacer(modifier = Modifier.width(12.dp))
					Text(
						text = stringResource(R.string.stores_supported_kinds_note),
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
			}
		}
	}
}
