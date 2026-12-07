package app.kuroha.explore.ui

import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.collection.MutableLongSet
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.LocalMangaSource
import app.kuroha.core.model.getSummary
import app.kuroha.core.model.getTitle
import app.kuroha.core.nav.router
import app.kuroha.core.parser.external.ExternalMangaSource
import app.kuroha.core.parser.favicon.faviconUri
import app.kuroha.core.ui.dialog.BigButtonsAlertDialog
import app.kuroha.core.util.ext.addMenuProvider
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.explore.ui.model.ExploreButtons
import app.kuroha.explore.ui.model.MangaSourceItem
import app.kuroha.explore.ui.model.RecommendationsItem
import app.kuroha.explore.ui.preset.SourcePresetListActivity
import app.kuroha.list.ui.model.EmptyHint
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.settings.compose.KurohaTheme
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.ParserMangaSource

@AndroidEntryPoint
class ExploreFragment : Fragment() {

	private val viewModel by viewModels<ExploreViewModel>()

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		addMenuProvider(ExploreMenuProvider(requireContext(), router))
		viewModel.onError.observeEvent(viewLifecycleOwner) { e ->
			Toast.makeText(requireContext(), e.getDisplayMessage(resources), Toast.LENGTH_SHORT).show()
		}
		viewModel.onOpenManga.observeEvent(viewLifecycleOwner) { manga ->
			router.openDetails(manga)
		}
		viewModel.onShowSuggestionsTip.observeEvent(viewLifecycleOwner) {
			showSuggestionsTip()
		}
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
					ExploreScreen(
						viewModel = viewModel,
						onOpenLocal = { router.openList(LocalMangaSource, null, null) },
						onOpenDownloads = { router.openDownloads() },
						onOpenPresets = { startActivity(Intent(requireContext(), SourcePresetListActivity::class.java)) },
						onOpenSuggestions = { router.openSuggestions() },
						onOpenManageSources = { router.openManageSources() },
						onOpenCatalog = { router.openSourcesCatalog() },
						onOpenSource = { router.openList(it.source, null, null) },
						onOpenManga = { router.openDetails(it) },
						onOpenSourceSettings = { router.openSourceSettings(it) },
						onUninstallExternal = ::uninstallExternalSource,
					)
				}
			}
		}
	}

	private fun showSuggestionsTip() {
		val listener = DialogInterface.OnClickListener { _, which ->
			viewModel.respondSuggestionTip(which == DialogInterface.BUTTON_POSITIVE)
		}
		BigButtonsAlertDialog.Builder(requireContext())
			.setIcon(R.drawable.ic_suggestion)
			.setTitle(R.string.suggestions_enable_prompt)
			.setPositiveButton(R.string.enable, listener)
			.setNegativeButton(R.string.no_thanks, listener)
			.create()
			.show()
	}

	private fun uninstallExternalSource(source: ExternalMangaSource) {
		val uri = Uri.fromParts("package", source.packageName, null)
		val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			Intent.ACTION_DELETE
		} else {
			@Suppress("DEPRECATION")
			Intent.ACTION_UNINSTALL_PACKAGE
		}
		context?.startActivity(Intent(action, uri))
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExploreScreen(
	viewModel: ExploreViewModel,
	onOpenLocal: () -> Unit,
	onOpenDownloads: () -> Unit,
	onOpenPresets: () -> Unit,
	onOpenSuggestions: () -> Unit,
	onOpenManageSources: () -> Unit,
	onOpenCatalog: () -> Unit,
	onOpenSource: (MangaSourceItem) -> Unit,
	onOpenManga: (Manga) -> Unit,
	onOpenSourceSettings: (app.kuroha.core.model.MangaSourceInfo) -> Unit,
	onUninstallExternal: (ExternalMangaSource) -> Unit,
) {
	val context = LocalContext.current
	val cs = MaterialTheme.colorScheme
	val content by viewModel.content.collectAsState()
	val isGrid by viewModel.isGrid.collectAsState()
	val isAllEnabled by viewModel.isAllSourcesEnabled.collectAsState()
	var selectedIds by remember { mutableStateOf(emptySet<Long>()) }

	Column(
		modifier = Modifier
			.fillMaxSize()
			.navigationBarsPadding(),
	) {
		if (selectedIds.isNotEmpty()) {
			val longSet = MutableLongSet(selectedIds.size).apply { selectedIds.forEach { add(it) } }
			val selectedSources = viewModel.sourcesSnapshot(longSet)
			val isSingle = selectedSources.size == 1
			val allUnpinned = selectedSources.all { !it.isPinned }
			val canDisable = !isAllEnabled && selectedSources.all { it.mangaSource is ParserMangaSource }
			val canUninstall = selectedSources.all { it.mangaSource is ExternalMangaSource }

			Surface(
				color = cs.secondaryContainer,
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
						viewModel.setSourcesPinned(selectedSources, isPinned = allUnpinned)
						selectedIds = emptySet()
					}) {
						Icon(painter = painterResource(R.drawable.ic_pin), contentDescription = null)
					}
					if (isSingle) {
						IconButton(onClick = {
							selectedSources.singleOrNull()?.let(onOpenSourceSettings)
							selectedIds = emptySet()
						}) {
							Icon(painterResource(R.drawable.ic_settings), contentDescription = stringResource(R.string.settings))
						}
					}
					if (canDisable) {
						IconButton(onClick = {
							viewModel.disableSources(selectedSources)
							selectedIds = emptySet()
						}) {
							Icon(painterResource(R.drawable.ic_visibility_off), contentDescription = stringResource(R.string.hide))
						}
					}
					if (canUninstall) {
						IconButton(onClick = {
							selectedSources.forEach { (it.mangaSource as? ExternalMangaSource)?.let(onUninstallExternal) }
							selectedIds = emptySet()
						}) {
							Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.remove))
						}
					}
				}
			}
		}

		LazyVerticalGrid(
			columns = if (isGrid) GridCells.Adaptive(minSize = 96.dp) else GridCells.Fixed(1),
			contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
			horizontalArrangement = Arrangement.spacedBy(8.dp),
			verticalArrangement = Arrangement.spacedBy(8.dp),
			modifier = Modifier.fillMaxSize(),
		) {
			items(
				items = content,
				key = { item ->
					when (item) {
						is MangaSourceItem -> "src_${item.id}"
						is ListHeader -> "hdr_${item.hashCode()}"
						is ExploreButtons -> "btns"
						is RecommendationsItem -> "recs"
						else -> item.javaClass.simpleName
					}
				},
				span = { item ->
					if (isGrid && item is MangaSourceItem) GridItemSpan(1) else GridItemSpan(maxLineSpan)
				},
			) { item ->
				when (item) {
					is ExploreButtons -> {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(bottom = 6.dp),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							ExploreActionCard(
								iconRes = R.drawable.ic_storage,
								label = stringResource(R.string.local_storage),
								onClick = onOpenLocal,
								modifier = Modifier.weight(1f),
							)
							ExploreActionCard(
								iconRes = R.drawable.ic_list_group,
								label = item.activePresetName ?: stringResource(R.string.tap_grid_presets),
								onClick = onOpenPresets,
								modifier = Modifier.weight(1f),
							)
							ExploreActionCard(
								iconRes = R.drawable.ic_download,
								label = stringResource(R.string.downloads),
								onClick = onOpenDownloads,
								modifier = Modifier.weight(1f),
							)
							ExploreActionCard(
								iconRes = R.drawable.ic_dice,
								label = stringResource(R.string.random),
								isLoading = item.isRandomLoading,
								onClick = { viewModel.openRandom() },
								modifier = Modifier.weight(1f),
							)
						}
					}

					is RecommendationsItem -> {
						LazyRow(
							horizontalArrangement = Arrangement.spacedBy(10.dp),
							modifier = Modifier.fillMaxWidth(),
						) {
							items(item.manga, key = { it.id }) { m ->
								Column(
									modifier = Modifier
										.width(96.dp)
										.clickable { onOpenManga(m.manga) },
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
											.clip(RoundedCornerShape(12.dp))
											.background(cs.surfaceContainerHigh),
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

					is ListHeader -> {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(top = 6.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = item.getText(context)?.toString().orEmpty(),
								style = MaterialTheme.typography.titleMedium,
								fontWeight = FontWeight.SemiBold,
								modifier = Modifier.weight(1f),
							)
							if (item.secondaryButtonTextRes != 0) {
								TextButton(onClick = onOpenCatalog) {
									Text(stringResource(item.secondaryButtonTextRes))
								}
							}
							if (item.buttonTextRes != 0) {
								TextButton(onClick = {
									if (item.payload == R.id.nav_suggestions) onOpenSuggestions()
									else onOpenManageSources()
								}) {
									Text(stringResource(item.buttonTextRes))
								}
							}
						}
					}

					is MangaSourceItem -> {
						val isSelected = item.id in selectedIds
						Surface(
							shape = RoundedCornerShape(16.dp),
							color = if (isSelected) cs.secondaryContainer else cs.surfaceContainer,
							border = if (isSelected) BorderStroke(2.dp, cs.primary) else null,
							modifier = Modifier
								.fillMaxWidth()
								.combinedClickable(
									onClick = {
										if (selectedIds.isNotEmpty()) {
											selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
										} else {
											onOpenSource(item)
										}
									},
									onLongClick = {
										selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
									},
								),
						) {
							if (isGrid) {
								Column(
									modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
									horizontalAlignment = Alignment.CenterHorizontally,
								) {
									AsyncImage(
										model = ImageRequest.Builder(context)
											.data(item.source.mangaSource.faviconUri())
											.build(),
										contentDescription = null,
										contentScale = ContentScale.Fit,
										modifier = Modifier
											.size(48.dp)
											.clip(RoundedCornerShape(12.dp))
											.background(cs.surfaceContainerHigh),
									)
									Spacer(modifier = Modifier.height(8.dp))
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.Center,
									) {
										if (item.source.isPinned) {
											Icon(
												painter = painterResource(R.drawable.ic_pin_small),
												contentDescription = null,
												tint = cs.primary,
												modifier = Modifier.size(12.dp),
											)
											Spacer(modifier = Modifier.width(2.dp))
										}
										Text(
											text = item.source.getTitle(context),
											style = MaterialTheme.typography.labelMedium,
											textAlign = TextAlign.Center,
											maxLines = 2,
											overflow = TextOverflow.Ellipsis,
										)
									}
								}
							} else {
								Row(
									modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
									verticalAlignment = Alignment.CenterVertically,
								) {
									AsyncImage(
										model = ImageRequest.Builder(context)
											.data(item.source.mangaSource.faviconUri())
											.build(),
										contentDescription = null,
										contentScale = ContentScale.Crop,
										modifier = Modifier
											.size(40.dp)
											.clip(RoundedCornerShape(10.dp))
											.background(cs.surfaceContainerHigh),
									)
									Spacer(modifier = Modifier.width(14.dp))
									Column(modifier = Modifier.weight(1f)) {
										Row(verticalAlignment = Alignment.CenterVertically) {
											if (item.source.isPinned) {
												Icon(
													painter = painterResource(R.drawable.ic_pin_small),
													contentDescription = null,
													tint = cs.primary,
													modifier = Modifier.size(14.dp),
												)
												Spacer(modifier = Modifier.width(4.dp))
											}
											Text(
												text = item.source.getTitle(context),
												style = MaterialTheme.typography.titleSmall,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
											)
										}
										val summary = item.source.getSummary(context)
										if (!summary.isNullOrBlank()) {
											Spacer(modifier = Modifier.height(2.dp))
											Text(
												text = summary,
												style = MaterialTheme.typography.bodySmall,
												color = cs.onSurfaceVariant,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
											)
										}
									}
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
									tint = cs.onSurfaceVariant,
									modifier = Modifier.size(44.dp),
								)
								Spacer(modifier = Modifier.height(10.dp))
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
									color = cs.onSurfaceVariant,
									textAlign = TextAlign.Center,
								)
							}
							if (item.actionStringRes != 0) {
								Spacer(modifier = Modifier.height(12.dp))
								Button(onClick = onOpenCatalog, shape = RoundedCornerShape(50)) {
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

					else -> Unit
				}
			}
		}
	}
}

@Composable
private fun ExploreActionCard(
	@DrawableRes iconRes: Int,
	label: String,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
	isLoading: Boolean = false,
) {
	val cs = MaterialTheme.colorScheme
	Surface(
		shape = RoundedCornerShape(16.dp),
		color = cs.surfaceContainer,
		modifier = modifier
			.defaultMinSize(minHeight = 68.dp)
			.clip(RoundedCornerShape(16.dp))
			.clickable(enabled = !isLoading, onClick = onClick),
	) {
		Column(
			modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.Center,
		) {
			if (isLoading) {
				CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
			} else {
				Icon(
					painter = painterResource(iconRes),
					contentDescription = label,
					tint = cs.onSurfaceVariant,
					modifier = Modifier.size(22.dp),
				)
			}
			Spacer(modifier = Modifier.height(4.dp))
			Text(
				text = label,
				style = MaterialTheme.typography.labelMedium,
				color = cs.onSurfaceVariant,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
				textAlign = TextAlign.Center,
			)
		}
	}
}
