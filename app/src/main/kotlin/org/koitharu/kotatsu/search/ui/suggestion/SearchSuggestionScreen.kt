package org.koitharu.kotatsu.search.ui.suggestion

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.exceptions.resolve.CaptchaHandler.Companion.suppressCaptchaErrors
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.model.getSummary
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.parser.favicon.faviconUri
import org.koitharu.kotatsu.core.ui.image.FaviconDrawable
import org.koitharu.kotatsu.core.ui.widgets.ChipsView
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.core.util.ext.mangaSourceExtra
import org.koitharu.kotatsu.core.util.ext.rememberHapticEffect
import org.koitharu.kotatsu.main.ui.nav.DrawablePainter
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.search.domain.SearchKind
import org.koitharu.kotatsu.search.ui.suggestion.model.SearchSuggestionItem

private val SearchGroupOuterCorner = 24.dp
private val SearchGroupInnerCorner = 4.dp
private val SearchGroupGap = 2.dp
private val JoinedListRowMinHeight = 56.dp
private val SuggestionCoverWidth = 104.dp
private val SuggestionCoverAspectRatio = 13f / 18f

private sealed interface SuggestionBlock {
	data class ScopeChips(val chips: List<ChipsView.ChipModel>) : SuggestionBlock
	data class SectionTitle(
		val key: String,
		val title: String,
		val count: Int? = null,
		val actionLabel: String? = null,
		val onAction: (() -> Unit)? = null,
	) : SuggestionBlock
	data class MangaStrip(val sectionId: Long, val items: List<Manga>) : SuggestionBlock
	data class RecentQueries(val items: List<SearchSuggestionItem.RecentQuery>) : SuggestionBlock
	data class Hints(val items: List<SearchSuggestionItem.Hint>) : SuggestionBlock
	data class Authors(val items: List<SearchSuggestionItem.Author>) : SuggestionBlock
	data class Sources(val items: List<SearchSuggestionItem.Source>) : SuggestionBlock
	data class SourceTips(val items: List<SearchSuggestionItem.SourceTip>) : SuggestionBlock
	data class FavouritesGroups(val items: List<SearchSuggestionItem.FavouritesGroup>) : SuggestionBlock
	data class FavouriteTips(val items: List<SearchSuggestionItem.FavouriteTip>) : SuggestionBlock
	data class ErrorBanner(val key: String, val error: Throwable) : SuggestionBlock
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchSuggestionScreen(
	items: List<SearchSuggestionItem>,
	imageLoader: ImageLoader,
	listener: SearchSuggestionListener,
	onDeleteQuery: (String) -> Unit,
	onClearHistory: () -> Unit,
) {
	val context = LocalContext.current
	val haptic = rememberHapticEffect()
	val bottomInset = WindowInsets.ime.union(WindowInsets.navigationBars)
		.only(WindowInsetsSides.Bottom)
		.asPaddingValues()
		.calculateBottomPadding()

	val blocks = remember(items, context) {
		buildSuggestionBlocks(items, context, onClearHistory)
	}

	LazyColumn(
		modifier = Modifier.fillMaxSize(),
		contentPadding = PaddingValues(top = 8.dp, bottom = bottomInset + 20.dp),
	) {
		blocks.forEach { block ->
			when (block) {
				is SuggestionBlock.ScopeChips -> {
					item(key = "scope_chips") {
						ScopeChipsRow(
							chips = block.chips,
							onChipClick = { chip ->
								haptic(HapticEffect.LIGHT_CLICK)
								when (val data = chip.data) {
									is Boolean -> listener.onScopeChanged(data)
									is Long -> listener.onLibrarySectionChipClick(data)
								}
							},
							modifier = Modifier.padding(bottom = 12.dp),
						)
					}
				}

				is SuggestionBlock.SectionTitle -> {
					item(key = block.key) {
						SearchSectionHeader(
							title = block.title,
							count = block.count,
							actionLabel = block.actionLabel,
							onActionClick = block.onAction?.let { action ->
								{
									haptic(HapticEffect.LIGHT_CLICK)
									action()
								}
							},
							modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
						)
					}
				}

				is SuggestionBlock.MangaStrip -> {
					item(key = "manga_strip_${block.sectionId}") {
						SuggestionMangaRow(
							items = block.items,
							imageLoader = imageLoader,
							onMangaClick = listener::onMangaClick,
							modifier = Modifier.padding(bottom = 16.dp),
						)
					}
				}

				is SuggestionBlock.RecentQueries -> {
					val count = block.items.size
					itemsIndexed(
						items = block.items,
						key = { _, item -> "recent_${item.query}" },
					) { index, item ->
						RecentQueryRow(
							query = item.query,
							index = index,
							count = count,
							onSubmit = {
								haptic(HapticEffect.LIGHT_CLICK)
								listener.onQueryClick(item.query, SearchKind.SIMPLE, submit = true)
							},
							onInsert = {
								haptic(HapticEffect.LIGHT_CLICK)
								listener.onQueryClick(item.query, SearchKind.SIMPLE, submit = false)
							},
							onDelete = {
								haptic(HapticEffect.LIGHT_CLICK)
								onDeleteQuery(item.query)
							},
							modifier = Modifier
								.padding(
									start = 16.dp,
									end = 16.dp,
									top = if (index > 0) SearchGroupGap else 0.dp,
									bottom = if (index == count - 1) 16.dp else 0.dp,
								)
								.animateItem(),
						)
					}
				}

				is SuggestionBlock.Hints -> {
					val count = block.items.size
					itemsIndexed(
						items = block.items,
						key = { _, item -> "hint_${item.query}" },
					) { index, item ->
						QueryHintRow(
							query = item.query,
							index = index,
							count = count,
							onSubmit = {
								haptic(HapticEffect.LIGHT_CLICK)
								listener.onQueryClick(item.query, SearchKind.SIMPLE, submit = true)
							},
							onInsert = {
								haptic(HapticEffect.LIGHT_CLICK)
								listener.onQueryClick(item.query, SearchKind.SIMPLE, submit = false)
							},
							modifier = Modifier
								.padding(
									start = 16.dp,
									end = 16.dp,
									top = if (index > 0) SearchGroupGap else 0.dp,
									bottom = if (index == count - 1) 16.dp else 0.dp,
								)
								.animateItem(),
						)
					}
				}

				is SuggestionBlock.Authors -> {
					val count = block.items.size
					itemsIndexed(
						items = block.items,
						key = { _, item -> "author_${item.name}" },
					) { index, item ->
						AuthorSuggestionRow(
							author = item.name,
							index = index,
							count = count,
							onClick = {
								haptic(HapticEffect.LIGHT_CLICK)
								listener.onQueryClick(item.name, SearchKind.AUTHOR, submit = true)
							},
							modifier = Modifier
								.padding(
									start = 16.dp,
									end = 16.dp,
									top = if (index > 0) SearchGroupGap else 0.dp,
									bottom = if (index == count - 1) 16.dp else 0.dp,
								)
								.animateItem(),
						)
					}
				}

				is SuggestionBlock.Sources -> {
					val count = block.items.size
					itemsIndexed(
						items = block.items,
						key = { _, item -> "source_${item.source.name}" },
					) { index, item ->
						SearchSourceToggleRow(
							source = item.source,
							isEnabled = item.isEnabled,
							index = index,
							count = count,
							imageLoader = imageLoader,
							onClick = { listener.onSourceClick(item.source) },
							onToggle = { enabled ->
								haptic(HapticEffect.LIGHT_CLICK)
								listener.onSourceToggle(item.source, enabled)
							},
							modifier = Modifier
								.padding(
									start = 16.dp,
									end = 16.dp,
									top = if (index > 0) SearchGroupGap else 0.dp,
									bottom = if (index == count - 1) 16.dp else 0.dp,
								)
								.animateItem(),
						)
					}
				}

				is SuggestionBlock.SourceTips -> {
					val count = block.items.size
					itemsIndexed(
						items = block.items,
						key = { _, item -> "source_tip_${item.source.name}" },
					) { index, item ->
						SearchSourceTipRow(
							source = item.source,
							index = index,
							count = count,
							imageLoader = imageLoader,
							onClick = { listener.onSourceClick(item.source) },
							modifier = Modifier
								.padding(
									start = 16.dp,
									end = 16.dp,
									top = if (index > 0) SearchGroupGap else 0.dp,
									bottom = if (index == count - 1) 16.dp else 0.dp,
								)
								.animateItem(),
						)
					}
				}

				is SuggestionBlock.FavouritesGroups -> {
					val count = block.items.size
					itemsIndexed(
						items = block.items,
						key = { idx, _ -> "fav_group_$idx" },
					) { index, item ->
						FavouriteSuggestionRow(
							title = stringResource(R.string.favourites),
							subtitle = item.preview,
							index = index,
							count = count,
							onClick = {
								haptic(HapticEffect.LIGHT_CLICK)
								listener.onFavouritesGroupClick()
							},
							modifier = Modifier
								.padding(
									start = 16.dp,
									end = 16.dp,
									top = if (index > 0) SearchGroupGap else 0.dp,
									bottom = if (index == count - 1) 16.dp else 0.dp,
								)
								.animateItem(),
						)
					}
				}

				is SuggestionBlock.FavouriteTips -> {
					val count = block.items.size
					itemsIndexed(
						items = block.items,
						key = { _, item -> "fav_tip_${item.category.id}" },
					) { index, item ->
						FavouriteSuggestionRow(
							title = item.category.title,
							subtitle = null,
							index = index,
							count = count,
							onClick = {
								haptic(HapticEffect.LIGHT_CLICK)
								listener.onFavouriteCategoryClick(item.category)
							},
							modifier = Modifier
								.padding(
									start = 16.dp,
									end = 16.dp,
									top = if (index > 0) SearchGroupGap else 0.dp,
									bottom = if (index == count - 1) 16.dp else 0.dp,
								)
								.animateItem(),
						)
					}
				}

				is SuggestionBlock.ErrorBanner -> {
					item(key = block.key) {
						SuggestionErrorRow(
							error = block.error,
							modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
						)
					}
				}
			}
		}
	}
}

private fun buildSuggestionBlocks(
	items: List<SearchSuggestionItem>,
	context: android.content.Context,
	onClearHistory: () -> Unit,
): List<SuggestionBlock> {
	val blocks = ArrayList<SuggestionBlock>()
	var i = 0
	var hasRecentHeader = false
	while (i < items.size) {
		when (val item = items[i]) {
			// Intentionally omit SearchSuggestionItem.Tags (no genre strip in Kuroha search).
			is SearchSuggestionItem.Tags -> i++

			is SearchSuggestionItem.Scope -> {
				blocks += SuggestionBlock.ScopeChips(item.chips)
				i++
			}

			is SearchSuggestionItem.Text -> {
				if (item.error != null) {
					blocks += SuggestionBlock.ErrorBanner("err_${i}_${item.sectionId}", item.error)
				} else {
					val title = item.titleText ?: if (item.textResId != 0) context.getString(item.textResId) else ""
					if (title.isNotEmpty()) {
						blocks += SuggestionBlock.SectionTitle(
							key = "text_${i}_${item.sectionId}_$title",
							title = title,
						)
					}
				}
				i++
			}

			is SearchSuggestionItem.MangaList -> {
				if (item.items.isNotEmpty()) {
					if (blocks.lastOrNull() !is SuggestionBlock.SectionTitle) {
						blocks += SuggestionBlock.SectionTitle(
							key = "manga_hdr_${item.sectionId}",
							title = context.getString(R.string.suggestions),
						)
					}
					blocks += SuggestionBlock.MangaStrip(item.sectionId, item.items)
				}
				i++
			}

			is SearchSuggestionItem.RecentQuery -> {
				val run = ArrayList<SearchSuggestionItem.RecentQuery>()
				while (i < items.size && items[i] is SearchSuggestionItem.RecentQuery) {
					run += items[i] as SearchSuggestionItem.RecentQuery
					i++
				}
				if (!hasRecentHeader) {
					hasRecentHeader = true
					blocks += SuggestionBlock.SectionTitle(
						key = "recent_queries_header",
						title = context.getString(R.string.recent_queries),
						actionLabel = context.getString(R.string.clear),
						onAction = onClearHistory,
					)
				}
				blocks += SuggestionBlock.RecentQueries(run)
			}

			is SearchSuggestionItem.Hint -> {
				val run = ArrayList<SearchSuggestionItem.Hint>()
				while (i < items.size && items[i] is SearchSuggestionItem.Hint) {
					run += items[i] as SearchSuggestionItem.Hint
					i++
				}
				if (blocks.lastOrNull() !is SuggestionBlock.SectionTitle) {
					blocks += SuggestionBlock.SectionTitle(
						key = "hints_header_$i",
						title = context.getString(R.string.suggested_queries),
					)
				}
				blocks += SuggestionBlock.Hints(run)
			}

			is SearchSuggestionItem.Author -> {
				val run = ArrayList<SearchSuggestionItem.Author>()
				while (i < items.size && items[i] is SearchSuggestionItem.Author) {
					run += items[i] as SearchSuggestionItem.Author
					i++
				}
				if (blocks.lastOrNull() !is SuggestionBlock.SectionTitle) {
					blocks += SuggestionBlock.SectionTitle(
						key = "authors_header_$i",
						title = context.getString(R.string.authors),
					)
				}
				blocks += SuggestionBlock.Authors(run)
			}

			is SearchSuggestionItem.Source -> {
				val run = ArrayList<SearchSuggestionItem.Source>()
				while (i < items.size && items[i] is SearchSuggestionItem.Source) {
					run += items[i] as SearchSuggestionItem.Source
					i++
				}
				if (blocks.lastOrNull() !is SuggestionBlock.SectionTitle) {
					blocks += SuggestionBlock.SectionTitle(
						key = "sources_header_$i",
						title = context.getString(R.string.sources),
						count = run.size,
					)
				}
				blocks += SuggestionBlock.Sources(run)
			}

			is SearchSuggestionItem.SourceTip -> {
				val run = ArrayList<SearchSuggestionItem.SourceTip>()
				while (i < items.size && items[i] is SearchSuggestionItem.SourceTip) {
					run += items[i] as SearchSuggestionItem.SourceTip
					i++
				}
				if (blocks.lastOrNull() !is SuggestionBlock.SectionTitle) {
					blocks += SuggestionBlock.SectionTitle(
						key = "source_tips_header_$i",
						title = context.getString(R.string.sources),
						count = run.size,
					)
				}
				blocks += SuggestionBlock.SourceTips(run)
			}

			is SearchSuggestionItem.FavouritesGroup -> {
				val run = ArrayList<SearchSuggestionItem.FavouritesGroup>()
				while (i < items.size && items[i] is SearchSuggestionItem.FavouritesGroup) {
					run += items[i] as SearchSuggestionItem.FavouritesGroup
					i++
				}
				blocks += SuggestionBlock.FavouritesGroups(run)
			}

			is SearchSuggestionItem.FavouriteTip -> {
				val run = ArrayList<SearchSuggestionItem.FavouriteTip>()
				while (i < items.size && items[i] is SearchSuggestionItem.FavouriteTip) {
					run += items[i] as SearchSuggestionItem.FavouriteTip
					i++
				}
				blocks += SuggestionBlock.FavouriteTips(run)
			}
		}
	}
	return blocks
}

@Composable
private fun ScopeChipsRow(
	chips: List<ChipsView.ChipModel>,
	onChipClick: (ChipsView.ChipModel) -> Unit,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	LazyRow(
		modifier = modifier.fillMaxWidth(),
		contentPadding = PaddingValues(horizontal = 16.dp),
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		itemsIndexed(chips, key = { idx, c -> "${c.title}_${c.titleResId}_$idx" }) { _, chip ->
			val label = chip.title?.toString()
				?: if (chip.titleResId != 0) context.getString(chip.titleResId) else ""
			FilterChip(
				selected = chip.isChecked,
				onClick = { onChipClick(chip) },
				label = { Text(text = label, maxLines = 1) },
				shape = CircleShape,
			)
		}
	}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SearchSectionHeader(
	title: String,
	modifier: Modifier = Modifier,
	count: Int? = null,
	actionLabel: String? = null,
	onActionClick: (() -> Unit)? = null,
) {
	val colors = MaterialTheme.colorScheme
	val motion = MaterialTheme.motionScheme
	Row(
		modifier = modifier
			.fillMaxWidth()
			.heightIn(min = 32.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Row(
			modifier = Modifier.weight(1f),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(8.dp),
		) {
			Text(
				text = title,
				style = MaterialTheme.typography.titleMedium,
				fontWeight = FontWeight.SemiBold,
				color = colors.onSurface,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			if (count != null && count > 0) {
				Text(
					text = count.toString(),
					style = MaterialTheme.typography.labelSmall,
					fontWeight = FontWeight.SemiBold,
					color = colors.onSurfaceVariant,
					modifier = Modifier
						.background(colors.surfaceContainerHigh, CircleShape)
						.padding(horizontal = 7.dp, vertical = 2.dp),
				)
			}
		}
		AnimatedVisibility(
			visible = actionLabel != null && onActionClick != null,
			enter = fadeIn(motion.fastEffectsSpec()) + scaleIn(motion.fastSpatialSpec(), initialScale = 0.85f),
			exit = fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec(), targetScale = 0.85f),
		) {
			if (actionLabel != null && onActionClick != null) {
				Spacer(Modifier.width(8.dp))
				Surface(
					onClick = onActionClick,
					shape = CircleShape,
					color = colors.surfaceContainerHigh,
					modifier = Modifier.height(32.dp),
				) {
					Box(
						modifier = Modifier.padding(horizontal = 12.dp),
						contentAlignment = Alignment.Center,
					) {
						Text(
							text = actionLabel,
							style = MaterialTheme.typography.labelMedium,
							fontWeight = FontWeight.SemiBold,
							color = colors.primary,
							maxLines = 1,
							softWrap = false,
						)
					}
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun joinedListRowShape(
	index: Int,
	count: Int,
	interactionSource: MutableInteractionSource,
	outerCorner: Dp = SearchGroupOuterCorner,
	innerCorner: Dp = SearchGroupInnerCorner,
): Shape {
	val isPressed by interactionSource.collectIsPressedAsState()
	val seam by animateDpAsState(
		targetValue = if (isPressed) 14.dp else innerCorner,
		animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
		label = "rowSeamCorner",
	)
	val top = if (index == 0) outerCorner else seam
	val bottom = if (index >= count - 1) outerCorner else seam
	return RoundedCornerShape(
		topStart = top,
		topEnd = top,
		bottomStart = bottom,
		bottomEnd = bottom,
	)
}

@Composable
private fun RowActionPillButton(
	@DrawableRes icon: Int,
	@StringRes description: Int,
	onClick: () -> Unit,
	shape: Shape = CircleShape,
) {
	val colors = MaterialTheme.colorScheme
	Surface(
		onClick = onClick,
		shape = shape,
		color = colors.surfaceContainerHigh,
		modifier = Modifier.size(38.dp),
	) {
		Box(contentAlignment = Alignment.Center) {
			Icon(
				painter = painterResource(icon),
				contentDescription = stringResource(description),
				tint = colors.onSurfaceVariant,
				modifier = Modifier.size(18.dp),
			)
		}
	}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SuggestionMangaRow(
	items: List<Manga>,
	imageLoader: ImageLoader,
	onMangaClick: (Manga) -> Unit,
	modifier: Modifier = Modifier,
) {
	val density = LocalDensity.current
	val coverWidthPx = with(density) { SuggestionCoverWidth.roundToPx() }
	val coverHeightPx = (coverWidthPx * 18 / 13).coerceAtLeast(1)
	val coverCorner = dimensionResource(R.dimen.cover_corner_large)
	val coverShape = RoundedCornerShape(coverCorner)
	val colors = MaterialTheme.colorScheme
	val darkAccent = remember(colors.primary) { lerp(colors.primary, Color.Black, 0.86f) }
	val scrimBrush = remember(darkAccent) {
		Brush.verticalGradient(
			colorStops = arrayOf(
				0.00f to darkAccent.copy(alpha = 0.00f),
				0.30f to darkAccent.copy(alpha = 0.30f),
				0.65f to darkAccent.copy(alpha = 0.72f),
				1.00f to darkAccent.copy(alpha = 0.86f),
			),
		)
	}

	LazyRow(
		modifier = modifier.fillMaxWidth(),
		contentPadding = PaddingValues(horizontal = 16.dp),
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		items(items, key = { it.id }) { manga ->
			SuggestionMangaCard(
				manga = manga,
				coverWidthPx = coverWidthPx,
				coverHeightPx = coverHeightPx,
				shape = coverShape,
				scrimBrush = scrimBrush,
				imageLoader = imageLoader,
				onClick = { onMangaClick(manga) },
			)
		}
	}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SuggestionMangaCard(
	manga: Manga,
	coverWidthPx: Int,
	coverHeightPx: Int,
	shape: Shape,
	scrimBrush: Brush,
	imageLoader: ImageLoader,
	onClick: () -> Unit,
) {
	val context = LocalContext.current
	val colors = MaterialTheme.colorScheme
	val interactionSource = remember { MutableInteractionSource() }
	val isPressed by interactionSource.collectIsPressedAsState()
	val scale by animateFloatAsState(
		targetValue = if (isPressed) 0.96f else 1f,
		animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
		label = "suggMangaScale",
	)
	Box(
		modifier = Modifier
			.width(SuggestionCoverWidth)
			.aspectRatio(SuggestionCoverAspectRatio)
			.graphicsLayer {
				scaleX = scale
				scaleY = scale
			}
			.clip(shape)
			.background(colors.surfaceContainer)
			.clickable(
				interactionSource = interactionSource,
				indication = ripple(color = Color.White),
				onClick = onClick,
			),
	) {
		AsyncImage(
			model = remember(manga.id, manga.coverUrl, coverWidthPx) {
				ImageRequest.Builder(context)
					.data(manga.coverUrl)
					.size(coverWidthPx, coverHeightPx)
					.mangaSourceExtra(manga.source)
					.build()
			},
			imageLoader = imageLoader,
			contentDescription = manga.title,
			contentScale = ContentScale.Crop,
			modifier = Modifier.fillMaxSize(),
		)
		Box(
			modifier = Modifier
				.align(Alignment.BottomCenter)
				.fillMaxWidth()
				.height(74.dp)
				.background(scrimBrush),
		)
		Text(
			text = manga.title,
			style = MaterialTheme.typography.labelMedium.copy(
				fontSize = 12.sp,
				lineHeight = 14.sp,
				shadow = Shadow(
					color = Color(0x80000000),
					offset = Offset(0f, 1f),
					blurRadius = 3f,
				),
			),
			color = Color.White,
			maxLines = 2,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier
				.align(Alignment.BottomStart)
				.fillMaxWidth()
				.padding(horizontal = 8.dp, vertical = 7.dp),
		)
	}
}

@Composable
private fun RecentQueryRow(
	query: String,
	index: Int,
	count: Int,
	onSubmit: () -> Unit,
	onInsert: () -> Unit,
	onDelete: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val interactionSource = remember { MutableInteractionSource() }
	val shape = joinedListRowShape(index, count, interactionSource)

	Row(
		modifier = modifier
			.fillMaxWidth()
			.heightIn(min = JoinedListRowMinHeight)
			.clip(shape)
			.background(colors.surfaceContainer)
			.clickable(
				interactionSource = interactionSource,
				indication = LocalIndication.current,
				onClick = onSubmit,
			)
			.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(
			painter = painterResource(R.drawable.ic_history),
			contentDescription = null,
			tint = colors.onSurfaceVariant,
			modifier = Modifier.size(20.dp),
		)
		Spacer(Modifier.width(14.dp))
		Text(
			text = query,
			style = MaterialTheme.typography.bodyLarge,
			color = colors.onSurface,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f),
		)
		Spacer(Modifier.width(10.dp))
		Row(
			horizontalArrangement = Arrangement.spacedBy(2.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			RowActionPillButton(
				icon = R.drawable.ic_north_west,
				description = R.string.search,
				shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 6.dp, bottomEnd = 6.dp),
				onClick = onInsert,
			)
			RowActionPillButton(
				icon = R.drawable.ic_close,
				description = R.string.delete,
				shape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp),
				onClick = onDelete,
			)
		}
	}
}

@Composable
private fun QueryHintRow(
	query: String,
	index: Int,
	count: Int,
	onSubmit: () -> Unit,
	onInsert: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val interactionSource = remember { MutableInteractionSource() }
	val shape = joinedListRowShape(index, count, interactionSource)

	Row(
		modifier = modifier
			.fillMaxWidth()
			.heightIn(min = JoinedListRowMinHeight)
			.clip(shape)
			.background(colors.surfaceContainer)
			.clickable(
				interactionSource = interactionSource,
				indication = LocalIndication.current,
				onClick = onSubmit,
			)
			.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(
			painter = painterResource(R.drawable.ic_suggestion),
			contentDescription = null,
			tint = colors.primary,
			modifier = Modifier.size(20.dp),
		)
		Spacer(Modifier.width(14.dp))
		Text(
			text = query,
			style = MaterialTheme.typography.bodyLarge,
			color = colors.onSurface,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f),
		)
		Spacer(Modifier.width(10.dp))
		RowActionPillButton(
			icon = R.drawable.ic_north_west,
			description = R.string.search,
			onClick = onInsert,
		)
	}
}

@Composable
private fun AuthorSuggestionRow(
	author: String,
	index: Int,
	count: Int,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val interactionSource = remember { MutableInteractionSource() }
	val shape = joinedListRowShape(index, count, interactionSource)

	Row(
		modifier = modifier
			.fillMaxWidth()
			.heightIn(min = JoinedListRowMinHeight)
			.clip(shape)
			.background(colors.surfaceContainer)
			.clickable(
				interactionSource = interactionSource,
				indication = LocalIndication.current,
				onClick = onClick,
			)
			.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Box(
			modifier = Modifier
				.size(34.dp)
				.background(colors.secondaryContainer, CircleShape),
			contentAlignment = Alignment.Center,
		) {
			Icon(
				painter = painterResource(R.drawable.ic_search_by),
				contentDescription = null,
				tint = colors.onSecondaryContainer,
				modifier = Modifier.size(18.dp),
			)
		}
		Spacer(Modifier.width(14.dp))
		Text(
			text = author,
			style = MaterialTheme.typography.bodyLarge,
			color = colors.onSurface,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis,
			modifier = Modifier.weight(1f),
		)
		Icon(
			painter = painterResource(R.drawable.ic_chevron_right),
			contentDescription = null,
			tint = colors.onSurfaceVariant,
			modifier = Modifier.size(20.dp),
		)
	}
}

@Composable
private fun SourceFaviconBox(
	source: MangaSource,
	imageLoader: ImageLoader,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	val uiMode = LocalConfiguration.current.uiMode
	val title = source.getTitle(context)
	val shape = RoundedCornerShape(10.dp)
	val fallback = remember(context, uiMode, title) {
		DrawablePainter(FaviconDrawable(context, R.style.FaviconDrawable_Small, title))
	}
	val request = remember(context, source) {
		ImageRequest.Builder(context)
			.data(source.faviconUri())
			.mangaSourceExtra(source)
			.suppressCaptchaErrors()
			.build()
	}
	AsyncImage(
		model = request,
		imageLoader = imageLoader,
		contentDescription = null,
		error = fallback,
		fallback = fallback,
		contentScale = ContentScale.Crop,
		modifier = modifier
			.clip(shape)
			.background(MaterialTheme.colorScheme.surfaceContainerHighest)
			.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
	)
}

@Composable
private fun SearchSourceToggleRow(
	source: MangaSource,
	isEnabled: Boolean,
	index: Int,
	count: Int,
	imageLoader: ImageLoader,
	onClick: () -> Unit,
	onToggle: (Boolean) -> Unit,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	val colors = MaterialTheme.colorScheme
	val interactionSource = remember { MutableInteractionSource() }
	val shape = joinedListRowShape(index, count, interactionSource)
	val title = remember(context, source) { source.getTitle(context) }
	val summary = remember(context, source) { source.getSummary(context).orEmpty() }

	Row(
		modifier = modifier
			.fillMaxWidth()
			.heightIn(min = JoinedListRowMinHeight)
			.clip(shape)
			.background(colors.surfaceContainer)
			.clickable(
				interactionSource = interactionSource,
				indication = LocalIndication.current,
				onClick = onClick,
			)
			.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		SourceFaviconBox(
			source = source,
			imageLoader = imageLoader,
			modifier = Modifier.size(36.dp),
		)
		Column(
			modifier = Modifier
				.weight(1f)
				.padding(horizontal = 12.dp),
		) {
			Text(
				text = title,
				style = MaterialTheme.typography.titleSmall,
				color = colors.onSurface,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			if (summary.isNotEmpty()) {
				Text(
					text = summary,
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
		Switch(
			checked = isEnabled,
			onCheckedChange = onToggle,
		)
	}
}

@Composable
private fun SearchSourceTipRow(
	source: MangaSource,
	index: Int,
	count: Int,
	imageLoader: ImageLoader,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	val colors = MaterialTheme.colorScheme
	val interactionSource = remember { MutableInteractionSource() }
	val shape = joinedListRowShape(index, count, interactionSource)
	val title = remember(context, source) { source.getTitle(context) }
	val summary = remember(context, source) { source.getSummary(context).orEmpty() }

	Row(
		modifier = modifier
			.fillMaxWidth()
			.heightIn(min = JoinedListRowMinHeight)
			.clip(shape)
			.background(colors.surfaceContainer)
			.clickable(
				interactionSource = interactionSource,
				indication = LocalIndication.current,
				onClick = onClick,
			)
			.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		SourceFaviconBox(
			source = source,
			imageLoader = imageLoader,
			modifier = Modifier.size(36.dp),
		)
		Column(
			modifier = Modifier
				.weight(1f)
				.padding(horizontal = 12.dp),
		) {
			Text(
				text = title,
				style = MaterialTheme.typography.titleSmall,
				color = colors.onSurface,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			if (summary.isNotEmpty()) {
				Text(
					text = summary,
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
		Icon(
			painter = painterResource(R.drawable.ic_chevron_right),
			contentDescription = null,
			tint = colors.onSurfaceVariant,
			modifier = Modifier.size(20.dp),
		)
	}
}

@Composable
private fun FavouriteSuggestionRow(
	title: String,
	subtitle: String?,
	index: Int,
	count: Int,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val interactionSource = remember { MutableInteractionSource() }
	val shape = joinedListRowShape(index, count, interactionSource)

	Row(
		modifier = modifier
			.fillMaxWidth()
			.heightIn(min = JoinedListRowMinHeight)
			.clip(shape)
			.background(colors.surfaceContainer)
			.clickable(
				interactionSource = interactionSource,
				indication = LocalIndication.current,
				onClick = onClick,
			)
			.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Box(
			modifier = Modifier
				.size(34.dp)
				.background(colors.secondaryContainer, CircleShape),
			contentAlignment = Alignment.Center,
		) {
			Icon(
				painter = painterResource(R.drawable.ic_heart),
				contentDescription = null,
				tint = colors.onSecondaryContainer,
				modifier = Modifier.size(18.dp),
			)
		}
		Column(
			modifier = Modifier
				.weight(1f)
				.padding(horizontal = 12.dp),
		) {
			Text(
				text = title,
				style = MaterialTheme.typography.bodyLarge,
				color = colors.onSurface,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
			)
			if (!subtitle.isNullOrEmpty()) {
				Text(
					text = subtitle,
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
		Icon(
			painter = painterResource(R.drawable.ic_chevron_right),
			contentDescription = null,
			tint = colors.onSurfaceVariant,
			modifier = Modifier.size(20.dp),
		)
	}
}

@Composable
private fun SuggestionErrorRow(
	error: Throwable,
	modifier: Modifier = Modifier,
) {
	val context = LocalContext.current
	val colors = MaterialTheme.colorScheme
	Row(
		modifier = modifier
			.fillMaxWidth()
			.clip(RoundedCornerShape(16.dp))
			.background(colors.errorContainer.copy(alpha = 0.6f))
			.padding(horizontal = 14.dp, vertical = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(10.dp),
	) {
		Icon(
			painter = painterResource(R.drawable.ic_error_small),
			contentDescription = null,
			tint = colors.onErrorContainer,
			modifier = Modifier.size(18.dp),
		)
		Text(
			text = error.getDisplayMessage(context.resources),
			style = MaterialTheme.typography.bodySmall,
			color = colors.onErrorContainer,
		)
	}
}
