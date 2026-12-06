package app.kuroha.list.ui

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.favourites.ui.container.FavouritesContainerFragment
import app.kuroha.favourites.ui.list.FavouritesListFragment
import app.kuroha.history.ui.HistoryListFragment
import app.kuroha.list.ui.config.ListConfigSection
import app.kuroha.suggestions.ui.SuggestionsFragment
import app.kuroha.tracker.ui.updates.UpdatesFragment

class MangaListMenuProvider(
	private val fragment: Fragment,
) : MenuProvider {

	override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
		val isInLibrary = fragment is FavouritesListFragment ||
			fragment.parentFragment is FavouritesContainerFragment ||
			fragment.arguments?.getBoolean(app.kuroha.local.ui.LocalListFragment.ARG_IN_LIBRARY) == true
		if (isInLibrary) {
			return
		}
		menuInflater.inflate(R.menu.opt_list, menu)
	}

	override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
		R.id.action_list_mode -> {
			if (fragment is FavouritesListFragment) {
				fragment.showFilterSortSheet()
			} else {
				val section: ListConfigSection = when (fragment) {
					is HistoryListFragment -> ListConfigSection.History
					is SuggestionsFragment -> ListConfigSection.Suggestions
					is UpdatesFragment -> ListConfigSection.Updated
					else -> ListConfigSection.General
				}
				fragment.router.showListConfigSheet(section)
			}
			true
		}

		else -> false
	}
}
