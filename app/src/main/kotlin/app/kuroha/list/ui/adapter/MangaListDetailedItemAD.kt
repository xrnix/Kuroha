package app.kuroha.list.ui.adapter

import androidx.core.view.isVisible
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import app.kuroha.core.model.getTitle
import app.kuroha.core.ui.list.AdapterDelegateClickListenerAdapter
import app.kuroha.core.ui.list.OnListItemClickListener
import app.kuroha.list.ui.model.MangaListModel
import app.kuroha.core.util.ext.textAndVisible
import app.kuroha.databinding.ItemMangaListDetailsBinding
import app.kuroha.list.ui.ListModelDiffCallback
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.MangaDetailedListModel

fun mangaListDetailedItemAD(
	clickListener: MangaDetailsClickListener,
	titleClickListener: OnListItemClickListener<MangaListModel>? = null,
) = adapterDelegateViewBinding<MangaDetailedListModel, ListModel, ItemMangaListDetailsBinding>(
	{ inflater, parent -> ItemMangaListDetailsBinding.inflate(inflater, parent, false) },
) {

	AdapterDelegateClickListenerAdapter(this, clickListener)
		.attach(itemView)
	if (titleClickListener != null) {
		binding.textViewTitle.attachTitleClickToRead(itemView) { view ->
			titleClickListener.onItemClick(item, view)
		}
	}

	var lastItem: MangaDetailedListModel? = null

	bind { payloads ->
		val prev = lastItem
		lastItem = item
		if (prev == null || prev.title != item.title) {
			binding.textViewTitle.text = item.title
		}
		if (prev == null || prev.source != item.source) {
			binding.textViewSource.text = item.source.getTitle(context)
		}
		binding.imageViewFavicon.setImageAsync(item.source)
		if (prev == null || prev.manga.authors != item.manga.authors) {
			binding.textViewAuthor.textAndVisible = item.manga.authors.joinToString(", ")
		}
		binding.corners.progressView.setProgress(
			value = item.progress,
			animate = ListModelDiffCallback.PAYLOAD_PROGRESS_CHANGED in payloads,
		)
		binding.iconsViewBottom.setMangaBadges(item.isSaved, item.isFavorite)
		binding.corners.imageViewPin.isVisible = item.isPinned
		binding.imageViewCover.setImageAsync(item.coverUrl, item.manga)
		if (prev == null || prev.tags != item.tags) {
			binding.textViewTags.text = item.tags.joinToString(separator = ", ") { it.title ?: "" }
		}
		binding.corners.badge.number = item.counter
		binding.corners.badge.isVisible = item.counter > 0
	}
}
