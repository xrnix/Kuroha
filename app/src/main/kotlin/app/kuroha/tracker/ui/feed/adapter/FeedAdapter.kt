package app.kuroha.tracker.ui.feed.adapter

import android.content.Context
import app.kuroha.core.ui.BaseListAdapter
import app.kuroha.core.ui.list.OnListItemClickListener
import app.kuroha.core.ui.list.fastscroll.FastScroller
import app.kuroha.list.ui.adapter.ListItemType
import app.kuroha.list.ui.adapter.MangaListListener
import app.kuroha.list.ui.adapter.emptyStateListAD
import app.kuroha.list.ui.adapter.errorFooterAD
import app.kuroha.list.ui.adapter.errorStateListAD
import app.kuroha.list.ui.adapter.listHeaderAD
import app.kuroha.list.ui.adapter.loadingFooterAD
import app.kuroha.list.ui.adapter.loadingStateAD
import app.kuroha.list.ui.adapter.quickFilterAD
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.size.ItemSizeResolver
import app.kuroha.tracker.ui.feed.model.FeedItem

class FeedAdapter(
	listener: MangaListListener,
	sizeResolver: ItemSizeResolver,
	feedClickListener: OnListItemClickListener<FeedItem>,
) : BaseListAdapter<ListModel>(), FastScroller.SectionIndexer {

	init {
		addDelegate(ListItemType.FEED, feedItemAD(feedClickListener))
		addDelegate(
			ListItemType.MANGA_NESTED_GROUP,
			updatedMangaAD(
				sizeResolver = sizeResolver,
				listener = listener,
				headerClickListener = listener,
			),
		)
		addDelegate(ListItemType.FOOTER_LOADING, loadingFooterAD())
		addDelegate(ListItemType.STATE_LOADING, loadingStateAD())
		addDelegate(ListItemType.FOOTER_ERROR, errorFooterAD(listener))
		addDelegate(ListItemType.STATE_ERROR, errorStateListAD(listener))
		addDelegate(ListItemType.HEADER, listHeaderAD(listener))
		addDelegate(ListItemType.STATE_EMPTY, emptyStateListAD(listener))
		addDelegate(ListItemType.QUICK_FILTER, quickFilterAD(listener))
	}

	override fun getSectionText(context: Context, position: Int): CharSequence? {
		return findHeader(position)?.getText(context)
	}
}
