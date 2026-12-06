package app.kuroha.tracker.domain

import app.kuroha.core.prefs.AppSettings
import app.kuroha.favourites.domain.FavouritesRepository
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.domain.MangaListQuickFilter
import javax.inject.Inject

class UpdatesListQuickFilter @Inject constructor(
	private val favouritesRepository: FavouritesRepository,
	settings: AppSettings,
) : MangaListQuickFilter(settings) {

	override suspend fun getAvailableFilterOptions(): List<ListFilterOption> =
		favouritesRepository.getMostUpdatedCategories(
			limit = 4,
		).map {
			ListFilterOption.Favorite(it)
		}
}
