package app.kuroha.list.ui.adapter

import android.view.View

interface MangaListListener : MangaDetailsClickListener, ListStateHolderListener, ListHeaderClickListener, QuickFilterClickListener {

	fun onFilterClick(view: View?)
}
