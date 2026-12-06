package app.kuroha.details.ui.pager.pages

import android.content.Context
import app.kuroha.core.ui.BaseListAdapter
import app.kuroha.core.ui.list.OnListItemClickListener
import app.kuroha.core.ui.list.fastscroll.FastScroller
import app.kuroha.list.ui.adapter.ListItemType
import app.kuroha.list.ui.adapter.listHeaderAD
import app.kuroha.list.ui.model.ListModel

class PageThumbnailAdapter(
	clickListener: OnListItemClickListener<PageThumbnail>,
) : BaseListAdapter<ListModel>(), FastScroller.SectionIndexer {

	init {
		addDelegate(ListItemType.PAGE_THUMB, pageThumbnailAD(clickListener))
		addDelegate(ListItemType.HEADER, listHeaderAD(null))
	}

	override fun getSectionText(context: Context, position: Int): CharSequence? {
		return findHeader(position)?.getText(context)
	}
}
