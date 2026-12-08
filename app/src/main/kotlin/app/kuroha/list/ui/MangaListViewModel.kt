package app.kuroha.list.ui

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import app.kuroha.core.model.isNsfw
import app.kuroha.core.parser.MangaDataRepository
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.ListMode
import app.kuroha.core.prefs.observeAsFlow
import app.kuroha.core.prefs.observeAsStateFlow
import app.kuroha.core.ui.BaseViewModel
import app.kuroha.core.ui.util.ReversibleAction
import app.kuroha.core.util.ext.MutableEventFlow
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.ui.model.ListModel
import org.koitharu.kotatsu.parsers.model.Manga
import app.kuroha.local.data.LocalStorageChanges
import app.kuroha.local.domain.model.LocalManga

abstract class MangaListViewModel(
	private val settings: AppSettings,
	private val mangaDataRepository: MangaDataRepository,
	@param:LocalStorageChanges private val localStorageChanges: SharedFlow<LocalManga?>,
) : BaseViewModel() {

	abstract val content: StateFlow<List<ListModel>>
	open val listMode = settings.observeAsFlow(AppSettings.KEY_LIST_MODE) { listMode }
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, settings.listMode)
	val onActionDone = MutableEventFlow<ReversibleAction>()
	val gridScale = settings.observeAsStateFlow(
		scope = viewModelScope + Dispatchers.Default,
		key = AppSettings.KEY_GRID_SIZE,
		valueProducer = { gridSize / 100f },
	)

	val isIncognitoModeEnabled: Boolean
		get() = settings.isIncognitoModeEnabled

	abstract fun onRefresh()

	abstract fun onRetry()

	/** Paged lists load everything, so a fast-scroller drag maps onto the whole list, not the pages so far. */
	open fun requestAllItems() = Unit

	protected fun List<Manga>.skipNsfwIfNeeded() = if (settings.isNsfwContentDisabled) {
		filterNot { settings.isHiddenByContentFilter(it) }
	} else {
		this
	}

	protected fun Flow<Set<ListFilterOption>>.combineWithSettings(): Flow<Set<ListFilterOption>> = combine(
		this,
		settings.observeAsFlow(AppSettings.KEY_CONTENT_FILTER) { contentFilter },
		settings.observeAsFlow(AppSettings.KEY_MIXED_SOURCE_NAMES) { mixedSourceNames },
	) { filters, contentFilter, mixedSources ->
		val global = settings.effectiveContentFilterOptions(contentFilter, mixedSources)
		if (global.isEmpty()) filters else filters + global
	}

	protected fun observeListModeWithTriggers(): Flow<ListMode> = combine(
		listMode,
		merge(
			mangaDataRepository.observeOverridesTrigger(emitInitialState = true),
			mangaDataRepository.observeFavoritesTrigger(emitInitialState = true),
			localStorageChanges.onStart { emit(null) },
		),
		settings.observeChanges().filter { key ->
			key == AppSettings.KEY_PROGRESS_INDICATORS
				|| key == AppSettings.KEY_TRACKER_ENABLED
				|| key == AppSettings.KEY_QUICK_FILTER
				|| key == AppSettings.KEY_MANGA_LIST_BADGES
				|| key == AppSettings.KEY_TITLE_OVER_COVER
				|| key == AppSettings.KEY_GRID_SPACING_INCREASED
		}.onStart { emit("") },
	) { mode, _, _ ->
		mode
	}
}
