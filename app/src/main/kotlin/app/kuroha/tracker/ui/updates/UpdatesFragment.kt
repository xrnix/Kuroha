package app.kuroha.tracker.ui.updates

import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import androidx.appcompat.view.ActionMode
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.list.ui.MangaListFragment

@AndroidEntryPoint
class UpdatesFragment : MangaListFragment() {

	override val viewModel by viewModels<UpdatesViewModel>()
	override val isSwipeRefreshEnabled = false

	override fun onScrolledToEnd() = Unit

	override fun onCreateSelectionActionMode(menuInflater: MenuInflater, menu: Menu): Boolean {
		menuInflater.inflate(R.menu.mode_updates, menu)
		return super.onCreateSelectionActionMode(menuInflater, menu)
	}

	override fun onSelectionActionItemClicked(mode: ActionMode?, item: MenuItem): Boolean {
		return when (item.itemId) {
			R.id.action_remove -> {
				viewModel.remove(selectedItemsIds)
				mode?.finish()
				true
			}

			else -> super.onSelectionActionItemClicked(mode, item)
		}
	}
}
