package app.kuroha.filter.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.core.ui.widgets.ChipsView
import app.kuroha.filter.data.PersistableFilter
import app.kuroha.filter.ui.model.FilterHeaderModel
import org.koitharu.kotatsu.parsers.model.ContentRating
import org.koitharu.kotatsu.parsers.model.ContentType
import org.koitharu.kotatsu.parsers.model.Demographic
import org.koitharu.kotatsu.parsers.model.MangaState
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.model.YEAR_UNKNOWN
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class FilterHeaderFragment : Fragment() {

	@Inject
	lateinit var filterHeaderProducer: FilterHeaderProducer

	private val filter: FilterCoordinator
		get() = (requireActivity() as FilterCoordinator.Owner).filterCoordinator

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					val headerFlow = remember(filter) {
						filterHeaderProducer.observeHeader(filter).flowOn(Dispatchers.Default)
					}
					val header by headerFlow.collectAsState(initial = FilterHeaderModel(emptyList(), null, false))
					FilterHeaderStrip(
						chips = header.chips.toList(),
						onChipClick = ::handleChipClick,
						onChipClose = ::handleChipClose,
					)
				}
			}
		}
	}

	private fun handleChipClick(chip: ChipsView.ChipModel) {
		when (val data = chip.data) {
			is MangaTag -> filter.toggleTag(data, !chip.isChecked)
			is PersistableFilter -> if (chip.isChecked) {
				filter.reset()
			} else {
				filter.setAdjusted(data.filter)
			}

			is String -> Unit
			null -> router.showTagsCatalogSheet(excludeMode = false)
		}
	}

	private fun handleChipClose(data: Any?) {
		when (data) {
			is String -> if (data == filter.snapshot().listFilter.author) {
				filter.setAuthor(null)
			} else {
				filter.setQuery(null)
			}

			is ContentRating -> filter.toggleContentRating(data, false)
			is Demographic -> filter.toggleDemographic(data, false)
			is ContentType -> filter.toggleContentType(data, false)
			is MangaState -> filter.toggleState(data, false)
			is Locale -> filter.setLocale(null)
			is Int -> filter.setYear(YEAR_UNKNOWN)
			is IntRange -> filter.setYearRange(YEAR_UNKNOWN, YEAR_UNKNOWN)
		}
	}
}

@Composable
private fun FilterHeaderStrip(
	chips: List<ChipsView.ChipModel>,
	onChipClick: (ChipsView.ChipModel) -> Unit,
	onChipClose: (Any?) -> Unit,
) {
	if (chips.isEmpty()) return
	val scrollState = rememberScrollState()
	LaunchedEffect(chips) {
		scrollState.scrollTo(0)
	}
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.horizontalScroll(scrollState)
			.padding(horizontal = 12.dp, vertical = 4.dp),
		horizontalArrangement = Arrangement.spacedBy(8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		chips.forEach { chip ->
			val label = chip.title?.toString()
				?: if (chip.titleResId != 0) stringResource(chip.titleResId) else ""
			val colors = MaterialTheme.colorScheme
			FilterChip(
				selected = chip.isChecked,
				onClick = {
					if (chip.isCloseable) {
						onChipClose(chip.data)
					} else {
						onChipClick(chip)
					}
				},
				label = { Text(text = label) },
				trailingIcon = if (chip.isCloseable) {
					{
						Icon(
							painter = painterResource(R.drawable.ic_close),
							contentDescription = null,
							modifier = Modifier.size(16.dp),
						)
					}
				} else null,
				shape = RoundedCornerShape(50),
				colors = FilterChipDefaults.filterChipColors(
					containerColor = colors.surfaceContainer,
					labelColor = colors.onSurfaceVariant,
					selectedContainerColor = colors.primary,
					selectedLabelColor = colors.onPrimary,
					selectedTrailingIconColor = colors.onPrimary,
				),
				border = null,
			)
		}
	}
}
