package app.kuroha.search.ui.multi.adapter

import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView.RecycledViewPool
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import app.kuroha.R
import app.kuroha.core.model.UnknownMangaSource
import app.kuroha.core.ui.BaseListAdapter
import app.kuroha.core.ui.list.AdapterDelegateClickListenerAdapter
import app.kuroha.core.ui.list.OnListItemClickListener
import app.kuroha.core.ui.list.decor.SpacingItemDecoration
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.textAndVisible
import app.kuroha.databinding.ItemListGroupBinding
import app.kuroha.list.ui.MangaSelectionDecoration
import app.kuroha.list.ui.adapter.ListItemType
import app.kuroha.list.ui.adapter.mangaGridItemAD
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.MangaListModel
import app.kuroha.list.ui.size.ItemSizeResolver
import app.kuroha.search.ui.multi.SearchResultsListModel
import app.kuroha.sourcescore.ui.HotSourceMarker

fun searchResultsAD(
	sharedPool: RecycledViewPool,
	sizeResolver: ItemSizeResolver,
	selectionDecoration: MangaSelectionDecoration,
	listener: OnListItemClickListener<MangaListModel>,
	itemClickListener: OnListItemClickListener<SearchResultsListModel>,
) = adapterDelegateViewBinding<SearchResultsListModel, ListModel, ItemListGroupBinding>(
	{ layoutInflater, parent -> ItemListGroupBinding.inflate(layoutInflater, parent, false) },
) {

	binding.recyclerView.setRecycledViewPool(sharedPool)
	val adapter = BaseListAdapter<ListModel>().apply {
		addDelegate(ListItemType.MANGA_GRID, mangaGridItemAD(sizeResolver, listener))
	}
	binding.recyclerView.addItemDecoration(selectionDecoration)
	binding.recyclerView.adapter = adapter
	val spacing = context.resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer)
	binding.recyclerView.addItemDecoration(SpacingItemDecoration(spacing, withBottomPadding = true))
	val eventListener = AdapterDelegateClickListenerAdapter(this, itemClickListener)
	binding.buttonMore.setOnClickListener(eventListener)
	val hotMarker = HotSourceMarker(context)

	bind {
		binding.textViewTitle.text = hotMarker.decorate(item.getTitle(context), item.isHot)
		binding.buttonMore.isVisible = item.source !== UnknownMangaSource
		adapter.items = item.list
		binding.recyclerView.isGone = item.list.isEmpty()
		binding.textViewError.textAndVisible = item.error?.getDisplayMessage(context.resources)
	}
}
