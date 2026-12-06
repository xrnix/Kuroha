package app.kuroha.download.ui.list

import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.dialog.showConfirmDialog
import app.kuroha.core.ui.util.ReversibleActionObserver
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.download.ui.worker.DownloadWorker
import javax.inject.Inject

@AndroidEntryPoint
class DownloadsActivity : BaseComposeActivity() {

	@Inject
	lateinit var coil: ImageLoader

	@Inject
	lateinit var scheduler: DownloadWorker.Scheduler

	private val viewModel by viewModels<DownloadsViewModel>()
	private var selectedIds by mutableStateOf(emptySet<Long>())

	@OptIn(ExperimentalMaterial3Api::class)
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.onActionDone.observeEvent(this, ReversibleActionObserver(window.decorView))

		setComposeContent {
			val items by viewModel.filteredUiItems.collectAsState()
			val summary by viewModel.summary.collectAsState()
			val selectedFilter by viewModel.selectedFilter.collectAsState()
			val filterCounts by viewModel.filterCounts.collectAsState()
			val allDownloads by viewModel.allDownloads.collectAsState()
			val hasActive by viewModel.hasActiveWorks.collectAsState()
			val hasPaused by viewModel.hasPausedWorks.collectAsState()
			val hasCancellable by viewModel.hasCancellableWorks.collectAsState()
			var menuExpanded by remember { mutableStateOf(false) }

			Scaffold(
				topBar = {
					TopAppBar(
						title = { Text(stringResource(R.string.downloads)) },
						navigationIcon = {
							IconButton(onClick = { finishAfterTransition() }) {
								Icon(
									painter = painterResource(R.drawable.ic_arrow_back),
									contentDescription = null,
								)
							}
						},
						actions = {
							if (hasActive) {
								IconButton(onClick = viewModel::pauseAll) {
									Icon(
										painter = painterResource(R.drawable.ic_pause),
										contentDescription = stringResource(R.string.pause),
									)
								}
							} else if (hasPaused) {
								IconButton(onClick = viewModel::resumeAll) {
									Icon(
										painter = painterResource(R.drawable.ic_play),
										contentDescription = stringResource(R.string.resume),
									)
								}
							}
							Box {
								IconButton(onClick = { menuExpanded = true }) {
									Icon(
										painter = painterResource(R.drawable.ic_more_horiz),
										contentDescription = stringResource(R.string.more),
									)
								}
								DropdownMenu(
									expanded = menuExpanded,
									onDismissRequest = { menuExpanded = false },
								) {
									if (hasCancellable) {
										DropdownMenuItem(
											text = { Text(stringResource(R.string.cancel_all)) },
											onClick = {
												menuExpanded = false
												confirmCancelAll()
											},
										)
									}
									DropdownMenuItem(
										text = { Text(stringResource(R.string.settings)) },
										onClick = {
											menuExpanded = false
											router.openDownloadsSetting()
										},
									)
								}
							}
						},
					)
				},
			) { padding ->
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					DownloadsScreen(
						items = items,
						summary = summary,
						selectedFilter = selectedFilter,
						filterCounts = filterCounts,
						selectedIds = selectedIds,
						coil = coil,
						bottomInset = 0.dp,
						onSelectFilter = viewModel::setFilter,
						onItemClick = { item ->
							val id = item.id.mostSignificantBits
							if (selectedIds.isNotEmpty()) {
								selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
							} else {
								router.openDetails(item.manga ?: return@DownloadsScreen)
							}
						},
						onItemLongClick = { item ->
							val id = item.id.mostSignificantBits
							selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
						},
						onExpandClick = viewModel::expandCollapse,
						onPauseClick = { scheduler.pause(it.id) },
						onResumeClick = { scheduler.resume(it.id) },
						onRetryClick = { viewModel.retry(it.id) },
						onCancelClick = { viewModel.cancel(it.id) },
						onTogglePriority = viewModel::togglePriority,
						onPauseAll = viewModel::pauseAll,
						onResumeAll = viewModel::resumeAll,
						onRetryAllFailed = viewModel::retryAllFailed,
						onCancelAll = ::confirmCancelAll,
						onBatchPause = {
							viewModel.pause(selectedIds)
							selectedIds = emptySet()
						},
						onBatchResume = {
							viewModel.resume(selectedIds)
							selectedIds = emptySet()
						},
						onBatchPrioritize = {
							viewModel.setPriority(selectedIds, isHigh = true)
							selectedIds = emptySet()
						},
						onBatchCancel = {
							viewModel.cancel(selectedIds)
							selectedIds = emptySet()
						},
						onBatchRemove = {
							viewModel.remove(selectedIds)
							selectedIds = emptySet()
						},
						onSelectAll = {
							selectedIds = viewModel.allIds()
						},
						onClearSelection = {
							selectedIds = emptySet()
						},
						onOpenDownloadSettings = {
							router.openDownloadsSetting()
						},
						allDownloads = allDownloads.orEmpty(),
					)
				}
			}
		}
	}

	private fun confirmCancelAll() {
		showConfirmDialog(
			context = this,
			icon = R.drawable.ic_cancel_multiple,
			title = getString(R.string.cancel_all),
			message = getString(R.string.cancel_all_downloads_confirm),
			confirmLabel = getString(R.string.confirm),
			destructive = true,
		) { viewModel.cancelAll() }
	}
}
