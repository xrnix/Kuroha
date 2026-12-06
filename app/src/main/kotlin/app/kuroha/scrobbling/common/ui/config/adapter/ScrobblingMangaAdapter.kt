package app.kuroha.scrobbling.common.ui.config.adapter

import app.kuroha.core.ui.BaseListAdapter
import app.kuroha.core.ui.list.OnListItemClickListener
import app.kuroha.list.ui.adapter.ListItemType
import app.kuroha.list.ui.adapter.emptyStateListAD
import app.kuroha.list.ui.model.ListModel
import app.kuroha.scrobbling.common.domain.model.ScrobblingInfo

class ScrobblingMangaAdapter(
	clickListener: OnListItemClickListener<ScrobblingInfo>,
) : BaseListAdapter<ListModel>() {

	init {
		addDelegate(ListItemType.HEADER, scrobblingHeaderAD())
		addDelegate(ListItemType.STATE_EMPTY, emptyStateListAD(null))
		addDelegate(ListItemType.MANGA_SCROBBLING, scrobblingMangaAD(clickListener))
	}
}
