package app.kuroha.list.ui

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.list.ui.config.ListConfigSection
import app.kuroha.suggestions.ui.SuggestionsFragment
import app.kuroha.tracker.ui.updates.UpdatesFragment

class MangaListMenuProvider(
	private val fragment: MangaListFragment,
) : MenuProvider {

	private val section: ListConfigSection
		get() = when (fragment) {
			is SuggestionsFragment -> ListConfigSection.Suggestions
			is UpdatesFragment -> ListConfigSection.Updated
			else -> ListConfigSection.General
		}

	override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
		menuInflater.inflate(R.menu.opt_list, menu)
	}

	override fun onPrepareMenu(menu: Menu) {
		menu.findItem(R.id.action_sort)?.isVisible = false
	}

	override fun onMenuItemSelected(menuItem: MenuItem): Boolean = when (menuItem.itemId) {
		R.id.action_list_mode -> {
			fragment.router.showListConfigSheet(section)
			true
		}

		else -> false
	}
}
