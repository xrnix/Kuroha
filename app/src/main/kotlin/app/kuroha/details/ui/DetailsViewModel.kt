package app.kuroha.details.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import app.kuroha.R
import app.kuroha.bookmarks.domain.BookmarksRepository
import app.kuroha.core.model.getPreferredBranch
import app.kuroha.core.model.isNsfw
import app.kuroha.core.nav.MangaIntent
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.ListMode
import app.kuroha.core.prefs.TriStateOption
import app.kuroha.core.ui.util.ReversibleAction
import app.kuroha.core.ui.util.ReversibleHandle
import app.kuroha.core.util.ext.call
import app.kuroha.core.util.ext.computeSize
import app.kuroha.details.data.MangaDetails
import app.kuroha.details.domain.BranchComparator
import app.kuroha.details.domain.DetailsInteractor
import app.kuroha.details.domain.DetailsLoadUseCase
import app.kuroha.details.domain.ProgressUpdateUseCase
import app.kuroha.details.domain.ReadingTimeUseCase
import app.kuroha.details.domain.RelatedMangaUseCase
import app.kuroha.reader.domain.PagePreloader
import app.kuroha.details.ui.model.HistoryInfo
import app.kuroha.details.ui.model.MangaBranch
import app.kuroha.details.ui.pager.ChaptersPagesViewModel
import app.kuroha.download.ui.worker.DownloadWorker
import app.kuroha.history.data.HistoryRepository
import app.kuroha.list.domain.MangaListMapper
import app.kuroha.list.ui.model.MangaListModel
import app.kuroha.local.data.LocalStorageChanges
import app.kuroha.local.domain.DeleteLocalMangaUseCase
import app.kuroha.local.domain.model.LocalManga
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.findById
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import app.kuroha.reader.ui.ReaderState
import app.kuroha.scrobbling.common.domain.Scrobbler
import app.kuroha.scrobbling.common.domain.model.ScrobblingInfo
import app.kuroha.scrobbling.common.domain.model.ScrobblingStatus
import app.kuroha.stats.data.StatsRepository
import app.kuroha.core.util.ext.MutableEventFlow
import app.kuroha.favourites.domain.FavouritesRepository
import app.kuroha.discover.data.DiscoverDismissals
import app.kuroha.discover.data.DismissedIndex
import app.kuroha.discover.domain.MangaDismisser
import javax.inject.Inject

@HiltViewModel
class DetailsViewModel @Inject constructor(
	private val historyRepository: HistoryRepository,
	bookmarksRepository: BookmarksRepository,
	settings: AppSettings,
	private val scrobblers: Set<@JvmSuppressWildcards Scrobbler>,
	@LocalStorageChanges localStorageChanges: SharedFlow<LocalManga?>,
	downloadScheduler: DownloadWorker.Scheduler,
	interactor: DetailsInteractor,
	savedStateHandle: SavedStateHandle,
	deleteLocalMangaUseCase: DeleteLocalMangaUseCase,
	private val relatedMangaUseCase: RelatedMangaUseCase,
	private val mangaListMapper: MangaListMapper,
	private val detailsLoadUseCase: DetailsLoadUseCase,
	private val progressUpdateUseCase: ProgressUpdateUseCase,
	private val readingTimeUseCase: ReadingTimeUseCase,
	private val pagePreloader: PagePreloader,
	statsRepository: StatsRepository,
	private val dismisser: MangaDismisser,
	dismissals: DiscoverDismissals,
	private val favouritesRepository: FavouritesRepository,
	mangaDataRepository: app.kuroha.core.parser.MangaDataRepository,
	mangaRepositoryFactory: app.kuroha.core.parser.MangaRepository.Factory,
) : ChaptersPagesViewModel(
	settings = settings,
	interactor = interactor,
	bookmarksRepository = bookmarksRepository,
	historyRepository = historyRepository,
	downloadScheduler = downloadScheduler,
	deleteLocalMangaUseCase = deleteLocalMangaUseCase,
	localStorageChanges = localStorageChanges,
	mangaDataRepository = mangaDataRepository,
	mangaRepositoryFactory = mangaRepositoryFactory,
) {

	private val intent = MangaIntent(savedStateHandle)
	private var loadingJob: Job
	val mangaId = intent.mangaId

	init {
		mangaDetails.value = intent.manga?.let { MangaDetails(it) }
	}

	val history = historyRepository.observeOne(mangaId)
		.onEach { h ->
			readingState.value = h?.let(::ReaderState)
		}.withErrorHandling()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, null)

	val favouriteCategories = interactor.observeFavourite(mangaId)
		.withErrorHandling()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, emptySet())

	val isStatsAvailable = statsRepository.observeHasStats(mangaId)
		.withErrorHandling()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, false)

	/** What the reader passed on, so that the menu does not offer it for what they already did. */
	val dismissedIndex = dismissals.observe()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, DismissedIndex.EMPTY)

	val remoteManga = MutableStateFlow<Manga?>(null)

	val cachedSourceTitle: StateFlow<String?> = mangaDetails
		.map { it?.sourceManga?.title }
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, null)

	override fun getSourceMangaOrNull() = mangaDetails.value?.sourceManga ?: getMangaOrNull()

	val historyInfo: StateFlow<HistoryInfo> = combine(
		mangaDetails,
		selectedBranch,
		history,
		interactor.observeIncognitoMode(manga),
	) { m, b, h, im ->
		val estimatedTime = readingTimeUseCase.invoke(m, b, h)
		HistoryInfo(m, b, h, im == TriStateOption.ENABLED, estimatedTime)
	}.withErrorHandling()
		.stateIn(
			scope = viewModelScope + Dispatchers.Default,
			started = SharingStarted.Eagerly,
			initialValue = HistoryInfo(null, null, null, false, null),
		)

	val localSize = mangaDetails
		.map { it?.local }
		.distinctUntilChanged()
		.combine(localStorageChanges.onStart { emit(null) }) { x, _ -> x }
		.map { local ->
			if (local != null) {
				runCatchingCancellable {
					local.file.computeSize()
				}.getOrDefault(0L)
			} else {
				0L
			}
		}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(5000), 0L)

	val isScrobblingAvailable: Boolean
		get() = scrobblers.any { it.isEnabled }

	val scrobblingInfo: StateFlow<List<ScrobblingInfo>> = interactor.observeScrobblingInfo(mangaId)
		.withErrorHandling()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, emptyList())

	private val relatedRefresh = MutableStateFlow(0)

	/** Survives the screen going away and coming back from the reader, which should not cost requests again. */
	@Volatile
	private var loadedRelated: List<Manga>? = null

	/**
	 * Only once the manga itself is done and the reader has stayed a moment, and only while this screen is
	 * showing: it takes requests to the same sites, and someone heading straight for the reader never sees it.
	 */
	val relatedManga: StateFlow<List<MangaListModel>> = relatedRefresh.mapLatest {
		loadingJob.join()
		val seed = manga.value
		if (seed == null || !settings.isRelatedMangaEnabled) {
			return@mapLatest emptyList()
		}
		val related = loadedRelated ?: run {
			delay(RELATED_DELAY_MS)
			relatedMangaUseCase(seed).orEmpty().also { loadedRelated = it }
		}
		mangaListMapper.toListModelList(
			manga = if (settings.isNsfwContentDisabled) related.filterNot { it.isNsfw() } else related,
			mode = ListMode.GRID,
		)
	}.withErrorHandling()
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(), emptyList())

	val tags = manga.mapLatest {
		mangaListMapper.mapTags(it?.tags.orEmpty())
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, emptyList())

	val branches: StateFlow<List<MangaBranch>> = combine(
		mangaDetails,
		selectedBranch,
		history,
	) { m, b, h ->
		val c = m?.chapters
		if (c.isNullOrEmpty()) {
			return@combine emptyList()
		}
		val currentBranch = h?.let { m.allChapters.findById(it.chapterId) }?.branch
		c.map { x ->
			MangaBranch(
				name = x.key,
				count = x.value.size,
				isSelected = x.key == b,
				isCurrent = h != null && x.key == currentBranch,
			)
		}.sortedWith(BranchComparator())
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, emptyList())

	val selectedBranchValue: String?
		get() = selectedBranch.value

	init {
		loadingJob = doLoad(force = false)
		launchJob(Dispatchers.Default + SkipErrors) {
			val manga = mangaDetails.firstOrNull { !it?.chapters.isNullOrEmpty() } ?: return@launchJob
			val h = history.firstOrNull()
			if (h != null) {
				progressUpdateUseCase(manga.toManga())
			}
		}
		launchJob(Dispatchers.Default + SkipErrors) {
			val details = mangaDetails.firstOrNull { !it?.chapters.isNullOrEmpty() } ?: return@launchJob
			val manga = details.toManga()
			val history = historyRepository.getOne(manga)
			val inProgress = history?.let { manga.findChapterById(it.chapterId) }
			val chapter = inProgress
				?: manga.getChapters(manga.getPreferredBranch(null)).firstOrNull()
				?: return@launchJob
			pagePreloader.preload(
				manga = manga,
				chapter = chapter,
				startPage = if (inProgress != null) history.page else 0,
				withImages = history != null,
			)
		}
		launchJob(Dispatchers.Default) {
			val manga = mangaDetails.firstOrNull { it != null && it.isLocal } ?: return@launchJob
			remoteManga.value = interactor.findRemote(manga.toManga())
		}
	}

	override fun reload() {
		loadingJob.cancel()
		loadingJob = doLoad(force = true)
		loadedRelated = null
		relatedRefresh.value++
	}

	fun updateScrobbling(index: Int, rating: Float, status: ScrobblingStatus?) {
		val scrobbler = getScrobbler(index) ?: return
		launchJob(Dispatchers.Default) {
			scrobbler.updateScrobblingInfo(
				mangaId = mangaId,
				rating = rating,
				status = status,
				comment = null,
			)
		}
	}

	fun unregisterScrobbling(index: Int) {
		val scrobbler = getScrobbler(index) ?: return
		launchJob(Dispatchers.Default) {
			scrobbler.unregisterScrobbling(
				mangaId = mangaId,
			)
		}
	}

	val onTrackingProgressSynced = MutableEventFlow<Int>()
	val onQuickFavouriteBlocked = MutableEventFlow<Boolean>()
	val coverRefreshes = MutableStateFlow(0)

	fun quickFavourite() {
		launchJob(Dispatchers.Default) {
			val manga = getMangaOrNull() ?: return@launchJob
			val categories = favouritesRepository.observeCategories().first()
			if (categories.none { it.id == favouritesRepository.defaultCategoryId }) {
				onQuickFavouriteBlocked.call(categories.isNotEmpty())
			} else {
				favouritesRepository.addToCategory(favouritesRepository.defaultCategoryId, setOf(manga))
			}
		}
	}

	suspend fun isSourceRecommended(sourceName: String): Boolean = false

	/** "Not interested", from the menu of a manga the reader has not saved or read. */
	fun dismissFromSuggestions() {
		val manga = getMangaOrNull() ?: return
		launchJob(Dispatchers.Default) {
			val key = dismisser.dismiss(manga)
			onActionDone.call(ReversibleAction(R.string.removed_from_suggestions, ReversibleHandle { dismisser.undo(key) }))
		}
	}

	fun removeFromHistory() {
		launchJob(Dispatchers.Default) {
			val handle = historyRepository.delete(setOf(mangaId))
			onActionDone.call(ReversibleAction(R.string.removed_from_history, handle))
		}
	}

	private fun doLoad(force: Boolean) = launchLoadingJob(Dispatchers.Default) {
		var defaultBranch: DefaultBranch? = null
		detailsLoadUseCase.invoke(intent, force)
			.onEach {
				if (it.allChapters.isEmpty()) {
					return@onEach
				}
				// The first list is usually the stored one, then comes the one just loaded from the source. Pick the
				// default branch again when the one picked from the stored list is not in the new one (the source
				// renamed its branches), or when it was not picked from the history and the user has kept it.
				val picked = defaultBranch
				val current = selectedBranch.value
				if (picked == null || current !in it.chapters || (current == picked.name && !picked.isFromHistory)) {
					val manga = it.toManga()
					val hist = historyRepository.getOne(manga)
					val branch = manga.getPreferredBranch(hist)
					selectedBranch.value = branch
					defaultBranch = DefaultBranch(
						name = branch,
						isFromHistory = hist != null && manga.findChapterById(hist.chapterId) != null,
					)
				}
			}.collect {
				mangaDetails.value = it
			}
	}

	private class DefaultBranch(val name: String?, val isFromHistory: Boolean)

	private companion object {

		const val RELATED_DELAY_MS = 1_500L
	}

	private fun getScrobbler(index: Int): Scrobbler? {
		val info = scrobblingInfo.value.getOrNull(index)
		val scrobbler = if (info != null) {
			scrobblers.find { it.scrobblerService == info.scrobbler && it.isEnabled }
		} else {
			null
		}
		if (scrobbler == null) {
			errorEvent.call(IllegalStateException("Scrobbler [$index] is not available"))
		}
		return scrobbler
	}
}
