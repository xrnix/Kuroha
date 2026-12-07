package app.kuroha.list.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.CallSuper
import androidx.appcompat.view.ActionMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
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
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import app.kuroha.R
import app.kuroha.core.exceptions.resolve.ExceptionResolver
import app.kuroha.core.exceptions.resolve.SnackbarErrorObserver
import app.kuroha.core.model.isLocal
import app.kuroha.core.nav.router
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.ListMode
import app.kuroha.core.ui.util.ReversibleActionObserver
import app.kuroha.core.util.ShareHelper
import app.kuroha.core.util.ext.addMenuProvider
import app.kuroha.core.util.ext.findAppCompatDelegate
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.viewLifecycleScope
import app.kuroha.history.ui.HomeHeaderModel
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.domain.ListSortOrder
import app.kuroha.list.domain.QuickFilterListener
import app.kuroha.list.ui.model.ButtonFooter
import app.kuroha.list.ui.model.EmptyHint
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.ErrorFooter
import app.kuroha.list.ui.model.ErrorState
import app.kuroha.list.ui.model.InfoModel
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.LoadingFooter
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.list.ui.model.MangaCompactListModel
import app.kuroha.list.ui.model.MangaDetailedListModel
import app.kuroha.list.ui.model.MangaGridModel
import app.kuroha.list.ui.model.MangaListModel
import app.kuroha.list.ui.model.QuickFilter
import app.kuroha.list.ui.model.TipModel
import app.kuroha.search.ui.MangaListActivity
import app.kuroha.settings.compose.KurohaTheme
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaTag
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@AndroidEntryPoint
abstract class MangaListFragment : Fragment() {

	@Inject
	lateinit var coil: ImageLoader

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var exceptionResolverFactory: ExceptionResolver.Factory

	protected lateinit var exceptionResolver: ExceptionResolver
		private set

	open val isSwipeRefreshEnabled = true

	protected abstract val viewModel: MangaListViewModel

	private val selectedIdsState = mutableStateOf(emptySet<Long>())
	private var actionMode: ActionMode? = null

	protected val selectedItemsIds: Set<Long>
		get() = selectedIdsState.value

	protected val selectedItems: Set<Manga>
		get() {
			val ids = selectedIdsState.value
			if (ids.isEmpty()) return emptySet()
			return viewModel.content.value
				.filterIsInstance<MangaListModel>()
				.filter { it.id in ids }
				.mapTo(HashSet(ids.size)) { it.manga }
		}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		exceptionResolver = exceptionResolverFactory.create(this)
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					MangaListContent()
				}
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		addMenuProvider(MangaListMenuProvider(this))
		viewModel.onError.observeEvent(viewLifecycleOwner, SnackbarErrorObserver(view, this))
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(view))
	}

	override fun onDestroyView() {
		actionMode?.finish()
		actionMode = null
		selectedIdsState.value = emptySet()
		super.onDestroyView()
	}

	protected fun clearSelection() {
		selectedIdsState.value = emptySet()
		actionMode?.finish()
		actionMode = null
	}

	protected fun selectAllItems() {
		val allIds = viewModel.content.value.filterIsInstance<MangaListModel>().mapTo(HashSet()) { it.id }
		if (allIds.isNotEmpty()) {
			selectedIdsState.value = allIds
			ensureActionMode()
		}
	}

	private fun toggleSelection(id: Long) {
		val next = if (id in selectedIdsState.value) {
			selectedIdsState.value - id
		} else {
			selectedIdsState.value + id
		}
		selectedIdsState.value = next
		if (next.isEmpty()) {
			actionMode?.finish()
			actionMode = null
		} else {
			ensureActionMode()
		}
	}

	private fun ensureActionMode() {
		val mode = actionMode
		if (mode == null) {
			actionMode = findAppCompatDelegate()?.startSupportActionMode(SelectionActionModeCallback())
			if (actionMode == null) {
				selectedIdsState.value = emptySet()
			}
		} else {
			mode.title = selectedIdsState.value.size.toString()
			mode.invalidate()
		}
	}

	open fun onItemClick(item: MangaListModel, view: View) {
		if (selectedIdsState.value.isNotEmpty()) {
			toggleSelection(item.id)
			return
		}
		val manga = item.toMangaWithOverride()
		if ((activity as? MangaListActivity)?.showPreview(manga) != true) {
			router.openDetails(manga)
		}
	}

	open fun onItemLongClick(item: MangaListModel, view: View): Boolean {
		toggleSelection(item.id)
		return true
	}

	open fun onReadClick(manga: Manga, view: View) {
		if (selectedIdsState.value.isEmpty()) {
			router.openReader(manga)
		} else {
			toggleSelection(manga.id)
		}
	}

	open fun onTagClick(manga: Manga, tag: MangaTag, view: View) {
		if (selectedIdsState.value.isEmpty()) {
			router.showTagDialog(tag)
		} else {
			toggleSelection(manga.id)
		}
	}

	@CallSuper
	open fun onRefresh() {
		viewModel.onRefresh()
	}

	abstract fun onScrolledToEnd()

	open fun onFilterOptionClick(option: ListFilterOption) {
		clearSelection()
		(viewModel as? QuickFilterListener)?.toggleFilterOption(option)
	}

	open fun onFilterClick(view: View?) = Unit

	open fun onSortChipClick() = Unit

	open fun onSortOptionClick(order: ListSortOrder) = Unit

	open fun onEmptyActionClick() = Unit

	open fun onFooterButtonClick() = Unit

	open fun onListHeaderClick(item: ListHeader, view: View) = Unit

	open fun onPrimaryTipClick(tip: TipModel) = Unit

	open fun onSecondaryTipClick(tip: TipModel) = Unit

	open fun onHomeStatsClick() {
		router.openStatistic()
	}

	open fun onRetryClick(error: Throwable) {
		if (ExceptionResolver.canResolve(error)) {
			viewLifecycleScope.launch {
				if (exceptionResolver.resolve(error, tryAutoResolve = false)) {
					viewModel.onRetry()
				}
			}
		} else {
			viewModel.onRetry()
		}
	}

	open fun onSecondaryErrorActionClick(error: Throwable) = Unit

	@CallSuper
	protected open fun onCreateSelectionActionMode(menuInflater: MenuInflater, menu: Menu): Boolean {
		return menu.hasVisibleItems()
	}

	@CallSuper
	protected open fun onPrepareSelectionActionMode(mode: ActionMode?, menu: Menu): Boolean {
		val items = selectedItems
		val hasNoLocal = items.none { it.isLocal }
		val hasSingleSource = items.map { it.source }.distinct().size == 1
		val isSingleSelection = selectedIdsState.value.size == 1
		menu.findItem(R.id.action_save)?.isVisible = hasNoLocal
		menu.findItem(R.id.action_replace_source)?.isVisible = hasNoLocal && hasSingleSource
		menu.findItem(R.id.action_edit_override)?.isVisible = isSingleSelection
		mode?.title = selectedIdsState.value.size.toString()
		return true
	}

	@CallSuper
	protected open fun onSelectionActionItemClicked(mode: ActionMode?, item: MenuItem): Boolean {
		return when (item.itemId) {
			R.id.action_select_all -> {
				selectAllItems()
				true
			}

			R.id.action_share -> {
				ShareHelper(requireContext()).shareMangaLinks(selectedItems)
				mode?.finish()
				true
			}

			R.id.action_favourite -> {
				router.showFavoriteDialog(selectedItems)
				mode?.finish()
				true
			}

			R.id.action_save -> {
				router.showDownloadDialog(selectedItems, view)
				mode?.finish()
				true
			}

			R.id.action_edit_override -> {
				router.openMangaOverrideConfig(selectedItems.singleOrNull() ?: return false)
				mode?.finish()
				true
			}

			R.id.action_replace_source -> {
				router.openSourceReplacement(selectedItems.toList())
				mode?.finish()
				true
			}

			else -> false
		}
	}

	private inner class SelectionActionModeCallback : ActionMode.Callback {
		override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
			val created = onCreateSelectionActionMode(mode.menuInflater, menu)
			if (created) {
				mode.title = selectedIdsState.value.size.toString()
			}
			return created
		}

		override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean =
			onPrepareSelectionActionMode(mode, menu)

		override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean =
			onSelectionActionItemClicked(mode, item)

		override fun onDestroyActionMode(mode: ActionMode) {
			actionMode = null
			selectedIdsState.value = emptySet()
		}
	}

	@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
	@Composable
	private fun MangaListContent() {
		val context = LocalContext.current
		val content by viewModel.content.collectAsState()
		val listMode by viewModel.listMode.collectAsState()
		val gridScale by viewModel.gridScale.collectAsState()
		val isLoading by viewModel.isLoading.collectAsState()
		val selectedIds by selectedIdsState

		val isGrid = listMode == ListMode.GRID
		val minCellWidth = (108f * gridScale).coerceIn(72f, 180f)
		val rootView = view

		val gridBody: @Composable () -> Unit = {
			LazyVerticalGrid(
				columns = if (isGrid) GridCells.Adaptive(minSize = minCellWidth.dp) else GridCells.Fixed(1),
				contentPadding = PaddingValues(12.dp),
				horizontalArrangement = Arrangement.spacedBy(10.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
				modifier = Modifier
					.fillMaxSize()
					.navigationBarsPadding(),
			) {
				itemsIndexed(
					items = content,
					key = { idx, item ->
						when (item) {
							is MangaListModel -> "m_${item.javaClass.simpleName}_${item.id}"
							is ListHeader -> "hdr_${idx}_${item.hashCode()}"
							is QuickFilter -> "qf"
							is HomeHeaderModel -> "home_hdr"
							is TipModel -> "tip_${item.key}"
							is InfoModel -> "info_${item.key}"
							else -> "o_${idx}_${item.javaClass.simpleName}"
						}
					},
					span = { _, item ->
						if (isGrid && item is MangaGridModel) GridItemSpan(1) else GridItemSpan(maxLineSpan)
					},
				) { index, item ->
					if (index >= content.lastIndex - 3 && content.size > 4) {
						LaunchedEffect(content.size) { onScrolledToEnd() }
					}
					when (item) {
						is HomeHeaderModel -> {
							if (item.isStatsVisible) {
								val minutesToday = TimeUnit.MILLISECONDS.toMinutes(item.todayDurationMs).toInt()
								val label = buildList {
									if (item.streakDays > 0) add(stringResource(R.string.home_streak_days, item.streakDays))
									if (minutesToday > 0) add(stringResource(R.string.home_today_minutes, minutesToday))
								}.joinToString(" · ").ifEmpty { stringResource(R.string.home_start_reading) }
								Row(
									modifier = Modifier
										.fillMaxWidth()
										.padding(vertical = 4.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									Surface(
										shape = CircleShape,
										color = MaterialTheme.colorScheme.surfaceContainerHigh,
										modifier = Modifier
											.clip(CircleShape)
											.clickable { onHomeStatsClick() },
									) {
										Row(
											modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
											verticalAlignment = Alignment.CenterVertically,
										) {
											Icon(
												painter = painterResource(R.drawable.ic_bolt),
												contentDescription = null,
												tint = MaterialTheme.colorScheme.primary,
												modifier = Modifier.size(16.dp),
											)
											Spacer(Modifier.width(6.dp))
											Text(
												text = label,
												style = MaterialTheme.typography.labelLarge,
												fontWeight = FontWeight.Medium,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
											)
										}
									}
								}
							}
						}

						is QuickFilter -> {
							val colors = MaterialTheme.colorScheme
							val haptic = app.kuroha.core.util.ext.rememberHapticEffect()
							androidx.compose.foundation.lazy.LazyRow(
								horizontalArrangement = Arrangement.spacedBy(8.dp),
								contentPadding = PaddingValues(vertical = 4.dp),
								modifier = Modifier
									.fillMaxWidth()
									.padding(bottom = 2.dp),
							) {
								items(item.sortChips.size, key = { idx -> "sort:$idx:${item.sortChips[idx].primary.name}" }) { idx ->
									val sortChip = item.sortChips[idx]
									val baseLabel = stringResource(sortChip.labelResId)
									val label = when {
										sortChip.isReverseSelected && sortChip.reverseDir.isNotEmpty() -> "$baseLabel ${sortChip.reverseDir}"
										sortChip.isPrimarySelected && sortChip.primaryDir.isNotEmpty() -> "$baseLabel ${sortChip.primaryDir}"
										else -> baseLabel
									}
									FilterChip(
										selected = sortChip.isSelected,
										onClick = {
											haptic(app.kuroha.core.util.ext.HapticEffect.CONFIRM)
											onSortOptionClick(sortChip.nextOrder())
										},
										label = {
											Text(
												text = label,
												fontWeight = if (sortChip.isSelected) FontWeight.SemiBold else FontWeight.Normal,
											)
										},
										shape = RoundedCornerShape(50),
										colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
											containerColor = colors.surfaceContainer,
											labelColor = colors.onSurfaceVariant,
											selectedContainerColor = colors.primary,
											selectedLabelColor = colors.onPrimary,
											selectedLeadingIconColor = colors.onPrimary,
										),
										border = null,
									)
								}
								items(item.items.size, key = { idx -> "flt:$idx:${item.items[idx].hashCode()}" }) { idx ->
									val chip = item.items[idx]
									val label = chip.title?.toString()
										?: chip.titleResId.takeIf { it != 0 }?.let { stringResource(it) }
										?: ""
									val opt = chip.data as? ListFilterOption
									FilterChip(
										selected = chip.isChecked,
										onClick = {
											haptic(app.kuroha.core.util.ext.HapticEffect.CONFIRM)
											if (opt != null) onFilterOptionClick(opt)
											else onFilterClick(rootView)
										},
										label = {
											Text(
												text = if (chip.counter > 0) "$label (${chip.counter})" else label,
												fontWeight = if (chip.isChecked) FontWeight.SemiBold else FontWeight.Normal,
											)
										},
										leadingIcon = if (chip.icon != 0) {
											{
												Icon(
													painter = painterResource(chip.icon),
													contentDescription = null,
													modifier = Modifier.size(18.dp),
												)
											}
										} else null,
										shape = RoundedCornerShape(50),
										colors = androidx.compose.material3.FilterChipDefaults.filterChipColors(
											containerColor = colors.surfaceContainer,
											labelColor = colors.onSurfaceVariant,
											selectedContainerColor = colors.primary,
											selectedLabelColor = colors.onPrimary,
											selectedLeadingIconColor = colors.onPrimary,
										),
										border = null,
									)
								}
							}
						}

						is ListHeader -> {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.clickable { rootView?.let { onListHeaderClick(item, it) } }
									.padding(top = 6.dp, bottom = 2.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Text(
									text = item.getText(context)?.toString().orEmpty(),
									style = MaterialTheme.typography.titleSmall,
									fontWeight = FontWeight.SemiBold,
									color = MaterialTheme.colorScheme.onSurface,
									modifier = Modifier.weight(1f),
								)
								if (!item.badge.isNullOrBlank()) {
									Text(
										text = item.badge,
										style = MaterialTheme.typography.labelMedium,
										color = MaterialTheme.colorScheme.onSurfaceVariant,
									)
								}
							}
						}

						is MangaGridModel -> {
							val isSelected = item.id in selectedIds
							Column(
								modifier = Modifier
									.fillMaxWidth()
									.combinedClickable(
										onClick = { rootView?.let { onItemClick(item, it) } },
										onLongClick = { rootView?.let { onItemLongClick(item, it) } },
									),
							) {
								Surface(
									shape = RoundedCornerShape(12.dp),
									border = if (isSelected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
									modifier = Modifier
										.fillMaxWidth()
										.aspectRatio(2f / 3f),
								) {
									Box(modifier = Modifier.fillMaxSize()) {
										AsyncImage(
											model = ImageRequest.Builder(context)
												.data(item.coverUrl)
												.mangaSourceExtra(item.manga.source)
												.build(),
											contentDescription = null,
											contentScale = ContentScale.Crop,
											modifier = Modifier
												.fillMaxSize()
												.clip(RoundedCornerShape(12.dp)),
										)
										if (item.counter > 0) {
											Surface(
												shape = RoundedCornerShape(bottomStart = 8.dp),
												color = MaterialTheme.colorScheme.primary,
												modifier = Modifier.align(Alignment.TopEnd),
											) {
												Text(
													text = item.counter.toString(),
													style = MaterialTheme.typography.labelSmall,
													color = MaterialTheme.colorScheme.onPrimary,
													modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
												)
											}
										}
										if (!item.isTitleHidden && item.isTitleOverCover) {
											Box(
												modifier = Modifier
													.fillMaxWidth()
													.align(Alignment.BottomCenter)
													.background(
														Brush.verticalGradient(
															listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
														),
													)
													.padding(horizontal = 8.dp, vertical = 6.dp),
											) {
												Text(
													text = item.title,
													style = MaterialTheme.typography.labelMedium,
													color = Color.White,
													maxLines = 2,
													overflow = TextOverflow.Ellipsis,
												)
											}
										}
										val prog = item.progress
										if (prog != null && prog.isValid()) {
											LinearProgressIndicator(
												progress = { prog.percent.coerceIn(0f, 1f) },
												modifier = Modifier
													.fillMaxWidth()
													.height(3.dp)
													.align(Alignment.BottomCenter),
											)
										}
									}
								}
								if (!item.isTitleHidden && !item.isTitleOverCover) {
									Spacer(modifier = Modifier.height(6.dp))
									Text(
										text = item.title,
										style = MaterialTheme.typography.bodySmall,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
									)
								}
							}
						}

						is MangaCompactListModel -> {
							val isSelected = item.id in selectedIds
							Surface(
								shape = RoundedCornerShape(16.dp),
								color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
								border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
								modifier = Modifier
									.fillMaxWidth()
									.combinedClickable(
										onClick = { rootView?.let { onItemClick(item, it) } },
										onLongClick = { rootView?.let { onItemLongClick(item, it) } },
									),
							) {
								Row(
									modifier = Modifier.padding(10.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									AsyncImage(
										model = ImageRequest.Builder(context)
											.data(item.coverUrl)
											.mangaSourceExtra(item.manga.source)
											.build(),
										contentDescription = null,
										contentScale = ContentScale.Crop,
										modifier = Modifier
											.width(46.dp)
											.aspectRatio(2f / 3f)
											.clip(RoundedCornerShape(8.dp)),
									)
									Spacer(modifier = Modifier.width(12.dp))
									Column(modifier = Modifier.weight(1f)) {
										Text(
											text = item.title,
											style = MaterialTheme.typography.bodyLarge,
											fontWeight = FontWeight.Medium,
											maxLines = 2,
											overflow = TextOverflow.Ellipsis,
										)
										if (item.subtitle.isNotBlank()) {
											Text(
												text = item.subtitle,
												style = MaterialTheme.typography.bodySmall,
												color = MaterialTheme.colorScheme.onSurfaceVariant,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
											)
										}
									}
									if (item.counter > 0) {
										Surface(
											shape = CircleShape,
											color = MaterialTheme.colorScheme.primary,
										) {
											Text(
												text = item.counter.toString(),
												style = MaterialTheme.typography.labelSmall,
												color = MaterialTheme.colorScheme.onPrimary,
												modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
											)
										}
									}
								}
							}
						}

						is MangaDetailedListModel -> {
							val isSelected = item.id in selectedIds
							Surface(
								shape = RoundedCornerShape(16.dp),
								color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
								border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
								modifier = Modifier
									.fillMaxWidth()
									.combinedClickable(
										onClick = { rootView?.let { onItemClick(item, it) } },
										onLongClick = { rootView?.let { onItemLongClick(item, it) } },
									),
							) {
								Row(
									modifier = Modifier.padding(10.dp),
									verticalAlignment = Alignment.Top,
								) {
									Box(
										modifier = Modifier
											.width(79.dp)
											.height(118.dp)
											.clip(RoundedCornerShape(10.dp))
											.background(MaterialTheme.colorScheme.surfaceContainer),
									) {
										AsyncImage(
											model = ImageRequest.Builder(context)
												.data(item.coverUrl)
												.mangaSourceExtra(item.manga.source)
												.build(),
											contentDescription = null,
											contentScale = ContentScale.Crop,
											modifier = Modifier.fillMaxSize(),
										)
										if (item.counter > 0) {
											Surface(
												shape = RoundedCornerShape(50),
												color = MaterialTheme.colorScheme.tertiary,
												modifier = Modifier
													.align(Alignment.TopEnd)
													.padding(4.dp),
											) {
												Text(
													text = item.counter.toString(),
													style = MaterialTheme.typography.labelSmall,
													color = MaterialTheme.colorScheme.onTertiary,
													modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
												)
											}
										}
									}
									Spacer(modifier = Modifier.width(14.dp))
									Column(
										modifier = Modifier
											.weight(1f)
											.height(118.dp),
										verticalArrangement = Arrangement.SpaceBetween,
									) {
										Column {
											Text(
												text = item.title,
												style = MaterialTheme.typography.titleSmall,
												fontWeight = FontWeight.SemiBold,
												maxLines = 2,
												overflow = TextOverflow.Ellipsis,
											)
											if (!item.subtitle.isNullOrBlank()) {
												Spacer(modifier = Modifier.height(2.dp))
												Text(
													text = item.subtitle,
													style = MaterialTheme.typography.bodySmall,
													color = MaterialTheme.colorScheme.onSurfaceVariant,
													maxLines = 1,
													overflow = TextOverflow.Ellipsis,
												)
											}
										}
										if (item.tags.isNotEmpty()) {
											FlowRow(
												horizontalArrangement = Arrangement.spacedBy(4.dp),
												verticalArrangement = Arrangement.spacedBy(4.dp),
												maxLines = 2,
											) {
												item.tags.take(5).forEach { chip ->
													val tag = chip.data as? MangaTag
													Surface(
														shape = RoundedCornerShape(50),
														color = MaterialTheme.colorScheme.surfaceContainerHigh,
														modifier = Modifier
															.clip(RoundedCornerShape(50))
															.clickable(enabled = tag != null) {
																if (tag != null && rootView != null) {
																	onTagClick(item.manga, tag, rootView)
																}
															},
													) {
														Text(
															text = chip.title?.toString().orEmpty(),
															style = MaterialTheme.typography.labelSmall,
															color = MaterialTheme.colorScheme.onSurfaceVariant,
															maxLines = 1,
															overflow = TextOverflow.Ellipsis,
															modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
														)
													}
												}
											}
										}
									}
								}
							}
						}

						is TipModel -> {
							Surface(
								shape = RoundedCornerShape(16.dp),
								color = MaterialTheme.colorScheme.secondaryContainer,
								modifier = Modifier.fillMaxWidth(),
							) {
								Column(modifier = Modifier.padding(14.dp)) {
									Text(
										text = stringResource(item.title),
										style = MaterialTheme.typography.titleSmall,
										fontWeight = FontWeight.SemiBold,
									)
									Spacer(modifier = Modifier.height(4.dp))
									Text(
										text = stringResource(item.text),
										style = MaterialTheme.typography.bodySmall,
										color = MaterialTheme.colorScheme.onSecondaryContainer,
									)
									Spacer(modifier = Modifier.height(8.dp))
									Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
										if (item.primaryButtonText != 0) {
											FilledTonalButton(
												onClick = { onPrimaryTipClick(item) },
												shape = RoundedCornerShape(50),
											) {
												Text(stringResource(item.primaryButtonText))
											}
										}
										if (item.secondaryButtonText != 0) {
											TextButton(onClick = { onSecondaryTipClick(item) }) {
												Text(stringResource(item.secondaryButtonText))
											}
										}
									}
								}
							}
						}

						is InfoModel -> {
							Surface(
								shape = RoundedCornerShape(16.dp),
								color = MaterialTheme.colorScheme.surfaceContainer,
								modifier = Modifier.fillMaxWidth(),
							) {
								Row(
									modifier = Modifier.padding(14.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									if (item.icon != 0) {
										Icon(
											painter = painterResource(item.icon),
											contentDescription = null,
											tint = MaterialTheme.colorScheme.primary,
											modifier = Modifier.size(24.dp),
										)
										Spacer(modifier = Modifier.width(12.dp))
									}
									Column(modifier = Modifier.weight(1f)) {
										Text(
											text = stringResource(item.title),
											style = MaterialTheme.typography.titleSmall,
											fontWeight = FontWeight.Medium,
										)
										Text(
											text = stringResource(item.text),
											style = MaterialTheme.typography.bodySmall,
											color = MaterialTheme.colorScheme.onSurfaceVariant,
										)
									}
								}
							}
						}

						is ButtonFooter -> {
							FilledTonalButton(
								onClick = { onFooterButtonClick() },
								shape = RoundedCornerShape(50),
								modifier = Modifier.fillMaxWidth(),
							) {
								Text(stringResource(item.textResId))
							}
						}

						is ErrorState -> {
							Column(
								modifier = Modifier
									.fillMaxWidth()
									.padding(24.dp),
								horizontalAlignment = Alignment.CenterHorizontally,
							) {
								if (item.icon != 0) {
									Icon(
										painter = painterResource(item.icon),
										contentDescription = null,
										tint = MaterialTheme.colorScheme.error,
										modifier = Modifier.size(48.dp),
									)
									Spacer(modifier = Modifier.height(12.dp))
								}
								Text(
									text = item.exception.getDisplayMessage(context.resources).toString(),
									style = MaterialTheme.typography.bodyMedium,
									textAlign = TextAlign.Center,
								)
								Spacer(modifier = Modifier.height(14.dp))
								Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
									if (item.canRetry && item.buttonText != 0) {
										Button(
											onClick = { onRetryClick(item.exception) },
											shape = RoundedCornerShape(50),
										) {
											Text(stringResource(item.buttonText))
										}
									}
									if (item.secondaryButtonText != 0) {
										OutlinedButton(
											onClick = { onSecondaryErrorActionClick(item.exception) },
											shape = RoundedCornerShape(50),
										) {
											Text(stringResource(item.secondaryButtonText))
										}
									}
								}
							}
						}

						is ErrorFooter -> {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Text(
									text = item.exception.getDisplayMessage(context.resources).toString(),
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.error,
									modifier = Modifier.weight(1f),
								)
								TextButton(onClick = { onRetryClick(item.exception) }) {
									Text(stringResource(R.string.try_again))
								}
							}
						}

						is EmptyState -> {
							Column(
								modifier = Modifier
									.fillMaxWidth()
									.padding(32.dp),
								horizontalAlignment = Alignment.CenterHorizontally,
							) {
								if (item.icon != 0) {
									Icon(
										painter = painterResource(item.icon),
										contentDescription = null,
										tint = MaterialTheme.colorScheme.onSurfaceVariant,
										modifier = Modifier.size(48.dp),
									)
									Spacer(modifier = Modifier.height(12.dp))
								}
								Text(
									text = stringResource(item.textPrimary),
									style = MaterialTheme.typography.titleMedium,
									textAlign = TextAlign.Center,
								)
								if (item.textSecondary != 0) {
									Spacer(modifier = Modifier.height(4.dp))
									Text(
										text = stringResource(item.textSecondary),
										style = MaterialTheme.typography.bodyMedium,
										color = MaterialTheme.colorScheme.onSurfaceVariant,
										textAlign = TextAlign.Center,
									)
								}
								if (item.actionStringRes != 0) {
									Spacer(modifier = Modifier.height(14.dp))
									Button(onClick = { onEmptyActionClick() }, shape = RoundedCornerShape(50)) {
										Text(stringResource(item.actionStringRes))
									}
								}
							}
						}

						is EmptyHint -> {
							Column(
								modifier = Modifier
									.fillMaxWidth()
									.padding(24.dp),
								horizontalAlignment = Alignment.CenterHorizontally,
							) {
								if (item.icon != 0) {
									Icon(
										painter = painterResource(item.icon),
										contentDescription = null,
										tint = MaterialTheme.colorScheme.onSurfaceVariant,
										modifier = Modifier.size(48.dp),
									)
									Spacer(modifier = Modifier.height(12.dp))
								}
								Text(
									text = stringResource(item.textPrimary),
									style = MaterialTheme.typography.titleMedium,
									textAlign = TextAlign.Center,
								)
								if (item.textSecondary != 0) {
									Spacer(modifier = Modifier.height(4.dp))
									Text(
										text = stringResource(item.textSecondary),
										style = MaterialTheme.typography.bodyMedium,
										color = MaterialTheme.colorScheme.onSurfaceVariant,
										textAlign = TextAlign.Center,
									)
								}
								if (item.actionStringRes != 0) {
									Spacer(modifier = Modifier.height(14.dp))
									Button(onClick = { onEmptyActionClick() }, shape = RoundedCornerShape(50)) {
										Text(stringResource(item.actionStringRes))
									}
								}
							}
						}

						is LoadingState, is LoadingFooter -> {
							Box(
								modifier = Modifier
									.fillMaxWidth()
									.padding(vertical = 24.dp),
								contentAlignment = Alignment.Center,
							) {
								CircularProgressIndicator()
							}
						}
					}
				}
			}
		}

		if (isSwipeRefreshEnabled) {
			PullToRefreshBox(
				isRefreshing = isLoading && content.any { it is MangaListModel },
				onRefresh = { onRefresh() },
				modifier = Modifier.fillMaxSize(),
			) {
				gridBody()
			}
		} else {
			Box(modifier = Modifier.fillMaxSize()) {
				gridBody()
			}
		}
	}
}
