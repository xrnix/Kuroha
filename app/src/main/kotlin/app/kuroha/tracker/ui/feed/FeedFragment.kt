package app.kuroha.tracker.ui.feed

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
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
import kotlinx.coroutines.flow.drop
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.ui.util.MenuInvalidator
import app.kuroha.core.util.ext.HapticEffect
import app.kuroha.core.util.ext.addMenuProvider
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.rememberHapticEffect
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.ErrorState
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.list.ui.model.LoadingFooter
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.list.ui.model.QuickFilter
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.tracker.ui.feed.model.FeedItem
import app.kuroha.tracker.ui.feed.model.UpdatedMangaHeader

@AndroidEntryPoint
class FeedFragment : Fragment() {

	private val viewModel by viewModels<FeedViewModel>()

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		addMenuProvider(FeedMenuProvider(view, viewModel))
		viewModel.isHeaderEnabled.drop(1).observe(viewLifecycleOwner, MenuInvalidator(requireActivity()))
		viewModel.onError.observeEvent(viewLifecycleOwner) { e ->
			Toast.makeText(requireContext(), e.getDisplayMessage(resources), Toast.LENGTH_SHORT).show()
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
					FeedScreen(
						viewModel = viewModel,
						onOpenFeedItem = { item ->
							viewModel.onItemClick(item)
							router.openDetails(item.toMangaWithOverride())
						},
						onReadFeedItem = { item ->
							viewModel.onItemClick(item)
							router.openReader(item.toMangaWithOverride())
						},
						onOpenManga = { router.openDetails(it.toMangaWithOverride()) },
						onOpenUpdates = { router.openMangaUpdates() },
					)
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedScreen(
	viewModel: FeedViewModel,
	onOpenFeedItem: (FeedItem) -> Unit,
	onReadFeedItem: (FeedItem) -> Unit,
	onOpenManga: (app.kuroha.list.ui.model.MangaListModel) -> Unit,
	onOpenUpdates: () -> Unit,
) {
	val context = LocalContext.current
	val cs = MaterialTheme.colorScheme
	val haptic = rememberHapticEffect()
	val content by viewModel.content.collectAsState()
	val isRunning by viewModel.isRunning.collectAsState()

	PullToRefreshBox(
		isRefreshing = isRunning,
		onRefresh = { viewModel.update() },
		modifier = Modifier.fillMaxSize(),
	) {
		LazyColumn(
			contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
			modifier = Modifier
				.fillMaxSize()
				.navigationBarsPadding(),
		) {
			itemsIndexed(
				items = content,
				key = { idx, item ->
					when (item) {
						is FeedItem -> "feed_${item.id}"
						is UpdatedMangaHeader -> "updated_hdr"
						is ListHeader -> "hdr_${idx}_${item.hashCode()}"
						is QuickFilter -> "qf"
						else -> "o_${idx}_${item.javaClass.simpleName}"
					}
				},
			) { index, item ->
				if (index >= content.lastIndex - 3 && content.size > 4) {
					LaunchedEffect(content.size) { viewModel.requestMoreItems() }
				}
				when (item) {
					is QuickFilter -> {
						LazyRow(
							horizontalArrangement = Arrangement.spacedBy(8.dp),
							contentPadding = PaddingValues(vertical = 4.dp),
							modifier = Modifier
								.fillMaxWidth()
								.padding(bottom = 8.dp),
						) {
							items(item.items) { chip ->
								val label = chip.title?.toString()
									?: chip.titleResId.takeIf { it != 0 }?.let { stringResource(it) }
									?: ""
								FilterChip(
									selected = chip.isChecked,
									onClick = {
										haptic(HapticEffect.CONFIRM)
										(chip.data as? ListFilterOption)?.let(viewModel::toggleFilterOption)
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
									colors = FilterChipDefaults.filterChipColors(
										containerColor = cs.surfaceContainer,
										labelColor = cs.onSurfaceVariant,
										selectedContainerColor = cs.primary,
										selectedLabelColor = cs.onPrimary,
										selectedLeadingIconColor = cs.onPrimary,
									),
									border = null,
								)
							}
						}
					}

					is UpdatedMangaHeader -> {
						Column(
							modifier = Modifier
								.fillMaxWidth()
								.padding(bottom = 12.dp),
						) {
							Row(
								modifier = Modifier.fillMaxWidth(),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Text(
									text = stringResource(R.string.updated),
									style = MaterialTheme.typography.titleMedium,
									fontWeight = FontWeight.SemiBold,
									modifier = Modifier.weight(1f),
								)
								TextButton(onClick = onOpenUpdates) {
									Text(stringResource(R.string.show_all))
								}
							}
							LazyRow(
								horizontalArrangement = Arrangement.spacedBy(10.dp),
								modifier = Modifier.fillMaxWidth(),
							) {
								items(item.list, key = { it.id }) { m ->
									Column(
										modifier = Modifier
											.width(92.dp)
											.clickable { onOpenManga(m) },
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
					}

					is ListHeader -> {
						Text(
							text = item.getText(context)?.toString().orEmpty(),
							style = MaterialTheme.typography.titleSmall,
							fontWeight = FontWeight.SemiBold,
							color = cs.onSurface,
							modifier = Modifier.padding(top = 8.dp, bottom = 6.dp, start = 4.dp),
						)
					}

					is FeedItem -> {
						// DropSauce M3E grouped-card corners (16dp outer, 4dp inner, 3dp seam / 12dp group gap)
						val prevIsFeed = content.getOrNull(index - 1) is FeedItem
						val nextIsFeed = content.getOrNull(index + 1) is FeedItem
						val topCorner = if (prevIsFeed) 4.dp else 16.dp
						val bottomCorner = if (nextIsFeed) 4.dp else 16.dp
						val bottomGap = if (nextIsFeed) 3.dp else 12.dp
						val cardShape = RoundedCornerShape(
							topStart = topCorner,
							topEnd = topCorner,
							bottomStart = bottomCorner,
							bottomEnd = bottomCorner,
						)

						Surface(
							shape = cardShape,
							color = cs.surfaceContainer,
							modifier = Modifier
								.fillMaxWidth()
								.padding(bottom = bottomGap)
								.clip(cardShape)
								.clickable { onOpenFeedItem(item) },
						) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(horizontal = 12.dp, vertical = 12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								AsyncImage(
									model = ImageRequest.Builder(context)
										.data(item.imageUrl)
										.mangaSourceExtra(item.manga.source)
										.build(),
									contentDescription = null,
									contentScale = ContentScale.Crop,
									modifier = Modifier
										.size(52.dp)
										.clip(RoundedCornerShape(12.dp))
										.background(cs.surfaceContainerHigh),
								)
								Spacer(modifier = Modifier.width(14.dp))
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = item.title,
										style = MaterialTheme.typography.titleSmall,
										fontWeight = FontWeight.Medium,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									Spacer(modifier = Modifier.height(4.dp))
									Row(
										verticalAlignment = Alignment.CenterVertically,
										horizontalArrangement = Arrangement.spacedBy(6.dp),
									) {
										if (item.isNew) {
											Icon(
												painter = painterResource(R.drawable.ic_new),
												contentDescription = null,
												tint = cs.primary,
												modifier = Modifier.size(10.dp),
											)
										}
										Text(
											text = pluralStringResource(R.plurals.new_chapters, item.count, item.count),
											style = MaterialTheme.typography.bodyMedium,
											color = cs.primary,
											maxLines = 1,
											overflow = TextOverflow.Ellipsis,
										)
									}
								}
								Spacer(modifier = Modifier.width(8.dp))
								IconButton(
									onClick = { onReadFeedItem(item) },
									modifier = Modifier.size(40.dp),
								) {
									Icon(
										painter = painterResource(R.drawable.ic_play_circle),
										contentDescription = stringResource(R.string.read),
										tint = cs.primary,
										modifier = Modifier.size(34.dp),
									)
								}
							}
						}
					}

					is LoadingState, is LoadingFooter -> {
						Box(
							modifier = Modifier
								.fillMaxWidth()
								.padding(24.dp),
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
									tint = cs.onSurfaceVariant,
									modifier = Modifier.size(52.dp),
								)
								Spacer(modifier = Modifier.height(12.dp))
							}
							Text(
								text = stringResource(item.textPrimary),
								style = MaterialTheme.typography.titleMedium,
								textAlign = TextAlign.Center,
							)
							if (item.textSecondary != 0) {
								Spacer(modifier = Modifier.height(6.dp))
								Text(
									text = stringResource(item.textSecondary),
									style = MaterialTheme.typography.bodyMedium,
									color = cs.onSurfaceVariant,
									textAlign = TextAlign.Center,
								)
							}
						}
					}

					is ErrorState -> {
						Column(
							modifier = Modifier.fillMaxWidth().padding(32.dp),
							horizontalAlignment = Alignment.CenterHorizontally,
						) {
							Icon(
								painter = painterResource(R.drawable.ic_error_large),
								contentDescription = null,
								tint = cs.onSurfaceVariant,
								modifier = Modifier.size(48.dp),
							)
							Spacer(modifier = Modifier.height(12.dp))
							Text(
								text = item.exception.getDisplayMessage(context.resources),
								style = MaterialTheme.typography.bodyMedium,
								color = cs.onSurface,
								textAlign = TextAlign.Center,
							)
						}
					}

					else -> Unit
				}
			}
		}
	}
}
