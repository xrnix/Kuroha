package org.koitharu.kotatsu.favourites.ui.list

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.os.bundleOf
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ListMode
import org.koitharu.kotatsu.core.ui.sheet.BaseAdaptiveSheet
import org.koitharu.kotatsu.core.ui.sheet.SheetContentPadding
import org.koitharu.kotatsu.core.ui.sheet.SheetRows
import org.koitharu.kotatsu.core.util.ext.consume
import org.koitharu.kotatsu.core.util.ext.sortedByOrdinal
import org.koitharu.kotatsu.databinding.SheetListModeBinding
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.favourites.ui.container.FavouritesContainerViewModel
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.list.ui.GridColumns
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblingStatus
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.PreviewChoiceRow
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SliderSettingsItem
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem
import org.koitharu.kotatsu.settings.compose.listModePreviewOptions
import javax.inject.Inject

@AndroidEntryPoint
class FavouritesFilterSortSheet : BaseAdaptiveSheet<SheetListModeBinding>() {

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var favouritesRepository: FavouritesRepository

	private val listViewModel: FavouritesListViewModel?
		get() = (parentFragment as? FavouritesListFragment)?.getListViewModel()

	override fun onCreateViewBinding(
		inflater: LayoutInflater,
		container: ViewGroup?,
	) = SheetListModeBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val initialTab = arguments?.getInt(ARG_INITIAL_TAB, TAB_FILTER) ?: TAB_FILTER
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				SheetRows {
					SheetContent(initialTab = initialTab.coerceIn(0, 2))
				}
			}
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		viewBinding?.scrollView?.updatePadding(
			bottom = insets.getInsets(typeMask).bottom,
		)
		return insets.consume(v, typeMask, bottom = true)
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun SheetContent(initialTab: Int) {
		val vm = listViewModel
		if (vm == null) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = SheetContentPadding)
					.padding(top = 12.dp, bottom = 16.dp),
			) {
				DisplayTab(vm = null)
			}
			return
		}
		var selectedTab by remember { mutableIntStateOf(initialTab) }
		val appliedFilters = vm.appliedFilterOptions.collectAsState().value
		val currentSort = vm.sortOrder.collectAsState().value

		Column(modifier = Modifier.fillMaxWidth()) {
			PrimaryTabRow(
				selectedTabIndex = selectedTab,
				containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
			) {
				Tab(
					selected = selectedTab == TAB_FILTER,
					onClick = { selectedTab = TAB_FILTER },
					text = {
						val count = appliedFilters.size
						Text(
							text = if (count > 0) {
								"${stringResource(R.string.filter)} ($count)"
							} else {
								stringResource(R.string.filter)
							},
						)
					},
				)
				Tab(
					selected = selectedTab == TAB_SORT,
					onClick = { selectedTab = TAB_SORT },
					text = { Text(stringResource(R.string.sort)) },
				)
				Tab(
					selected = selectedTab == TAB_DISPLAY,
					onClick = { selectedTab = TAB_DISPLAY },
					text = { Text(stringResource(R.string.display)) },
				)
			}

			Column(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = SheetContentPadding)
					.padding(top = 12.dp, bottom = 16.dp),
			) {
				when (selectedTab) {
					TAB_FILTER -> FilterTab(vm = vm, appliedFilters = appliedFilters)
					TAB_SORT -> SortTab(vm = vm, currentSort = currentSort)
					else -> DisplayTab(vm = vm)
				}
			}
		}
	}

	@Composable
	private fun FilterTab(
		vm: FavouritesListViewModel?,
		appliedFilters: Set<ListFilterOption>,
	) {
		if (vm == null) {
			Text(
				text = stringResource(R.string.no_filters_available),
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.padding(vertical = 12.dp),
			)
			return
		}

		var availableOptions by remember { mutableStateOf<List<ListFilterOption>>(emptyList()) }
		LaunchedEffect(vm) {
			availableOptions = vm.getAvailableFilterOptions()
		}

		if (appliedFilters.isNotEmpty()) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					text = stringResource(R.string.filter_active),
					style = MaterialTheme.typography.labelLarge,
					color = MaterialTheme.colorScheme.primary,
				)
				TextButton(onClick = { vm.clearFilter() }) {
					Text(stringResource(R.string.reset))
				}
			}
		}

		FilterCheckSection(
			title = stringResource(R.string.status),
			options = listOf(
				ListFilterOption.Downloaded,
				ListFilterOption.Macro.UNREAD,
				ListFilterOption.Macro.NEW_CHAPTERS,
				ListFilterOption.Macro.ONGOING,
				ListFilterOption.Macro.COMPLETED,
			),
			appliedFilters = appliedFilters,
			onToggle = vm::toggleFilterOption,
		)

		Spacer(modifier = Modifier.height(10.dp))

		FilterCheckSection(
			title = stringResource(R.string.tracking),
			options = listOf(
				ListFilterOption.TrackingStatus(ScrobblingStatus.READING),
				ListFilterOption.TrackingStatus(ScrobblingStatus.PLANNED),
				ListFilterOption.TrackingStatus(ScrobblingStatus.COMPLETED),
				ListFilterOption.TrackingStatus(ScrobblingStatus.ON_HOLD),
				ListFilterOption.TrackingStatus(ScrobblingStatus.RE_READING),
				ListFilterOption.TrackingStatus(ScrobblingStatus.DROPPED),
			),
			appliedFilters = appliedFilters,
			onToggle = vm::toggleFilterOption,
		)

		Spacer(modifier = Modifier.height(10.dp))

		FilterCheckSection(
			title = stringResource(R.string.type),
			options = listOf(
				ListFilterOption.ContentType(ContentType.MANGA),
				ListFilterOption.ContentType(ContentType.MANHWA),
				ListFilterOption.ContentType(ContentType.MANHUA),
			),
			appliedFilters = appliedFilters,
			onToggle = vm::toggleFilterOption,
		)

		val tagOptions = remember(availableOptions) {
			availableOptions.filterIsInstance<ListFilterOption.TagTitle>()
		}
		if (tagOptions.isNotEmpty()) {
			Spacer(modifier = Modifier.height(10.dp))
			FilterCheckSection(
				title = stringResource(R.string.tags),
				options = tagOptions,
				appliedFilters = appliedFilters,
				onToggle = vm::toggleFilterOption,
			)
		}

		val sourceOptions = remember(availableOptions) {
			availableOptions.filterIsInstance<ListFilterOption.Source>()
		}
		if (sourceOptions.isNotEmpty()) {
			Spacer(modifier = Modifier.height(10.dp))
			FilterCheckSection(
				title = stringResource(R.string.sources),
				options = sourceOptions,
				appliedFilters = appliedFilters,
				onToggle = vm::toggleFilterOption,
			)
		}
	}

	@Composable
	private fun FilterCheckSection(
		title: String,
		options: List<ListFilterOption>,
		appliedFilters: Set<ListFilterOption>,
		onToggle: (ListFilterOption) -> Unit,
	) {
		Text(
			text = title,
			style = MaterialTheme.typography.titleSmall,
			fontWeight = FontWeight.SemiBold,
			color = MaterialTheme.colorScheme.primary,
			modifier = Modifier.padding(vertical = 4.dp),
		)
		Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
			options.forEach { option ->
				val selected = option in appliedFilters
				val label = option.titleText?.toString()
					?: option.titleResId.takeIf { it != 0 }?.let { stringResource(it) }
					?: ""
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.heightIn(min = 46.dp)
						.clip(RoundedCornerShape(14.dp))
						.clickable { onToggle(option) }
						.padding(horizontal = 4.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Checkbox(
						checked = selected,
						onCheckedChange = null,
					)
					if (option.iconResId != 0) {
						Icon(
							painter = painterResource(option.iconResId),
							contentDescription = null,
							tint = if (selected) {
								MaterialTheme.colorScheme.primary
							} else {
								MaterialTheme.colorScheme.onSurfaceVariant
							},
							modifier = Modifier
								.padding(start = 8.dp)
								.size(18.dp),
						)
					}
					Text(
						text = label,
						style = MaterialTheme.typography.bodyLarge,
						color = if (selected) {
							MaterialTheme.colorScheme.primary
						} else {
							MaterialTheme.colorScheme.onSurface
						},
						modifier = Modifier.padding(start = 10.dp),
					)
				}
			}
		}
	}

	@Composable
	private fun SortTab(
		vm: FavouritesListViewModel?,
		currentSort: ListSortOrder?,
	) {
		if (vm == null) {
			Text(
				text = stringResource(R.string.sort_order),
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier.padding(vertical = 12.dp),
			)
			return
		}
		val scopeLabelRes = if (vm.categoryId == FavouritesListFragment.NO_ID ||
			vm.categoryId == FavouritesContainerViewModel.ID_TRACKING
		) {
			R.string.sort_applies_all
		} else {
			R.string.sort_applies_category
		}
		Text(
			text = stringResource(scopeLabelRes),
			style = MaterialTheme.typography.labelMedium,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			modifier = Modifier.padding(bottom = 8.dp),
		)

		data class SortGroup(
			val labelRes: Int,
			val primary: ListSortOrder,
			val reverse: ListSortOrder? = null,
			val primaryDir: String = "",
			val reverseDir: String = "",
		)

		val groups = remember {
			listOf(
				SortGroup(R.string.by_name, ListSortOrder.ALPHABETIC, ListSortOrder.ALPHABETIC_REVERSE, "A–Z", "Z–A"),
				SortGroup(R.string.order_added, ListSortOrder.NEWEST, ListSortOrder.OLDEST, "Newest", "Oldest"),
				SortGroup(R.string.last_read, ListSortOrder.LAST_READ, ListSortOrder.LONG_AGO_READ, "Recent", "Oldest"),
				SortGroup(R.string.remaining_chapters, ListSortOrder.REMAINING_CHAPTERS, ListSortOrder.REMAINING_CHAPTERS_ASC, "Most", "Fewest"),
				SortGroup(R.string.total_chapters, ListSortOrder.TOTAL_CHAPTERS, ListSortOrder.TOTAL_CHAPTERS_ASC, "Most", "Fewest"),
				SortGroup(R.string.tracking_status, ListSortOrder.TRACKING_STATUS),
				SortGroup(R.string.by_rating, ListSortOrder.RATING),
				SortGroup(R.string.new_chapters, ListSortOrder.NEW_CHAPTERS),
				SortGroup(R.string.updated, ListSortOrder.UPDATED),
			)
		}

		Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
			groups.forEach { group ->
				val isPrimary = currentSort == group.primary
				val isReverse = group.reverse != null && currentSort == group.reverse
				val selected = isPrimary || isReverse
				Surface(
					color = if (selected) {
						MaterialTheme.colorScheme.primaryContainer
					} else {
						MaterialTheme.colorScheme.surfaceContainerLow
					},
					shape = RoundedCornerShape(16.dp),
					modifier = Modifier
						.fillMaxWidth()
						.clip(RoundedCornerShape(16.dp))
						.clickable {
							val next = when {
								!selected -> group.primary
								group.reverse == null -> group.primary
								isPrimary -> group.reverse
								else -> group.primary
							}
							vm.setSortOrder(next)
						},
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.heightIn(min = 48.dp)
							.padding(horizontal = 12.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Row(verticalAlignment = Alignment.CenterVertically) {
							RadioButton(
								selected = selected,
								onClick = null,
							)
							Text(
								text = stringResource(group.labelRes),
								style = MaterialTheme.typography.bodyLarge,
								fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
								color = if (selected) {
									MaterialTheme.colorScheme.onPrimaryContainer
								} else {
									MaterialTheme.colorScheme.onSurface
								},
								modifier = Modifier.padding(start = 10.dp),
							)
						}
						if (selected && group.reverse != null) {
							Surface(
								color = MaterialTheme.colorScheme.primary,
								shape = RoundedCornerShape(50),
							) {
								Text(
									text = if (isReverse) group.reverseDir else group.primaryDir,
									style = MaterialTheme.typography.labelMedium,
									fontWeight = FontWeight.SemiBold,
									color = MaterialTheme.colorScheme.onPrimary,
									modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
								)
							}
						}
					}
				}
			}
		}
	}

	@Composable
	private fun DisplayTab(vm: FavouritesListViewModel?) {
		val scope = rememberCoroutineScope()
		var mode by remember { mutableStateOf(settings.favoritesListMode) }
		var isTitleOverCover by remember { mutableStateOf(settings.isTitleOverCover) }
		var isGridSpacingIncreased by remember { mutableStateOf(settings.isGridSpacingIncreased) }
		val gridWidth = remember { GridColumns.referenceWidth(resources) }
		val maxColumns = remember { GridColumns.maxColumns(resources, gridWidth) }
		var columns by remember {
			mutableIntStateOf(GridColumns.columnsFor(resources, gridWidth, settings.gridSize / 100f))
		}

		SettingsGroup(title = stringResource(R.string.list_mode)) {
			item {
				PreviewChoiceRow(
					options = listModePreviewOptions(LIST_MODES.map { stringResource(it.second) }),
					selectedIndex = LIST_MODES.indexOfFirst { it.first == mode }.coerceAtLeast(0),
					onSelected = { index ->
						val value = LIST_MODES[index].first
						mode = value
						settings.favoritesListMode = value
					},
				)
			}
		}

		val isGridMode = mode == ListMode.GRID
		SettingsGroup(title = stringResource(R.string.grid)) {
			item { pos ->
				SliderSettingsItem(
					title = stringResource(R.string.grid_size),
					value = maxColumns + 1 - columns,
					valueFrom = 1,
					valueTo = maxColumns,
					stepSize = 1,
					valueLabel = { position ->
						val count = maxColumns + 1 - position
						resources.getQuantityString(R.plurals.items_per_row, count, count)
					},
					onValueChange = { position ->
						val count = maxColumns + 1 - position
						if (count != columns) {
							columns = count
							settings.gridSize = GridColumns.gridSizeFor(resources, gridWidth, count)
						}
					},
					icon = R.drawable.ic_grid,
					shape = pos.shape,
					enabled = isGridMode,
				)
			}
			item { pos ->
				SwitchSettingsItem(
					title = stringResource(R.string.title_over_cover),
					checked = isTitleOverCover,
					onCheckedChange = {
						isTitleOverCover = it
						settings.isTitleOverCover = it
					},
					icon = R.drawable.ic_title,
					shape = pos.shape,
					enabled = isGridMode,
				)
			}
			item { pos ->
				SwitchSettingsItem(
					title = stringResource(R.string.increase_cover_spacing),
					checked = isGridSpacingIncreased,
					onCheckedChange = {
						isGridSpacingIncreased = it
						settings.isGridSpacingIncreased = it
					},
					icon = R.drawable.ic_images,
					shape = pos.shape,
					enabled = isGridMode,
				)
			}
		}

		Spacer(modifier = Modifier.height(12.dp))
		HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
		Spacer(modifier = Modifier.height(8.dp))

		var showNewCategoryDialog by remember { mutableStateOf(false) }

		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Surface(
				color = MaterialTheme.colorScheme.surfaceContainerLow,
				shape = RoundedCornerShape(16.dp),
				modifier = Modifier
					.weight(1f)
					.clip(RoundedCornerShape(16.dp))
					.clickable { showNewCategoryDialog = true },
			) {
				Row(
					modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					Icon(
						painter = painterResource(R.drawable.ic_add),
						contentDescription = null,
						tint = MaterialTheme.colorScheme.primary,
					)
					Text(
						text = stringResource(R.string.create_category),
						style = MaterialTheme.typography.bodyMedium,
						fontWeight = FontWeight.Medium,
					)
				}
			}

			Surface(
				color = MaterialTheme.colorScheme.surfaceContainerLow,
				shape = RoundedCornerShape(16.dp),
				modifier = Modifier
					.weight(1f)
					.clip(RoundedCornerShape(16.dp))
					.clickable {
						dismiss()
						router.openFavoriteCategories()
					},
			) {
				Row(
					modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(10.dp),
				) {
					Icon(
						painter = painterResource(R.drawable.ic_tune),
						contentDescription = null,
						tint = MaterialTheme.colorScheme.primary,
					)
					Text(
						text = stringResource(R.string.manage_categories),
						style = MaterialTheme.typography.bodyMedium,
						fontWeight = FontWeight.Medium,
					)
				}
			}
		}

		if (showNewCategoryDialog) {
			var newTitle by remember { mutableStateOf("") }
			AlertDialog(
				onDismissRequest = { showNewCategoryDialog = false },
				title = { Text(stringResource(R.string.create_category)) },
				text = {
					OutlinedTextField(
						value = newTitle,
						onValueChange = { newTitle = it },
						label = { Text(stringResource(R.string.name)) },
						singleLine = true,
						shape = RoundedCornerShape(16.dp),
						modifier = Modifier.fillMaxWidth(),
					)
				},
				confirmButton = {
					TextButton(
						enabled = newTitle.isNotBlank(),
						onClick = {
							val trimmed = newTitle.trim()
							if (vm != null) {
								vm.createCategory(trimmed)
							} else {
								scope.launch {
									favouritesRepository.createCategory(
										title = trimmed,
										sortOrder = ListSortOrder.NEWEST,
										isTrackerEnabled = true,
										isVisibleOnShelf = true,
									)
								}
							}
							showNewCategoryDialog = false
						},
					) {
						Text(stringResource(R.string.save))
					}
				},
				dismissButton = {
					TextButton(onClick = { showNewCategoryDialog = false }) {
						Text(stringResource(android.R.string.cancel))
					}
				},
			)
		}
	}

	companion object {
		const val TAB_FILTER = 0
		const val TAB_SORT = 1
		const val TAB_DISPLAY = 2
		private const val ARG_INITIAL_TAB = "initial_tab"

		private val LIST_MODES = listOf(
			ListMode.LIST to R.string.compact,
			ListMode.DETAILED_LIST to R.string.details,
			ListMode.GRID to R.string.grid,
		)

		fun newInstance(initialTab: Int = TAB_FILTER) = FavouritesFilterSortSheet().apply {
			arguments = bundleOf(ARG_INITIAL_TAB to initialTab)
		}
	}
}
