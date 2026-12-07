package app.kuroha.tracker.ui.feed

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import app.kuroha.core.util.ext.addMenuProvider
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.ui.model.EmptyState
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
						onOpenManga = { router.openDetails(it.toMangaWithOverride()) },
						onOpenUpdates = { router.openMangaUpdates() },
					)
				}
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		addMenuProvider(FeedMenuProvider(view, viewModel))
		viewModel.isHeaderEnabled.drop(1).observe(viewLifecycleOwner, MenuInvalidator(requireActivity()))
		viewModel.onError.observeEvent(viewLifecycleOwner) { e ->
			Toast.makeText(requireContext(), e.getDisplayMessage(resources), Toast.LENGTH_SHORT).show()
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FeedScreen(
	viewModel: FeedViewModel,
	onOpenFeedItem: (FeedItem) -> Unit,
	onOpenManga: (app.kuroha.list.ui.model.MangaListModel) -> Unit,
	onOpenUpdates: () -> Unit,
) {
	val context = LocalContext.current
	val content by viewModel.content.collectAsState()
	val isRunning by viewModel.isRunning.collectAsState()

	PullToRefreshBox(
		isRefreshing = isRunning,
		onRefresh = { viewModel.update() },
		modifier = Modifier
			.fillMaxSize()
			.navigationBarsPadding(),
	) {
		LazyColumn(
			contentPadding = PaddingValues(14.dp),
			verticalArrangement = Arrangement.spacedBy(10.dp),
			modifier = Modifier.fillMaxSize(),
		) {
			itemsIndexed(content, key = { idx, item ->
				when (item) {
					is FeedItem -> "feed_${item.id}"
					is UpdatedMangaHeader -> "updated_hdr"
					is QuickFilter -> "qf"
					is ListHeader -> "hdr_${idx}_${item.hashCode()}"
					else -> "other_${idx}_${item.javaClass.simpleName}"
				}
			}) { index, item ->
				if (index >= content.lastIndex - 3) {
					LaunchedEffect(content.size) { viewModel.requestMoreItems() }
				}
				when (item) {
					is QuickFilter -> {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.horizontalScroll(rememberScrollState()),
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							item.items.forEach { chip ->
								val option = chip.data as? ListFilterOption
								FilterChip(
									selected = chip.isChecked,
									onClick = { if (option != null) viewModel.toggleFilterOption(option) },
									label = {
										Text(
											text = chip.title?.toString()
												?: if (chip.titleResId != 0) stringResource(chip.titleResId) else "",
										)
									},
								)
							}
						}
					}

					is UpdatedMangaHeader -> {
						Column(modifier = Modifier.fillMaxWidth()) {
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
							Spacer(modifier = Modifier.height(6.dp))
							LazyRow(
								horizontalArrangement = Arrangement.spacedBy(10.dp),
								modifier = Modifier.fillMaxWidth(),
							) {
								items(item.list, key = { it.id }) { m ->
									Column(
										modifier = Modifier
											.width(96.dp)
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

					is ListHeader -> {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.padding(top = 6.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = item.getText(context)?.toString().orEmpty(),
								style = MaterialTheme.typography.titleSmall,
								fontWeight = FontWeight.SemiBold,
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier.weight(1f),
							)
							if (item.buttonTextRes != 0) {
								TextButton(onClick = onOpenUpdates) {
									Text(stringResource(item.buttonTextRes))
								}
							}
						}
					}

					is FeedItem -> {
						Surface(
							shape = RoundedCornerShape(16.dp),
							color = if (item.isNew) {
								MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
							} else {
								MaterialTheme.colorScheme.surfaceContainerLow
							},
							modifier = Modifier
								.fillMaxWidth()
								.clickable { onOpenFeedItem(item) },
						) {
							Row(
								modifier = Modifier.padding(12.dp),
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
										.width(48.dp)
										.aspectRatio(2f / 3f)
										.clip(RoundedCornerShape(8.dp)),
								)
								Spacer(modifier = Modifier.width(12.dp))
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = item.title,
										style = MaterialTheme.typography.bodyLarge,
										fontWeight = if (item.isNew) FontWeight.SemiBold else FontWeight.Medium,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
									)
									Spacer(modifier = Modifier.height(2.dp))
									Text(
										text = pluralStringResource(R.plurals.new_chapters, item.count, item.count),
										style = MaterialTheme.typography.bodySmall,
										color = MaterialTheme.colorScheme.primary,
									)
								}
								IconButton(onClick = { viewModel.removeItem(item) }) {
									Icon(
										painter = painterResource(R.drawable.ic_close),
										contentDescription = stringResource(R.string.remove),
										modifier = Modifier.size(18.dp),
									)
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
