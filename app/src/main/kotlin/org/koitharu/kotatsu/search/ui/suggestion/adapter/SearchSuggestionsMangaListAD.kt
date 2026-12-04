package org.koitharu.kotatsu.search.ui.suggestion.adapter

import android.view.ViewGroup
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.hannesdorfmann.adapterdelegates4.AsyncListDifferDelegationAdapter
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegate
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.list.decor.SpacingItemDecoration
import org.koitharu.kotatsu.core.util.RecyclerViewScrollCallback
import org.koitharu.kotatsu.core.util.ext.setTooltipCompat
import org.koitharu.kotatsu.databinding.ItemSearchSuggestionMangaGridBinding
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.search.ui.suggestion.SearchSuggestionListener
import org.koitharu.kotatsu.search.ui.suggestion.model.SearchSuggestionItem

fun searchSuggestionMangaListAD(
	listener: SearchSuggestionListener,
) = adapterDelegate<SearchSuggestionItem.MangaList, SearchSuggestionItem>(R.layout.item_search_suggestion_manga_list) {
	var isGridMode = false
	val adapter = AsyncListDifferDelegationAdapter(
		SuggestionMangaDiffCallback(),
		searchSuggestionMangaGridAD(listener) { isGridMode },
	)
	val recyclerView = itemView as RecyclerView
	recyclerView.adapter = adapter
	val spacing = context.resources.getDimensionPixelOffset(R.dimen.search_suggestions_manga_spacing)
	val rowHeight = context.resources.getDimensionPixelOffset(R.dimen.search_suggestions_manga_height)
	recyclerView.updatePadding(
		left = recyclerView.paddingLeft - spacing,
		right = recyclerView.paddingRight - spacing,
	)
	recyclerView.addItemDecoration(SpacingItemDecoration(spacing, withBottomPadding = true))
	val scrollResetCallback = RecyclerViewScrollCallback(recyclerView, 0, 0)

	bind {
		isGridMode = item.isGrid
		if (item.isGrid) {
			val widthDp = context.resources.configuration.screenWidthDp
			val spanCount = (widthDp / 120).coerceIn(3, 6)
			if ((recyclerView.layoutManager as? GridLayoutManager)?.spanCount != spanCount) {
				recyclerView.layoutManager = GridLayoutManager(context, spanCount)
			}
			recyclerView.isNestedScrollingEnabled = false
			if (recyclerView.layoutParams.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
				recyclerView.layoutParams = recyclerView.layoutParams.apply {
					height = ViewGroup.LayoutParams.WRAP_CONTENT
				}
			}
		} else {
			if (recyclerView.layoutManager is GridLayoutManager || recyclerView.layoutManager == null) {
				recyclerView.layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false)
			}
			recyclerView.isNestedScrollingEnabled = true
			if (recyclerView.layoutParams.height != rowHeight) {
				recyclerView.layoutParams = recyclerView.layoutParams.apply {
					height = rowHeight
				}
			}
		}
		adapter.setItems(item.items, scrollResetCallback)
	}
}

private fun searchSuggestionMangaGridAD(
	listener: SearchSuggestionListener,
	isGridMode: () -> Boolean,
) = adapterDelegateViewBinding<Manga, Manga, ItemSearchSuggestionMangaGridBinding>(
	{ layoutInflater, parent -> ItemSearchSuggestionMangaGridBinding.inflate(layoutInflater, parent, false) },
) {
	val horizontalWidth = (104 * context.resources.displayMetrics.density).toInt()
	val gridHeight = (180 * context.resources.displayMetrics.density).toInt()

	itemView.setOnClickListener {
		listener.onMangaClick(item)
	}

	bind {
		val lp = itemView.layoutParams
		if (lp != null) {
			if (isGridMode()) {
				lp.width = ViewGroup.LayoutParams.MATCH_PARENT
				lp.height = gridHeight
			} else {
				lp.width = horizontalWidth
				lp.height = ViewGroup.LayoutParams.MATCH_PARENT
			}
			itemView.layoutParams = lp
		}
		itemView.setTooltipCompat(item.title)
		binding.imageViewCover.setImageAsync(item.coverUrl, item.source)
		binding.textViewTitle.text = item.title
	}
}

private class SuggestionMangaDiffCallback : DiffUtil.ItemCallback<Manga>() {

	override fun areItemsTheSame(oldItem: Manga, newItem: Manga): Boolean {
		return oldItem.id == newItem.id
	}

	override fun areContentsTheSame(oldItem: Manga, newItem: Manga): Boolean {
		return oldItem.title == newItem.title && oldItem.coverUrl == newItem.coverUrl
	}
}
