package app.kuroha.stats.ui

import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import app.kuroha.R
import app.kuroha.core.model.FavouriteCategory
import app.kuroha.core.ui.BaseViewModel
import app.kuroha.core.ui.util.ReversibleAction
import app.kuroha.core.util.ext.MutableEventFlow
import app.kuroha.core.util.ext.call
import app.kuroha.favourites.domain.FavouritesRepository
import app.kuroha.stats.data.StatsRepository
import app.kuroha.stats.domain.ReadingStats
import app.kuroha.stats.domain.StatsPeriod
import javax.inject.Inject

@HiltViewModel
class StatsViewModel @Inject constructor(
	private val repository: StatsRepository,
	favouritesRepository: FavouritesRepository,
) : BaseViewModel() {

	val period = MutableStateFlow(StatsPeriod.ALL)
	val selectedCategories = MutableStateFlow<Set<Long>>(emptySet())
	val onActionDone = MutableEventFlow<ReversibleAction>()
	val favoriteCategories = favouritesRepository.observeCategories()

	val stats = MutableStateFlow(ReadingStats())

	init {
		launchJob(Dispatchers.Default) {
			combine(period, selectedCategories, ::Pair).collectLatest { (p, categories) ->
				stats.value = withLoading { repository.getStatsSnapshot(p, categories) }
			}
		}
	}

	fun toggleCategory(category: FavouriteCategory) {
		val snapshot = selectedCategories.value
		selectedCategories.value = if (category.id in snapshot) {
			snapshot - category.id
		} else {
			snapshot + category.id
		}
	}

	fun clearCategories() {
		selectedCategories.value = emptySet()
	}

	fun clearStats() {
		launchLoadingJob(Dispatchers.Default) {
			repository.clearStats()
			stats.value = ReadingStats(period = period.value)
			onActionDone.call(ReversibleAction(R.string.stats_cleared, null))
		}
	}
}
