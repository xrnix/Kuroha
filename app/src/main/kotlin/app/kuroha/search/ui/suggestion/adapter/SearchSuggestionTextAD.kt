package app.kuroha.search.ui.suggestion.adapter

import android.graphics.Typeface
import android.widget.TextView
import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegate
import app.kuroha.R
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.search.ui.suggestion.model.SearchSuggestionItem

fun searchSuggestionTextAD() = adapterDelegate<SearchSuggestionItem.Text, SearchSuggestionItem>(
	R.layout.item_search_suggestion_text,
) {

	bind {
		val tv = itemView as TextView
		val isError = item.error != null
		tv.setCompoundDrawablesRelativeWithIntrinsicBounds(
			if (isError) R.drawable.ic_error_small else 0,
			0,
			0,
			0,
		)
		when {
			item.titleText != null -> {
				tv.setTypeface(tv.typeface, Typeface.BOLD)
				tv.text = item.titleText
			}

			item.textResId != 0 -> {
				tv.setTypeface(null, Typeface.NORMAL)
				tv.setText(item.textResId)
			}

			else -> {
				tv.setTypeface(null, Typeface.NORMAL)
				tv.text = item.error?.getDisplayMessage(tv.resources)
			}
		}
	}
}
