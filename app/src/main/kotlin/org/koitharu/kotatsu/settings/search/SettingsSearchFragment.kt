package org.koitharu.kotatsu.settings.search

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.compose.M3EMergedSearchBar
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.rememberHapticEffect
import org.koitharu.kotatsu.settings.compose.KurohaTheme

@AndroidEntryPoint
class SettingsSearchFragment : Fragment() {

	private val viewModel: SettingsSearchViewModel by activityViewModels()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				val isActive by viewModel.isSearchActive.collectAsState()
				val query by viewModel.queryText.collectAsState()
				val items by viewModel.content.collectAsState()
				val keyboard = LocalSoftwareKeyboardController.current
				val focusRequester = remember { FocusRequester() }

				BackHandler(enabled = isActive) {
					keyboard?.hide()
					viewModel.discardSearch()
				}

				LaunchedEffect(isActive) {
					if (isActive) {
						delay(60L)
						runCatching { focusRequester.requestFocus() }
						keyboard?.show()
					} else {
						keyboard?.hide()
					}
				}

				Column(
					modifier = Modifier
						.fillMaxSize()
						.background(MaterialTheme.colorScheme.background)
						.statusBarsPadding(),
				) {
					M3EMergedSearchBar(
						query = query,
						onQueryChange = viewModel::onQueryChanged,
						onBack = {
							keyboard?.hide()
							viewModel.discardSearch()
						},
						onSubmit = { keyboard?.hide() },
						hint = stringResource(R.string.search),
						focusRequester = focusRequester,
						showSubmitButton = false,
						modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
					)

					SettingsSearchResultsScreen(
						items = items,
						query = query,
						onItemClick = { item ->
							keyboard?.hide()
							viewModel.navigateToPreference(item)
						},
						modifier = Modifier
							.fillMaxWidth()
							.weight(1f),
					)
				}
			}
		}
	}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsSearchResultsScreen(
	items: List<SettingsItem>,
	query: String,
	onItemClick: (SettingsItem) -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val haptic = rememberHapticEffect()
	val listState = rememberLazyListState()
	val breadcrumbsSeparator = stringResource(R.string.breadcrumbs_separator)
	val bottomInsets = WindowInsets.ime.union(WindowInsets.navigationBars)
		.only(WindowInsetsSides.Bottom)
		.asPaddingValues()
		.calculateBottomPadding()

	LaunchedEffect(query, items.size) {
		if (items.isNotEmpty()) {
			listState.scrollToItem(0)
		}
	}

	if (items.isEmpty()) {
		Box(
			modifier = modifier
				.fillMaxSize()
				.padding(bottom = bottomInsets + 48.dp),
			contentAlignment = Alignment.Center,
		) {
			Column(
				horizontalAlignment = Alignment.CenterHorizontally,
				verticalArrangement = Arrangement.spacedBy(12.dp),
				modifier = Modifier.padding(horizontal = 32.dp),
			) {
				Box(
					modifier = Modifier
						.size(56.dp)
						.clip(CircleShape)
						.background(colors.surfaceContainerHigh),
					contentAlignment = Alignment.Center,
				) {
					Icon(
						painter = painterResource(R.drawable.ic_search),
						contentDescription = null,
						tint = colors.onSurfaceVariant,
						modifier = Modifier.size(26.dp),
					)
				}
				Text(
					text = stringResource(R.string.nothing_found),
					style = MaterialTheme.typography.titleMedium,
					fontWeight = FontWeight.Medium,
					color = colors.onSurfaceVariant,
				)
			}
		}
		return
	}

	// When actively searching, preserve relevance ranking; when blank, group cleanly by section
	val isBlankQuery = query.isBlank()
	val grouped: List<Pair<String, List<SettingsItem>>> = remember(items, isBlankQuery) {
		if (isBlankQuery) {
			items.groupBy { it.breadcrumbs.firstOrNull().orEmpty() }.toList()
		} else {
			listOf("" to items)
		}
	}

	LazyColumn(
		state = listState,
		modifier = modifier.fillMaxSize(),
		contentPadding = PaddingValues(
			start = 16.dp,
			end = 16.dp,
			top = 4.dp,
			bottom = bottomInsets + 24.dp,
		),
	) {
		grouped.forEachIndexed { groupIndex, (sectionTitle, sectionItems) ->
			if (sectionTitle.isNotEmpty()) {
				item(key = "header_${groupIndex}_$sectionTitle") {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(
								top = if (groupIndex == 0) 2.dp else 16.dp,
								bottom = 8.dp,
								start = 4.dp,
								end = 4.dp,
							),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						Text(
							text = sectionTitle,
							style = MaterialTheme.typography.titleMedium,
							fontWeight = FontWeight.SemiBold,
							color = colors.onSurface,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier.weight(1f, fill = false),
						)
						Text(
							text = sectionItems.size.toString(),
							style = MaterialTheme.typography.labelSmall,
							fontWeight = FontWeight.SemiBold,
							color = colors.onSurfaceVariant,
							modifier = Modifier
								.background(colors.surfaceContainerHigh, CircleShape)
								.padding(horizontal = 7.dp, vertical = 2.dp),
						)
					}
				}
			} else if (groupIndex > 0) {
				item(key = "spacer_$groupIndex") {
					Spacer(Modifier.height(14.dp))
				}
			}

			val count = sectionItems.size
			itemsIndexed(
				items = sectionItems,
				key = { idx, item -> "${item.fragmentClass.name}_${item.key}_$idx" },
			) { index, item ->
				SettingsSearchResultRow(
					item = item,
					breadcrumbsText = item.breadcrumbs.joinToString(breadcrumbsSeparator),
					index = index,
					count = count,
					onClick = {
						haptic(HapticEffect.LIGHT_CLICK)
						onItemClick(item)
					},
					modifier = Modifier
						.padding(top = if (index > 0) 2.dp else 0.dp)
						.animateItem(),
				)
			}
		}
	}
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SettingsSearchResultRow(
	item: SettingsItem,
	breadcrumbsText: String,
	index: Int,
	count: Int,
	onClick: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val colors = MaterialTheme.colorScheme
	val interactionSource = remember { MutableInteractionSource() }
	val isPressed by interactionSource.collectIsPressedAsState()
	val seam by animateDpAsState(
		targetValue = if (isPressed) 14.dp else 4.dp,
		animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
		label = "settingsSearchSeam",
	)
	val top = if (index == 0) 24.dp else seam
	val bottom = if (index >= count - 1) 24.dp else seam
	val shape = RoundedCornerShape(
		topStart = top,
		topEnd = top,
		bottomStart = bottom,
		bottomEnd = bottom,
	)

	Row(
		modifier = modifier
			.fillMaxWidth()
			.heightIn(min = 60.dp)
			.clip(shape)
			.background(colors.surfaceContainer)
			.clickable(
				interactionSource = interactionSource,
				indication = LocalIndication.current,
				onClick = onClick,
			)
			.padding(horizontal = 16.dp, vertical = 12.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column(
			modifier = Modifier.weight(1f),
			verticalArrangement = Arrangement.spacedBy(2.dp),
		) {
			Text(
				text = item.title.toString(),
				style = MaterialTheme.typography.bodyLarge,
				fontWeight = FontWeight.Medium,
				color = colors.onSurface,
				maxLines = 2,
				overflow = TextOverflow.Ellipsis,
			)
			val summaryText = item.summary?.toString().orEmpty()
			if (summaryText.isNotEmpty()) {
				Text(
					text = summaryText,
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
			if (breadcrumbsText.isNotEmpty()) {
				Text(
					text = breadcrumbsText,
					style = MaterialTheme.typography.labelSmall,
					color = colors.primary,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis,
				)
			}
		}
		Spacer(Modifier.width(12.dp))
		Icon(
			painter = painterResource(R.drawable.ic_chevron_right),
			contentDescription = null,
			tint = colors.onSurfaceVariant,
			modifier = Modifier.size(20.dp),
		)
	}
}
