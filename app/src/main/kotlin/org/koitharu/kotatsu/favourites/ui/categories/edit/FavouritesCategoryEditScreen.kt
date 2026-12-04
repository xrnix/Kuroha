package org.koitharu.kotatsu.favourites.ui.categories.edit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.rememberHapticEffect
import org.koitharu.kotatsu.list.domain.ListSortOrder
import org.koitharu.kotatsu.settings.compose.SettingsGroup
import org.koitharu.kotatsu.settings.compose.SwitchSettingsItem

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FavouritesCategoryEditScreen(
	name: String,
	onNameChange: (String) -> Unit,
	enabledSortChips: Set<String>,
	onToggleSortChip: (String) -> Unit,
	isTrackerSectionVisible: Boolean,
	isTrackerEnabled: Boolean,
	onTrackerChange: (Boolean) -> Unit,
	isShelfEnabled: Boolean,
	onShelfChange: (Boolean) -> Unit,
	error: String?,
	enabled: Boolean,
	bottomInset: Dp,
) {
	val haptic = rememberHapticEffect()
	val colors = MaterialTheme.colorScheme
	val chipOptions = remember {
		listOf(
			ListSortOrder.NEWEST to R.string.order_added,
			ListSortOrder.ALPHABETIC to R.string.by_name,
			ListSortOrder.LAST_READ to R.string.last_read,
			ListSortOrder.REMAINING_CHAPTERS to R.string.remaining_chapters,
			ListSortOrder.TOTAL_CHAPTERS to R.string.total_chapters,
			ListSortOrder.TRACKING_STATUS to R.string.tracking_status,
			ListSortOrder.UPDATED to R.string.updated,
			ListSortOrder.RATING to R.string.by_rating,
		)
	}

	Column(
		modifier = Modifier
			.fillMaxSize()
			.verticalScroll(rememberScrollState())
			.padding(start = 16.dp, end = 16.dp, top = 8.dp)
			.padding(bottom = bottomInset + 24.dp),
	) {
		OutlinedTextField(
			value = name,
			onValueChange = { if (it.length <= NAME_MAX_LENGTH) onNameChange(it) },
			modifier = Modifier.fillMaxWidth(),
			label = { Text(stringResource(R.string.name)) },
			singleLine = true,
			enabled = enabled,
			shape = RoundedCornerShape(20.dp),
			keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
		)
		Spacer(Modifier.height(16.dp))
		SettingsGroup(
			modifier = Modifier.fillMaxWidth(),
			title = stringResource(R.string.top_sort_chips),
		) {
			item { position ->
				Surface(
					color = colors.surfaceContainerLow,
					shape = position.shape,
					modifier = Modifier.fillMaxWidth(),
				) {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 16.dp, vertical = 14.dp),
					) {
						Text(
							text = stringResource(R.string.top_sort_chips_summary),
							style = MaterialTheme.typography.bodySmall,
							color = colors.onSurfaceVariant,
						)
						Spacer(Modifier.height(10.dp))
						FlowRow(
							horizontalArrangement = Arrangement.spacedBy(8.dp),
							verticalArrangement = Arrangement.spacedBy(6.dp),
							modifier = Modifier.fillMaxWidth(),
						) {
							chipOptions.forEach { (order, labelRes) ->
								val selected = order.name in enabledSortChips
								FilterChip(
									selected = selected,
									enabled = enabled,
									onClick = {
										haptic(HapticEffect.CONFIRM)
										onToggleSortChip(order.name)
									},
									label = {
										Text(
											text = stringResource(labelRes),
											fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
										)
									},
									leadingIcon = if (selected) {
										{
											Icon(
												painter = painterResource(R.drawable.ic_check),
												contentDescription = null,
												modifier = Modifier.size(16.dp),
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
			}
		}
		Spacer(Modifier.height(12.dp))
		SettingsGroup(
			modifier = Modifier.fillMaxWidth(),
			title = stringResource(R.string.options),
		) {
			if (isTrackerSectionVisible) {
				item { position ->
					SwitchSettingsItem(
						title = stringResource(R.string.check_for_new_chapters),
						subtitle = stringResource(R.string.category_tracker_summary),
						icon = R.drawable.ic_updated,
						checked = isTrackerEnabled,
						onCheckedChange = onTrackerChange,
						shape = position.shape,
						enabled = enabled,
						modifier = Modifier.fillMaxWidth(),
					)
				}
			}
			item { position ->
				SwitchSettingsItem(
					title = stringResource(R.string.show_on_shelf),
					subtitle = stringResource(R.string.category_shelf_summary),
					icon = R.drawable.ic_eye,
					checked = isShelfEnabled,
					onCheckedChange = onShelfChange,
					shape = position.shape,
					enabled = enabled,
					modifier = Modifier.fillMaxWidth(),
				)
			}
		}
		if (!error.isNullOrEmpty()) {
			Spacer(Modifier.height(16.dp))
			Text(
				text = error,
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.error,
			)
		}
	}
}

private const val NAME_MAX_LENGTH = 120
