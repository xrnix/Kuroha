package app.kuroha.discover.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import app.kuroha.R
import app.kuroha.core.model.titleResId
import app.kuroha.core.nav.router
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.observeAsFlow
import app.kuroha.core.ui.dialog.DialogCornerAction
import app.kuroha.core.ui.dialog.ExpressiveDialogCard
import app.kuroha.core.util.ext.HapticEffect
import app.kuroha.core.util.ext.addMenuProvider
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.rememberHapticEffect
import app.kuroha.discover.domain.DiscoverWindow
import app.kuroha.explore.ui.SourcesActivity
import app.kuroha.list.ui.model.EmptyHint
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.list.ui.model.MangaListModel
import app.kuroha.list.ui.model.TipModel
import app.kuroha.settings.compose.KurohaTheme
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Manga
import javax.inject.Inject
import kotlin.math.roundToInt

@AndroidEntryPoint
class DiscoverFragment : Fragment() {

	@Inject
	lateinit var settings: AppSettings

	private val viewModel by viewModels<DiscoverViewModel>()
	private var showGridSizeDialog by mutableStateOf(false)

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		addMenuProvider(DiscoverMenuProvider())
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
					DiscoverScreen(
						viewModel = viewModel,
						settings = settings,
						showGridDialog = showGridSizeDialog,
						onDismissGridDialog = { showGridSizeDialog = false },
						onOpenDetails = { router.openDetails(it) },
						onOpenSuggestions = { router.openSuggestions() },
						onOpenManageSources = { router.openManageSources() },
					)
				}
			}
		}
	}

	override fun onResume() {
		super.onResume()
		viewModel.onScreenResumed()
	}

	private inner class DiscoverMenuProvider : MenuProvider {

		override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
			menuInflater.inflate(R.menu.opt_discover, menu)
		}

		override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
			R.id.action_by_source -> {
				startActivity(Intent(requireContext(), SourcesActivity::class.java))
				true
			}

			R.id.action_grid_size -> {
				showGridSizeDialog = true
				true
			}

			else -> false
		}
	}
}

@Composable
private fun DiscoverScreen(
	viewModel: DiscoverViewModel,
	settings: AppSettings,
	showGridDialog: Boolean,
	onDismissGridDialog: () -> Unit,
	onOpenDetails: (Manga) -> Unit,
	onOpenSuggestions: () -> Unit,
	onOpenManageSources: () -> Unit,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val snackbarHostState = remember { SnackbarHostState() }
	val gridScale by settings.observeAsFlow(AppSettings.KEY_GRID_SIZE_DISCOVER) { gridSizeDiscover }
		.collectAsState(initial = settings.gridSizeDiscover)
	val chipsState by viewModel.chips.collectAsState(
		initial = DiscoverChips(
			tab = viewModel.tab.value,
			window = viewModel.window.value,
			filter = app.kuroha.discover.domain.DiscoverFilter(),
			types = emptyList(),
			genres = emptyList(),
		),
	)
	val forYouContent by viewModel.forYouContent.collectAsState()
	val topContent by viewModel.topContent.collectAsState()

	val pagerState = rememberPagerState(
		initialPage = viewModel.tab.value.ordinal,
		pageCount = { DiscoverTab.entries.size },
	)

	LaunchedEffect(pagerState.currentPage) {
		viewModel.setTab(DiscoverTab.entries[pagerState.currentPage])
	}

	if (showGridDialog) {
		var sliderVal by remember { mutableFloatStateOf(gridScale.toFloat()) }
		AlertDialog(
			onDismissRequest = onDismissGridDialog,
			title = { Text(stringResource(R.string.grid_size)) },
			text = {
				Column {
					Text(
						text = "${sliderVal.roundToInt()}%",
						style = MaterialTheme.typography.labelLarge,
						color = MaterialTheme.colorScheme.primary,
					)
					Slider(
						value = sliderVal,
						onValueChange = {
							sliderVal = it
							settings.gridSizeDiscover = it.roundToInt()
						},
						valueRange = 50f..150f,
						steps = 19,
					)
				}
			},
			confirmButton = {
				Button(onClick = onDismissGridDialog, shape = RoundedCornerShape(50)) {
					Text(stringResource(R.string.done))
				}
			},
		)
	}

	val onDismissManga: (Manga) -> Unit = { manga ->
		val key = viewModel.dismiss(manga)
		scope.launch {
			val res = snackbarHostState.showSnackbar(
				message = context.getString(R.string.removed_from_suggestions),
				actionLabel = context.getString(R.string.undo),
				duration = SnackbarDuration.Long,
			)
			if (res == SnackbarResult.ActionPerformed) {
				viewModel.undoDismiss(key)
			}
		}
	}

	Scaffold(
		snackbarHost = { SnackbarHost(snackbarHostState) },
	) { padding ->
		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(padding),
		) {
			DiscoverFilterBar(
				state = chipsState,
				onSelectTab = { tab ->
					scope.launch { pagerState.animateScrollToPage(tab.ordinal) }
				},
				onSelectWindow = viewModel::setWindow,
				onToggleType = viewModel::toggleType,
				onToggleGenre = viewModel::toggleGenre,
				onClearFilters = viewModel::clearFilters,
			)

			HorizontalPager(
				state = pagerState,
				modifier = Modifier
					.fillMaxWidth()
					.weight(1f),
			) { pageIdx ->
				val items = if (pageIdx == DiscoverTab.FOR_YOU.ordinal) forYouContent else topContent
				DiscoverPageGrid(
					items = items,
					minCellWidthDp = (108f * gridScale / 100f).coerceIn(72f, 180f),
					onOpenDetails = onOpenDetails,
					onDismissManga = onDismissManga,
					onOpenSuggestions = onOpenSuggestions,
					onOpenManageSources = onOpenManageSources,
					onCloseTip = viewModel::closeTip,
				)
			}
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiscoverPageGrid(
	items: List<ListModel>,
	minCellWidthDp: Float,
	onOpenDetails: (Manga) -> Unit,
	onDismissManga: (Manga) -> Unit,
	onOpenSuggestions: () -> Unit,
	onOpenManageSources: () -> Unit,
	onCloseTip: () -> Unit,
) {
	val context = LocalContext.current
	LazyVerticalGrid(
		columns = GridCells.Adaptive(minSize = minCellWidthDp.dp),
		contentPadding = PaddingValues(12.dp),
		horizontalArrangement = Arrangement.spacedBy(10.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
		modifier = Modifier
			.fillMaxSize()
			.navigationBarsPadding(),
	) {
		items(
			items = items,
			key = { item ->
				when (item) {
					is DiscoverRankedManga -> "ranked_${item.rank}_${item.manga.id}"
					is MangaListModel -> "grid_${item.id}"
					is DiscoverRowItem -> "row_${item.title}_${item.titleText}_${item.titleArgument}"
					is DiscoverPlaceholder -> "ph_${item.index}"
					is ListHeader -> "hdr_${item.hashCode()}"
					else -> item.javaClass.simpleName
				}
			},
			span = { item ->
				when (item) {
					is MangaListModel, is DiscoverRankedManga, is DiscoverPlaceholder -> GridItemSpan(1)
					else -> GridItemSpan(maxLineSpan)
				}
			},
		) { item ->
			when (item) {
				is DiscoverRankedManga -> {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.combinedClickable(
								onClick = { onOpenDetails(item.manga) },
								onLongClick = { onDismissManga(item.manga) },
							),
					) {
						Box(
							modifier = Modifier
								.fillMaxWidth()
								.aspectRatio(2f / 3f),
						) {
							AsyncImage(
								model = ImageRequest.Builder(context)
									.data(item.manga.coverUrl)
									.mangaSourceExtra(item.manga.source)
									.build(),
								contentDescription = null,
								contentScale = ContentScale.Crop,
								modifier = Modifier
									.fillMaxSize()
									.clip(RoundedCornerShape(12.dp)),
							)
							Surface(
								shape = RoundedCornerShape(bottomEnd = 10.dp),
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier.align(Alignment.TopStart),
							) {
								Text(
									text = "#${item.rank}",
									style = MaterialTheme.typography.labelSmall,
									fontWeight = FontWeight.Bold,
									color = MaterialTheme.colorScheme.onPrimary,
									modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
								)
							}
						}
						Spacer(modifier = Modifier.height(6.dp))
						Text(
							text = item.manga.title,
							style = MaterialTheme.typography.bodySmall,
							maxLines = 2,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}

				is MangaListModel -> {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.combinedClickable(
								onClick = { onOpenDetails(item.manga) },
								onLongClick = { onDismissManga(item.manga) },
							),
					) {
						AsyncImage(
							model = ImageRequest.Builder(context)
								.data(item.coverUrl)
								.mangaSourceExtra(item.manga.source)
								.build(),
							contentDescription = null,
							contentScale = ContentScale.Crop,
							modifier = Modifier
								.fillMaxWidth()
								.aspectRatio(2f / 3f)
								.clip(RoundedCornerShape(12.dp)),
						)
						Spacer(modifier = Modifier.height(6.dp))
						Text(
							text = item.title,
							style = MaterialTheme.typography.bodySmall,
							maxLines = 2,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}

				is DiscoverRowItem -> {
					Column(modifier = Modifier.fillMaxWidth()) {
						Row(
							modifier = Modifier.fillMaxWidth(),
							verticalAlignment = Alignment.CenterVertically,
						) {
							val title = when {
								item.titleText != null -> item.titleText
								item.titleArgument != null -> stringResource(item.title, item.titleArgument)
								else -> stringResource(item.title)
							}
							Text(
								text = title,
								style = MaterialTheme.typography.titleMedium,
								fontWeight = FontWeight.SemiBold,
								modifier = Modifier.weight(1f),
							)
							if (item.opensSuggestions) {
								TextButton(onClick = onOpenSuggestions) {
									Text(stringResource(R.string.show_all))
								}
							}
						}
						Spacer(modifier = Modifier.height(6.dp))
						LazyRow(
							horizontalArrangement = Arrangement.spacedBy(10.dp),
							modifier = Modifier.fillMaxWidth(),
						) {
							if (item.isLoading) {
								items(6) {
									Box(
										modifier = Modifier
											.width(96.dp)
											.aspectRatio(2f / 3f)
											.clip(RoundedCornerShape(12.dp))
											.background(MaterialTheme.colorScheme.surfaceContainerHigh),
									)
								}
							} else {
								items(item.items.filterIsInstance<MangaListModel>(), key = { it.id }) { m ->
									Column(
										modifier = Modifier
											.width(96.dp)
											.combinedClickable(
												onClick = { onOpenDetails(m.manga) },
												onLongClick = { onDismissManga(m.manga) },
											),
									) {
										AsyncImage(
											model = ImageRequest.Builder(context)
												.data(m.coverUrl)
												.mangaSourceExtra(m.manga.source)
												.build(),
											contentDescription = null,
											contentScale = ContentScale.Crop,
											modifier = Modifier
												.fillMaxWidth()
												.aspectRatio(2f / 3f)
												.clip(RoundedCornerShape(12.dp)),
										)
										Spacer(modifier = Modifier.height(4.dp))
										Text(
											text = m.title,
											style = MaterialTheme.typography.bodySmall,
											maxLines = 2,
											overflow = TextOverflow.Ellipsis,
										)
									}
								}
							}
						}
					}
				}

				is DiscoverPlaceholder -> {
					Box(
						modifier = Modifier
							.fillMaxWidth()
							.aspectRatio(2f / 3f)
							.clip(RoundedCornerShape(12.dp))
							.background(MaterialTheme.colorScheme.surfaceContainerHigh),
					)
				}

				is ListHeader -> {
					Text(
						text = item.getText(context)?.toString().orEmpty(),
						style = MaterialTheme.typography.titleMedium,
						fontWeight = FontWeight.SemiBold,
						modifier = Modifier.padding(top = 6.dp),
					)
				}

				is TipModel -> {
					Surface(
						shape = RoundedCornerShape(16.dp),
						color = MaterialTheme.colorScheme.secondaryContainer,
						modifier = Modifier.fillMaxWidth(),
					) {
						Row(
							modifier = Modifier.padding(14.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = stringResource(item.title),
									style = MaterialTheme.typography.titleSmall,
									fontWeight = FontWeight.SemiBold,
								)
								Text(
									text = stringResource(item.text),
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.onSecondaryContainer,
								)
							}
							TextButton(onClick = onCloseTip) {
								Text(stringResource(item.primaryButtonText))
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
							Spacer(modifier = Modifier.height(12.dp))
							Button(onClick = onOpenManageSources, shape = RoundedCornerShape(50)) {
								Text(stringResource(item.actionStringRes))
							}
						}
					}
				}

				is LoadingState -> {
					Box(
						modifier = Modifier
							.fillMaxWidth()
							.padding(32.dp),
						contentAlignment = Alignment.Center,
					) {
						CircularProgressIndicator()
					}
				}
			}
		}
	}
}

@Composable
private fun DiscoverFilterBar(
	state: DiscoverChips,
	onSelectTab: (DiscoverTab) -> Unit,
	onSelectWindow: (DiscoverWindow) -> Unit,
	onToggleType: (ContentType) -> Unit,
	onToggleGenre: (String) -> Unit,
	onClearFilters: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val haptic = rememberHapticEffect()
	var showFilterDialog by remember { mutableStateOf(false) }

	val activeParts = buildList {
		state.filter.type?.let { add(stringResource(it.titleResId)) }
		state.filter.genre?.let { add(it) }
		if (state.tab == DiscoverTab.TOP && state.window != DiscoverWindow.WEEK) {
			add(stringResource(state.window.titleRes))
		}
	}
	val hasActiveFilters = state.filter.type != null || state.filter.genre != null
	val filterLabel = if (activeParts.isEmpty()) {
		stringResource(R.string.filter)
	} else {
		activeParts.joinToString(" · ")
	}

	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 16.dp, vertical = 8.dp),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Surface(
			shape = CircleShape,
			color = cs.surfaceContainerHigh,
		) {
			Row(
				modifier = Modifier.padding(3.dp),
				horizontalArrangement = Arrangement.spacedBy(2.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				DiscoverTab.entries.forEach { tab ->
					val selected = tab == state.tab
					val bg by animateColorAsState(
						targetValue = if (selected) cs.primary else cs.surfaceContainerHigh,
						label = "tabSegBg",
					)
					val fg by animateColorAsState(
						targetValue = if (selected) cs.onPrimary else cs.onSurfaceVariant,
						label = "tabSegFg",
					)
					Box(
						modifier = Modifier
							.clip(CircleShape)
							.background(bg)
							.clickable {
								haptic(HapticEffect.CONFIRM)
								onSelectTab(tab)
							}
							.padding(horizontal = 14.dp, vertical = 7.dp),
						contentAlignment = Alignment.Center,
					) {
						Text(
							text = stringResource(tab.titleRes),
							style = MaterialTheme.typography.labelLarge,
							fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
							color = fg,
							maxLines = 1,
						)
					}
				}
			}
		}

		Spacer(Modifier.width(8.dp))

		Row(
			horizontalArrangement = Arrangement.spacedBy(6.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Surface(
				shape = CircleShape,
				color = if (hasActiveFilters) cs.primary else cs.surfaceContainerHigh,
				contentColor = if (hasActiveFilters) cs.onPrimary else cs.onSurface,
				modifier = Modifier
					.clip(CircleShape)
					.clickable {
						haptic(HapticEffect.CONFIRM)
						showFilterDialog = true
					},
			) {
				Row(
					modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(6.dp),
				) {
					Icon(
						painter = painterResource(R.drawable.ic_filter_menu),
						contentDescription = null,
						modifier = Modifier.size(18.dp),
					)
					Text(
						text = filterLabel,
						style = MaterialTheme.typography.labelLarge,
						fontWeight = if (hasActiveFilters) FontWeight.Bold else FontWeight.Medium,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}

			if (hasActiveFilters) {
				Surface(
					shape = CircleShape,
					color = cs.surfaceContainerHighest,
					contentColor = cs.onSurfaceVariant,
					modifier = Modifier
						.size(34.dp)
						.clip(CircleShape)
						.clickable {
							haptic(HapticEffect.CONFIRM)
							onClearFilters()
						},
				) {
					Box(contentAlignment = Alignment.Center) {
						Icon(
							painter = painterResource(R.drawable.ic_close),
							contentDescription = stringResource(R.string.reset),
							modifier = Modifier.size(16.dp),
						)
					}
				}
			}
		}
	}

	if (showFilterDialog) {
		DiscoverFilterDialog(
			state = state,
			onSelectWindow = onSelectWindow,
			onToggleType = onToggleType,
			onToggleGenre = onToggleGenre,
			onReset = onClearFilters,
			onDismiss = { showFilterDialog = false },
		)
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiscoverFilterDialog(
	state: DiscoverChips,
	onSelectWindow: (DiscoverWindow) -> Unit,
	onToggleType: (ContentType) -> Unit,
	onToggleGenre: (String) -> Unit,
	onReset: () -> Unit,
	onDismiss: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val haptic = rememberHapticEffect()

	Dialog(
		onDismissRequest = onDismiss,
		properties = DialogProperties(usePlatformDefaultWidth = false),
	) {
		ExpressiveDialogCard(
			icon = painterResource(R.drawable.ic_filter_menu),
			title = stringResource(R.string.filter),
			cornerAction = DialogCornerAction(
				icon = painterResource(R.drawable.ic_check),
				label = stringResource(R.string.done),
				onClick = onDismiss,
			),
			headerTrailing = if (state.filter.type != null || state.filter.genre != null) {
				{
					Surface(
						shape = CircleShape,
						color = cs.surfaceContainerHighest,
						modifier = Modifier
							.clip(CircleShape)
							.clickable {
								haptic(HapticEffect.CONFIRM)
								onReset()
							},
					) {
						Text(
							text = stringResource(R.string.reset),
							style = MaterialTheme.typography.labelMedium,
							fontWeight = FontWeight.Medium,
							color = cs.primary,
							modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
						)
					}
				}
			} else {
				null
			},
		) {
			if (state.tab == DiscoverTab.TOP) {
				Text(
					text = stringResource(R.string.top_charts),
					style = MaterialTheme.typography.labelLarge,
					fontWeight = FontWeight.SemiBold,
					color = cs.primary,
				)
				Spacer(Modifier.height(8.dp))
				FlowRow(
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					DiscoverWindow.entries.forEach { w ->
						FilterPill(
							label = stringResource(w.titleRes),
							selected = w == state.window,
							onClick = {
								haptic(HapticEffect.CONFIRM)
								onSelectWindow(w)
							},
						)
					}
				}
				Spacer(Modifier.height(16.dp))
			}

			if (state.types.isNotEmpty()) {
				Text(
					text = stringResource(R.string.categories),
					style = MaterialTheme.typography.labelLarge,
					fontWeight = FontWeight.SemiBold,
					color = cs.primary,
				)
				Spacer(Modifier.height(8.dp))
				FlowRow(
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					state.types.forEach { type ->
						FilterPill(
							label = stringResource(type.titleResId),
							selected = type == state.filter.type,
							onClick = {
								haptic(HapticEffect.CONFIRM)
								onToggleType(type)
							},
						)
					}
				}
			}

			if (state.genres.isNotEmpty()) {
				Spacer(Modifier.height(16.dp))
				Text(
					text = stringResource(R.string.genres),
					style = MaterialTheme.typography.labelLarge,
					fontWeight = FontWeight.SemiBold,
					color = cs.primary,
				)
				Spacer(Modifier.height(8.dp))
				FlowRow(
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
				) {
					state.genres.forEach { genre ->
						FilterPill(
							label = genre,
							selected = genre == state.filter.genre,
							onClick = {
								haptic(HapticEffect.CONFIRM)
								onToggleGenre(genre)
							},
						)
					}
				}
			}
		}
	}
}

@Composable
private fun FilterPill(
	label: String,
	selected: Boolean,
	onClick: () -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	Surface(
		shape = RoundedCornerShape(14.dp),
		color = if (selected) cs.primaryContainer else cs.surfaceContainerHigh,
		contentColor = if (selected) cs.onPrimaryContainer else cs.onSurface,
		modifier = Modifier
			.clip(RoundedCornerShape(14.dp))
			.clickable(onClick = onClick),
	) {
		Text(
			text = label,
			style = MaterialTheme.typography.labelLarge,
			fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
			modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
		)
	}
}
