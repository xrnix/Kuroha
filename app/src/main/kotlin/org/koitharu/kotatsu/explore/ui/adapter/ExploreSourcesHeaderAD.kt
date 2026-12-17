package org.koitharu.kotatsu.explore.ui.adapter

import android.view.ViewGroup
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.recyclerview.widget.RecyclerView
import com.hannesdorfmann.adapterdelegates4.AbsListItemAdapterDelegate
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.explore.ui.model.ExploreSourcesHeader
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import org.koitharu.kotatsu.settings.compose.PillSegmentedToggle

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
	val mangaLabel = stringResource(R.string.explore_tab_manga)
	val novelsLabel = stringResource(R.string.explore_tab_novels)
	val toggleOptions = remember(mangaLabel, novelsLabel) {
		listOf(false to mangaLabel, true to novelsLabel)
	}

	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(horizontal = 4.dp, vertical = 6.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.SpaceBetween,
	) {
		if (header.showNovelToggle) {
			PillSegmentedToggle(
				options = toggleOptions,
				selected = header.isNovelSelected,
				onSelect = onSelectTab,
				fillWidth = false,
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
private fun MangaSourcesExtensionsSplitPill(
	onManageSources: () -> Unit,
	onOpenExtensions: () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	val leftShape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 6.dp, bottomEnd = 6.dp)
	val rightShape = RoundedCornerShape(topStart = 6.dp, bottomStart = 6.dp, topEnd = 20.dp, bottomEnd = 20.dp)

	Row(
		horizontalArrangement = Arrangement.spacedBy(2.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Surface(
			shape = leftShape,
			color = colors.surfaceContainer,
			contentColor = colors.onSurface,
		) {
			Row(
				modifier = Modifier
					.height(40.dp)
					.clip(leftShape)
					.clickable(onClick = onManageSources)
					.padding(start = 12.dp, end = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(5.dp),
			) {
				Icon(
					painter = painterResource(R.drawable.ic_extension_settings),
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
			color = colors.surfaceContainer,
			contentColor = colors.onSurface,
		) {
			Row(
				modifier = Modifier
					.height(40.dp)
					.clip(rightShape)
					.clickable(onClick = onOpenExtensions)
					.padding(start = 10.dp, end = 12.dp),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(5.dp),
			) {
				Icon(
					painter = painterResource(R.drawable.ic_manga_source),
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
		color = colors.surfaceContainer,
		contentColor = colors.onSurface,
	) {
		Row(
			modifier = Modifier
				.height(40.dp)
				.clip(CircleShape)
				.clickable(onClick = onClick)
				.padding(horizontal = 14.dp),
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
