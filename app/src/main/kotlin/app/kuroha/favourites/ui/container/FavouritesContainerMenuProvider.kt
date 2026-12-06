package app.kuroha.favourites.ui.container

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import app.kuroha.R
import app.kuroha.core.nav.AppRouter
import app.kuroha.favourites.ui.list.FavouritesFilterSortSheet

class FavouritesContainerMenuProvider(
	private val router: AppRouter,
	private val fragment: FavouritesContainerFragment,
) : MenuProvider {

	override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
		menuInflater.inflate(R.menu.opt_favourites_container, menu)
	}

	override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
		when (menuItem.itemId) {
			R.id.action_display -> {
				fragment.showFilterSortSheet(FavouritesFilterSortSheet.TAB_DISPLAY)
			}

			R.id.action_manage -> {
				router.openFavoriteCategories()
			}

			else -> return false
		}
		return true
	}
}
