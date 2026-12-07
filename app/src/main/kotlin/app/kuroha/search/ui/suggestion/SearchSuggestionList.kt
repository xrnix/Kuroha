package app.kuroha.search.ui.suggestion

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import app.kuroha.R
import app.kuroha.core.model.getSummary
import app.kuroha.core.model.getTitle
import app.kuroha.core.parser.favicon.faviconUri
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.search.domain.SearchKind
import app.kuroha.search.ui.suggestion.model.SearchSuggestionItem
import org.koitharu.kotatsu.parsers.model.MangaTag

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchSuggestionList(
	items: List<SearchSuggestionItem>,
	listener: SearchSuggestionListener,
	onRemoveQuery: (String) -> Unit,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	LazyColumn(
		contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
		verticalArrangement = Arrangement.spacedBy(8.dp),
		modifier = modifier
			.fillMaxSize()
			.imePadding()
			.navigationBarsPadding(),
	) {
		itemsIndexed(items, key = { idx, item ->
			when (item) {
				is SearchSuggestionItem.MangaList -> "ml_${item.sectionId}_$idx"
				is SearchSuggestionItem.RecentQuery -> "rq_${item.query}"
				is SearchSuggestionItem.Hint -> "h_${item.query}"
				is SearchSuggestionItem.Author -> "au_${item.name}"
				is SearchSuggestionItem.Source -> "src_${item.source.name}"
				is SearchSuggestionItem.SourceTip -> "st_${item.source.name}"
				is SearchSuggestionItem.FavouritesGroup -> "fg"
				is SearchSuggestionItem.FavouriteTip -> "ft_${item.category.id}"
				is SearchSuggestionItem.Scope -> "scope"
				is SearchSuggestionItem.Tags -> "tags"
				is SearchSuggestionItem.Text -> "txt_${item.sectionId}_${item.textResId}_$idx"
			}
		}) { _, item ->
			when (item) {
				is SearchSuggestionItem.Scope -> {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.horizontalScroll(rememberScrollState()),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						item.chips.forEach { chip ->
							val label = chip.title?.toString()
								?: if (chip.titleResId != 0) stringResource(chip.titleResId) else ""
							FilterChip(
								selected = chip.isChecked,
								onClick = {
									when (val data = chip.data) {
										is Boolean -> listener.onScopeChanged(data)
										is Long -> listener.onLibrarySectionChipClick(data)
									}
								},
								label = { Text(label) },
							)
						}
					}
				}

				is SearchSuggestionItem.MangaList -> {
					LazyRow(
						horizontalArrangement = Arrangement.spacedBy(10.dp),
						modifier = Modifier.fillMaxWidth(),
					) {
						items(item.items, key = { it.id }) { manga ->
							Column(
								modifier = Modifier
									.width(96.dp)
									.clickable { listener.onMangaClick(manga) },
							) {
								AsyncImage(
									model = ImageRequest.Builder(context)
										.data(manga.coverUrl)
										.mangaSourceExtra(manga.source)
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
									text = manga.title,
									style = MaterialTheme.typography.bodySmall,
									maxLines = 2,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					}
				}

				is SearchSuggestionItem.RecentQuery -> {
					Surface(
						shape = RoundedCornerShape(14.dp),
						color = MaterialTheme.colorScheme.surfaceContainerLow,
						modifier = Modifier
							.fillMaxWidth()
							.clickable { listener.onQueryClick(item.query, SearchKind.SIMPLE, submit = true) },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(
								painter = painterResource(R.drawable.ic_history),
								contentDescription = null,
								tint = MaterialTheme.colorScheme.onSurfaceVariant,
								modifier = Modifier.size(20.dp),
							)
							Spacer(modifier = Modifier.width(12.dp))
							Text(
								text = item.query,
								style = MaterialTheme.typography.bodyLarge,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f),
							)
							IconButton(
								onClick = { onRemoveQuery(item.query) },
								modifier = Modifier.size(32.dp),
							) {
								Icon(
									painter = painterResource(R.drawable.ic_close),
									contentDescription = stringResource(R.string.remove),
									modifier = Modifier.size(16.dp),
								)
							}
						}
					}
				}

				is SearchSuggestionItem.Hint -> {
					Surface(
						shape = RoundedCornerShape(14.dp),
						color = MaterialTheme.colorScheme.surfaceContainerLow,
						modifier = Modifier
							.fillMaxWidth()
							.clickable { listener.onQueryClick(item.query, SearchKind.SIMPLE, submit = true) },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(
								painter = painterResource(R.drawable.ic_search),
								contentDescription = null,
								tint = MaterialTheme.colorScheme.onSurfaceVariant,
								modifier = Modifier.size(20.dp),
							)
							Spacer(modifier = Modifier.width(12.dp))
							Text(
								text = item.query,
								style = MaterialTheme.typography.bodyLarge,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f),
							)
						}
					}
				}

				is SearchSuggestionItem.Author -> {
					Surface(
						shape = RoundedCornerShape(14.dp),
						color = MaterialTheme.colorScheme.surfaceContainerLow,
						modifier = Modifier
							.fillMaxWidth()
							.clickable { listener.onQueryClick(item.name, SearchKind.AUTHOR, submit = true) },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(
								painter = painterResource(R.drawable.ic_user),
								contentDescription = null,
								tint = MaterialTheme.colorScheme.primary,
								modifier = Modifier.size(20.dp),
							)
							Spacer(modifier = Modifier.width(12.dp))
							Text(
								text = item.name,
								style = MaterialTheme.typography.bodyLarge,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f),
							)
						}
					}
				}

				is SearchSuggestionItem.Source -> {
					Surface(
						shape = RoundedCornerShape(14.dp),
						color = MaterialTheme.colorScheme.surfaceContainerLow,
						modifier = Modifier
							.fillMaxWidth()
							.clickable { listener.onSourceClick(item.source) },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							AsyncImage(
								model = item.source.faviconUri(),
								contentDescription = null,
								modifier = Modifier
									.size(36.dp)
									.clip(RoundedCornerShape(8.dp)),
							)
							Spacer(modifier = Modifier.width(12.dp))
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = item.source.getTitle(context),
									style = MaterialTheme.typography.bodyLarge,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
								val summary = item.source.getSummary(context)
								if (!summary.isNullOrBlank()) {
									Text(
										text = summary,
										style = MaterialTheme.typography.bodySmall,
										color = MaterialTheme.colorScheme.onSurfaceVariant,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
								}
							}
							Switch(
								checked = item.isEnabled,
								onCheckedChange = { checked -> listener.onSourceToggle(item.source, checked) },
							)
						}
					}
				}

				is SearchSuggestionItem.SourceTip -> {
					Surface(
						shape = RoundedCornerShape(14.dp),
						color = MaterialTheme.colorScheme.surfaceContainerLow,
						modifier = Modifier
							.fillMaxWidth()
							.clickable { listener.onSourceClick(item.source) },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							AsyncImage(
								model = item.source.faviconUri(),
								contentDescription = null,
								modifier = Modifier
									.size(32.dp)
									.clip(RoundedCornerShape(8.dp)),
							)
							Spacer(modifier = Modifier.width(12.dp))
							Text(
								text = item.source.getTitle(context),
								style = MaterialTheme.typography.bodyLarge,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
								modifier = Modifier.weight(1f),
							)
						}
					}
				}

				is SearchSuggestionItem.FavouritesGroup -> {
					Surface(
						shape = RoundedCornerShape(14.dp),
						color = MaterialTheme.colorScheme.surfaceContainerLow,
						modifier = Modifier
							.fillMaxWidth()
							.clickable { listener.onFavouritesGroupClick() },
					) {
						Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
							Text(
								text = stringResource(R.string.favourites),
								style = MaterialTheme.typography.bodyLarge,
								fontWeight = FontWeight.Medium,
							)
							if (item.preview.isNotBlank()) {
								Text(
									text = item.preview,
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					}
				}

				is SearchSuggestionItem.FavouriteTip -> {
					Surface(
						shape = RoundedCornerShape(14.dp),
						color = MaterialTheme.colorScheme.surfaceContainerLow,
						modifier = Modifier
							.fillMaxWidth()
							.clickable { listener.onFavouriteCategoryClick(item.category) },
					) {
						Row(
							modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Icon(
								painter = painterResource(R.drawable.ic_heart),
								contentDescription = null,
								tint = MaterialTheme.colorScheme.primary,
								modifier = Modifier.size(20.dp),
							)
							Spacer(modifier = Modifier.width(12.dp))
							Text(
								text = item.category.title,
								style = MaterialTheme.typography.bodyLarge,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}
				}

				is SearchSuggestionItem.Tags -> {
					FlowRow(
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						verticalArrangement = Arrangement.spacedBy(4.dp),
						modifier = Modifier.fillMaxWidth(),
					) {
						item.tags.forEach { chip ->
							val tag = chip.data as? MangaTag
							AssistChip(
								onClick = { if (tag != null) listener.onTagClick(tag) },
								label = { Text(chip.title?.toString().orEmpty()) },
							)
						}
					}
				}

				is SearchSuggestionItem.Text -> {
					val text = item.titleText
						?: item.error?.getDisplayMessage(context.resources)?.toString()
						?: if (item.textResId != 0) stringResource(item.textResId) else ""
					if (text.isNotEmpty()) {
						Text(
							text = text,
							style = MaterialTheme.typography.titleSmall,
							fontWeight = FontWeight.SemiBold,
							color = if (item.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
							modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
						)
					}
				}
			}
		}
	}
}
