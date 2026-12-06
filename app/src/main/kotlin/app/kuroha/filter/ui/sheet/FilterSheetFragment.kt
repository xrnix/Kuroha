package app.kuroha.filter.ui.sheet

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kuroha.R
import app.kuroha.core.model.titleResId
import app.kuroha.core.nav.router
import app.kuroha.core.ui.model.titleRes
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.ui.sheet.SheetChip
import app.kuroha.core.ui.sheet.SheetChips
import app.kuroha.core.ui.sheet.SheetContentPadding
import app.kuroha.core.ui.sheet.SheetSection
import app.kuroha.core.ui.sheet.SheetSelectorField
import app.kuroha.core.ui.util.syncedRangeSliderState
import app.kuroha.core.ui.util.syncedSliderState
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.getDisplayName
import app.kuroha.databinding.SheetListModeBinding
import app.kuroha.filter.ui.FilterCoordinator
import app.kuroha.filter.ui.model.FilterProperty
import app.kuroha.settings.compose.KurohaTheme
import org.koitharu.kotatsu.parsers.model.YEAR_UNKNOWN
import kotlin.math.roundToInt

class FilterSheetFragment : BaseAdaptiveSheet<SheetListModeBinding>() {

	override fun onApplyWindowInsets(v: android.view.View, insets: androidx.core.view.WindowInsetsCompat): androidx.core.view.WindowInsetsCompat = insets

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetListModeBinding {
		return SheetListModeBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val filter = FilterCoordinator.require(this)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				Column(
					modifier = Modifier
						.fillMaxWidth()
						.navigationBarsPadding(),
				) {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.weight(1f, fill = false)
							.heightIn(max = 560.dp)
							.verticalScroll(rememberScrollState())
							.padding(top = 8.dp, bottom = 12.dp),
					) {
						Content(filter)
					}
					HorizontalDivider()
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 16.dp, vertical = 10.dp),
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						OutlinedButton(
							onClick = { filter.reset() },
							shape = RoundedCornerShape(50),
							modifier = Modifier.weight(1f),
						) {
							Text(text = stringResource(R.string.reset))
						}
						if (dialog != null) {
							Button(
								onClick = { dismiss() },
								shape = RoundedCornerShape(50),
								modifier = Modifier.weight(1f),
							) {
								Text(text = stringResource(R.string.done))
							}
						}
					}
				}
			}
		}
	}

	@Composable
	private fun Content(filter: FilterCoordinator) {
		val context = LocalContext.current
		val sortOrder by filter.sortOrder.collectAsState()
		val locale by filter.locale.collectAsState()
		val originalLocale by filter.originalLocale.collectAsState()
		val tags by filter.tags.collectAsState()
		val tagsExcluded by filter.tagsExcluded.collectAsState()
		val authors by filter.authors.collectAsState()
		val states by filter.states.collectAsState()
		val contentTypes by filter.contentTypes.collectAsState()
		val contentRating by filter.contentRating.collectAsState()
		val demographics by filter.demographics.collectAsState()
		val year by filter.year.collectAsState()
		val yearRange by filter.yearRange.collectAsState()
		val isMultipleTagsSupported = remember { filter.capabilities.isMultipleTagsSupported }

		Column(modifier = Modifier.padding(bottom = 8.dp)) {
			if (!sortOrder.isEmpty()) {
				SheetSection(title = stringResource(R.string.sort_order)) {
					SingleChoiceField(
						property = sortOrder,
						label = { stringResource(it.titleRes) },
						onSelect = filter::setSortOrder,
					)
				}
			}
			if (!locale.isEmpty()) {
				SheetSection(title = stringResource(R.string.language)) {
					SingleChoiceField(
						property = locale,
						label = { it.getDisplayName(context) },
						onSelect = filter::setLocale,
					)
				}
			}
			if (!originalLocale.isEmpty()) {
				SheetSection(title = stringResource(R.string.original_language)) {
					SingleChoiceField(
						property = originalLocale,
						label = { it.getDisplayName(context) },
						onSelect = filter::setOriginalLocale,
					)
				}
			}
			if (!tags.isEmptyAndSuccess()) {
				SheetSection(
					title = stringResource(if (isMultipleTagsSupported) R.string.genres else R.string.genre),
					moreLabel = stringResource(R.string.show_all),
					onMore = { router.showTagsCatalogSheet(excludeMode = false) },
				) {
					val error = tags.error
					if (error != null) {
						Text(
							text = error.getDisplayMessage(resources),
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.error,
							modifier = Modifier.padding(horizontal = SheetContentPadding),
						)
					}
					ChipsField(
						property = tags,
						label = { it.title },
						onToggle = { tag, isSelected -> filter.toggleTag(tag, isSelected) },
					)
				}
			}
			if (!tagsExcluded.isEmpty()) {
				SheetSection(
					title = stringResource(R.string.genres_exclude),
					moreLabel = stringResource(R.string.show_all),
					onMore = { router.showTagsCatalogSheet(excludeMode = true) },
				) {
					ChipsField(
						property = tagsExcluded,
						label = { it.title },
						onToggle = { tag, isSelected -> filter.toggleTagExclude(tag, isSelected) },
					)
				}
			}
			if (!authors.isEmpty()) {
				SheetSection(title = stringResource(R.string.author)) {
					ChipsField(
						property = authors,
						label = { it },
						onToggle = { author, isSelected -> filter.setAuthor(author.takeIf { isSelected }) },
					)
				}
			}
			if (!contentTypes.isEmpty()) {
				SheetSection(title = stringResource(R.string.type)) {
					ChipsField(
						property = contentTypes,
						label = { stringResource(it.titleResId) },
						onToggle = { type, isSelected -> filter.toggleContentType(type, isSelected) },
					)
				}
			}
			if (!states.isEmpty()) {
				SheetSection(title = stringResource(R.string.state)) {
					ChipsField(
						property = states,
						label = { stringResource(it.titleResId) },
						onToggle = { state, isSelected -> filter.toggleState(state, isSelected) },
					)
				}
			}
			if (!contentRating.isEmpty()) {
				SheetSection(title = stringResource(R.string.content_rating)) {
					ChipsField(
						property = contentRating,
						label = { stringResource(it.titleResId) },
						onToggle = { rating, isSelected -> filter.toggleContentRating(rating, isSelected) },
					)
				}
			}
			if (!demographics.isEmpty()) {
				SheetSection(title = stringResource(R.string.demographics)) {
					ChipsField(
						property = demographics,
						label = { stringResource(it.titleResId) },
						onToggle = { demographic, isSelected -> filter.toggleDemographic(demographic, isSelected) },
					)
				}
			}
			if (!year.isEmpty()) {
				val from = year.availableItems.first().toFloat()
				val to = year.availableItems.last().toFloat()
				val selected = year.selectedItems.singleOrNull() ?: YEAR_UNKNOWN
				SheetSection(
					title = stringResource(R.string.year),
					value = if (selected == YEAR_UNKNOWN) stringResource(R.string.any) else selected.toString(),
				) {
					Slider(
						state = syncedSliderState(if (selected == YEAR_UNKNOWN) from else selected.toFloat().coerceIn(from, to), from..to),
						onValueChange = { value ->
							filter.setYear(if (value <= from) YEAR_UNKNOWN else value.roundToInt())
						},
						modifier = Modifier.padding(horizontal = SheetContentPadding),
					)
				}
			}
			if (!yearRange.isEmpty()) {
				val from = yearRange.availableItems.first().toFloat()
				val to = yearRange.availableItems.last().toFloat()
				val selectedFrom = (yearRange.selectedItems.firstOrNull()?.toFloat() ?: from).coerceIn(from, to)
				val selectedTo = (yearRange.selectedItems.lastOrNull()?.toFloat() ?: to).coerceIn(selectedFrom, to)
				SheetSection(
					title = stringResource(R.string.years),
					value = stringResource(
						R.string.memory_usage_pattern,
						selectedFrom.roundToInt().toString(),
						selectedTo.roundToInt().toString(),
					),
				) {
					RangeSlider(
						state = syncedRangeSliderState(selectedFrom..selectedTo, from..to),
						onValueChange = { range ->
							filter.setYearRange(
								valueFrom = if (range.start <= from) YEAR_UNKNOWN else range.start.roundToInt(),
								valueTo = if (range.endInclusive >= to) YEAR_UNKNOWN else range.endInclusive.roundToInt(),
							)
						},
						modifier = Modifier.padding(horizontal = SheetContentPadding, vertical = 8.dp),
					)
				}
			}
		}
	}

	@Composable
	private fun <T> SingleChoiceField(
		property: FilterProperty<T>,
		label: @Composable (T) -> String,
		onSelect: (T) -> Unit,
	) {
		val selected = property.selectedItems.singleOrNull()
		SheetSelectorField(
			current = selected?.let { label(it) }.orEmpty(),
			items = property.availableItems.map { label(it) },
			onSelect = { index -> property.availableItems.getOrNull(index)?.let(onSelect) },
			modifier = Modifier.padding(horizontal = SheetContentPadding),
		)
	}

	@Composable
	private fun <T> ChipsField(
		property: FilterProperty<T>,
		label: @Composable (T) -> String,
		onToggle: (T, Boolean) -> Unit,
	) {
		val items = property.availableItems
		SheetChips(
			chips = items.map { SheetChip(title = label(it), isChecked = it in property.selectedItems) },
			onClick = { index ->
				val item = items.getOrNull(index) ?: return@SheetChips
				onToggle(item, item !in property.selectedItems)
			},
			modifier = Modifier.padding(horizontal = SheetContentPadding),
		)
	}
}
