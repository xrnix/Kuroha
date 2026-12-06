package app.kuroha.explore.ui.preset

import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import app.kuroha.R
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.explore.data.SourcePreset

@AndroidEntryPoint
class SourcePresetListActivity : BaseComposeActivity() {

	private val viewModel by viewModels<SourcePresetListViewModel>()
	private var activePresetId by mutableLongStateOf(0L)
	private var snackbarMessage by mutableStateOf<String?>(null)

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		activePresetId = viewModel.activePresetId
		viewModel.onError.observeEvent(this) { e ->
			snackbarMessage = e.getDisplayMessage(resources)
		}
		viewModel.onPresetDeleted.observeEvent(this) {
			activePresetId = viewModel.activePresetId
			snackbarMessage = getString(R.string.preset_deleted)
		}
		setComposeContent {
			SourcePresetListScreen()
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun SourcePresetListScreen() {
		val presets by viewModel.presets.collectAsState()
		val colors = MaterialTheme.colorScheme
		val snackbarHostState = remember { SnackbarHostState() }
		val scope = rememberCoroutineScope()
		var presetToDelete by remember { mutableStateOf<SourcePreset?>(null) }

		LaunchedEffect(snackbarMessage) {
			val msg = snackbarMessage ?: return@LaunchedEffect
			snackbarHostState.showSnackbar(msg)
			snackbarMessage = null
		}

		Scaffold(
			topBar = {
				TopAppBar(
					title = { Text(stringResource(R.string.source_presets)) },
					navigationIcon = {
						IconButton(onClick = { finishAfterTransition() }) {
							Icon(
								painter = painterResource(R.drawable.ic_arrow_back),
								contentDescription = null,
							)
						}
					},
				)
			},
			snackbarHost = { SnackbarHost(snackbarHostState) },
			floatingActionButton = {
				FloatingActionButton(
					onClick = { startActivity(SourcePresetEditActivity.newIntent(this)) },
				) {
					Icon(
						painter = painterResource(R.drawable.ic_add),
						contentDescription = stringResource(R.string.create),
					)
				}
			},
		) { padding ->
			LazyColumn(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding),
				contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				items(presets, key = { it.id }) { preset ->
					val isActive = preset.id == activePresetId
					val count = remember(preset) { viewModel.countSourcesForPreset(preset) }
					Surface(
						color = if (isActive) colors.primaryContainer else colors.surfaceContainerLow,
						shape = RoundedCornerShape(18.dp),
						modifier = Modifier
							.fillMaxWidth()
							.clickable {
								val newId = if (isActive) 0L else preset.id
								viewModel.setActivePreset(newId)
								activePresetId = newId
								val msgRes = if (newId != 0L) R.string.preset_activated else R.string.preset_deactivated
								scope.launch { snackbarHostState.showSnackbar(getString(msgRes)) }
							},
					) {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = preset.title,
									style = MaterialTheme.typography.titleMedium,
									fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
									color = if (isActive) colors.onPrimaryContainer else colors.onSurface,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
								Text(
									text = pluralStringResource(R.plurals.items, count, count),
									style = MaterialTheme.typography.bodySmall,
									color = if (isActive) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant,
								)
							}
							IconButton(
								onClick = { startActivity(SourcePresetEditActivity.newIntent(this@SourcePresetListActivity, preset.id)) },
							) {
								Icon(
									painter = painterResource(R.drawable.ic_edit),
									contentDescription = stringResource(R.string.edit),
								)
							}
							IconButton(onClick = { presetToDelete = preset }) {
								Icon(
									painter = painterResource(R.drawable.ic_delete),
									contentDescription = stringResource(R.string.remove),
								)
							}
						}
					}
				}
			}
		}

		presetToDelete?.let { target ->
			AlertDialog(
				onDismissRequest = { presetToDelete = null },
				title = { Text(target.title) },
				confirmButton = {
					TextButton(
						onClick = {
							viewModel.deletePreset(target.id)
							presetToDelete = null
						},
					) {
						Text(stringResource(R.string.remove))
					}
				},
				dismissButton = {
					TextButton(onClick = { presetToDelete = null }) {
						Text(stringResource(android.R.string.cancel))
					}
				},
			)
		}
	}
}
