package app.kuroha.list.ui.adapter

import androidx.core.view.isVisible
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import app.kuroha.core.ui.list.AdapterDelegateClickListenerAdapter
import app.kuroha.core.ui.list.OnListItemClickListener
import app.kuroha.core.util.ext.setTooltipCompat
import app.kuroha.core.util.ext.textAndVisible
import app.kuroha.databinding.ItemMangaListBinding
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.MangaCompactListModel
import app.kuroha.list.ui.model.MangaListModel

fun mangaListItemAD(
	clickListener: OnListItemClickListener<MangaListModel>,
	titleClickListener: OnListItemClickListener<MangaListModel>? = null,
) = adapterDelegateViewBinding<MangaCompactListModel, ListModel, ItemMangaListBinding>(
	{ inflater, parent -> ItemMangaListBinding.inflate(inflater, parent, false) },
) {

	AdapterDelegateClickListenerAdapter(this, clickListener).attach(itemView)
	if (titleClickListener != null) {
		binding.textViewTitle.attachTitleClickToRead(itemView) { view ->
			titleClickListener.onItemClick(item, view)
		}
	}

	var lastTooltipId = Long.MIN_VALUE

	bind { payloads ->
		if (lastTooltipId != item.id || payloads.isEmpty()) {
			lastTooltipId = item.id
			itemView.setTooltipCompat(item.getSummary(context))
		}
		binding.textViewTitle.text = item.title
		binding.textViewSubtitle.textAndVisible = item.subtitle
		binding.imageViewPin.isVisible = item.isPinned
		binding.imageViewCover.setImageAsync(item.coverUrl, item.manga)
		binding.badge.number = item.counter
		binding.badge.isVisible = item.counter > 0
	}
}
