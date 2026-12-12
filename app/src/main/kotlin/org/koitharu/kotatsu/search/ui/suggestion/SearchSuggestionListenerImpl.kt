package org.koitharu.kotatsu.search.ui.suggestion

import android.content.Context
import android.text.Editable
import android.util.Log
import android.view.KeyEvent
import android.widget.TextView
import androidx.core.net.toUri
import org.koitharu.kotatsu.core.model.FavouriteCategory
import org.koitharu.kotatsu.core.model.getTitle
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.parser.MangaLinkResolver
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.search.domain.ScreenFilterLog
import org.koitharu.kotatsu.search.domain.SearchKind

class SearchSuggestionListenerImpl(
	private val context: Context,
	private val router: AppRouter,
	private val viewModel: SearchSuggestionViewModel,
	private val onSetQuery: (String) -> Unit,
	private val onCloseSearch: () -> Unit,
) : SearchSuggestionListener {

	override fun onScopeChanged(isScoped: Boolean) {
		viewModel.setScoped(isScoped)
	}

	override fun onLibrarySectionChipClick(sectionId: Long) {
		viewModel.toggleLibrarySection(sectionId)
	}

	override fun onMangaClick(manga: Manga) {
		router.openDetails(manga)
	}

	override fun onQueryClick(query: String, kind: SearchKind, submit: Boolean) {
		if (viewModel.currentScope == SearchSuggestionScope.FAVOURITES) {
			onSetQuery(query)
			viewModel.onQueryChanged(query)
			return
		}
		if (viewModel.isScopedSearch.value) {
			onSetQuery(query)
			if (submit) {
				viewModel.applyScreenFilter(query)
				onCloseSearch()
			}
			return
		}
		if (submit && query.isNotEmpty()) {
			if (kind == SearchKind.SIMPLE && MangaLinkResolver.isValidLink(query)) {
				router.openDetails(query.toUri())
			} else {
				router.openSearch(query, kind)
				if (kind != SearchKind.TAG) {
					viewModel.saveQuery(query)
				}
			}
			onCloseSearch()
		} else {
			onSetQuery(query)
		}
	}

	override fun onTagClick(tag: MangaTag) {
		if (viewModel.isScopedSearch.value) {
			onSetQuery(tag.title)
			return
		}
		router.openSearch(tag.title, SearchKind.TAG)
	}

	override fun onSourceToggle(source: MangaSource, isEnabled: Boolean) {
		viewModel.onSourceToggle(source, isEnabled)
	}

	override fun onSourceClick(source: MangaSource) {
		if (viewModel.isScopedSearch.value) {
			val title = source.getTitle(context)
			Log.i(
				ScreenFilterLog.TAG,
				"SOURCE tapped: title=\"$title\" enumName=\"${source.name}\" (the filter matches manga.source, " +
					"which stores the enum name)",
			)
			applyFilter(title)
			return
		}
		router.openList(source, null, null)
	}

	override fun onFavouritesGroupClick() {
		viewModel.expandFavouritesGroup()
	}

	override fun onFavouriteCategoryClick(category: FavouriteCategory) {
		applyFilter(category.title)
	}

	private fun applyFilter(text: String) {
		ScreenFilterLog.applied(viewModel.currentScope, text, origin = "suggestion tap")
		onSetQuery(text)
		viewModel.applyScreenFilter(text)
		onCloseSearch()
	}

	override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

	override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

	override fun afterTextChanged(s: Editable?) {
		viewModel.onQueryChanged(s?.toString().orEmpty())
	}

	override fun onEditorAction(
		v: TextView?,
		actionId: Int,
		event: KeyEvent?,
	): Boolean {
		val query = v?.text?.toString()
		if (query.isNullOrEmpty()) {
			return false
		}
		onQueryClick(query, SearchKind.SIMPLE, true)
		return true
	}
}
