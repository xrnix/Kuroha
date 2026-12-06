package app.kuroha.favourites.ui.categories

import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.FavouriteCategory
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.favourites.ui.categories.adapter.AllCategoriesListModel
import app.kuroha.favourites.ui.categories.adapter.CategoryListModel
import app.kuroha.favourites.ui.container.FavouritesContainerViewModel
import app.kuroha.list.ui.model.LoadingState

@AndroidEntryPoint
class FavouriteCategoriesActivity : BaseComposeActivity() {

	private val viewModel by viewModels<FavouritesCategoriesViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setComposeContent {
			FavouriteCategoriesScreen(
				viewModel = viewModel,
				onBack = { finish() },
				onCreateCategory = { router.openFavoriteCategoryCreate() },
				onOpenCategory = { category -> router.openFavorites(category) },
				onEditCategory = { category -> router.openFavoriteCategoryEdit(category.id) },
				onOpenSpecial = { id ->
					when (id) {
						FavouritesContainerViewModel.ID_BOOKMARKS ->
							router.openBookmarks()

						FavouritesContainerViewModel.ID_LOCAL ->
							router.openFavorites(id, getString(R.string.on_device))

						FavouritesContainerViewModel.ID_TRACKING ->
							router.openFavorites(id, getString(R.string.tracking))

						else ->
							router.openFavorites(0L, getString(R.string.all_favourites))
					}
				},
			)
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun FavouriteCategoriesScreen(
	viewModel: FavouritesCategoriesViewModel,
	onBack: () -> Unit,
	onCreateCategory: () -> Unit,
	onOpenCategory: (FavouriteCategory) -> Unit,
	onEditCategory: (FavouriteCategory) -> Unit,
	onOpenSpecial: (Long) -> Unit,
) {
	val context = LocalContext.current
	val content by viewModel.content.collectAsState()
	val snackbarHostState = remember { SnackbarHostState() }
	var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
	var showDeleteConfirm by remember { mutableStateOf(false) }

	LaunchedEffect(viewModel) {
		viewModel.onError.collect { event ->
			val error = event.consume() ?: return@collect
			snackbarHostState.showSnackbar(error.getDisplayMessage(context.resources).toString())
		}
	}

	if (showDeleteConfirm) {
		AlertDialog(
			onDismissRequest = { showDeleteConfirm = false },
			title = { Text(text = stringResource(R.string.remove_category)) },
			text = { Text(text = stringResource(R.string.categories_delete_confirm)) },
			confirmButton = {
				Button(
					onClick = {
						viewModel.deleteCategories(selectedIds)
						selectedIds = emptySet()
						showDeleteConfirm = false
					},
					shape = RoundedCornerShape(50),
				) {
					Text(text = stringResource(R.string.remove))
				}
			},
			dismissButton = {
				TextButton(onClick = { showDeleteConfirm = false }) {
					Text(text = stringResource(android.R.string.cancel))
				}
			},
		)
	}

	val customCategories = remember(content) { content.filterIsInstance<CategoryListModel>() }

	Scaffold(
		topBar = {
			if (selectedIds.isNotEmpty()) {
				TopAppBar(
					title = { Text(text = selectedIds.size.toString()) },
					navigationIcon = {
						IconButton(onClick = { selectedIds = emptySet() }) {
							Icon(
								painter = painterResource(R.drawable.ic_close),
								contentDescription = stringResource(R.string.close),
							)
						}
					},
					actions = {
						IconButton(onClick = {
							viewModel.setIsVisible(selectedIds, true)
							selectedIds = emptySet()
						}) {
							Icon(
								painter = painterResource(R.drawable.ic_visibility),
								contentDescription = stringResource(R.string.show),
							)
						}
						IconButton(onClick = {
							viewModel.setIsVisible(selectedIds, false)
							selectedIds = emptySet()
						}) {
							Icon(
								painter = painterResource(R.drawable.ic_visibility_off),
								contentDescription = stringResource(R.string.hide),
							)
						}
						IconButton(onClick = { showDeleteConfirm = true }) {
							Icon(
								painter = painterResource(R.drawable.ic_delete),
								contentDescription = stringResource(R.string.remove),
							)
						}
					},
				)
			} else {
				TopAppBar(
					title = { Text(text = stringResource(R.string.favourites_categories)) },
					navigationIcon = {
						IconButton(onClick = onBack) {
							Icon(
								painter = painterResource(R.drawable.ic_arrow_back),
								contentDescription = null,
							)
						}
					},
				)
			}
		},
		floatingActionButton = {
			if (selectedIds.isEmpty()) {
				FloatingActionButton(onClick = onCreateCategory) {
					Icon(
						painter = painterResource(R.drawable.ic_add),
						contentDescription = stringResource(R.string.add),
					)
				}
			}
		},
		snackbarHost = { SnackbarHost(snackbarHostState) },
	) { padding ->
		if (content.singleOrNull() is LoadingState) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding),
				contentAlignment = Alignment.Center,
			) {
				CircularProgressIndicator()
			}
		} else {
			LazyColumn(
				contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
				modifier = Modifier
					.fillMaxSize()
					.padding(padding),
			) {
				itemsIndexed(content, key = { _, item ->
					when (item) {
						is AllCategoriesListModel -> "special_${item.id}"
						is CategoryListModel -> "cat_${item.category.id}"
						else -> item.hashCode()
					}
				}) { _, item ->
					when (item) {
						is AllCategoriesListModel -> {
							Surface(
								shape = RoundedCornerShape(16.dp),
								color = MaterialTheme.colorScheme.surfaceContainerLow,
								modifier = Modifier
									.fillMaxWidth()
									.combinedClickable(
										onClick = {
											if (selectedIds.isEmpty()) {
												onOpenSpecial(item.id)
											}
										},
									),
							) {
								Row(
									modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									Column(modifier = Modifier.weight(1f)) {
										Text(
											text = stringResource(item.titleResId),
											style = MaterialTheme.typography.bodyLarge,
											fontWeight = FontWeight.Medium,
										)
										if (item.mangaCount > 0) {
											Text(
												text = pluralStringResource(R.plurals.items, item.mangaCount, item.mangaCount),
												style = MaterialTheme.typography.bodySmall,
												color = MaterialTheme.colorScheme.onSurfaceVariant,
											)
										}
									}
									Switch(
										checked = item.isVisible,
										onCheckedChange = { checked ->
											viewModel.setSpecialCategoryVisible(item.id, checked)
										},
									)
								}
							}
						}

						is CategoryListModel -> {
							val cat = item.category
							val isSelected = cat.id in selectedIds
							val customIdx = customCategories.indexOfFirst { it.category.id == cat.id }

							Surface(
								shape = RoundedCornerShape(16.dp),
								color = if (isSelected) {
									MaterialTheme.colorScheme.secondaryContainer
								} else {
									MaterialTheme.colorScheme.surfaceContainerLow
								},
								border = if (isSelected) {
									BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
								} else {
									null
								},
								modifier = Modifier
									.fillMaxWidth()
									.combinedClickable(
										onClick = {
											if (selectedIds.isNotEmpty()) {
												selectedIds = if (isSelected) selectedIds - cat.id else selectedIds + cat.id
											} else {
												onOpenCategory(cat)
											}
										},
										onLongClick = {
											selectedIds = if (isSelected) selectedIds - cat.id else selectedIds + cat.id
										},
									),
							) {
								Row(
									modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									val coverUrl = item.covers.firstOrNull()?.url
									if (!coverUrl.isNullOrEmpty()) {
										AsyncImage(
											model = coverUrl,
											contentDescription = null,
											contentScale = ContentScale.Crop,
											modifier = Modifier
												.width(38.dp)
												.aspectRatio(2f / 3f)
												.clip(RoundedCornerShape(8.dp)),
										)
										Spacer(modifier = Modifier.width(12.dp))
									}
									Column(modifier = Modifier.weight(1f)) {
										Text(
											text = cat.title,
											style = MaterialTheme.typography.bodyLarge,
											fontWeight = FontWeight.Medium,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
										Text(
											text = pluralStringResource(R.plurals.items, item.mangaCount, item.mangaCount),
											style = MaterialTheme.typography.bodySmall,
											color = MaterialTheme.colorScheme.onSurfaceVariant,
										)
									}
									if (selectedIds.isEmpty()) {
										if (customCategories.size > 1 && customIdx >= 0) {
											IconButton(
												onClick = {
													val reordered = customCategories.toMutableList()
													val moved = reordered.removeAt(customIdx)
													reordered.add(customIdx - 1, moved)
													viewModel.saveOrder(reordered)
												},
												enabled = customIdx > 0,
												modifier = Modifier.size(34.dp),
											) {
												Icon(
													painter = painterResource(R.drawable.ic_arrow_up),
													contentDescription = null,
													modifier = Modifier.size(18.dp),
												)
											}
											IconButton(
												onClick = {
													val reordered = customCategories.toMutableList()
													val moved = reordered.removeAt(customIdx)
													reordered.add(customIdx + 1, moved)
													viewModel.saveOrder(reordered)
												},
												enabled = customIdx < customCategories.lastIndex,
												modifier = Modifier.size(34.dp),
											) {
												Icon(
													painter = painterResource(R.drawable.ic_arrow_down),
													contentDescription = null,
													modifier = Modifier.size(18.dp),
												)
											}
										}
										IconButton(
											onClick = { onEditCategory(cat) },
											modifier = Modifier.size(36.dp),
										) {
											Icon(
												painter = painterResource(R.drawable.ic_edit),
												contentDescription = stringResource(R.string.edit),
												modifier = Modifier.size(18.dp),
											)
										}
									}
								}
							}
						}
					}
				}
			}
		}
	}
}
