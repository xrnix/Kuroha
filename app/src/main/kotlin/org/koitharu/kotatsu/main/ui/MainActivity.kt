package org.koitharu.kotatsu.main.ui

import android.Manifest
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.widget.LinearLayout
import androidx.activity.viewModels
import androidx.appcompat.view.ActionMode
import androidx.core.animation.doOnEnd
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.core.view.MenuProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS
import com.google.android.material.appbar.AppBarLayout.LayoutParams.SCROLL_FLAG_NO_SCROLL
import com.google.android.material.appbar.AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL
import com.google.android.material.appbar.AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.search.SearchView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.backups.ui.periodical.PeriodicalBackupService
import org.koitharu.kotatsu.core.exceptions.resolve.SnackbarErrorObserver
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.os.VoiceInputContract
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.NavItem
import org.koitharu.kotatsu.core.ui.BaseActivity
import org.koitharu.kotatsu.core.ui.menu.MenuPopup
import org.koitharu.kotatsu.core.ui.util.FadingAppbarMediator
import org.koitharu.kotatsu.core.ui.util.StatusBarScrim
import org.koitharu.kotatsu.core.ui.widgets.SlidingBottomNavigationView
import org.koitharu.kotatsu.core.util.ext.HapticEffect
import org.koitharu.kotatsu.core.util.ext.applySystemAnimatorScale
import org.koitharu.kotatsu.core.util.ext.consume
import org.koitharu.kotatsu.core.util.ext.end
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import org.koitharu.kotatsu.core.util.ext.hapticFeedback
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.core.util.ext.printStackTraceDebug
import org.koitharu.kotatsu.core.util.ext.setOptionalIconsVisibleCompat
import org.koitharu.kotatsu.explore.ui.ExploreContainerFragment
import org.koitharu.kotatsu.explore.ui.SourcesActivity
import org.koitharu.kotatsu.core.util.ext.start
import org.koitharu.kotatsu.databinding.ActivityMainBinding
import org.koitharu.kotatsu.details.service.MangaPrefetchService
import org.koitharu.kotatsu.favourites.ui.container.FavouritesContainerFragment
import org.koitharu.kotatsu.history.ui.HistoryListFragment
import org.koitharu.kotatsu.local.ui.LocalIndexUpdateService
import org.koitharu.kotatsu.local.ui.LocalStorageCleanupWorker
import org.koitharu.kotatsu.main.ui.owners.AppBarOwner
import org.koitharu.kotatsu.main.ui.owners.BottomNavOwner
import org.koitharu.kotatsu.main.ui.owners.ListCheckpointOwner
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.remotelist.ui.MangaSearchMenuProvider
import org.koitharu.kotatsu.search.domain.ScreenSearchQuery
import org.koitharu.kotatsu.search.domain.SearchKind
import org.koitharu.kotatsu.search.ui.suggestion.SearchOverlayScreen
import org.koitharu.kotatsu.search.ui.suggestion.SearchSuggestionItemCallback
import org.koitharu.kotatsu.search.ui.suggestion.SearchSuggestionListenerImpl
import org.koitharu.kotatsu.search.ui.suggestion.SearchSuggestionScope
import coil3.ImageLoader
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect as ComposeRect
import androidx.compose.ui.platform.ViewCompositionStrategy
import kotlinx.coroutines.flow.MutableStateFlow
import org.koitharu.kotatsu.core.util.ext.resolve
import org.koitharu.kotatsu.core.util.ext.tryLaunch
import org.koitharu.kotatsu.search.ui.suggestion.SearchSuggestionViewModel
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import javax.inject.Inject
import kotlin.math.roundToInt

private const val COLD_START_MAX_MS = 3000L

@AndroidEntryPoint
class MainActivity : BaseActivity<ActivityMainBinding>(), AppBarOwner, BottomNavOwner, ListCheckpointOwner,
	MainNavigationDelegate.OnFragmentChangedListener, View.OnClickListener,
	View.OnLayoutChangeListener, SearchSuggestionItemCallback.SuggestionItemListener {

	private val viewModel: MainViewModel by viewModels()
	private val searchSuggestionViewModel: SearchSuggestionViewModel by viewModels()

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var screenSearchQuery: ScreenSearchQuery

	@Inject
	lateinit var imageLoader: ImageLoader

	@Inject
	lateinit var kurohaSourcesManager: org.koitharu.kotatsu.core.parser.rust.KurohaSourcesManager

	private lateinit var navigationDelegate: MainNavigationDelegate
	private lateinit var fadingAppbarMediator: FadingAppbarMediator
	private val overflowMenuProviders = mutableListOf<OverflowMenuProviderEntry>()
	private var isSearchFullyShown = false
	private val isSearchOverlayOpen = MutableStateFlow(false)
	private var searchOverlayQuery by mutableStateOf("")
	private var searchOverlayHint by mutableStateOf("")
	private var searchOverlayAnchor by mutableStateOf<ComposeRect?>(null)
	private var mainFabModeKey: String? = null
	private var lastBottomInset = 0
	private val shrinkFabRunnable = Runnable { viewBinding.fab?.shrink() }
	private var navSystemBarBottom: Int = 0
	private var barBlur: BarBlur? = null
	private var lastStatusBarZone = 0f
	private var activeScreenFilter: String = ""

	private val voiceInputLauncher = registerForActivityResult(VoiceInputContract()) { text ->
		if (!text.isNullOrBlank()) {
			updateSearchQueryText(text)
		}
	}

	override val appBar: AppBarLayout
		get() = viewBinding.appbar

	override val bottomNav: SlidingBottomNavigationView?
		get() = viewBinding.bottomNav

	override val listCheckpointButton: View
		get() = viewBinding.buttonCheckpoint.root

	override fun onRemoveQuery(query: String) {
		searchSuggestionViewModel.deleteQuery(query)
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		val splash = installSplashScreen()
		super.onCreate(savedInstanceState)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			splashScreen.setSplashScreenTheme(settings.colorScheme.randomSplashStyleResId(settings.appIconStyle))
		}

		setContentView(ActivityMainBinding.inflate(layoutInflater))

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && savedInstanceState == null && isTaskRoot) {
			val now = SystemClock.uptimeMillis()
			val introStart = Process.getStartUptimeMillis().takeIf { now - it < COLD_START_MAX_MS } ?: now
			val introEnd = introStart + resources.getInteger(R.integer.splash_screen_duration)
			splash.setKeepOnScreenCondition { SystemClock.uptimeMillis() < introEnd }
			splash.setOnExitAnimationListener { splashScreenViewProvider ->
				val fadeOut = ObjectAnimator.ofFloat(
					splashScreenViewProvider.view,
					View.ALPHA,
					1f,
					0f
				).apply {
					interpolator = FastOutSlowInInterpolator()
					duration = 300L
					doOnEnd { splashScreenViewProvider.remove() }
				}
				fadeOut.start()
			}
		}

		setSupportActionBar(viewBinding.searchBar)
		viewBinding.searchBar.textCentered = true
		viewBinding.searchBar.textView.apply {
			gravity = android.view.Gravity.CENTER
			includeFontPadding = false
			setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_search, 0, 0, 0)
			val topBarIconTint = ColorStateList.valueOf(context.getThemeColor(R.attr.colorTopBarIcon))
			TextViewCompat.setCompoundDrawableTintList(this, topBarIconTint)
			setHintTextColor(topBarIconTint)
			compoundDrawablePadding = resources.getDimensionPixelOffset(R.dimen.margin_small)
		}
		var searchBarTextContainer: View? = null
		viewBinding.searchBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
			val container = searchBarTextContainer ?: viewBinding.searchBar.findViewById<View>(
				com.google.android.material.R.id.open_search_bar_text_view_container
			).also { searchBarTextContainer = it }
			val barHeight = viewBinding.searchBar.height
			val textView = viewBinding.searchBar.textView
			if (container != null && barHeight > 0 && textView.height > 0) {
				val targetY = (barHeight - textView.height) / 2f - container.top
				if (kotlin.math.abs(textView.translationY - targetY) > 0.5f) {
					textView.translationY = targetY
				}
			}
		}

		viewBinding.statusBarScrim.background = StatusBarScrim.drawable(this)

		viewBinding.fab?.setOnClickListener(this)
		viewBinding.bottomNav?.setOnContinueClickListener { viewModel.openLastReader() }
		viewBinding.bottomNav?.setOnContinueLongClickListener { viewModel.openLastDetails() }
		viewBinding.navRail?.setOnContinueClickListener { viewModel.openLastReader() }
		viewBinding.navRail?.setOnContinueLongClickListener { viewModel.openLastDetails() }
		viewBinding.buttonOverflow.setOnClickListener(this::showMainOverflowMenu)
		viewBinding.buttonLibraryFilter.setOnClickListener {
			(navigationDelegate.primaryFragment as? FavouritesContainerFragment)?.showGenreFilterSheet()
		}
		viewBinding.buttonSources.setOnClickListener {
			startActivity(android.content.Intent(this, SourcesActivity::class.java))
		}
		viewBinding.buttonIncognitoDisable.setOnClickListener { viewModel.setIncognitoMode(false) }

		if (savedInstanceState == null) {
			lifecycleScope.launch {
				withResumed {
					if (!kurohaSourcesManager.isActivated) {
						org.koitharu.kotatsu.settings.sources.SourceRepoActivationDialogFragment.show(supportFragmentManager)
					}
				}
			}
		}

		fadingAppbarMediator = FadingAppbarMediator(viewBinding.appbar, viewBinding.layoutSearch)

		navigationDelegate = MainNavigationDelegate(
			navBar = checkNotNull(bottomNav ?: viewBinding.navRail),
			fragmentManager = supportFragmentManager,
			settings = settings,
		)
		navigationDelegate.addOnFragmentChangedListener(this)
		navigationDelegate.onExploreReselected = {
			if (isSearchOverlayOpen.value) {
				closeSearchOverlay()
			} else {
				openSearchOverlay()
			}
		}
		navigationDelegate.onCreate(this, savedInstanceState)
		updateSearchScope(navigationDelegate.primaryFragment)
		viewBinding.textViewTitle?.let { tv ->
			navigationDelegate.observeTitle().observe(this) { tv.text = it }
		}

		addMainOverflowMenuProvider(MainMenuProvider(router, viewModel))

		val exitCallback = ExitCallback(this, viewBinding.container, isSearchOverlayOpen)
		onBackPressedDispatcher.addCallback(exitCallback)
		onBackPressedDispatcher.addCallback(navigationDelegate)

		if (savedInstanceState == null) {
			onFirstStart()
		}

		viewModel.onOpenReader.observeEvent(this, this::onOpenReader)
		viewModel.onOpenLastDetails.observeEvent(this) { router.openDetails(it) }
		viewModel.onError.observeEvent(this, SnackbarErrorObserver(viewBinding.container, null))
		viewModel.isLoading.observe(this, this::onLoadingStateChanged)
		viewModel.isResumeEnabled.observe(this, this::onResumeEnabledChanged)
		settings.observe(AppSettings.KEY_NAV_LEGACY).observe(this) { adjustFabVisibility() }
		viewModel.feedCounter.observe(this, ::onFeedCounterChanged)
		viewModel.onFirstStart.observeEvent(this) { router.openOnboarding() }
		viewModel.isBottomNavPinned.observe(this, ::setNavbarPinned)
		searchSuggestionViewModel.isIncognitoModeEnabled.observe(this, this::onIncognitoModeChanged)
		viewBinding.bottomNav?.addOnLayoutChangeListener(this)

		settings.observe(AppSettings.KEY_BAR_BLUR).observe(this) { onBarBlurChanged() }

		setupContainerInsetsListener()
		viewBinding.searchBar.setOnClickListener { openSearchOverlay() }
		observeFoldHinge()
		initSearch()
	}

	override fun onRestoreInstanceState(savedInstanceState: Bundle) {
		super.onRestoreInstanceState(savedInstanceState)
		isSearchFullyShown = isSearchOverlayOpen.value
		adjustSearchUI(isSearchOverlayOpen.value)
		navigationDelegate.syncSelectedItem()
	}

	override fun onFragmentChanged(
		fragment: Fragment,
		fromUser: Boolean,
		transition: MainNavigationDelegate.TabTransition,
	) {
		adjustFabVisibility(topFragment = fragment)
		adjustAppbar(topFragment = fragment, transition = transition)
		updateSearchScope(fragment)
		if (fromUser) {
			actionModeDelegate.finishActionMode()
			viewBinding.appbar.setExpanded(true)
		}
	}

	private fun updateSearchScope(fragment: Fragment?) {
		val isLibrary = fragment is FavouritesContainerFragment
		viewBinding.buttonLibraryFilter.isVisible = isLibrary
		val scope = when (fragment) {
			is FavouritesContainerFragment -> SearchSuggestionScope.FAVOURITES
			is HistoryListFragment -> SearchSuggestionScope.HISTORY
			else -> SearchSuggestionScope.ALL
		}
		if (searchSuggestionViewModel.currentScope != scope) {
			searchOverlayQuery = ""
		}
		searchSuggestionViewModel.setScope(scope)
		val hintRes = if (isLibrary) R.string.search_library else R.string.search_manga
		val hintText = getString(hintRes)
		viewBinding.searchBar.hint = hintText
		searchOverlayHint = hintText
	}

	override fun onSupportNavigateUp(): Boolean {
		if (!isSearchOverlayOpen.value) {
			openSearchOverlay()
		}
		return true
	}

	override fun addMenuProvider(provider: MenuProvider, owner: LifecycleOwner, state: Lifecycle.State) {
		if (provider !is MangaSearchMenuProvider) {
			addMainOverflowMenuProvider(provider, owner, state)
		}
	}

	override fun onClick(v: View) {
		when (v.id) {
			R.id.fab, R.id.railFab -> {
				v.hapticFeedback(HapticEffect.CONFIRM)
				viewModel.openLastReader()
			}
		}
	}

	private fun addMainOverflowMenuProvider(
		provider: MenuProvider,
		owner: LifecycleOwner? = null,
		state: Lifecycle.State = Lifecycle.State.CREATED,
	) {
		val entry = OverflowMenuProviderEntry(provider, owner, state)
		overflowMenuProviders += entry
		owner?.lifecycle?.addObserver(
			LifecycleEventObserver { _, event ->
				if (event == Lifecycle.Event.ON_DESTROY) {
					overflowMenuProviders -= entry
				}
			},
		)
	}

	private fun showMainOverflowMenu(anchor: View) {
		val providers = overflowMenuProviders
			.filter { it.isActive }
			.map { it.provider }
		val popup = MenuPopup(anchor)
		val menu = popup.menu
		providers.forEach { it.onCreateMenu(menu, popup.menuInflater) }
		providers.forEach { it.onPrepareMenu(menu) }
		if (!menu.hasVisibleItems()) {
			return
		}
		menu.setOptionalIconsVisibleCompat(true)
		popup.setForceShowIcon(true)
		popup.setOnMenuItemClickListener { item ->
			providers.any { it.onMenuItemSelected(item) }
		}
		popup.setOnDismissListener {
			providers.forEach { it.onMenuClosed(menu) }
		}
		popup.show()
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		val barsInsets = insets.getInsets(typeMask)
		navSystemBarBottom = barsInsets.bottom
		val searchBarDefaultMargin = resources.getDimensionPixelOffset(R.dimen.search_bar_margin_horizontal)
		viewBinding.layoutSearch.updateLayoutParams<MarginLayoutParams> {
			marginEnd = searchBarDefaultMargin + barsInsets.end(v)
			marginStart = if (viewBinding.navRail != null) {
				searchBarDefaultMargin
			} else {
				searchBarDefaultMargin + barsInsets.start(v)
			}
		}
		viewBinding.bottomNav?.updatePadding(
			left = barsInsets.left,
			right = barsInsets.right,
			bottom = barsInsets.bottom,
		)
		viewBinding.navRail?.updateLayoutParams<MarginLayoutParams> {
			marginStart = barsInsets.start(v)
			topMargin = barsInsets.top
			bottomMargin = barsInsets.bottom
		}
		updateCheckpointMargin(barsInsets.bottom)

		val statusBarZone = if (settings.isStatusBarHidden) {
			0
		} else {
			(barsInsets.top * StatusBarScrim.HEIGHT_FACTOR).roundToInt()
		}
		viewBinding.statusBarScrim.updateLayoutParams { height = statusBarZone }
		lastStatusBarZone = statusBarZone.toFloat()
		barBlur?.statusBarZone = lastStatusBarZone
		updateContainerBottomMargin()

		val hasRail = viewBinding.navRail != null
		return insets.consume(v, typeMask, start = hasRail)
			.consume(v, WindowInsetsCompat.Type.displayCutout(), start = hasRail)
	}

	override fun onLayoutChange(
		v: View?,
		left: Int,
		top: Int,
		right: Int,
		bottom: Int,
		oldLeft: Int,
		oldTop: Int,
		oldRight: Int,
		oldBottom: Int,
	) {
		if (top != oldTop || bottom != oldBottom) {
			updateContainerBottomMargin()
			updateCheckpointMargin()
			if (settings.isNavBarPinned && !settings.isLegacyNavigationBar) {
				ViewCompat.requestApplyInsets(viewBinding.container)
			}
		}
	}

	override fun onSupportActionModeStarted(mode: ActionMode) {
		super.onSupportActionModeStarted(mode)
		adjustFabVisibility()
		bottomNav?.hide()
		viewBinding.layoutSearch.fadeOutForActionMode()
		updateContainerBottomMargin()
	}

	override fun onSupportActionModeFinished(mode: ActionMode) {
		super.onSupportActionModeFinished(mode)
		adjustFabVisibility()
		bottomNav?.show()
		viewBinding.layoutSearch.fadeInAfterActionMode()
		updateContainerBottomMargin()
	}

	private fun onOpenReader(manga: Manga) {
		val fab = viewBinding.fab ?: viewBinding.navRail?.headerView
		router.openReader(manga, fab)
	}

	private fun onFeedCounterChanged(counter: Int) {
		navigationDelegate.setCounter(NavItem.FEED, counter)
	}

	private fun onIncognitoModeChanged(isIncognito: Boolean) {
		viewBinding.layoutIncognito.isVisible = isIncognito
		invalidateOptionsMenu()
	}

	private fun onLoadingStateChanged(isLoading: Boolean) {
		adjustFabVisibility()
	}

	private fun onResumeEnabledChanged(isEnabled: Boolean) {
		adjustFabVisibility(isResumeEnabled = isEnabled)
	}

	private fun onFirstStart() {
		lifecycleScope.launch(Dispatchers.Main) {
			withContext(Dispatchers.Default) {
				LocalStorageCleanupWorker.enqueue(applicationContext)
			}
			withResumed {
				try {
					MangaPrefetchService.prefetchLast(this@MainActivity)
					startService(Intent(this@MainActivity, LocalIndexUpdateService::class.java))
					if (settings.isPeriodicalBackupEnabled) {
						startService(Intent(this@MainActivity, PeriodicalBackupService::class.java))
					}
					requestNotificationsPermission()
				} catch (e: IllegalStateException) {
					e.printStackTraceDebug()
				}
			}
		}
	}

	private fun requestNotificationsPermission() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(
				this,
				Manifest.permission.POST_NOTIFICATIONS,
			) != PERMISSION_GRANTED
		) {
			ActivityCompat.requestPermissions(
				this,
				arrayOf(Manifest.permission.POST_NOTIFICATIONS),
				1,
			)
		}
	}

	private fun adjustAppbar(topFragment: Fragment, transition: MainNavigationDelegate.TabTransition) {
		val favourites = supportFragmentManager
			.findFragmentByTag(FavouritesContainerFragment::class.java.name) as? FavouritesContainerFragment
		val explore = supportFragmentManager
			.findFragmentByTag(ExploreContainerFragment::class.java.name) as? ExploreContainerFragment
		when (topFragment) {
			is FavouritesContainerFragment -> {
				fadingAppbarMediator.bind()
				explore?.hideTabsFromAppBar(transition)
				topFragment.showTabsInAppBar(transition)
			}

			is ExploreContainerFragment -> {
				fadingAppbarMediator.bind()
				favourites?.hideTabsFromAppBar(transition)
				topFragment.showTabsInAppBar(transition)
			}

			else -> {
				fadingAppbarMediator.unbind()
				favourites?.hideTabsFromAppBar(transition)
				explore?.hideTabsFromAppBar(transition)
			}
		}
	}

	private fun adjustFabVisibility(
		isResumeEnabled: Boolean = viewModel.isResumeEnabled.value,
		topFragment: Fragment? = navigationDelegate.primaryFragment,
		isSearchOpened: Boolean = isSearchOverlayOpen.value,
	) {
		val fragment = if (topFragment?.isAdded == true) {
			topFragment
		} else {
			navigationDelegate.primaryFragment
		}

		val useFloatingContinue = (viewBinding.bottomNav != null || viewBinding.navRail != null) && !settings.isLegacyNavigationBar
		if (!useFloatingContinue && isResumeEnabled && !actionModeDelegate.isActionModeStarted &&
			!isSearchOpened && fragment is HistoryListFragment
		) {
			showMainFab("continue", ::configureContinueFab)
		} else {
			hideMainFab()
		}
		viewBinding.bottomNav?.setContinueVisible(useFloatingContinue && isResumeEnabled)
		viewBinding.navRail?.setContinueVisible(useFloatingContinue && isResumeEnabled)
	}

	private fun showMainFab(
		modeKey: String,
		configure: (ExtendedFloatingActionButton) -> Unit,
	) {
		navigationDelegate.navRailHeader?.railFab?.let { railFab ->
			configure(railFab)
			railFab.isVisible = true
		}
		val fab = viewBinding.fab ?: run {
			mainFabModeKey = modeKey
			return
		}
		configure(fab)
		val isModeChanged = mainFabModeKey != modeKey
		mainFabModeKey = modeKey
		if (!fab.isVisible || isModeChanged) {
			fab.show()
			if (viewBinding.buttonCheckpoint.root.isVisible) {
				fab.shrink()
			} else {
				fab.extend()
				fab.removeCallbacks(shrinkFabRunnable)
				fab.postDelayed(shrinkFabRunnable, FAB_SHRINK_DELAY_MS)
			}
		}
	}

	private fun hideMainFab() {
		navigationDelegate.navRailHeader?.railFab?.isVisible = false
		mainFabModeKey = null
		val fab = viewBinding.fab ?: return
		if (fab.isVisible) {
			fab.removeCallbacks(shrinkFabRunnable)
			fab.hide()
		}
	}

	private fun configureContinueFab(fab: ExtendedFloatingActionButton) {
		fab.setText(R.string._continue)
		fab.setIconResource(R.drawable.ic_read)
		fab.isEnabled = !viewModel.isLoading.value
	}

	private fun adjustSearchUI(isOpened: Boolean) {
		val appBarScrollFlags = if (isOpened) {
			SCROLL_FLAG_NO_SCROLL
		} else if (settings.isNavBarPinned) {
			SCROLL_FLAG_ENTER_ALWAYS or SCROLL_FLAG_SNAP
		} else {
			SCROLL_FLAG_SCROLL or SCROLL_FLAG_ENTER_ALWAYS or SCROLL_FLAG_SNAP
		}
		viewBinding.insetsHolder.updateLayoutParams<AppBarLayout.LayoutParams> {
			scrollFlags = appBarScrollFlags
		}
		adjustFabVisibility(isSearchOpened = isOpened)
		bottomNav?.showOrHide(!isOpened)
		updateContainerBottomMargin()
	}

	private fun openSearchOverlay() {
		if (isSearchOverlayOpen.value) return
		val bar = viewBinding.searchBar
		val loc = IntArray(2)
		bar.getLocationInWindow(loc)
		val w = bar.width
		val h = bar.height
		searchOverlayAnchor = if (w > 0 && h > 0) {
			ComposeRect(
				left = loc[0].toFloat(),
				top = loc[1].toFloat(),
				right = (loc[0] + w).toFloat(),
				bottom = (loc[1] + h).toFloat(),
			)
		} else {
			null
		}
		searchOverlayHint = bar.hint?.toString().orEmpty()
		searchSuggestionViewModel.onQueryChanged(searchOverlayQuery)
		viewBinding.composeSearchOverlay.isVisible = true
		isSearchOverlayOpen.value = true
		isSearchFullyShown = true
		adjustSearchUI(true)
	}

	private fun closeSearchOverlay() {
		if (!isSearchOverlayOpen.value) return
		isSearchOverlayOpen.value = false
		isSearchFullyShown = false
		adjustSearchUI(false)
	}

	private fun onSearchOverlayFullyClosed() {
		if (!isSearchOverlayOpen.value) {
			viewBinding.composeSearchOverlay.isVisible = false
			viewBinding.searchBar.alpha = 1f
		}
	}

	private fun updateSearchQueryText(text: String) {
		searchOverlayQuery = text
		searchSuggestionViewModel.onQueryChanged(text)
	}

	private fun initSearch() {
		val listener = SearchSuggestionListenerImpl(
			context = this,
			router = router,
			viewModel = searchSuggestionViewModel,
			onSetQuery = ::updateSearchQueryText,
			onCloseSearch = ::closeSearchOverlay,
		)
		addMenuProvider(
			ScreenFilterMenuProvider(
				isFilterActive = { activeScreenFilter.isNotEmpty() },
				onClear = {
					updateSearchQueryText("")
					if (searchSuggestionViewModel.currentScope == SearchSuggestionScope.FAVOURITES) {
						screenSearchQuery.clear(SearchSuggestionScope.FAVOURITES)
					} else {
						searchSuggestionViewModel.setScoped(false)
					}
				},
			),
		)
		screenSearchQuery.activeQuery.observe(this) { query ->
			activeScreenFilter = query
			viewBinding.searchBar.setText(query)
			if (!isSearchOverlayOpen.value) {
				searchOverlayQuery = query
			}
			invalidateOptionsMenu()
		}

		val canVoiceSearch = voiceInputLauncher.resolve(this, null) != null
		val suggestionsFlow = isSearchOverlayOpen
			.flatMapLatest { opened ->
				if (opened) {
					searchSuggestionViewModel.suggestion
				} else {
					flowOf(emptyList())
				}
			}

		viewBinding.composeSearchOverlay.apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					val isOpen by isSearchOverlayOpen.collectAsState()
					val isIncognito by searchSuggestionViewModel.isIncognitoModeEnabled.collectAsState()
					val suggestions by suggestionsFlow.collectAsState(initial = emptyList())
					SearchOverlayScreen(
						isOpen = isOpen,
						anchorBoundsInWindow = searchOverlayAnchor,
						query = searchOverlayQuery,
						hint = searchOverlayHint.ifEmpty { getString(R.string.search_manga) },
						isIncognito = isIncognito,
						suggestions = suggestions,
						imageLoader = imageLoader,
						listener = listener,
						onQueryChange = ::updateSearchQueryText,
						onSubmit = { submitted ->
							listener.onQueryClick(submitted, SearchKind.SIMPLE, submit = true)
						},
						onRequestClose = ::closeSearchOverlay,
						onMorphVisibleChanged = { visible ->
							viewBinding.searchBar.alpha = if (visible) 0f else 1f
						},
						onFullyClosed = ::onSearchOverlayFullyClosed,
						onDeleteQuery = ::onRemoveQuery,
						onClearHistory = searchSuggestionViewModel::clearSearchHistory,
						onVoiceSearch = if (canVoiceSearch) {
							{
								voiceInputLauncher.tryLaunch(getString(R.string.search_manga), null)
							}
						} else {
							null
						},
					)
				}
			}
		}

		searchSuggestionViewModel.onError.observeEvent(
			this,
			SnackbarErrorObserver(viewBinding.composeSearchOverlay, null),
		)
	}

	private fun setNavbarPinned(isPinned: Boolean) {
		val bottomNavBar = viewBinding.bottomNav
		bottomNavBar?.isPinned = isPinned
		for (view in viewBinding.appbar.children) {
			val lp = view.layoutParams as? AppBarLayout.LayoutParams ?: continue
			val scrollFlags = if (isPinned) {
				lp.scrollFlags and SCROLL_FLAG_SCROLL.inv()
			} else {
				lp.scrollFlags or SCROLL_FLAG_SCROLL
			}
			if (scrollFlags != lp.scrollFlags) {
				lp.scrollFlags = scrollFlags
				view.layoutParams = lp
			}
		}
		updateContainerBottomMargin()
		ViewCompat.requestApplyInsets(viewBinding.container)
	}

	private fun setupContainerInsetsListener() {
		ViewCompat.setOnApplyWindowInsetsListener(viewBinding.container) { _, windowInsets ->
			val extraBottom = if (settings.isNavBarPinned && !settings.isLegacyNavigationBar) {
				((viewBinding.bottomNav?.height ?: 0) - navSystemBarBottom).coerceAtLeast(0)
			} else {
				0
			}
			if (extraBottom == 0) {
				windowInsets
			} else {
				val type = WindowInsetsCompat.Type.systemBars()
				val current = windowInsets.getInsets(type)
				WindowInsetsCompat.Builder(windowInsets)
					.setInsets(
						type,
						Insets.of(current.left, current.top, current.right, current.bottom + extraBottom),
					)
					.build()
			}
		}
	}

	private fun updateCheckpointMargin(bottomInset: Int = lastBottomInset) {
		lastBottomInset = bottomInset
		val gap = resources.getDimensionPixelOffset(R.dimen.margin_small)
		val navHeight = viewBinding.bottomNav?.let { it.height - it.paddingBottom } ?: 0
		viewBinding.buttonCheckpoint.root.updateLayoutParams<MarginLayoutParams> {
			bottomMargin = bottomInset + navHeight + gap
		}
	}

	private fun onBarBlurChanged() {
		val enabled = settings.isBarBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
		val blur = if (enabled) {
			barBlur ?: BarBlur(viewBinding.container, viewBinding.bottomNav).also {
				it.statusBarZone = lastStatusBarZone
				barBlur = it
			}
		} else {
			barBlur
		}
		blur?.isEnabled = enabled
		viewBinding.statusBarScrim.isVisible = blur?.isEnabled != true
	}

	private fun updateContainerBottomMargin() {
		with(viewBinding.container) {
			val params = layoutParams as MarginLayoutParams
			if (params.bottomMargin != 0) {
				params.bottomMargin = 0
				layoutParams = params
			}
		}
	}

	private fun View.fadeOutForActionMode() {
		animate().cancel()
		isInvisible = false
		animate()
			.alpha(0f)
			.setDuration(ACTION_MODE_TOP_BAR_FADE_DURATION_MS)
			.applySystemAnimatorScale(context)
			.withEndAction {
				isInvisible = true
				alpha = 0f
			}
			.start()
	}

	private fun View.fadeInAfterActionMode() {
		animate().cancel()
		val targetAlpha = 1f
		alpha = 0f
		isInvisible = false
		animate()
			.alpha(targetAlpha)
			.setDuration(ACTION_MODE_TOP_BAR_FADE_DURATION_MS)
			.applySystemAnimatorScale(context)
			.withEndAction {
				alpha = targetAlpha
			}
			.start()
	}

	private fun observeFoldHinge() {
		val spacer = viewBinding.foldHingeSpacer ?: return
		lifecycleScope.launch {
			WindowInfoTracker.getOrCreate(this@MainActivity)
				.windowLayoutInfo(this@MainActivity)
				.collect { layoutInfo ->
					val hingeWidth = layoutInfo.displayFeatures
						.filterIsInstance<FoldingFeature>()
						.firstOrNull { it.isSeparating && it.orientation == FoldingFeature.Orientation.VERTICAL }
						?.bounds
						?.width()
						?: 0
					spacer.isVisible = hingeWidth > 0
					spacer.updateLayoutParams<LinearLayout.LayoutParams> {
						width = hingeWidth
					}
				}
		}
	}

	private companion object {

		private const val FAB_SHRINK_DELAY_MS = 1500L
		private const val ACTION_MODE_TOP_BAR_FADE_DURATION_MS = 150L
	}
}

private data class OverflowMenuProviderEntry(
	val provider: MenuProvider,
	val owner: LifecycleOwner?,
	val minState: Lifecycle.State,
) {

	val isActive: Boolean
		get() = owner?.lifecycle?.currentState?.isAtLeast(minState) ?: true
}
