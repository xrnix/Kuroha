package app.kuroha.explore.ui.adapter

import app.kuroha.core.ui.BaseListAdapter
import app.kuroha.core.ui.list.OnListItemClickListener
import app.kuroha.explore.ui.model.MangaSourceItem
import app.kuroha.list.ui.adapter.ListItemType
import app.kuroha.list.ui.adapter.emptyHintAD
import app.kuroha.list.ui.adapter.listHeaderAD
import app.kuroha.list.ui.adapter.loadingStateAD
import app.kuroha.list.ui.model.ListModel
import org.koitharu.kotatsu.parsers.model.Manga

class ExploreAdapter(
	listener: ExploreListEventListener,
	clickListener: OnListItemClickListener<MangaSourceItem>,
	mangaClickListener: OnListItemClickListener<Manga>,
) : BaseListAdapter<ListModel>() {

	init {
		addDelegate(ListItemType.EXPLORE_BUTTONS, exploreButtonsAD(listener))
		addDelegate(
			ListItemType.EXPLORE_SUGGESTION,
			exploreRecommendationItemAD(mangaClickListener),
		)
		addDelegate(ListItemType.HEADER, listHeaderAD(listener))
		addDelegate(ListItemType.EXPLORE_SOURCE_LIST, exploreSourceListItemAD(clickListener))
		addDelegate(ListItemType.EXPLORE_SOURCE_GRID, exploreSourceGridItemAD(clickListener))
		addDelegate(ListItemType.HINT_EMPTY, emptyHintAD(listener))
		addDelegate(ListItemType.STATE_LOADING, loadingStateAD())
	}
}
