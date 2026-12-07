package app.kuroha.details.ui.pager.chapters

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.collection.MutableLongSet
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.LocalMangaSource
import app.kuroha.core.nav.ReaderIntent
import app.kuroha.core.nav.dismissParentDialog
import app.kuroha.core.nav.router
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.core.util.ext.findParentCallback
import app.kuroha.details.ui.model.ChapterListItem
import app.kuroha.details.ui.pager.ChaptersPagesViewModel
import app.kuroha.details.ui.withVolumeHeaders
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.local.ui.LocalChaptersRemoveService
import app.kuroha.reader.ui.ReaderNavigationCallback
import app.kuroha.reader.ui.ReaderState

@AndroidEntryPoint
class ChaptersFragment : Fragment() {

	private val viewModel by ChaptersPagesViewModel.ActivityVMLazy(this)

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					ChaptersScreen(
						viewModel = viewModel,
						onOpenChapter = ::openChapter,
						onDownloadSelected = { ids ->
							if (ids.isNotEmpty()) {
								router.askForDownloadOverMeteredNetwork { allowMetered ->
									viewModel.download(ids, allowMetered)
								}
							}
						},
						onDeleteSelected = ::deleteSelectedChapters,
					)
				}
			}
		}
	}

	private fun openChapter(item: ChapterListItem) {
		val listener = findParentCallback(ReaderNavigationCallback::class.java)
		if (listener != null && listener.onChapterSelected(item.chapter)) {
			dismissParentDialog()
		} else {
			router.openReader(
				ReaderIntent.Builder(requireContext())
					.manga(viewModel.getMangaOrNull() ?: return)
					.state(ReaderState(item.chapter.id, 0, 0))
					.build(),
			)
		}
	}

	private fun deleteSelectedChapters(ids: Set<Long>) {
		val manga = viewModel.getMangaOrNull() ?: return
		if (ids.isEmpty()) return
		if (ids.size == manga.chapters?.size) {
			viewModel.deleteLocal()
		} else {
			LocalChaptersRemoveService.start(requireContext(), manga, ids)
			Toast.makeText(requireContext(), R.string.chapters_will_removed_background, Toast.LENGTH_SHORT).show()
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChaptersScreen(
	viewModel: ChaptersPagesViewModel,
	onOpenChapter: (ChapterListItem) -> Unit,
	onDownloadSelected: (Set<Long>) -> Unit,
	onDeleteSelected: (Set<Long>) -> Unit,
) {
	val context = LocalContext.current
	val rawChapters by viewModel.chapters.collectAsState()
	val isGrid by viewModel.isChaptersInGridView.collectAsState()
	val quickFilter by viewModel.quickFilter.collectAsState(initial = emptyList())
	val isLoading by viewModel.isLoading.collectAsState()
	val emptyReason by viewModel.emptyReason.collectAsState()

	val listModels = remember(rawChapters) { rawChapters.withVolumeHeaders(context) }
	var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
	var scrolledToCurrent by remember { mutableStateOf(false) }
	val listState = rememberLazyListState()

	LaunchedEffect(listModels) {
		if (!scrolledToCurrent && listModels.isNotEmpty()) {
			val idx = listModels.indexOfFirst { it is ChapterListItem && it.isCurrent } - 1
			if (idx > 0) {
				listState.scrollToItem(idx)
			}
			scrolledToCurrent = true
		}
	}

	Column(
		modifier = Modifier
			.fillMaxSize()
			.navigationBarsPadding(),
	) {
		if (selectedIds.isNotEmpty()) {
			val selectedItems = remember(rawChapters, selectedIds) {
				rawChapters.filter { it.chapter.id in selectedIds }
			}
			val canSave = selectedItems.isNotEmpty() && selectedItems.none {
				it.isDownloaded || it.chapter.source == LocalMangaSource
			}
			val canDelete = selectedItems.isNotEmpty() && selectedItems.all {
				it.isDownloaded || it.chapter.source == LocalMangaSource
			}
			Surface(
				color = MaterialTheme.colorScheme.secondaryContainer,
				modifier = Modifier.fillMaxWidth(),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					IconButton(onClick = { selectedIds = emptySet() }) {
						Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.close))
					}
					Text(
						text = selectedIds.size.toString(),
						style = MaterialTheme.typography.titleMedium,
						modifier = Modifier.weight(1f),
					)
					IconButton(onClick = {
						val longSet = MutableLongSet(selectedIds.size)
						selectedIds.forEach { longSet.add(it) }
						viewModel.markChaptersAsRead(longSet)
						selectedIds = emptySet()
					}) {
						Icon(painterResource(R.drawable.ic_check), contentDescription = stringResource(R.string.mark_as_read))
					}
					if (canSave) {
						IconButton(onClick = {
							onDownloadSelected(selectedIds)
							selectedIds = emptySet()
						}) {
							Icon(painterResource(R.drawable.ic_download), contentDescription = stringResource(R.string.save))
						}
					}
					if (canDelete) {
						IconButton(onClick = {
							onDeleteSelected(selectedIds)
							selectedIds = emptySet()
						}) {
							Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.remove))
						}
					}
				}
			}
		}

		if (quickFilter.isNotEmpty()) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.horizontalScroll(rememberScrollState())
					.padding(horizontal = 16.dp, vertical = 6.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
			) {
				quickFilter.forEach { chip ->
					val branch = chip.data as? ListFilterOption.Branch
					val colors = MaterialTheme.colorScheme
					FilterChip(
						selected = chip.isChecked,
						onClick = {
							if (branch != null) {
								viewModel.setSelectedBranch(branch.titleText)
							}
						},
						label = { Text(text = chip.title?.toString().orEmpty()) },
						shape = RoundedCornerShape(50),
						colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
							containerColor = colors.surfaceContainer,
							labelColor = colors.onSurfaceVariant,
							selectedContainerColor = colors.primary,
							selectedLabelColor = colors.onPrimary,
						),
						border = null,
					)
				}
			}
		}

		if (isLoading) {
			LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
		}

		val reason = emptyReason
		if (reason != null && listModels.isEmpty()) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.padding(24.dp),
				contentAlignment = Alignment.Center,
			) {
				Text(
					text = stringResource(reason.msgResId),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					textAlign = TextAlign.Center,
				)
			}
		} else if (isGrid) {
			LazyVerticalGrid(
				columns = GridCells.Adaptive(minSize = 140.dp),
				contentPadding = PaddingValues(12.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
				modifier = Modifier.fillMaxSize(),
			) {
				items(
					items = listModels,
					key = { item ->
						when (item) {
							is ChapterListItem -> "ch_${item.chapter.id}"
							is ListHeader -> "hdr_${item.hashCode()}"
							else -> item.hashCode()
						}
					},
					span = { item ->
						if (item is ChapterListItem) GridItemSpan(1) else GridItemSpan(maxLineSpan)
					},
				) { item ->
					when (item) {
						is ListHeader -> {
							Text(
								text = item.getText(context)?.toString().orEmpty(),
								style = MaterialTheme.typography.titleSmall,
								fontWeight = FontWeight.SemiBold,
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
							)
						}

						is ChapterListItem -> {
							val isSelected = item.chapter.id in selectedIds
							ChapterRowCard(
								item = item,
								isSelected = isSelected,
								onClick = {
									if (selectedIds.isNotEmpty()) {
										selectedIds = if (isSelected) selectedIds - item.chapter.id else selectedIds + item.chapter.id
									} else {
										onOpenChapter(item)
									}
								},
								onLongClick = {
									selectedIds = if (isSelected) selectedIds - item.chapter.id else selectedIds + item.chapter.id
								},
							)
						}
					}
				}
			}
		} else {
			LazyColumn(
				state = listState,
				contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
				modifier = Modifier.fillMaxSize(),
			) {
				items(
					items = listModels,
					key = { item ->
						when (item) {
							is ChapterListItem -> "ch_${item.chapter.id}"
							is ListHeader -> "hdr_${item.hashCode()}"
							else -> item.hashCode()
						}
					},
				) { item ->
					when (item) {
						is ListHeader -> {
							Text(
								text = item.getText(context)?.toString().orEmpty(),
								style = MaterialTheme.typography.titleSmall,
								fontWeight = FontWeight.SemiBold,
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
							)
						}

						is ChapterListItem -> {
							val isSelected = item.chapter.id in selectedIds
							ChapterRowCard(
								item = item,
								isSelected = isSelected,
								onClick = {
									if (selectedIds.isNotEmpty()) {
										selectedIds = if (isSelected) selectedIds - item.chapter.id else selectedIds + item.chapter.id
									} else {
										onOpenChapter(item)
									}
								},
								onLongClick = {
									selectedIds = if (isSelected) selectedIds - item.chapter.id else selectedIds + item.chapter.id
								},
							)
						}
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChapterRowCard(
	item: ChapterListItem,
	isSelected: Boolean,
	onClick: () -> Unit,
	onLongClick: () -> Unit,
) {
	val context = LocalContext.current
	val alpha = if (item.isUnread || item.isCurrent) 1f else 0.58f
	Surface(
		shape = RoundedCornerShape(14.dp),
		color = when {
			isSelected -> MaterialTheme.colorScheme.secondaryContainer
			item.isCurrent -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
			else -> MaterialTheme.colorScheme.surfaceContainerLow
		},
		border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
		modifier = Modifier
			.fillMaxWidth()
			.combinedClickable(onClick = onClick, onLongClick = onLongClick),
	) {
		Row(
			modifier = Modifier
				.padding(horizontal = 14.dp, vertical = 12.dp)
				.alpha(alpha),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					text = item.getTitle(context.resources),
					style = MaterialTheme.typography.bodyLarge,
					fontWeight = if (item.isCurrent || item.isNew) FontWeight.SemiBold else FontWeight.Normal,
					color = if (item.isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				val desc = item.description
				if (!desc.isNullOrBlank()) {
					Spacer(modifier = Modifier.height(2.dp))
					Text(
						text = desc,
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}
			if (item.isBookmarked) {
				Spacer(modifier = Modifier.width(6.dp))
				Icon(
					painter = painterResource(R.drawable.ic_bookmark_checked),
					contentDescription = null,
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(18.dp),
				)
			}
			if (item.isDownloaded) {
				Spacer(modifier = Modifier.width(6.dp))
				Icon(
					painter = painterResource(R.drawable.ic_download),
					contentDescription = null,
					tint = MaterialTheme.colorScheme.secondary,
					modifier = Modifier.size(18.dp),
				)
			}
		}
	}
}
