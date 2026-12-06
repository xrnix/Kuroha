package app.kuroha.favourites.ui.list

import android.os.Bundle
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import androidx.appcompat.view.ActionMode
import androidx.fragment.app.viewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.util.ext.withArgs
import app.kuroha.list.ui.MangaListFragment

@AndroidEntryPoint
class FavouritesListFragment : MangaListFragment() {

	override val viewModel by viewModels<FavouritesListViewModel>()

	override val isSwipeRefreshEnabled = false

	val categoryId
		get() = viewModel.categoryId

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		
	}

	override fun onScrolledToEnd() = viewModel.requestMoreItems()

	override fun onEmptyActionClick() = viewModel.clearFilter()

	override fun onFilterClick(view: View?) {
		showFilterSortSheet(FavouritesFilterSortSheet.TAB_DISPLAY)
	}

	override fun onSortChipClick() {
		showFilterSortSheet(FavouritesFilterSortSheet.TAB_DISPLAY)
	}

	override fun onSortOptionClick(order: app.kuroha.list.domain.ListSortOrder) {
		viewModel.setSortOrder(order)
	}

	fun showFilterSortSheet(initialTab: Int = FavouritesFilterSortSheet.TAB_DISPLAY) {
		if (childFragmentManager.findFragmentByTag(TAG_FILTER_SORT_SHEET) != null) return
		FavouritesFilterSortSheet.newInstance(initialTab)
			.show(childFragmentManager, TAG_FILTER_SORT_SHEET)
	}

	internal fun getListViewModel(): FavouritesListViewModel = viewModel

	override fun onCreateSelectionActionMode(menuInflater: MenuInflater, menu: Menu): Boolean {
		menuInflater.inflate(R.menu.mode_favourites, menu)
		return super.onCreateSelectionActionMode(menuInflater, menu)
	}

	override fun onSelectionActionItemClicked(mode: ActionMode?, item: MenuItem): Boolean {
		return when (item.itemId) {
			R.id.action_pin -> {
				viewModel.setPinned(selectedItemsIds, isPinned = true)
				mode?.finish()
				true
			}

			R.id.action_unpin -> {
				viewModel.setPinned(selectedItemsIds, isPinned = false)
				mode?.finish()
				true
			}

			R.id.action_remove -> {
				viewModel.removeFromFavourites(selectedItemsIds)
				mode?.finish()
				true
			}

			R.id.action_mark_current -> {
				val itemsSnapshot = selectedItems
				MaterialAlertDialogBuilder(context ?: return false)
					.setTitle(item.title)
					.setMessage(R.string.mark_as_completed_prompt)
					.setNegativeButton(android.R.string.cancel, null)
					.setPositiveButton(android.R.string.ok) { _, _ ->
						viewModel.markAsRead(itemsSnapshot)
						mode?.finish()
					}.show()
				true
			}

			else -> super.onSelectionActionItemClicked(mode, item)
		}
	}

	companion object {

		const val NO_ID = 0L
		private const val TAG_FILTER_SORT_SHEET = "FavouritesFilterSortSheet"

		fun newInstance(categoryId: Long) = FavouritesListFragment().withArgs(1) {
			putLong(AppRouter.KEY_ID, categoryId)
		}
	}
}
