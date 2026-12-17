package org.koitharu.kotatsu.explore.ui.adapter

import android.view.ViewGroup
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.recyclerview.widget.RecyclerView
import com.hannesdorfmann.adapterdelegates4.AbsListItemAdapterDelegate
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.rememberHapticEffect
import org.koitharu.kotatsu.explore.ui.model.ExploreSourcesHeader
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import kotlin.math.PI
import kotlin.math.sin

fun exploreSourcesHeaderAD(
	listener: ExploreListEventListener,
): AbsListItemAdapterDelegate<ExploreSourcesHeader, ListModel, ExploreSourcesHeaderViewHolder> =
	object : AbsListItemAdapterDelegate<ExploreSourcesHeader, ListModel, ExploreSourcesHeaderViewHolder>() {

		override fun isForViewType(item: ListModel, items: MutableList<ListModel>, position: Int): Boolean {
			return item is ExploreSourcesHeader
		}

		override fun onCreateViewHolder(parent: ViewGroup): ExploreSourcesHeaderViewHolder {
			val composeView = ComposeView(parent.context).apply {
				layoutParams = RecyclerView.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			}
			return ExploreSourcesHeaderViewHolder(composeView, listener)
		}

		override fun onBindViewHolder(
			item: ExploreSourcesHeader,
			holder: ExploreSourcesHeaderViewHolder,
			payloads: MutableList<Any>,
		) {
			holder.bind(item)
		}
	}

class ExploreSourcesHeaderViewHolder(
	composeView: ComposeView,
	listener: ExploreListEventListener,
) : RecyclerView.ViewHolder(composeView) {

	private val headerState = mutableStateOf<ExploreSourcesHeader?>(null)

	init {
		composeView.setContent {
			KurohaTheme {
				val header = headerState.value ?: return@KurohaTheme
				ExploreSourcesHeaderRow(
					header = header,
					onSelectTab = listener::onSourceTabSelected,
					onManageSources = listener::onManageSourcesClick,
					onOpenExtensions = { listener.onExtensionsClick(header.isNovelSelected) },
				)
			}
		}
	}

	fun bind(item: ExploreSourcesHeader) {
		headerState.value = item
	}
}

@Composable
private fun ExploreSourcesHeaderRow(
	header: ExploreSourcesHeader,
	onSelectTab: (Boolean) -> Unit,
	onManageSources: () -> Unit,
	onOpenExtensions: () -> Unit,
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 4.dp, vertical = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.SpaceBetween,
	) {
		if (header.showNovelToggle) {
			FluidSourcesPillToggle(
				isNovelSelected = header.isNovelSelected,
				onSelect = onSelectTab,
			)
		} else {
			Text(
				text = stringResource(R.string.remote_sources),
				style = MaterialTheme.typography.titleSmall,
				fontWeight = FontWeight.SemiBold,
				color = MaterialTheme.colorScheme.onSurface,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier
					.weight(1f, fill = false)
					.padding(horizontal = 4.dp),
			)
		}

		Spacer(Modifier.width(8.dp))

		AnimatedContent(
			targetState = header.showNovelToggle && header.isNovelSelected,
			transitionSpec = { fadeIn() togetherWith fadeOut() },
			label = "exploreShortcuts",
		) { isNovel ->
			if (isNovel) {
				NovelExtensionsShortcutPill(onClick = onOpenExtensions)
			} else {
				MangaSourcesExtensionsSplitPill(
					onManageSources = onManageSources,
					onOpenExtensions = onOpenExtensions,
				)
			}
		}
	}
}

@Composable
private fun FluidSourcesPillToggle(
	isNovelSelected: Boolean,
	onSelect: (Boolean) -> Unit,
) {
	val haptic = rememberHapticEffect()
	val colors = MaterialTheme.colorScheme
	val motion = MaterialTheme.motionScheme
	val titles = listOf(
		stringResource(R.string.explore_tab_manga),
		stringResource(R.string.explore_tab_novels),
	)
	val selectedIndex = if (isNovelSelected) 1 else 0
	val fraction by animateFloatAsState(
		targetValue = selectedIndex.toFloat(),
		animationSpec = motion.fastSpatialSpec(),
		label = "sourcesPillFraction",
	)
	val tabWidths = remember { intArrayOf(0, 0) }
	val stretchMaxPx = with(LocalDensity.current) { 5.dp.toPx() }

	Surface(
		shape = CircleShape,
		color = colors.surfaceContainer,
	) {
		Layout(
			modifier = Modifier
				.padding(3.dp)
				.drawBehind {
					val w0 = tabWidths[0].toFloat()
					val w1 = tabWidths[1].toFloat()
					if (w0 <= 0f || w1 <= 0f) return@drawBehind
					val f = fraction.coerceIn(0f, 1f)
					val baseLeft = w0 * f
					val baseWidth = w0 + (w1 - w0) * f
					val stretch = sin(f * PI).toFloat() * stretchMaxPx
					val rawLeft = (baseLeft - stretch * 0.5f).coerceAtLeast(0f)
					val drawWidth = (baseWidth + stretch).coerceAtMost(size.width - rawLeft)
					val drawLeft = if (layoutDirection == LayoutDirection.Rtl) {
						size.width - rawLeft - drawWidth
					} else {
						rawLeft
					}
					val r = size.height * 0.5f
					drawRoundRect(
						color = colors.primary,
						topLeft = Offset(drawLeft, 0f),
						size = Size(drawWidth, size.height),
						cornerRadius = CornerRadius(r, r),
					)
				},
			content = {
				titles.forEachIndexed { index, title ->
					val isSelected = index == selectedIndex
					val textColor by animateColorAsState(
						targetValue = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
						animationSpec = motion.fastEffectsSpec(),
						label = "sourcesPillText",
					)
					Box(
						modifier = Modifier
							.height(34.dp)
							.clip(CircleShape)
							.semantics {
								role = Role.Tab
								selected = isSelected
							}
							.clickable(
								indication = LocalIndication.current,
								interactionSource = remember { MutableInteractionSource() },
							) {
								if (!isSelected) {
									haptic(HapticEffect.LIGHT_CLICK)
									onSelect(index == 1)
								}
							}
							.padding(horizontal = 13.dp),
						contentAlignment = Alignment.Center,
					) {
						Text(
							text = title,
							style = MaterialTheme.typography.labelLarge,
							fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
							color = textColor,
							maxLines = 1,
						)
					}
				}
			},
		) { measurables, constraints ->
			val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
			placeables.forEachIndexed { idx, p ->
				if (idx < tabWidths.size) tabWidths[idx] = p.width
			}
			val totalWidth = placeables.sumOf { it.width }
			val height = placeables.maxOfOrNull { it.height } ?: 0
			layout(totalWidth, height) {
				var x = 0
				for (p in placeables) {
					p.placeRelative(x, 0)
					x += p.width
				}
			}
		}
	}
}

@Composable
private fun MangaSourcesExtensionsSplitPill(
	onManageSources: () -> Unit,
	onOpenExtensions: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val leftShape = RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp, topEnd = 6.dp, bottomEnd = 6.dp)
	val rightShape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp)

	Row(
		horizontalArrangement = Arrangement.spacedBy(2.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Surface(
			shape = leftShape,
			color = colors.secondaryContainer,
			contentColor = colors.onSecondaryContainer,
		) {
			Row(
				modifier = Modifier
					.height(36.dp)
					.clip(leftShape)
					.clickable(onClick = onManageSources)
					.padding(start = 11.dp, end = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(5.dp),
			) {
				Icon(
					painter = painterResource(R.drawable.ic_manga_source),
					contentDescription = null,
					modifier = Modifier.size(15.dp),
				)
				Text(
					text = stringResource(R.string.sources),
					style = MaterialTheme.typography.labelLarge,
					fontWeight = FontWeight.Medium,
					maxLines = 1,
				)
			}
		}
		Surface(
			shape = rightShape,
			color = colors.secondaryContainer,
			contentColor = colors.onSecondaryContainer,
		) {
			Row(
				modifier = Modifier
					.height(36.dp)
					.clip(rightShape)
					.clickable(onClick = onOpenExtensions)
					.padding(start = 10.dp, end = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(5.dp),
			) {
				Icon(
					painter = painterResource(R.drawable.ic_extension_settings),
					contentDescription = null,
					modifier = Modifier.size(15.dp),
				)
				Text(
					text = stringResource(R.string.extensions),
					style = MaterialTheme.typography.labelLarge,
					fontWeight = FontWeight.Medium,
					maxLines = 1,
				)
			}
		}
	}
}

@Composable
private fun NovelExtensionsShortcutPill(
	onClick: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	Surface(
		shape = CircleShape,
		color = colors.secondaryContainer,
		contentColor = colors.onSecondaryContainer,
	) {
		Row(
			modifier = Modifier
				.height(36.dp)
				.clip(CircleShape)
				.clickable(onClick = onClick)
				.padding(horizontal = 13.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(6.dp),
		) {
			Icon(
				painter = painterResource(R.drawable.ic_menu_book),
				contentDescription = null,
				modifier = Modifier.size(15.dp),
			)
			Text(
				text = stringResource(R.string.novel_extensions),
				style = MaterialTheme.typography.labelLarge,
				fontWeight = FontWeight.Medium,
				maxLines = 1,
			)
		}
	}
}
