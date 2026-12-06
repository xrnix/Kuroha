package app.kuroha.details.ui.related

import android.view.Menu
import android.view.MenuInflater
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.list.ui.MangaListFragment

@AndroidEntryPoint
class RelatedListFragment : MangaListFragment() {

	override val viewModel by viewModels<RelatedListViewModel>()
	override val isSwipeRefreshEnabled = false

	override fun onScrolledToEnd() = Unit

	override fun onCreateSelectionActionMode(menuInflater: MenuInflater, menu: Menu): Boolean {
		menuInflater.inflate(R.menu.mode_remote, menu)
		return super.onCreateSelectionActionMode(menuInflater, menu)
	}
}

