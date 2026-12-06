package app.kuroha.favourites.ui.categories.adapter

import app.kuroha.core.ui.ReorderableListAdapter
import app.kuroha.favourites.ui.categories.FavouriteCategoriesListListener
import app.kuroha.list.ui.adapter.ListItemType
import app.kuroha.list.ui.adapter.ListStateHolderListener
import app.kuroha.list.ui.adapter.emptyStateListAD
import app.kuroha.list.ui.adapter.loadingStateAD
import app.kuroha.list.ui.model.ListModel

class CategoriesAdapter(
	onItemClickListener: FavouriteCategoriesListListener,
	listListener: ListStateHolderListener,
) : ReorderableListAdapter<ListModel>() {

	init {
		addDelegate(ListItemType.CATEGORY_LARGE, categoryAD(onItemClickListener))
		addDelegate(ListItemType.NAV_ITEM, allCategoriesAD(onItemClickListener))
		addDelegate(ListItemType.STATE_EMPTY, emptyStateListAD(listListener))
		addDelegate(ListItemType.STATE_LOADING, loadingStateAD())
	}
}
