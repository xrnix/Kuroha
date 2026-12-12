package org.koitharu.kotatsu.settings.search

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.core.view.MenuProvider
import org.koitharu.kotatsu.R

class SettingsSearchMenuProvider(
	private val viewModel: SettingsSearchViewModel,
) : MenuProvider {

	override fun onCreateMenu(menu: Menu, menuInflater: MenuInflater) {
		val item = menu.add(Menu.NONE, R.id.action_search, 0, R.string.search)
		item.setIcon(R.drawable.ic_search)
		item.setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
	}

	override fun onMenuItemSelected(menuItem: MenuItem): Boolean {
		if (menuItem.itemId == R.id.action_search) {
			viewModel.startSearch()
			return true
		}
		return false
	}
}
