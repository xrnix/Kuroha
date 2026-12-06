package app.kuroha.search.ui.multi

import android.os.Build
import android.os.Bundle
import androidx.activity.viewModels
import androidx.collection.MutableLongSet
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ShareHelper
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.list.ui.model.ButtonFooter
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.LoadingFooter
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.list.ui.model.MangaListModel
import app.kuroha.search.domain.SearchKind
import org.koitharu.kotatsu.parsers.model.Manga
import javax.inject.Inject

@AndroidEntryPoint
class SearchActivity : BaseComposeActivity() {

	@Inject
	lateinit var settings: AppSettings

	private val viewModel by viewModels<SearchViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val titleStr = when (viewModel.kind) {
			SearchKind.SIMPLE,
			SearchKind.TITLE -> viewModel.query

			SearchKind.AUTHOR -> getString(
				R.string.inline_preference_pattern,
				getString(R.string.author),
				viewModel.query,
			)

			SearchKind.TAG -> getString(
				R.string.inline_preference_pattern,
				getString(R.string.genre),
				viewModel.query,
			)
		}

		setComposeContent {
			GlobalSearchScreen(
				titleText = titleStr,
				viewModel = viewModel,
				onBack = { finish() },
				onOpenManga = { router.openDetails(it.toMangaWithOverride()) },
				onOpenSourceResults = { item ->
					if (item.listFilter == null) {
						router.openSearch(item.source, viewModel.query)
					} else {
						router.openList(item.source, item.listFilter, item.sortOrder)
					}
				},
				onSwitchKind = { newKind ->
					if (newKind != viewModel.kind) {
						router.openSearch(query = viewModel.query, kind = newKind)
						if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
							overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out, 0)
						} else {
							@Suppress("DEPRECATION")
							overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
						}
						finishAfterTransition()
					}
				},
				onShareSelected = { ids -> ShareHelper(this).shareMangaLinks(collectSelected(ids)) },
				onFavouriteSelected = { ids -> router.showFavoriteDialog(collectSelected(ids)) },
				onDownloadSelected = { ids -> router.showDownloadDialog(collectSelected(ids), window.decorView) },
			)
		}
	}

	private fun collectSelected(ids: Set<Long>): Set<Manga> {
		val longSet = MutableLongSet(ids.size)
		ids.forEach { longSet.add(it) }
		return viewModel.getItems(longSet)
	}
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun GlobalSearchScreen(
	titleText: String,
	viewModel: SearchViewModel,
	onBack: () -> Unit,
	onOpenManga: (MangaListModel) -> Unit,
	onOpenSourceResults: (SearchResultsListModel) -> Unit,
	onSwitchKind: (SearchKind) -> Unit,
	onShareSelected: (Set<Long>) -> Unit,
	onFavouriteSelected: (Set<Long>) -> Unit,
	onDownloadSelected: (Set<Long>) -> Unit,
) {
	val context = LocalContext.current
	val list by viewModel.list.collectAsState()
	val snackbarHostState = remember { SnackbarHostState() }
	var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
	var menuExpanded by remember { mutableStateOf(false) }
	var pinnedOnly by remember { mutableStateOf(false) }
	var hideEmpty by remember { mutableStateOf(false) }

	LaunchedEffect(viewModel) {
		viewModel.onError.collect { event ->
			val error = event.consume() ?: return@collect
			snackbarHostState.showSnackbar(error.getDisplayMessage(context.resources).toString())
		}
	}

	Scaffold(
		topBar = {
			if (selectedIds.isNotEmpty()) {
				TopAppBar(
					title = { Text(selectedIds.size.toString()) },
					navigationIcon = {
						IconButton(onClick = { selectedIds = emptySet() }) {
							Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.close))
						}
					},
					actions = {
						IconButton(onClick = {
							onFavouriteSelected(selectedIds)
							selectedIds = emptySet()
						}) {
							Icon(painterResource(R.drawable.ic_heart), contentDescription = stringResource(R.string.add_to_favourites))
						}
						IconButton(onClick = {
							onDownloadSelected(selectedIds)
							selectedIds = emptySet()
						}) {
							Icon(painterResource(R.drawable.ic_download), contentDescription = stringResource(R.string.save))
						}
						IconButton(onClick = {
							onShareSelected(selectedIds)
							selectedIds = emptySet()
						}) {
							Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share))
						}
					},
				)
			} else {
				TopAppBar(
					title = {
						Column {
							Text(text = titleText, maxLines = 1, overflow = TextOverflow.Ellipsis)
							Text(
								text = stringResource(R.string.search_results),
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
							)
						}
					},
					navigationIcon = {
						IconButton(onClick = onBack) {
							Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
						}
					},
					actions = {
						Box {
							IconButton(onClick = { menuExpanded = true }) {
								Icon(painterResource(R.drawable.ic_more_horiz), contentDescription = null)
							}
							DropdownMenu(
								expanded = menuExpanded,
								onDismissRequest = { menuExpanded = false },
							) {
								DropdownMenuItem(
									text = { Text(stringResource(R.string.pinned_sources_only)) },
									trailingIcon = {
										if (pinnedOnly) Icon(painterResource(R.drawable.ic_check), null)
									},
									onClick = {
										pinnedOnly = !pinnedOnly
										viewModel.setPinnedOnly(pinnedOnly)
										menuExpanded = false
									},
								)
								DropdownMenuItem(
									text = { Text(stringResource(R.string.hide_empty_sources)) },
									trailingIcon = {
										if (hideEmpty) Icon(painterResource(R.drawable.ic_check), null)
									},
									onClick = {
										hideEmpty = !hideEmpty
										viewModel.setHideEmpty(hideEmpty)
										menuExpanded = false
									},
								)
								listOf(
									SearchKind.SIMPLE to R.string.simple,
									SearchKind.TITLE to R.string.name,
									SearchKind.AUTHOR to R.string.author,
									SearchKind.TAG to R.string.genre,
								).forEach { (kind, labelRes) ->
									DropdownMenuItem(
										text = { Text(stringResource(labelRes)) },
										trailingIcon = {
											if (viewModel.kind == kind) Icon(painterResource(R.drawable.ic_check), null)
										},
										onClick = {
											menuExpanded = false
											onSwitchKind(kind)
										},
									)
								}
							}
						}
					},
				)
			}
		},
		snackbarHost = { SnackbarHost(snackbarHostState) },
	) { padding ->
		LazyColumn(
			contentPadding = PaddingValues(vertical = 12.dp),
			verticalArrangement = Arrangement.spacedBy(16.dp),
			modifier = Modifier
				.fillMaxSize()
				.padding(padding),
		) {
			items(list, key = { item ->
				when (item) {
					is SearchResultsListModel -> "sr_${item.source.name}_${item.titleResId}"
					else -> item.javaClass.simpleName
				}
			}) { item ->
				when (item) {
					is SearchResultsListModel -> {
						Column(modifier = Modifier.fillMaxWidth()) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.clickable { onOpenSourceResults(item) }
									.padding(horizontal = 16.dp, vertical = 6.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Text(
									text = item.getTitle(context),
									style = MaterialTheme.typography.titleMedium,
									fontWeight = FontWeight.SemiBold,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									modifier = Modifier.weight(1f),
								)
								TextButton(onClick = { onOpenSourceResults(item) }) {
									Text(text = stringResource(R.string.show_all))
								}
							}
							if (item.error != null) {
								Text(
									text = item.error.getDisplayMessage(context.resources).toString(),
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.error,
									modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
								)
							} else if (item.list.isEmpty()) {
								Text(
									text = stringResource(R.string.nothing_found),
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
									modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
								)
							} else {
								LazyRow(
									contentPadding = PaddingValues(horizontal = 16.dp),
									horizontalArrangement = Arrangement.spacedBy(10.dp),
								) {
									items(item.list, key = { it.id }) { mangaItem ->
										val isSelected = mangaItem.id in selectedIds
										Column(
											modifier = Modifier
												.width(108.dp)
												.combinedClickable(
													onClick = {
														if (selectedIds.isNotEmpty()) {
															selectedIds = if (isSelected) selectedIds - mangaItem.id else selectedIds + mangaItem.id
														} else {
															onOpenManga(mangaItem)
														}
													},
													onLongClick = {
														selectedIds = if (isSelected) selectedIds - mangaItem.id else selectedIds + mangaItem.id
													},
												),
										) {
											Surface(
												shape = RoundedCornerShape(12.dp),
												border = if (isSelected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
												modifier = Modifier
													.fillMaxWidth()
													.aspectRatio(2f / 3f),
											) {
												AsyncImage(
													model = ImageRequest.Builder(context)
														.data(mangaItem.coverUrl)
														.mangaSourceExtra(mangaItem.manga.source)
														.build(),
													contentDescription = null,
													contentScale = ContentScale.Crop,
													modifier = Modifier
														.fillMaxSize()
														.clip(RoundedCornerShape(12.dp)),
												)
											}
											Spacer(modifier = Modifier.height(6.dp))
											Text(
												text = mangaItem.title,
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

					is ButtonFooter -> {
						FilledTonalButton(
							onClick = { viewModel.continueSearch() },
							shape = RoundedCornerShape(50),
							modifier = Modifier
								.fillMaxWidth()
								.padding(horizontal = 16.dp),
						) {
							Text(text = stringResource(item.textResId))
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
								Button(
									onClick = { viewModel.continueSearch() },
									shape = RoundedCornerShape(50),
								) {
									Text(text = stringResource(item.actionStringRes))
								}
							}
						}
					}
				}
			}
		}
	}
}
