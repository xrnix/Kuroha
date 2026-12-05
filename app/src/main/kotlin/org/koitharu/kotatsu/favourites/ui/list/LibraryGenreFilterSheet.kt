package org.koitharu.kotatsu.favourites.ui.list

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.sheet.BaseAdaptiveSheet
import org.koitharu.kotatsu.core.ui.sheet.SheetContentPadding
import org.koitharu.kotatsu.core.ui.sheet.SheetRows
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.consume
import org.koitharu.kotatsu.core.util.ext.rememberHapticEffect
import org.koitharu.kotatsu.databinding.SheetListModeBinding
import org.koitharu.kotatsu.favourites.domain.FavouritesRepository
import org.koitharu.kotatsu.local.data.index.LocalMangaIndex
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import javax.inject.Inject

@AndroidEntryPoint
class LibraryGenreFilterSheet : BaseAdaptiveSheet<SheetListModeBinding>() {

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var favouritesRepository: FavouritesRepository

	@Inject
	lateinit var localMangaIndex: LocalMangaIndex

	override fun onCreateViewBinding(
		inflater: LayoutInflater,
		container: ViewGroup?,
	) = SheetListModeBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				SheetRows {
					GenreFilterContent()
				}
			}
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		viewBinding?.scrollView?.updatePadding(
			bottom = insets.getInsets(typeMask).bottom,
		)
		return insets.consume(v, typeMask, bottom = true)
	}

	@OptIn(ExperimentalLayoutApi::class)
	@Composable
	private fun GenreFilterContent() {
		val colors = MaterialTheme.colorScheme
		val haptic = rememberHapticEffect()
		var allGenres by remember { mutableStateOf<List<String>>(emptyList()) }
		var selected by remember { mutableStateOf(settings.libraryGenreFilters) }
		var search by remember { mutableStateOf("") }

		LaunchedEffect(Unit) {
			allGenres = withContext(Dispatchers.IO) {
				val favTags = runCatching { favouritesRepository.findPopularTagTitles(0L, 120) }.getOrDefault(emptyList())
				val localTags = runCatching { localMangaIndex.getAvailableTags(skipNsfw = false) }.getOrDefault(emptyList())
				(favTags + localTags).distinct().sortedBy { it.lowercase() }
			}
		}

		val visibleGenres = remember(allGenres, search) {
			val q = search.trim()
			if (q.isEmpty()) allGenres else allGenres.filter { it.contains(q, ignoreCase = true) }
		}

		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = SheetContentPadding)
				.padding(top = 12.dp, bottom = 20.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				Text(
					text = if (selected.isEmpty()) {
						stringResource(R.string.genres)
					} else {
						"${stringResource(R.string.genres)} (${selected.size})"
					},
					style = MaterialTheme.typography.titleLarge,
					fontWeight = FontWeight.SemiBold,
					color = colors.onSurface,
				)
				if (selected.isNotEmpty()) {
					TextButton(
						onClick = {
							haptic(HapticEffect.CONFIRM)
							selected = emptySet()
							settings.libraryGenreFilters = emptySet()
						},
					) {
						Text(stringResource(R.string.reset))
					}
				}
			}

			if (allGenres.size > 10) {
				Spacer(Modifier.height(10.dp))
				OutlinedTextField(
					value = search,
					onValueChange = { search = it },
					label = { Text(stringResource(R.string.search)) },
					singleLine = true,
					shape = RoundedCornerShape(20.dp),
					modifier = Modifier.fillMaxWidth(),
				)
			}

			Spacer(Modifier.height(12.dp))

			if (visibleGenres.isEmpty()) {
				Text(
					text = stringResource(R.string.nothing_found),
					style = MaterialTheme.typography.bodyMedium,
					color = colors.onSurfaceVariant,
					modifier = Modifier.padding(vertical = 12.dp),
				)
			} else {
				Surface(
					color = colors.surfaceContainerLow,
					shape = RoundedCornerShape(20.dp),
					modifier = Modifier.fillMaxWidth(),
				) {
					FlowRow(
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalArrangement = Arrangement.spacedBy(6.dp),
						modifier = Modifier
							.fillMaxWidth()
							.padding(14.dp),
					) {
						visibleGenres.forEach { genre ->
							val isSelected = genre in selected
							FilterChip(
								selected = isSelected,
								onClick = {
									haptic(HapticEffect.CONFIRM)
									val next = selected.toMutableSet()
									if (!next.add(genre)) {
										next.remove(genre)
									}
									selected = next
									settings.libraryGenreFilters = next
								},
								label = {
									Text(
										text = genre,
										fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
									)
								},
								leadingIcon = if (isSelected) {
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

	companion object {
		const val TAG = "LibraryGenreFilterSheet"
	}
}
