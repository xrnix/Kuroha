package app.kuroha.list.ui.adapter

import com.hannesdorfmann.adapterdelegates4.dsl.adapterDelegate
import app.kuroha.R
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.LoadingFooter

fun loadingFooterAD() = adapterDelegate<LoadingFooter, ListModel>(R.layout.item_loading_footer) {
}