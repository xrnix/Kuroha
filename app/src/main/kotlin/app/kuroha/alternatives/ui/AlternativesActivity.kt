package app.kuroha.alternatives.ui

import android.os.Bundle
import android.widget.Toast
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.alternatives.domain.AlternativeSortOrder
import app.kuroha.alternatives.domain.AlternativeSourceScope
import app.kuroha.core.model.getTitle
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.getQuantityStringSafe
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.LoadingFooter
import app.kuroha.list.ui.model.LoadingState
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.ParserMangaSource

@AndroidEntryPoint
class AlternativesActivity : BaseComposeActivity() {

	private val viewModel by viewModels<AlternativesViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.onMigrated.observeEvent(this) {
			Toast.makeText(this, R.string.migration_completed, Toast.LENGTH_SHORT).show()
			router.openDetails(it)
			finishAfterTransition()
		}
		setComposeContent {
			AlternativesScreen(
				viewModel = viewModel,
				onBack = { finish() },
				onOpenDetails = { router.openDetails(it) },
				onOpenSourceSearch = { source, q -> router.openSearch(source, q) },
			)
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlternativesScreen(
	viewModel: AlternativesViewModel,
	onBack: () -> Unit,
	onOpenDetails: (Manga) -> Unit,
	onOpenSourceSearch: (org.koitharu.kotatsu.parsers.model.MangaSource, String) -> Unit,
) {
	val context = LocalContext.current
	val list by viewModel.list.collectAsState()
	val options by viewModel.options.collectAsState()
	val scopeOptions by viewModel.scopeOptions.collectAsState()
	val searchStatus by viewModel.searchStatus.collectAsState()
	val reference by viewModel.referenceManga.collectAsState()
	val snackbarHostState = remember { SnackbarHostState() }

	var searchOpen by remember { mutableStateOf(false) }
	var queryInput by remember(options.query) { mutableStateOf(options.query) }
	var showScopeMenu by remember { mutableStateOf(false) }
	var showSortMenu by remember { mutableStateOf(false) }
	var showFilterMenu by remember { mutableStateOf(false) }
	var migrateTarget by remember { mutableStateOf<Manga?>(null) }

	LaunchedEffect(viewModel) {
		viewModel.onError.collect { event ->
			val error = event.consume() ?: return@collect
			snackbarHostState.showSnackbar(error.getDisplayMessage(context.resources).toString())
		}
	}

	val refSubtitle = remember(reference) {
		buildList {
			add(reference.manga.source.getTitle(context))
			(reference.manga.source as? ParserMangaSource)?.locale?.uppercase()?.let(::add)
			add(
				context.resources.getQuantityStringSafe(
					R.plurals.chapters,
					reference.chaptersCount,
					reference.chaptersCount,
				),
			)
		}.joinToString(" • ")
	}

	migrateTarget?.let { target ->
		AlertDialog(
			onDismissRequest = { migrateTarget = null },
			icon = { Icon(painterResource(R.drawable.ic_replace), contentDescription = null) },
			title = { Text(stringResource(R.string.manga_migration)) },
			text = {
				Text(
					text = stringResource(
						R.string.migrate_confirmation,
						viewModel.manga.title,
						viewModel.manga.source.getTitle(context),
						target.title,
						target.source.getTitle(context),
					),
				)
			},
			confirmButton = {
				Button(
					onClick = {
						migrateTarget = null
						viewModel.migrate(target)
					},
					shape = RoundedCornerShape(50),
				) {
					Text(stringResource(R.string.migrate))
				}
			},
			dismissButton = {
				TextButton(onClick = { migrateTarget = null }) {
					Text(stringResource(android.R.string.cancel))
				}
			},
		)
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = {
					Column {
						Text(
							text = stringResource(R.string.alternatives),
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						Text(
							text = refSubtitle,
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
				},
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
					}
				},
				actions = {
					IconButton(onClick = { searchOpen = !searchOpen }) {
						Icon(
							painter = painterResource(if (searchOpen) R.drawable.ic_close else R.drawable.ic_search),
							contentDescription = stringResource(R.string.search),
						)
					}
					Box {
						IconButton(onClick = { showFilterMenu = true }) {
							Icon(
								painter = painterResource(R.drawable.ic_filter_menu),
								contentDescription = stringResource(R.string.filter),
							)
						}
						DropdownMenu(
							expanded = showFilterMenu,
							onDismissRequest = { showFilterMenu = false },
						) {
							DropdownMenuItem(
								text = { Text(stringResource(R.string.same_language)) },
								trailingIcon = {
									if (options.sameLanguageOnly) Icon(painterResource(R.drawable.ic_check), null)
								},
								onClick = {
									viewModel.setSameLanguageOnly(!options.sameLanguageOnly)
									showFilterMenu = false
								},
							)
							DropdownMenuItem(
								text = { Text(stringResource(R.string.same_content_type)) },
								trailingIcon = {
									if (options.sameContentTypeOnly) Icon(painterResource(R.drawable.ic_check), null)
								},
								onClick = {
									viewModel.setSameContentTypeOnly(!options.sameContentTypeOnly)
									showFilterMenu = false
								},
							)
							DropdownMenuItem(
								text = { Text(stringResource(R.string.has_chapters)) },
								trailingIcon = {
									if (options.hideNoChapters) Icon(painterResource(R.drawable.ic_check), null)
								},
								onClick = {
									viewModel.setHideNoChapters(!options.hideNoChapters)
									showFilterMenu = false
								},
							)
							if (viewModel.hasCustomOptions()) {
								DropdownMenuItem(
									text = { Text(stringResource(R.string.reset)) },
									onClick = {
										viewModel.resetOptions()
										showFilterMenu = false
									},
								)
							}
						}
					}
				},
			)
		},
		snackbarHost = { SnackbarHost(snackbarHostState) },
	) { padding ->
		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(padding),
		) {
			if (searchStatus.isRunning) {
				if (searchStatus.totalSources > 0) {
					LinearProgressIndicator(
						progress = {
							(searchStatus.completedSources.toFloat() / searchStatus.totalSources.coerceAtLeast(1))
								.coerceIn(0f, 1f)
						},
						modifier = Modifier.fillMaxWidth(),
					)
				} else {
					LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
				}
			}

			if (searchOpen) {
				OutlinedTextField(
					value = queryInput,
					onValueChange = { queryInput = it },
					placeholder = { Text(stringResource(R.string.search_manga)) },
					singleLine = true,
					shape = RoundedCornerShape(50),
					keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
					keyboardActions = KeyboardActions(
						onSearch = {
							viewModel.setQuery(queryInput)
							searchOpen = false
						},
					),
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 16.dp, vertical = 8.dp),
				)
			}

			val statusText = when {
				!searchStatus.isRunning -> pluralStringResource(
					R.plurals.search_results_count,
					searchStatus.resultsCount,
					searchStatus.resultsCount,
				)
				searchStatus.totalSources == 0 -> stringResource(R.string.preparing_search)
				else -> stringResource(
					R.string.searching_sources_progress,
					searchStatus.completedSources,
					searchStatus.totalSources,
				)
			}
			val scopeTitle = SourceScopeMenu.title(context, options.sourceScope, scopeOptions)

			Row(
				modifier = Modifier
					.fillMaxWidth()
					.horizontalScroll(rememberScrollState())
					.padding(horizontal = 16.dp, vertical = 6.dp),
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				AssistChip(
					onClick = {},
					label = { Text(statusText) },
				)
				Box {
					FilterChip(
						selected = options.sourceScope != viewModel.defaultScopeForReset(),
						onClick = { showScopeMenu = true },
						label = { Text(scopeTitle) },
					)
					DropdownMenu(
						expanded = showScopeMenu,
						onDismissRequest = { showScopeMenu = false },
					) {
						scopeOptions?.presets?.forEach { preset ->
							val scope = AlternativeSourceScope.Preset(preset.id)
							DropdownMenuItem(
								text = { Text(preset.title) },
								trailingIcon = {
									if (options.sourceScope == scope) Icon(painterResource(R.drawable.ic_check), null)
								},
								onClick = {
									viewModel.setSourceScope(scope)
									showScopeMenu = false
								},
							)
						}
						DropdownMenuItem(
							text = { Text(stringResource(R.string.enabled_sources)) },
							trailingIcon = {
								if (options.sourceScope == AlternativeSourceScope.Enabled) Icon(painterResource(R.drawable.ic_check), null)
							},
							onClick = {
								viewModel.setSourceScope(AlternativeSourceScope.Enabled)
								showScopeMenu = false
							},
						)
						if (scopeOptions?.hasDisabledSources == true) {
							DropdownMenuItem(
								text = { Text(stringResource(R.string.disabled_sources)) },
								trailingIcon = {
									if (options.sourceScope == AlternativeSourceScope.Disabled) Icon(painterResource(R.drawable.ic_check), null)
								},
								onClick = {
									viewModel.setSourceScope(AlternativeSourceScope.Disabled)
									showScopeMenu = false
								},
							)
						}
					}
				}
				Box {
					FilterChip(
						selected = options.sortOrder != AlternativeSortOrder.BEST_MATCH,
						onClick = { showSortMenu = true },
						label = { Text(stringResource(options.sortOrder.titleResId())) },
					)
					DropdownMenu(
						expanded = showSortMenu,
						onDismissRequest = { showSortMenu = false },
					) {
						AlternativeSortOrder.entries.forEach { order ->
							DropdownMenuItem(
								text = { Text(stringResource(order.titleResId())) },
								trailingIcon = {
									if (options.sortOrder == order) Icon(painterResource(R.drawable.ic_check), null)
								},
								onClick = {
									viewModel.setSortOrder(order)
									showSortMenu = false
								},
							)
						}
					}
				}
				if (viewModel.hasCustomOptions()) {
					AssistChip(
						onClick = { viewModel.resetOptions() },
						label = { Text(stringResource(R.string.reset)) },
					)
				}
			}

			LazyColumn(
				contentPadding = PaddingValues(16.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
				modifier = Modifier.fillMaxSize(),
			) {
				items(list, key = { item ->
					when (item) {
						is MangaAlternativeModel -> "alt_${item.manga.id}"
						else -> item.javaClass.simpleName
					}
				}) { item ->
					when (item) {
						is MangaAlternativeModel -> {
							AlternativeMangaCard(
								item = item,
								onOpenDetails = { onOpenDetails(item.manga) },
								onSourceClick = { onOpenSourceSearch(item.manga.source, options.query) },
								onMigrateClick = if (item.isMigrationEnabled && item.chaptersCount > 0) {
									{ migrateTarget = item.manga }
								} else null,
							)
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
							}
						}
					}
				}
			}
		}
	}
}

@Composable
internal fun AlternativeMangaCard(
	item: MangaAlternativeModel,
	onOpenDetails: () -> Unit,
	onSourceClick: () -> Unit,
	onMigrateClick: (() -> Unit)?,
) {
	val context = LocalContext.current
	Surface(
		shape = RoundedCornerShape(18.dp),
		color = MaterialTheme.colorScheme.surfaceContainerLow,
		modifier = Modifier
			.fillMaxWidth()
			.clickable(onClick = onOpenDetails),
	) {
		Row(
			modifier = Modifier.padding(12.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			AsyncImage(
				model = ImageRequest.Builder(context)
					.data(item.manga.coverUrl)
					.mangaSourceExtra(item.manga.source)
					.build(),
				contentDescription = null,
				contentScale = ContentScale.Crop,
				modifier = Modifier
					.width(64.dp)
					.aspectRatio(2f / 3f)
					.clip(RoundedCornerShape(10.dp)),
			)
			Spacer(modifier = Modifier.width(12.dp))
			Column(modifier = Modifier.weight(1f)) {
				Text(
					text = item.manga.title,
					style = MaterialTheme.typography.titleSmall,
					fontWeight = FontWeight.SemiBold,
					maxLines = 2,
					overflow = TextOverflow.Ellipsis,
				)
				Spacer(modifier = Modifier.height(4.dp))
				val chaptersText = buildString {
					append(
						context.resources.getQuantityStringSafe(
							R.plurals.chapters,
							item.chaptersCount,
							item.chaptersCount,
						),
					)
					val diff = item.chaptersDiff
					if (diff != 0) {
						append(if (diff > 0) " (+$diff)" else " ($diff)")
					}
				}
				Text(
					text = chaptersText,
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
				Spacer(modifier = Modifier.height(6.dp))
				Row(
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.spacedBy(8.dp),
				) {
					AssistChip(
						onClick = onSourceClick,
						label = {
							Text(
								text = item.manga.source.getTitle(context),
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						},
					)
					if (onMigrateClick != null) {
						FilledTonalButton(
							onClick = onMigrateClick,
							shape = RoundedCornerShape(50),
							contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
							modifier = Modifier.height(34.dp),
						) {
							Text(
								text = stringResource(R.string.migrate),
								style = MaterialTheme.typography.labelMedium,
							)
						}
					}
				}
			}
		}
	}
}

private fun AlternativeSortOrder.titleResId(): Int = when (this) {
	AlternativeSortOrder.BEST_MATCH -> R.string.best_match
	AlternativeSortOrder.MOST_CHAPTERS -> R.string.most_chapters
	AlternativeSortOrder.CLOSEST_CHAPTER_COUNT -> R.string.closest_chapter_count
	AlternativeSortOrder.SOURCE_PRIORITY -> R.string.source_priority
}
