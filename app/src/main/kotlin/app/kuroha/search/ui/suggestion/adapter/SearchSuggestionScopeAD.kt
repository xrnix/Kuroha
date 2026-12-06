package app.kuroha.search.ui.suggestion.adapter

import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegateViewBinding
import app.kuroha.core.ui.widgets.ChipsView
import app.kuroha.databinding.ItemSearchSuggestionTagsBinding
import app.kuroha.search.ui.suggestion.SearchSuggestionListener
import app.kuroha.search.ui.suggestion.model.SearchSuggestionItem

/**
 * Reuses the tags row layout: both are a single horizontal strip of chips, and giving the scope
 * switch its own look would make it read as unrelated to the rest of the suggestions.
 */
fun searchSuggestionScopeAD(
	listener: SearchSuggestionListener,
) = adapterDelegateViewBinding<SearchSuggestionItem.Scope, SearchSuggestionItem, ItemSearchSuggestionTagsBinding>(
	{ layoutInflater, parent -> ItemSearchSuggestionTagsBinding.inflate(layoutInflater, parent, false) },
) {

	binding.chipsGenres.onChipClickListener = ChipsView.OnChipClickListener { _, data ->
		when (data) {
			is Boolean -> listener.onScopeChanged(data)
			is Long -> listener.onLibrarySectionChipClick(data)
		}
	}

	bind {
		binding.chipsGenres.setChips(item.chips)
	}
}
