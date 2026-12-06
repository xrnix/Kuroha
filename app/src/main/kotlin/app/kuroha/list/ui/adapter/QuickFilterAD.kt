package app.kuroha.list.ui.adapter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import app.kuroha.R
import app.kuroha.core.ui.widgets.ChipsView
import app.kuroha.core.util.ext.HapticEffect
import app.kuroha.core.util.ext.rememberHapticEffect
import app.kuroha.databinding.ItemQuickFilterBinding
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.domain.ListSortOrder
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.QuickFilter
import app.kuroha.settings.compose.KurohaTheme

fun quickFilterAD(
	listener: QuickFilterClickListener,
) = adapterDelegateViewBinding<QuickFilter, ListModel, ItemQuickFilterBinding>(
	{ layoutInflater, parent -> ItemQuickFilterBinding.inflate(layoutInflater, parent, false) },
) {
	var currentItems by mutableStateOf<List<ChipsView.ChipModel>>(emptyList())
	var currentSortChips by mutableStateOf<List<QuickFilter.SortChipModel>>(emptyList())

	binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
	binding.composeView.setContent {
		KurohaTheme {
			val colors = MaterialTheme.colorScheme
			val haptic = rememberHapticEffect()
			LazyRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
				modifier = Modifier
					.fillMaxWidth()
					.padding(bottom = 2.dp),
			) {
				itemsIndexed(
					items = currentSortChips,
					key = { index, chip -> "sort:$index:${chip.primary.name}" },
				) { _, chip ->
					val baseLabel = stringResource(chip.labelResId)
					val label = when {
						chip.isReverseSelected && chip.reverseDir.isNotEmpty() -> "$baseLabel ${chip.reverseDir}"
						chip.isPrimarySelected && chip.primaryDir.isNotEmpty() -> "$baseLabel ${chip.primaryDir}"
						else -> baseLabel
					}
					FilterChip(
						selected = chip.isSelected,
						onClick = {
							haptic(HapticEffect.CONFIRM)
							listener.onSortOptionClick(chip.nextOrder())
						},
						label = {
							Text(
								text = label,
								fontWeight = if (chip.isSelected) FontWeight.SemiBold else FontWeight.Normal,
							)
						},
						shape = RoundedCornerShape(50),
						colors = FilterChipDefaults.filterChipColors(
							containerColor = colors.surfaceContainer,
							labelColor = colors.onSurfaceVariant,
							selectedContainerColor = colors.primary,
							selectedLabelColor = colors.onPrimary,
							selectedLeadingIconColor = colors.onPrimary,
						),
						border = null,
					)
				}
				itemsIndexed(
					items = currentItems,
					key = { index, chip ->
						val optKey = when (val opt = chip.data as? ListFilterOption) {
							is ListFilterOption.Source -> "source:${opt.mangaSource.name}"
							is ListFilterOption.Tag -> "tag:${opt.tagId}"
							is ListFilterOption.TagTitle -> "tag_title:${opt.titleText}"
							is ListFilterOption.ContentType -> "type:${opt.contentType.name}"
							is ListFilterOption.TrackingStatus -> "tracking:${opt.status.name}"
							null -> "chip:${chip.hashCode()}"
							else -> "${opt.groupKey}:${opt.titleResId}:${opt.titleText}"
						}
						"$index:$optKey"
					},
				) { _, chip ->
					val label = chip.title?.toString()
						?: chip.titleResId.takeIf { it != 0 }?.let { stringResource(it) }
						?: ""
					FilterChip(
						selected = chip.isChecked,
						onClick = {
							haptic(HapticEffect.CONFIRM)
							(chip.data as? ListFilterOption)?.let(listener::onFilterOptionClick)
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
						} else {
							null
						},
						shape = RoundedCornerShape(50),
						colors = FilterChipDefaults.filterChipColors(
							containerColor = colors.surfaceContainer,
							labelColor = colors.onSurfaceVariant,
							selectedContainerColor = colors.primary,
							selectedLabelColor = colors.onPrimary,
							selectedLeadingIconColor = colors.onPrimary,
						),
						border = null,
					)
				}
			}
		}
	}

	bind {
		currentItems = item.items
		currentSortChips = item.sortChips
	}
}
