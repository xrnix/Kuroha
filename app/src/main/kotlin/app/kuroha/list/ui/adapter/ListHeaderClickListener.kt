package app.kuroha.list.ui.adapter

import android.view.View
import app.kuroha.list.ui.model.ListHeader

interface ListHeaderClickListener {

	fun onListHeaderClick(item: ListHeader, view: View)

	fun onListHeaderSecondaryClick(item: ListHeader, view: View) = Unit
}
