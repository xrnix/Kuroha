package org.koitharu.kotatsu.favourites.ui.categories

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.core.util.ext.sortedByOrdinal
import org.koitharu.kotatsu.favourites.ui.categories.adapter.AllCategoriesListModel
import org.koitharu.kotatsu.favourites.ui.categories.adapter.CategoryListModel
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.list.ui.model.EmptyState
import org.koitharu.kotatsu.list.ui.model.LoadingState
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SettingsItem
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem

@AndroidEntryPoint
class FavouriteCategoriesActivity : AppCompatActivity() {

	private val viewModel by viewModels<FavouritesCategoriesViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		viewModel.onError.observeEvent(this) { error ->
			Toast.makeText(this, error.getDisplayMessage(resources), Toast.LENGTH_SHORT).show()
		}
		setContent {
			KurohaTheme {
				FavouriteCategoriesScreen()
			}
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun FavouriteCategoriesScreen() {
		val items by viewModel.content.collectAsState()
		val defaultCategoryId by viewModel.defaultCategoryId.collectAsState()
		val snackbarHostState = remember { SnackbarHostState() }

		var editorState by remember { mutableStateOf<EditorState?>(null) }
		var deleteTarget by remember { mutableStateOf<FavouriteCategory?>(null) }

		val allModel = items.filterIsInstance<AllCategoriesListModel>().firstOrNull()
		val categoryModels = items.filterIsInstance<CategoryListModel>()
		val isLoading = items.any { it is LoadingState }
		val isEmpty = items.any { it is EmptyState }

		Scaffold(
			snackbarHost = { SnackbarHost(snackbarHostState) },
			topBar = {
				TopAppBar(
					title = {
						Text(
							text = stringResource(R.string.favourites_categories),
							fontWeight = FontWeight.SemiBold,
						)
					},
					navigationIcon = {
						FilledTonalIconButton(
							onClick = ::finish,
							modifier = Modifier.padding(start = 8.dp, end = 4.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_arrow_back),
								contentDescription = null,
								modifier = Modifier.size(20.dp),
							)
						}
					},
				)
			},
			floatingActionButton = {
				FloatingActionButton(
					onClick = { editorState = EditorState.Create },
				) {
					Icon(
						painter = painterResource(R.drawable.ic_add),
						contentDescription = stringResource(R.string.create_category),
					)
				}
			},
		) { innerPadding ->
			when {
				isLoading -> {
					Box(
						modifier = Modifier
							.fillMaxSize()
							.padding(innerPadding),
						contentAlignment = Alignment.Center,
					) {
						LoadingIndicator()
					}
				}

				isEmpty -> {
					Box(
						modifier = Modifier
							.fillMaxSize()
							.padding(innerPadding)
							.padding(24.dp),
						contentAlignment = Alignment.Center,
					) {
						Column(
							horizontalAlignment = Alignment.CenterHorizontally,
							verticalArrangement = Arrangement.spacedBy(12.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_empty_favourites),
								contentDescription = null,
								tint = MaterialTheme.colorScheme.onSurfaceVariant,
								modifier = Modifier.size(56.dp),
							)
							Text(
								text = stringResource(R.string.empty_favourite_categories),
								style = MaterialTheme.typography.titleMedium,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
							)
							Button(onClick = { editorState = EditorState.Create }) {
								Icon(
									painter = painterResource(R.drawable.ic_add),
									contentDescription = null,
									modifier = Modifier.size(18.dp),
								)
								Spacer(Modifier.width(8.dp))
								Text(stringResource(R.string.create_category))
							}
						}
					}
				}

				else -> {
					LazyColumn(
						modifier = Modifier
							.fillMaxSize()
							.padding(innerPadding),
						contentPadding = PaddingValues(
							start = 16.dp,
							end = 16.dp,
							top = 8.dp,
							bottom = 96.dp,
						),
						verticalArrangement = Arrangement.spacedBy(10.dp),
					) {
						if (allModel != null) {
							item(key = "all_categories") {
								AllCategoriesCard(
									model = allModel,
									onToggleVisible = viewModel::setAllCategoriesVisible,
								)
							}
						}

						itemsIndexed(
							items = categoryModels,
							key = { _, model -> model.category.id },
						) { index, model ->
							CategoryCard(
								model = model,
								isDefault = model.category.id == defaultCategoryId,
								canMoveUp = index > 0,
								canMoveDown = index < categoryModels.lastIndex,
								onClick = { editorState = EditorState.Edit(model.category) },
								onToggleDefault = { viewModel.setDefaultCategory(model.category.id) },
								onToggleVisible = {
									viewModel.setIsVisible(
										setOf(model.category.id),
										!model.category.isVisibleInLibrary,
									)
								},
								onMoveUp = { viewModel.moveCategory(model.category.id, -1) },
								onMoveDown = { viewModel.moveCategory(model.category.id, +1) },
							)
						}
					}
				}
			}
		}

		editorState?.let { state ->
			CategoryEditorSheet(
				state = state,
				isTrackerSectionVisible = viewModel.isTrackerSectionVisible,
				onSave = { title, order, track, visible ->
					when (state) {
						is EditorState.Create -> viewModel.createCategory(title, order, track, visible)
						is EditorState.Edit -> viewModel.updateCategory(state.category.id, title, order, track, visible)
					}
					editorState = null
				},
				onRequestDelete = if (state is EditorState.Edit) {
					{
						deleteTarget = state.category
						editorState = null
					}
				} else {
					null
				},
				onDismiss = { editorState = null },
			)
		}

		deleteTarget?.let { category ->
			AlertDialog(
				onDismissRequest = { deleteTarget = null },
				title = { Text(stringResource(R.string.delete)) },
				text = { Text(category.title) },
				confirmButton = {
					TextButton(
						onClick = {
							viewModel.deleteCategory(category.id)
							deleteTarget = null
						},
						colors = ButtonDefaults.textButtonColors(
							contentColor = MaterialTheme.colorScheme.error,
						),
					) {
						Text(stringResource(R.string.delete))
					}
				},
				dismissButton = {
					TextButton(onClick = { deleteTarget = null }) {
						Text(stringResource(android.R.string.cancel))
					}
				},
			)
		}
	}

	@Composable
	private fun AllCategoriesCard(
		model: AllCategoriesListModel,
		onToggleVisible: (Boolean) -> Unit,
	) {
		Surface(
			color = MaterialTheme.colorScheme.surfaceContainerHigh,
			shape = RoundedCornerShape(20.dp),
			modifier = Modifier.fillMaxWidth(),
		) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = stringResource(R.string.all_favourites),
						style = MaterialTheme.typography.titleMedium,
						fontWeight = FontWeight.SemiBold,
					)
					Text(
						text = "${model.mangaCount}",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
					)
				}
				Switch(
					checked = model.isVisible,
					onCheckedChange = onToggleVisible,
				)
			}
		}
	}

	@Composable
	private fun CategoryCard(
		model: CategoryListModel,
		isDefault: Boolean,
		canMoveUp: Boolean,
		canMoveDown: Boolean,
		onClick: () -> Unit,
		onToggleDefault: () -> Unit,
		onToggleVisible: () -> Unit,
		onMoveUp: () -> Unit,
		onMoveDown: () -> Unit,
	) {
		val category = model.category
		Surface(
			color = MaterialTheme.colorScheme.surfaceContainerLow,
			shape = RoundedCornerShape(20.dp),
			modifier = Modifier
				.fillMaxWidth()
				.alpha(if (category.isVisibleInLibrary) 1f else 0.65f)
				.clip(RoundedCornerShape(20.dp))
				.clickable(onClick = onClick),
		) {
			Row(
				modifier = Modifier
					.fillMaxWidth()
					.padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = category.title,
						style = MaterialTheme.typography.titleMedium,
						fontWeight = FontWeight.Medium,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
					Text(
						text = "${model.mangaCount} • ${stringResource(category.order.titleResId)}",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}

				IconButton(onClick = onToggleDefault) {
					Icon(
						painter = painterResource(
							if (isDefault) R.drawable.ic_star_rate else R.drawable.ic_star_rate_outline,
						),
						contentDescription = stringResource(R.string.default_category),
						tint = if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
						modifier = Modifier.size(20.dp),
					)
				}

				IconButton(onClick = onToggleVisible) {
					Icon(
						painter = painterResource(
							if (category.isVisibleInLibrary) R.drawable.ic_eye else R.drawable.ic_eye_off,
						),
						contentDescription = stringResource(R.string.show_on_shelf),
						tint = if (category.isVisibleInLibrary) {
							MaterialTheme.colorScheme.onSurface
						} else {
							MaterialTheme.colorScheme.onSurfaceVariant
						},
						modifier = Modifier.size(20.dp),
					)
				}

				IconButton(onClick = onMoveUp, enabled = canMoveUp) {
					Icon(
						painter = painterResource(R.drawable.ic_arrow_up),
						contentDescription = null,
						modifier = Modifier.size(20.dp),
					)
				}

				IconButton(onClick = onMoveDown, enabled = canMoveDown) {
					Icon(
						painter = painterResource(R.drawable.ic_arrow_up),
						contentDescription = null,
						modifier = Modifier.size(20.dp).rotate(180f),
					)
				}
			}
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun CategoryEditorSheet(
		state: EditorState,
		isTrackerSectionVisible: Boolean,
		onSave: (title: String, order: ListSortOrder, track: Boolean, visible: Boolean) -> Unit,
		onRequestDelete: (() -> Unit)?,
		onDismiss: () -> Unit,
	) {
		val existing = (state as? EditorState.Edit)?.category
		var title by remember(state) { mutableStateOf(existing?.title.orEmpty()) }
		var sortOrder by remember(state) { mutableStateOf(existing?.order ?: ListSortOrder.NEWEST) }
		var trackEnabled by remember(state) { mutableStateOf(existing?.isTrackingEnabled ?: true) }
		var visibleInLib by remember(state) { mutableStateOf(existing?.isVisibleInLibrary ?: true) }
		var showSortPicker by remember { mutableStateOf(false) }

		ModalBottomSheet(
			onDismissRequest = onDismiss,
			sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
			shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
			containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 20.dp)
					.padding(bottom = 24.dp),
			) {
				Text(
					text = stringResource(
						if (existing == null) R.string.create_category else R.string.edit,
					),
					style = MaterialTheme.typography.headlineSmall,
					fontWeight = FontWeight.SemiBold,
				)
				Spacer(Modifier.height(14.dp))

				OutlinedTextField(
					value = title,
					onValueChange = { if (it.length <= 120) title = it },
					label = { Text(stringResource(R.string.name)) },
					singleLine = true,
					shape = RoundedCornerShape(18.dp),
					modifier = Modifier.fillMaxWidth(),
				)
				Spacer(Modifier.height(12.dp))

				SettingsItem(
					title = stringResource(R.string.sort_order),
					subtitle = stringResource(sortOrder.titleResId),
					icon = R.drawable.ic_sort,
					shape = RoundedCornerShape(20.dp),
					modifier = Modifier.fillMaxWidth(),
					onClick = { showSortPicker = !showSortPicker },
				)

				if (showSortPicker) {
					Spacer(Modifier.height(6.dp))
					Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
						ListSortOrder.FAVORITES.sortedByOrdinal().forEach { order ->
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.heightIn(min = 44.dp)
									.clip(RoundedCornerShape(14.dp))
									.clickable {
										sortOrder = order
										showSortPicker = false
									}
									.padding(horizontal = 12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								RadioButton(selected = order == sortOrder, onClick = null)
								Text(
									text = stringResource(order.titleResId),
									style = MaterialTheme.typography.bodyMedium,
									modifier = Modifier.padding(start = 10.dp),
								)
							}
						}
					}
				}

				Spacer(Modifier.height(8.dp))
				SettingsGroup(title = stringResource(R.string.options)) {
					if (isTrackerSectionVisible) {
						item { pos ->
							SwitchSettingsItem(
								title = stringResource(R.string.check_for_new_chapters),
								subtitle = stringResource(R.string.category_tracker_summary),
								icon = R.drawable.ic_updated,
								checked = trackEnabled,
								onCheckedChange = { trackEnabled = it },
								shape = pos.shape,
								modifier = Modifier.fillMaxWidth(),
							)
						}
					}
					item { pos ->
						SwitchSettingsItem(
							title = stringResource(R.string.show_on_shelf),
							subtitle = stringResource(R.string.category_shelf_summary),
							icon = R.drawable.ic_eye,
							checked = visibleInLib,
							onCheckedChange = { visibleInLib = it },
							shape = pos.shape,
							modifier = Modifier.fillMaxWidth(),
						)
					}
				}

				Spacer(Modifier.height(16.dp))
				Row(
					modifier = Modifier.fillMaxWidth(),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					if (onRequestDelete != null) {
						OutlinedButton(
							onClick = onRequestDelete,
							colors = ButtonDefaults.outlinedButtonColors(
								contentColor = MaterialTheme.colorScheme.error,
							),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_delete),
								contentDescription = null,
								modifier = Modifier.size(18.dp),
							)
							Spacer(Modifier.width(6.dp))
							Text(stringResource(R.string.delete))
						}
					}
					Spacer(Modifier.weight(1f))
					TextButton(onClick = onDismiss) {
						Text(stringResource(android.R.string.cancel))
					}
					Button(
						enabled = title.isNotBlank(),
						onClick = { onSave(title, sortOrder, trackEnabled, visibleInLib) },
					) {
						Text(stringResource(R.string.save))
					}
				}
			}
		}
	}

	private sealed interface EditorState {
		data object Create : EditorState
		data class Edit(val category: FavouriteCategory) : EditorState
	}
}
