package app.kuroha.details.ui.adapter

import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import app.kuroha.R
import app.kuroha.databinding.ItemMissingChaptersBinding
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.MissingChapters

fun missingChaptersAD() = adapterDelegateViewBinding<MissingChapters, ListModel, ItemMissingChaptersBinding>(
	{ inflater, parent -> ItemMissingChaptersBinding.inflate(inflater, parent, false) },
) {
	bind {
		binding.textViewMissing.text = context.resources.getQuantityString(
			R.plurals.missing_chapters,
			item.count,
			item.count
		)
	}
}
