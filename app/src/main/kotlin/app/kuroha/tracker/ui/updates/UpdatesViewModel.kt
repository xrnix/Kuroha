package app.kuroha.tracker.ui.updates

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import app.kuroha.R
import app.kuroha.core.model.isNovelSource
import app.kuroha.core.parser.MangaDataRepository
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.ListMode
import app.kuroha.core.prefs.observeAsFlow
import app.kuroha.core.ui.model.DateTimeAgo
import app.kuroha.core.util.ext.calculateTimeAgo
import app.kuroha.core.util.ext.onFirst
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.domain.MangaListMapper
import app.kuroha.list.domain.QuickFilterListener
import app.kuroha.list.ui.MangaListViewModel
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.list.ui.model.toErrorState
import app.kuroha.tracker.domain.TrackingRepository
import app.kuroha.tracker.domain.UpdatesListQuickFilter
import app.kuroha.tracker.domain.model.MangaTracking
import javax.inject.Inject
import app.kuroha.local.data.LocalStorageChanges
import app.kuroha.local.domain.model.LocalManga
import kotlinx.coroutines.flow.SharedFlow

@HiltViewModel
class UpdatesViewModel @Inject constructor(
	private val repository: TrackingRepository,
	settings: AppSettings,
	private val mangaListMapper: MangaListMapper,
	private val quickFilter: UpdatesListQuickFilter,
	mangaDataRepository: MangaDataRepository,
	@LocalStorageChanges localStorageChanges: SharedFlow<LocalManga?>,
) : MangaListViewModel(settings, mangaDataRepository, localStorageChanges), QuickFilterListener by quickFilter {

	override val content = combine(
		quickFilter.appliedOptions.flatMapLatest { filterOptions ->
			val sqlFilters = filterOptions.filterNotTo(HashSet()) { it is ListFilterOption.ContentKind }
			val kind = filterOptions.filterIsInstance<ListFilterOption.ContentKind>().firstOrNull()?.kind
			repository.observeUpdatedManga(
				limit = 0,
				filterOptions = sqlFilters,
			).map { list ->
				if (kind == null) {
					list
				} else {
					val wantNovel = kind == ListFilterOption.ContentKind.Kind.NOVEL
					list.filter { it.manga.source.isNovelSource == wantNovel }
				}
			}
		},
		settings.observeAsFlow(AppSettings.KEY_UPDATED_GROUPING) { isUpdatedGroupingEnabled },
		observeListModeWithTriggers(),
	) { mangaList, grouping, mode ->
		// Read here rather than combined in: the query above already re-runs on every filter change, and
		// a second input would render the chips one frame ahead of their results.
		val filters = quickFilter.appliedOptions.value
		when {
			mangaList.isEmpty() -> listOfNotNull(
				quickFilter.filterItem(filters),
				EmptyState(
					icon = R.drawable.ic_empty_history,
					textPrimary = R.string.text_history_holder_primary,
					textSecondary = R.string.text_history_holder_secondary,
					actionStringRes = 0,
				),
			)

			else -> mangaList.toUi(mode, filters, grouping)
		}
	}.onStart {
		loadingCounter.increment()
	}.onFirst {
		loadingCounter.decrement()
	}.catch {
		emit(listOf(it.toErrorState(canRetry = false)))
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, listOf(LoadingState))

	init {
		launchJob(Dispatchers.Default) {
			repository.gc()
		}
	}

	override fun onRefresh() = Unit

	override fun onRetry() = Unit

	fun remove(ids: Set<Long>) {
		launchJob(Dispatchers.Default) {
			repository.clearUpdates(ids)
		}
	}

	private suspend fun List<MangaTracking>.toUi(
		mode: ListMode,
		filters: Set<ListFilterOption>,
		grouped: Boolean,
	): List<ListModel> {
		val result = ArrayList<ListModel>(if (grouped) (size * 1.4).toInt() else size + 1)
		quickFilter.filterItem(filters)?.let(result::add)
		val models = mangaListMapper.toListModelList(map { it.manga }, mode)
		if (!grouped) {
			result.addAll(models)
			return result
		}
		var prevHeader: DateTimeAgo? = null
		for (i in indices) {
			val header = this[i].lastChapterDate?.let { calculateTimeAgo(it) }
			if (header != prevHeader) {
				if (header != null) {
					result += ListHeader(header)
				}
				prevHeader = header
			}
			result += models[i]
		}
		return result
	}
}
