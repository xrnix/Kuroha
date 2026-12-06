package app.kuroha.local.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import app.kuroha.R
import app.kuroha.core.model.toChipModel
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.parser.MangaDataRepository
import app.kuroha.core.parser.MangaRepository
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.ListMode
import app.kuroha.core.prefs.observeAsFlow
import app.kuroha.core.ui.widgets.ChipsView
import app.kuroha.core.util.ext.MutableEventFlow
import app.kuroha.core.util.ext.call
import app.kuroha.core.util.ext.toFileOrNull
import app.kuroha.core.util.ext.toUriOrNull
import app.kuroha.explore.data.MangaSourcesRepository
import app.kuroha.explore.domain.ExploreRepository
import app.kuroha.filter.ui.FilterCoordinator
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.domain.MangaListMapper
import app.kuroha.list.domain.QuickFilterListener
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.MangaListModel
import app.kuroha.list.ui.model.QuickFilter
import app.kuroha.list.ui.model.TipModel
import app.kuroha.local.data.LocalStorageChanges
import app.kuroha.local.data.LocalStorageManager
import app.kuroha.local.domain.DeleteLocalMangaUseCase
import app.kuroha.local.domain.model.LocalManga
import org.koitharu.kotatsu.parsers.model.Manga
import app.kuroha.remotelist.ui.RemoteListViewModel
import javax.inject.Inject

@HiltViewModel
class LocalListViewModel @Inject constructor(
	savedStateHandle: SavedStateHandle,
	mangaRepositoryFactory: MangaRepository.Factory,
	filterCoordinator: FilterCoordinator,
	private val settings: AppSettings,
	mangaListMapper: MangaListMapper,
	private val deleteLocalMangaUseCase: DeleteLocalMangaUseCase,
	exploreRepository: ExploreRepository,
	@param:LocalStorageChanges private val localStorageChanges: SharedFlow<LocalManga?>,
	private val localStorageManager: LocalStorageManager,
	sourcesRepository: MangaSourcesRepository,
	mangaDataRepository: MangaDataRepository,
	@ApplicationContext appContext: Context,
) : RemoteListViewModel(
	savedStateHandle = savedStateHandle,
	mangaRepositoryFactory = mangaRepositoryFactory,
	filterCoordinator = filterCoordinator,
	settings = settings,
	mangaListMapper = mangaListMapper,
	exploreRepository = exploreRepository,
	sourcesRepository = sourcesRepository,
	mangaDataRepository = mangaDataRepository,
	appContext = appContext,
	localStorageChanges = localStorageChanges,
), SharedPreferences.OnSharedPreferenceChangeListener, QuickFilterListener {

	val onMangaRemoved = MutableEventFlow<Unit>()
	private val showInlineFilter: Boolean = savedStateHandle[AppRouter.KEY_IS_BOTTOMTAB] ?: false

	init {
		launchJob(Dispatchers.Default) {
			localStorageChanges
				.collect {
					loadList(filterCoordinator.snapshot(), append = false).join()
				}
		}
		settings.subscribe(this)
	}

	override suspend fun onBuildList(list: MutableList<ListModel>) {
		super.onBuildList(list)
		if (showInlineFilter) {
			createFilterHeader(maxCount = 16)?.let {
				list.add(0, it)
			}
		}
		if (!localStorageManager.hasExternalStoragePermission(isReadOnly = true)) {
			for (item in list) {
				if (item !is MangaListModel) {
					continue
				}
				val file = item.manga.url.toUriOrNull()?.toFileOrNull() ?: continue
				if (localStorageManager.isOnExternalStorage(file)) {
					val tip = TipModel(
						key = "permission",
						title = R.string.external_storage,
						text = R.string.missing_storage_permission,
						icon = R.drawable.ic_storage,
						primaryButtonText = R.string.fix,
						secondaryButtonText = R.string.settings,
					)
					list.add(0, tip)
					return
				}
			}
		}
	}

	override fun setFilterOption(option: ListFilterOption, isApplied: Boolean) {
		if (option is ListFilterOption.Tag) {
			filterCoordinator.toggleTag(option.tag, isApplied)
		}
	}

	override fun toggleFilterOption(option: ListFilterOption) {
		when (option) {
			is ListFilterOption.All -> clearFilter()
			is ListFilterOption.Tag -> {
				val tag = option.tag
				val isSelected = tag in filterCoordinator.snapshot().listFilter.tags
				filterCoordinator.toggleTag(option.tag, !isSelected)
			}

			else -> Unit
		}
	}

	override fun clearFilter() = filterCoordinator.reset()

	override fun onCleared() {
		settings.unsubscribe(this)
		super.onCleared()
	}

	override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
		if (key == AppSettings.KEY_LOCAL_MANGA_DIRS || key == AppSettings.KEY_LIBRARY_GENRE_FILTERS) {
			onRefresh()
		}
	}

	fun delete(ids: Set<Long>) {
		launchLoadingJob(Dispatchers.Default) {
			deleteLocalMangaUseCase(ids)
			onMangaRemoved.call(Unit)
		}
	}

	override suspend fun mapMangaList(
		destination: MutableCollection<in ListModel>,
		manga: Collection<Manga>,
		mode: ListMode
	) {
		val genreFilters = settings.libraryGenreFilters
		val filtered = if (genreFilters.isEmpty()) {
			manga
		} else {
			val normalizedFilters = genreFilters.mapTo(HashSet(genreFilters.size)) {
				app.kuroha.favourites.ui.list.LibraryGenreFilterSheet.normalizeGenreTitle(it).lowercase()
			}
			manga.filter { item ->
				item.tags.any {
					app.kuroha.favourites.ui.list.LibraryGenreFilterSheet.normalizeGenreTitle(it.title).lowercase() in normalizedFilters
				}
			}
		}
		mangaListMapper.toListModelList(destination, filtered, mode, MangaListMapper.NO_SAVED)
	}

	override fun createEmptyState(canResetFilter: Boolean): EmptyState = if (canResetFilter) {
		super.createEmptyState(true)
	} else {
		EmptyState(
			icon = R.drawable.ic_empty_local,
			textPrimary = R.string.text_local_holder_primary,
			textSecondary = R.string.text_local_holder_secondary,
			actionStringRes = R.string._import,
		)
	}

	private suspend fun createFilterHeader(maxCount: Int): QuickFilter? {
		val appliedTags = filterCoordinator.snapshot().listFilter.tags
		val availableTags = repository.getFilterOptions().availableTags
		if (appliedTags.isEmpty() && availableTags.isEmpty()) {
			return null
		}
		val result = ArrayList<ChipsView.ChipModel>(minOf(availableTags.size, maxCount) + 1)
		result.add(ListFilterOption.All.toChipModel(isChecked = appliedTags.isEmpty()))
		appliedTags.mapTo(result) { tag ->
			ListFilterOption.Tag(tag).toChipModel(isChecked = true)
		}
		for (tag in availableTags) {
			if (result.size >= maxCount + 1) {
				break
			}
			if (tag in appliedTags) {
				continue
			}
			result.add(ListFilterOption.Tag(tag).toChipModel(isChecked = false))
		}
		return QuickFilter(result)
	}
}
