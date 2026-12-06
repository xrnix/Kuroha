package app.kuroha.suggestions.ui

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import app.kuroha.R
import app.kuroha.core.parser.MangaDataRepository
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.observeAsFlow
import app.kuroha.core.util.ext.onFirst
import app.kuroha.discover.data.DiscoverDismissals
import app.kuroha.discover.domain.MangaDismisser
import org.koitharu.kotatsu.parsers.model.Manga
import app.kuroha.list.domain.MangaListMapper
import app.kuroha.list.domain.QuickFilterListener
import app.kuroha.list.ui.MangaListViewModel
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.list.ui.model.toErrorState
import app.kuroha.suggestions.domain.SuggestionRepository
import app.kuroha.suggestions.domain.SuggestionsListQuickFilter
import javax.inject.Inject
import app.kuroha.local.data.LocalStorageChanges
import app.kuroha.local.domain.model.LocalManga
import kotlinx.coroutines.flow.SharedFlow

@HiltViewModel
class SuggestionsViewModel @Inject constructor(
	repository: SuggestionRepository,
	settings: AppSettings,
	private val mangaListMapper: MangaListMapper,
	private val quickFilter: SuggestionsListQuickFilter,
	private val suggestionsScheduler: SuggestionsWorker.Scheduler,
	dismissals: DiscoverDismissals,
	private val dismisser: MangaDismisser,
	mangaDataRepository: MangaDataRepository,
	@LocalStorageChanges localStorageChanges: SharedFlow<LocalManga?>,
) : MangaListViewModel(settings, mangaDataRepository, localStorageChanges), QuickFilterListener by quickFilter {

	override val listMode = settings.observeAsFlow(AppSettings.KEY_LIST_MODE_SUGGESTIONS) { suggestionsListMode }
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(5_000), settings.suggestionsListMode)

	override val content = combine(
		quickFilter.appliedOptions.combineWithSettings().flatMapLatest { repository.observeAll(0, it) },
		quickFilter.appliedOptions,
		observeListModeWithTriggers(),
		dismissals.observe(),
	) { stored, filters, mode, dismissed ->
		// Also what was passed on since the worker last ran, or under another name than the one it is stored by
		val list = stored.filterNot { dismissed.matches(it) }
		when {
			list.isEmpty() -> if (filters.isEmpty()) {
				listOf(
					EmptyState(
						icon = R.drawable.ic_empty_common,
						textPrimary = R.string.nothing_found,
						textSecondary = R.string.text_suggestion_holder,
						actionStringRes = 0,
					),
				)
			} else {
				listOfNotNull(
					quickFilter.filterItem(filters),
					EmptyState(
						icon = R.drawable.ic_empty_common,
						textPrimary = R.string.nothing_found,
						textSecondary = R.string.text_empty_holder_secondary_filtered,
						actionStringRes = 0,
					),
				)
			}

			else -> buildList(list.size + 1) {
				quickFilter.filterItem(filters)?.let(::add)
				mangaListMapper.toListModelList(this, list, mode)
			}
		}
	}.onStart {
		loadingCounter.increment()
	}.onFirst {
		loadingCounter.decrement()
	}.catch {
		emit(listOf(it.toErrorState(canRetry = false)))
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(5_000), listOf(LoadingState()))

	override fun onRefresh() = Unit

	override fun onRetry() = Unit

	/** @return what to pass to [undoDismiss] to take them back */
	fun dismiss(manga: Collection<Manga>): List<String> = dismisser.dismiss(manga)

	fun undoDismiss(keys: Collection<String>) = dismisser.undo(keys)

	fun updateSuggestions() {
		launchJob(Dispatchers.Default) {
			suggestionsScheduler.startNow()
		}
	}
}
