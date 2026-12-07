package app.kuroha.details.ui

import android.app.assist.AssistContent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.ColorUtils
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.map
import app.kuroha.core.model.isNsfw
import app.kuroha.R
import app.kuroha.core.exceptions.resolve.ExceptionResolver
import app.kuroha.core.nav.ReaderIntent
import app.kuroha.core.nav.router
import app.kuroha.core.os.AppShortcutManager
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.util.MenuInvalidator
import app.kuroha.core.ui.util.ReversibleActionObserver
import app.kuroha.core.util.ext.getThemeColor
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.toUriOrNull
import app.kuroha.details.service.MangaPrefetchService
import app.kuroha.details.ui.model.ChapterListItem
import app.kuroha.download.ui.worker.DownloadStartedObserver
import app.kuroha.favourites.ui.categories.select.DefaultCategoryDialog
import app.kuroha.settings.compose.rememberBooleanPref
import app.kuroha.settings.compose.rememberDetailsBackdropBlurPref
import coil3.ImageLoader
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.util.nullIfEmpty
import javax.inject.Inject

@AndroidEntryPoint
class DetailsExpressiveActivity : BaseComposeActivity() {

	override fun isNsfwContent(): Flow<Boolean> = viewModel.manga.map { it?.isNsfw() == true }

	@Inject lateinit var coil: ImageLoader
	@Inject lateinit var settings: AppSettings
	@Inject lateinit var shortcutManager: AppShortcutManager

	private val viewModel: DetailsViewModel by viewModels()

	private var isQuickFavouritePending = false
	private lateinit var menuProvider: DetailsMenuProvider

	var chaptersSheetTop = Float.NaN
		private set

	@OptIn(ExperimentalMaterial3Api::class)
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		WindowCompat.setDecorFitsSystemWindows(window, false)
		val isDarkTheme = ColorUtils.calculateLuminance(getThemeColor(android.R.attr.colorBackground)) <= 0.5
		WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = !isDarkTheme

		val snackbarHost = window.decorView.findViewById<android.view.View>(android.R.id.content)

		menuProvider = DetailsMenuProvider(
			activity = this,
			viewModel = viewModel,
			snackbarHost = snackbarHost,
			appShortcutManager = shortcutManager,
		)
		addMenuProvider(menuProvider)

		val menuInvalidator = MenuInvalidator(this)
		viewModel.isStatsAvailable.observe(this, menuInvalidator)
		viewModel.remoteManga.observe(this, menuInvalidator)
		viewModel.mangaDetails.observe(this) {
			it?.let { d -> title = d.toManga().title }
			invalidateOptionsMenu()
		}
		viewModel.onTrackingProgressSynced.observeEvent(this) { chapter ->
			Toast.makeText(
				this,
				getString(R.string.tracking_progress_synced, chapter),
				Toast.LENGTH_SHORT,
			).show()
		}
		viewModel.onActionDone
			.filterNot { router.isChapterPagesSheetShown() }
			.observeEvent(this, ReversibleActionObserver(snackbarHost))
		viewModel.onError
			.filterNot { router.isChapterPagesSheetShown() }
			.observeEvent(
				this,
				DetailsErrorObserver(
					activity = this,
					snackbarHost = snackbarHost,
					bottomSheet = null,
					viewModel = viewModel,
					resolver = exceptionResolver,
				),
			)
		viewModel.onMangaRemoved.observeEvent(this) { finishAfterTransition() }
		viewModel.onQuickFavouriteBlocked.observeEvent(this) { hasCategories ->
			if (hasCategories) {
				isQuickFavouritePending = true
				router.showDefaultCategoryDialog()
			} else {
				viewModel.getMangaOrNull()?.let { router.showFavoriteDialog(it) }
			}
		}
		supportFragmentManager.setFragmentResultListener(DefaultCategoryDialog.REQUEST_KEY, this) { _, _ ->
			if (isQuickFavouritePending) {
				isQuickFavouritePending = false
				viewModel.quickFavourite()
			}
		}
		viewModel.onDownloadStarted
			.filterNot { router.isChapterPagesSheetShown() }
			.observeEvent(this, DownloadStartedObserver(snackbarHost))
		viewModel.chapters.observe(this, PrefetchObserver(this, viewModel::getSourceMangaOrNull))

		val actions = DetailsExpressiveActions(
			onCoverClick = { manga ->
				val url = viewModel.coverUrl.value ?: return@DetailsExpressiveActions
				router.openImage(url = url, source = manga.source)
			},
			onTitleClick = { title ->
				router.showMangaTitleDialog(
					title.nullIfEmpty() ?: return@DetailsExpressiveActions,
					viewModel.getMangaOrNull()?.source ?: return@DetailsExpressiveActions,
				)
			},
			onSourceClick = { manga -> router.openList(manga.source, null, null) },
			onLocalClick = { manga -> router.showLocalInfoDialog(manga) },
			onFavoriteClick = { manga -> router.showFavoriteDialog(manga) },
			onQuickFavoriteClick = viewModel::quickFavourite,
			onAuthorClick = { author ->
				router.showAuthorDialog(author, viewModel.getMangaOrNull()?.source ?: return@DetailsExpressiveActions)
			},
			onTagClick = { tag -> router.showTagDialog(tag) },
			onScrobblingMore = {
				router.showScrobblingSelectorSheet(
					manga = viewModel.getMangaOrNull() ?: return@DetailsExpressiveActions,
					scrobblerService = viewModel.scrobblingInfo.value.firstOrNull()?.scrobbler,
				)
			},
			onScrobblingCardClick = { index -> router.showScrobblingInfoSheet(index) },
			onRelatedMore = { manga -> router.openRelated(manga) },
			onRelatedClick = { manga -> router.openDetails(manga) },
			onReadClick = { openReader(isIncognitoMode = false) },
			onIncognitoClick = { openReader(isIncognitoMode = true) },
			onForgetHistoryClick = { viewModel.removeFromHistory() },
			onChaptersClick = {
				val cfg = resources.configuration
				val dual = cfg.screenWidthDp >= 840 || (cfg.screenWidthDp >= 600 && cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
				if (!dual) router.showChapterPagesSheet()
			},
			onChaptersSheetAnchorMoved = { chaptersSheetTop = it },
		)

		getOrCreateFragmentContainer(R.id.container_chapters)
		setComposeContent {
			val details by viewModel.mangaDetails.collectAsState()
			val history by viewModel.historyInfo.collectAsState()
			val loading by viewModel.isLoading.collectAsState()
			val favs by viewModel.favouriteCategories.collectAsState()
			val scrob by viewModel.scrobblingInfo.collectAsState()
			val related by viewModel.relatedManga.collectAsState()
			val localSize by viewModel.localSize.collectAsState()
			val srcTitle by viewModel.cachedSourceTitle.collectAsState()
			val coverUrl by viewModel.coverUrl.collectAsState()
			val coverRefreshes by viewModel.coverRefreshes.collectAsState()
			val backdropUrl by viewModel.backdropUrl.collectAsState()
			val tags by viewModel.tags.collectAsState()
			val favLabel = remember(favs) { favs.takeIf { it.isNotEmpty() }?.joinToString { it.title } }
			val isBackdropEnabled by rememberBooleanPref(AppSettings.KEY_DETAILS_BACKDROP, true)
			val backdropBlurAmount by rememberDetailsBackdropBlurPref(AppSettings.KEY_DETAILS_BACKDROP_BLUR_AMOUNT, 2)

			val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
			val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
			val cfg = androidx.compose.ui.platform.LocalConfiguration.current
			val isDualPane = cfg.screenWidthDp >= 840 ||
				(cfg.screenWidthDp >= 600 && cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)

			androidx.compose.foundation.layout.Row(modifier = Modifier.fillMaxSize()) {
				Box(
					modifier = Modifier
						.weight(if (isDualPane) 0.52f else 1f)
						.fillMaxSize(),
				) {
					PullToRefreshBox(
						isRefreshing = loading,
						onRefresh = { viewModel.reload() },
						modifier = Modifier.fillMaxSize(),
					) {
						DetailsExpressiveScreen(
							details = details,
							tags = tags,
							historyInfo = history,
							isLoading = loading,
							favouriteCount = favs.size,
							favouriteLabel = favLabel,
							scrobblings = scrob,
							related = related,
							localSize = localSize,
							sourceTitle = srcTitle,
							imageLoader = coil,
							coverUrl = coverUrl,
							coverRefreshes = coverRefreshes,
							backdropUrl = backdropUrl,
							isBackdropEnabled = isBackdropEnabled,
							backdropBlurAmount = backdropBlurAmount,
							style = settings.detailsUiMode,
							topInset = statusBarTop,
							bottomContentPadding = navBarBottom,
							onScroll = {},
							actions = actions,
						)
					}

					AndroidView(
						factory = { ctx ->
							MaterialToolbar(ctx).apply {
								id = R.id.toolbar
								layoutParams = ViewGroup.LayoutParams(
									ViewGroup.LayoutParams.MATCH_PARENT,
									ViewGroup.LayoutParams.WRAP_CONTENT,
								)
								setBackgroundColor(android.graphics.Color.TRANSPARENT)
								setSupportActionBar(this)
								supportActionBar?.apply {
									setDisplayHomeAsUpEnabled(true)
									setDisplayShowTitleEnabled(false)
								}
								setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
							}
						},
						modifier = Modifier
							.fillMaxWidth()
							.statusBarsPadding()
							.align(Alignment.TopCenter),
					)
				}

				if (isDualPane) {
					androidx.compose.material3.VerticalDivider()
					Box(
						modifier = Modifier
							.weight(0.48f)
							.fillMaxSize()
							.statusBarsPadding(),
					) {
						app.kuroha.core.ui.compose.FragmentContainerHost(
							containerId = R.id.container_chapters,
							modifier = Modifier.fillMaxSize(),
						) {
							if (supportFragmentManager.findFragmentById(R.id.container_chapters) == null) {
								supportFragmentManager.beginTransaction()
									.setReorderingAllowed(true)
									.replace(R.id.container_chapters, app.kuroha.details.ui.pager.ChaptersPagesSheet())
									.commit()
							}
						}
					}
				}
			}
		}
	}

	override fun onProvideAssistContent(outContent: AssistContent) {
		super.onProvideAssistContent(outContent)
		viewModel.getMangaOrNull()?.publicUrl?.toUriOrNull()?.let { outContent.webUri = it }
	}

	private fun openReader(isIncognitoMode: Boolean) {
		val manga = viewModel.getMangaOrNull() ?: return
		if (viewModel.historyInfo.value.isChapterMissing) {
			Snackbar.make(window.decorView, R.string.chapter_is_missing, Snackbar.LENGTH_SHORT).show()
			return
		}
		val intentBuilder = ReaderIntent.Builder(this)
			.manga(manga)
			.branch(viewModel.selectedBranchValue)
		if (isIncognitoMode) {
			intentBuilder.incognito()
		}
		router.openReader(intentBuilder.build())
		if (isIncognitoMode) {
			Toast.makeText(this, R.string.incognito_mode, Toast.LENGTH_SHORT).show()
		}
	}

	private class PrefetchObserver(
		private val context: android.content.Context,
		private val manga: () -> Manga?,
	) : kotlinx.coroutines.flow.FlowCollector<List<ChapterListItem>?> {
		private var isCalled = false
		override suspend fun emit(value: List<ChapterListItem>?) {
			if (value.isNullOrEmpty() || isCalled) return
			val manga = manga() ?: return
			isCalled = true
			val item = value.find { it.isCurrent } ?: value.first()
			MangaPrefetchService.prefetchPages(context, item.chapter)
		}
	}
}
