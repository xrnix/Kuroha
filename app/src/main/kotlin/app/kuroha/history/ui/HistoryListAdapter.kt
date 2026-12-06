package app.kuroha.history.ui

import android.content.Context
import app.kuroha.core.ui.list.fastscroll.FastScroller
import app.kuroha.list.ui.adapter.ListItemType
import app.kuroha.list.ui.adapter.MangaListAdapter
import app.kuroha.list.ui.adapter.MangaListListener
import app.kuroha.list.ui.size.ItemSizeResolver

class HistoryListAdapter(
	listener: MangaListListener,
	sizeResolver: ItemSizeResolver,
	onStatsClick: () -> Unit,
) : MangaListAdapter(listener, sizeResolver), FastScroller.SectionIndexer {

	init {
		addDelegate(ListItemType.HOME_HEADER, homeHeaderAD(onStatsClick))
	}

	override fun getSectionText(context: Context, position: Int): CharSequence? {
		return findHeader(position)?.getText(context)
	}
}
