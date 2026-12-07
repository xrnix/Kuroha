package app.kuroha.main.ui

import android.Manifest
import android.animation.ObjectAnimator
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.activity.viewModels
import androidx.appcompat.view.ActionMode
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.animation.doOnEnd
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.MenuProvider
import androidx.fragment.app.Fragment
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import app.kuroha.R
import app.kuroha.backups.ui.periodical.PeriodicalBackupService
import app.kuroha.core.exceptions.resolve.SnackbarErrorObserver
import app.kuroha.core.nav.router
import app.kuroha.core.os.VoiceInputContract
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.NavItem
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.compose.FragmentContainerHost
import app.kuroha.core.ui.dialog.buildAlertDialog
import app.kuroha.core.ui.menu.MenuPopup
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.printStackTraceDebug
import app.kuroha.core.util.ext.resolve
import app.kuroha.core.util.ext.setOptionalIconsVisibleCompat
import app.kuroha.core.util.ext.tryLaunch
import app.kuroha.details.service.MangaPrefetchService
import app.kuroha.explore.ui.SourcesActivity
import app.kuroha.favourites.ui.container.FavouritesContainerFragment
import app.kuroha.history.ui.HistoryListFragment
import app.kuroha.local.ui.LocalIndexUpdateService
import app.kuroha.local.ui.LocalStorageCleanupWorker
import app.kuroha.main.ui.nav.FloatingNavBar
import app.kuroha.main.ui.nav.FloatingNavBarColors
import app.kuroha.main.ui.nav.FloatingNavRail
import app.kuroha.main.ui.nav.FloatingNavTheme
import app.kuroha.main.ui.owners.ListCheckpointOwner
import app.kuroha.remotelist.ui.MangaSearchMenuProvider
import app.kuroha.search.domain.ScreenSearchQuery
import app.kuroha.search.domain.SearchKind
import app.kuroha.search.ui.suggestion.SearchSuggestionList
import app.kuroha.search.ui.suggestion.SearchSuggestionListenerImpl
import app.kuroha.search.ui.suggestion.SearchSuggestionScope
import app.kuroha.search.ui.suggestion.SearchSuggestionViewModel
import app.kuroha.settings.compose.KurohaTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.parsers.model.Manga
import javax.inject.Inject

private const val COLD_START_MAX_MS = 3000L

@AndroidEntryPoint
class MainActivity : BaseComposeActivity(), ListCheckpointOwner,
	MainNavigationDelegate.OnFragmentChangedListener {

	private val viewModel: MainViewModel by viewModels()
	private val searchSuggestionViewModel: SearchSuggestionViewModel by viewModels()

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var screenSearchQuery: ScreenSearchQuery

	private lateinit var navigationDelegate: MainNavigationDelegate
	private lateinit var searchListener: SearchSuggestionListenerImpl
	private val overflowMenuProviders = mutableListOf<OverflowMenuProviderEntry>()
	private var overflowAnchorView: View? = null

	private val isSearchOpenFlow = MutableStateFlow(false)
	private val searchQueryFlow = MutableStateFlow("")
	private val isLibraryTabFlow = MutableStateFlow(false)
	private val isActionModeActiveFlow = MutableStateFlow(false)
	private val foldHingeWidthPxFlow = MutableStateFlow(0)

	private val voiceInputLauncher = registerForActivityResult(VoiceInputContract()) { text ->
		if (!text.isNullOrBlank()) {
			searchQueryFlow.value = text
			searchSuggestionViewModel.onQueryChanged(text)
		}
	}

	override val listCheckpointButton: View?
		get() = null

	override fun onCreate(savedInstanceState: Bundle?) {
		val splash = installSplashScreen()
		super.onCreate(savedInstanceState)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			splashScreen.setSplashScreenTheme(settings.colorScheme.randomSplashStyleResId(settings.appIconStyle))
		}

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
					0f,
				).apply {
					interpolator = FastOutSlowInInterpolator()
					duration = 300L
					doOnEnd { splashScreenViewProvider.remove() }
				}
				fadeOut.start()
			}
		}

		navigationDelegate = MainNavigationDelegate(
			context = this,
			fragmentManager = supportFragmentManager,
			settings = settings,
			rootViewProvider = { findViewById(android.R.id.content) },
			isRailProvider = { resources.configuration.screenWidthDp >= 600 },
		)
		navigationDelegate.addOnFragmentChangedListener(this)
		navigationDelegate.onExploreReselected = {
			isSearchOpenFlow.value = !isSearchOpenFlow.value
		}

		searchListener = SearchSuggestionListenerImpl(
			context = this,
			router = router,
			viewModel = searchSuggestionViewModel,
			onSetQuery = { query ->
				searchQueryFlow.value = query
				searchSuggestionViewModel.onQueryChanged(query)
			},
			onCloseSearch = {
				isSearchOpenFlow.value = false
			},
		)

		addMainOverflowMenuProvider(MainMenuProvider(router, viewModel))

		val exitCallback = ExitCallback(this, findViewById(android.R.id.content), isSearchOpenFlow)
		onBackPressedDispatcher.addCallback(exitCallback)
		onBackPressedDispatcher.addCallback(navigationDelegate)

		viewModel.onOpenReader.observeEvent(this, this::onOpenReader)
		viewModel.onOpenLastDetails.observeEvent(this) { router.openDetails(it) }
		viewModel.onError.observeEvent(this, SnackbarErrorObserver(findViewById(android.R.id.content), null))
		viewModel.feedCounter.observe(this) { navigationDelegate.setCounter(NavItem.FEED, it) }
		viewModel.onFirstStart.observeEvent(this) { router.openOnboarding() }
		searchSuggestionViewModel.onError.observeEvent(
			this,
			SnackbarErrorObserver(findViewById(android.R.id.content), null),
		)

		observeFoldHinge()
		getOrCreateFragmentContainer(R.id.container)

		setComposeContent {
			MainScreenContent(savedInstanceState = savedInstanceState)
		}

		if (savedInstanceState == null) {
			onFirstStart()
		}
	}

	@Composable
	private fun MainScreenContent(savedInstanceState: Bundle?) {
		val navItems by navigationDelegate.navItems.collectAsState()
		val selectedItemId by navigationDelegate.selectedItemId.collectAsState()
		val showLabels by navigationDelegate.showLabels.collectAsState()
		val isResumeEnabled by viewModel.isResumeEnabled.collectAsState()
		val isIncognito by searchSuggestionViewModel.isIncognitoModeEnabled.collectAsState()
		val activeScreenFilter by screenSearchQuery.activeQuery.collectAsState(initial = "")
		val isSearchOpen by isSearchOpenFlow.collectAsState()
		val searchQuery by searchQueryFlow.collectAsState()
		val isLibraryTab by isLibraryTabFlow.collectAsState()
		val isActionModeActive by isActionModeActiveFlow.collectAsState()
		val foldHingeWidthPx by foldHingeWidthPxFlow.collectAsState()
		val suggestions by searchSuggestionViewModel.suggestion.collectAsState(initial = emptyList())

		val isWideScreen = LocalConfiguration.current.screenWidthDp >= 600
		val density = LocalDensity.current
		val hingeWidthDp = with(density) { foldHingeWidthPx.toDp() }
		var containerReady by remember { mutableStateOf(false) }

		LaunchedEffect(containerReady) {
			if (containerReady) {
				navigationDelegate.onCreate(this@MainActivity, savedInstanceState)
				updateSearchScope(navigationDelegate.primaryFragment)
			}
		}

		BackHandler(enabled = isSearchOpen) {
			isSearchOpenFlow.value = false
		}

		KurohaTheme {
			val cs = MaterialTheme.colorScheme
			val navColors = remember(cs) {
				FloatingNavBarColors(
					container = cs.surfaceContainer.toArgb(),
					selectedContainer = cs.secondaryContainer.toArgb(),
					selectedContent = cs.onSecondaryContainer.toArgb(),
					unselectedContent = cs.onSurfaceVariant.toArgb(),
				)
			}

			Box(
				modifier = Modifier
					.fillMaxSize()
					.background(cs.background),
			) {
				Row(modifier = Modifier.fillMaxSize()) {
					if (isWideScreen && !isSearchOpen && !isActionModeActive) {
						Box(
							modifier = Modifier
								.fillMaxHeight()
								.statusBarsPadding()
								.navigationBarsPadding()
								.padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
							contentAlignment = Alignment.Center,
						) {
							FloatingNavTheme {
								FloatingNavRail(
									items = navItems,
									selectedId = selectedItemId,
									colors = navColors,
									onItemSelected = { navigationDelegate.onItemSelected(it) },
									onItemReselected = { navigationDelegate.onItemReselected(it) },
									showContinue = isResumeEnabled,
									onContinueClick = { viewModel.openLastReader() },
									onContinueLongClick = { viewModel.openLastDetails() },
								)
							}
						}
						if (hingeWidthDp > 0.dp) {
							Spacer(modifier = Modifier.width(hingeWidthDp))
						}
					}

					Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
						// Top Search Bar & Actions
						if (!isActionModeActive) {
							MainTopBar(
								activeFilter = activeScreenFilter,
								isLibraryTab = isLibraryTab,
								isIncognito = isIncognito,
								onOpenSearch = { isSearchOpenFlow.value = true },
								onClearFilter = {
									searchQueryFlow.value = ""
									if (searchSuggestionViewModel.currentScope == SearchSuggestionScope.FAVOURITES) {
										screenSearchQuery.clear(SearchSuggestionScope.FAVOURITES)
									} else {
										searchSuggestionViewModel.setScoped(false)
									}
								},
								onLibraryFilterClick = {
									(navigationDelegate.primaryFragment as? FavouritesContainerFragment)
										?.showGenreFilterSheet()
								},
								onSourcesClick = {
									startActivity(Intent(this@MainActivity, SourcesActivity::class.java))
								},
								onDisableIncognito = { viewModel.setIncognitoMode(false) },
								onOverflowClick = {
									overflowAnchorView?.let { showMainOverflowMenu(it) }
								},
								onRegisterOverflowAnchor = { overflowAnchorView = it },
							)
						}

						// Main Tab Fragment Container
						Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
							FragmentContainerHost(
								containerId = R.id.container,
								modifier = Modifier.fillMaxSize(),
								onContainerReady = { container ->
									androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(container) { v, windowInsets ->
										val wide = v.resources.configuration.screenWidthDp >= 600
										if (wide) {
											windowInsets
										} else {
											val extraBottom = (84f * v.resources.displayMetrics.density).toInt()
											val type = androidx.core.view.WindowInsetsCompat.Type.systemBars()
											val current = windowInsets.getInsets(type)
											androidx.core.view.WindowInsetsCompat.Builder(windowInsets)
												.setInsets(
													type,
													androidx.core.graphics.Insets.of(current.left, current.top, current.right, current.bottom + extraBottom),
												)
												.build()
										}
									}
									containerReady = true
								},
							)
						}
					}
				}

				// Floating Bottom Navigation Bar on Phones
				if (!isWideScreen && !isSearchOpen && !isActionModeActive) {
					Box(
						modifier = Modifier
							.align(Alignment.BottomCenter)
							.navigationBarsPadding()
							.padding(bottom = 12.dp, start = 16.dp, end = 16.dp),
					) {
						FloatingNavTheme {
							FloatingNavBar(
								items = navItems,
								selectedId = selectedItemId,
								showLabels = showLabels,
								colors = navColors,
								onItemSelected = { navigationDelegate.onItemSelected(it) },
								onItemReselected = { navigationDelegate.onItemReselected(it) },
								showContinue = isResumeEnabled,
								onContinueClick = { viewModel.openLastReader() },
								onContinueLongClick = { viewModel.openLastDetails() },
							)
						}
					}
				}

				// Full-Screen Compose Search Overlay
				AnimatedVisibility(
					visible = isSearchOpen,
					enter = fadeIn(),
					exit = fadeOut(),
				) {
					MainSearchOverlay(
						query = searchQuery,
						hint = stringResource(if (isLibraryTab) R.string.search_library else R.string.search_manga),
						hasVoiceInput = voiceInputLauncher.resolve(this@MainActivity, null) != null,
						suggestions = suggestions,
						listener = searchListener,
						onQueryChange = { newQuery ->
							searchQueryFlow.value = newQuery
							searchSuggestionViewModel.onQueryChanged(newQuery)
						},
						onSubmit = {
							if (searchQuery.isNotEmpty()) {
								searchListener.onQueryClick(searchQuery, SearchKind.SIMPLE, submit = true)
							}
						},
						onClose = { isSearchOpenFlow.value = false },
						onVoiceSearch = {
							voiceInputLauncher.tryLaunch(getString(R.string.search_manga), null)
						},
						onClearHistory = { showClearSearchHistoryDialog() },
						onRemoveQuery = { searchSuggestionViewModel.deleteQuery(it) },
					)
				}
			}
		}
	}

	@Composable
	private fun MainTopBar(
		activeFilter: String,
		isLibraryTab: Boolean,
		isIncognito: Boolean,
		onOpenSearch: () -> Unit,
		onClearFilter: () -> Unit,
		onLibraryFilterClick: () -> Unit,
		onSourcesClick: () -> Unit,
		onDisableIncognito: () -> Unit,
		onOverflowClick: () -> Unit,
		onRegisterOverflowAnchor: (View) -> Unit,
	) {
		val cs = MaterialTheme.colorScheme
		Column(
			modifier = Modifier
				.fillMaxWidth()
				.statusBarsPadding()
				.padding(horizontal = 12.dp, vertical = 8.dp),
			verticalArrangement = Arrangement.spacedBy(6.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(6.dp),
			) {
				Surface(
					modifier = Modifier
						.weight(1f)
						.height(48.dp)
						.clip(RoundedCornerShape(50))
						.clickable(onClick = onOpenSearch),
					shape = RoundedCornerShape(50),
					color = cs.surfaceContainerHigh,
				) {
					Row(
						modifier = Modifier
							.fillMaxSize()
							.padding(horizontal = 16.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						Icon(
							painter = painterResource(R.drawable.ic_search),
							contentDescription = null,
							tint = cs.onSurfaceVariant,
							modifier = Modifier.size(20.dp),
						)
						Text(
							text = activeFilter.ifEmpty {
								stringResource(if (isLibraryTab) R.string.search_library else R.string.search_manga)
							},
							style = MaterialTheme.typography.bodyLarge,
							color = if (activeFilter.isNotEmpty()) cs.onSurface else cs.onSurfaceVariant,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
							modifier = Modifier.weight(1f),
						)
						if (activeFilter.isNotEmpty()) {
							IconButton(
								onClick = onClearFilter,
								modifier = Modifier.size(32.dp),
							) {
								Icon(
									painter = painterResource(R.drawable.ic_close),
									contentDescription = stringResource(R.string.clear),
									tint = cs.onSurfaceVariant,
									modifier = Modifier.size(18.dp),
								)
							}
						}
					}
				}

				if (isLibraryTab) {
					Surface(
						shape = CircleShape,
						color = cs.surfaceContainerHigh,
					) {
						IconButton(
							onClick = onLibraryFilterClick,
							modifier = Modifier.size(44.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_filter_menu),
								contentDescription = stringResource(R.string.filter),
								tint = cs.onSurfaceVariant,
							)
						}
					}
				}

				Surface(
					shape = CircleShape,
					color = cs.surfaceContainerHigh,
				) {
					IconButton(
						onClick = onSourcesClick,
						modifier = Modifier.size(44.dp),
					) {
						Icon(
							painter = painterResource(R.drawable.ic_storefront),
							contentDescription = stringResource(R.string.remote_sources),
							tint = cs.onSurfaceVariant,
						)
					}
				}

				Box {
					AndroidView(
						factory = { ctx -> View(ctx).also(onRegisterOverflowAnchor) },
						modifier = Modifier.size(44.dp),
					)
					Surface(
						shape = CircleShape,
						color = cs.surfaceContainerHigh,
					) {
						IconButton(
							onClick = onOverflowClick,
							modifier = Modifier.size(44.dp),
						) {
							Icon(
								painter = painterResource(R.drawable.ic_more_horiz),
								contentDescription = stringResource(R.string.more),
								tint = cs.onSurfaceVariant,
							)
						}
					}
				}
			}

			if (isIncognito) {
				Surface(
					shape = RoundedCornerShape(50),
					color = cs.tertiaryContainer,
					modifier = Modifier.fillMaxWidth(),
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 16.dp, vertical = 4.dp),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Text(
							text = stringResource(R.string.incognito_mode),
							style = MaterialTheme.typography.labelLarge,
							color = cs.onTertiaryContainer,
						)
						TextButton(onClick = onDisableIncognito) {
							Text(
								text = stringResource(R.string.disable),
								color = cs.onTertiaryContainer,
							)
						}
					}
				}
			}
		}
	}

	@Composable
	private fun MainSearchOverlay(
		query: String,
		hint: String,
		hasVoiceInput: Boolean,
		suggestions: List<app.kuroha.search.ui.suggestion.model.SearchSuggestionItem>,
		listener: SearchSuggestionListenerImpl,
		onQueryChange: (String) -> Unit,
		onSubmit: () -> Unit,
		onClose: () -> Unit,
		onVoiceSearch: () -> Unit,
		onClearHistory: () -> Unit,
		onRemoveQuery: (String) -> Unit,
	) {
		val cs = MaterialTheme.colorScheme
		val focusRequester = remember { FocusRequester() }
		LaunchedEffect(Unit) {
			focusRequester.requestFocus()
		}
		Surface(
			modifier = Modifier
				.fillMaxSize()
				.imePadding(),
			color = cs.surface,
		) {
			Column(
				modifier = Modifier
					.fillMaxSize()
					.statusBarsPadding(),
			) {
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(horizontal = 8.dp, vertical = 8.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					IconButton(onClick = onClose) {
						Icon(
							painter = painterResource(R.drawable.ic_arrow_back),
							contentDescription = null,
						)
					}
					Box(
						modifier = Modifier.weight(1f),
						contentAlignment = Alignment.CenterStart,
					) {
						if (query.isEmpty()) {
							Text(
								text = hint,
								style = MaterialTheme.typography.bodyLarge,
								color = cs.onSurfaceVariant,
							)
						}
						BasicTextField(
							value = query,
							onValueChange = onQueryChange,
							singleLine = true,
							textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
							cursorBrush = SolidColor(cs.primary),
							keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
							keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
							modifier = Modifier
								.fillMaxWidth()
								.focusRequester(focusRequester),
						)
					}
					if (query.isNotEmpty()) {
						IconButton(onClick = { onQueryChange("") }) {
							Icon(
								painter = painterResource(R.drawable.ic_close),
								contentDescription = stringResource(R.string.clear),
							)
						}
					} else if (hasVoiceInput) {
						IconButton(onClick = onVoiceSearch) {
							Icon(
								painter = painterResource(R.drawable.ic_search),
								contentDescription = stringResource(R.string.search_manga),
							)
						}
					}
					IconButton(onClick = onClearHistory) {
						Icon(
							painter = painterResource(R.drawable.ic_delete),
							contentDescription = stringResource(R.string.clear_search_history),
						)
					}
				}
				HorizontalDivider()
				SearchSuggestionList(
					items = suggestions,
					listener = listener,
					onRemoveQuery = onRemoveQuery,
					modifier = Modifier.weight(1f),
				)
			}
		}
	}

	private fun showClearSearchHistoryDialog() {
		buildAlertDialog(this, isCentered = true) {
			setTitle(R.string.clear_search_history)
			setIcon(R.drawable.ic_clear_all)
			setCancelable(true)
			setMessage(R.string.text_clear_search_history_prompt)
			setNegativeButton(android.R.string.cancel, null)
			setPositiveButton(R.string.clear) { _, _ -> searchSuggestionViewModel.clearSearchHistory() }
		}.show()
	}

	override fun onRestoreInstanceState(savedInstanceState: Bundle) {
		super.onRestoreInstanceState(savedInstanceState)
		navigationDelegate.syncSelectedItem()
	}

	override fun onFragmentChanged(
		fragment: Fragment,
		fromUser: Boolean,
		transition: MainNavigationDelegate.TabTransition,
	) {
		updateSearchScope(fragment)
		if (fromUser) {
			actionModeDelegate.finishActionMode()
		}
	}

	private fun updateSearchScope(fragment: Fragment?) {
		val isLibrary = fragment is FavouritesContainerFragment
		isLibraryTabFlow.value = isLibrary
		val scope = when (fragment) {
			is FavouritesContainerFragment -> SearchSuggestionScope.FAVOURITES
			is HistoryListFragment -> SearchSuggestionScope.HISTORY
			else -> SearchSuggestionScope.ALL
		}
		searchSuggestionViewModel.setScope(scope)
	}

	override fun onSupportNavigateUp(): Boolean {
		if (!isSearchOpenFlow.value) {
			isSearchOpenFlow.value = true
		}
		return true
	}

	override fun addMenuProvider(provider: MenuProvider, owner: LifecycleOwner, state: Lifecycle.State) {
		if (provider !is MangaSearchMenuProvider) {
			addMainOverflowMenuProvider(provider, owner, state)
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

	override fun onSupportActionModeStarted(mode: ActionMode) {
		super.onSupportActionModeStarted(mode)
		isActionModeActiveFlow.value = true
	}

	override fun onSupportActionModeFinished(mode: ActionMode) {
		super.onSupportActionModeFinished(mode)
		isActionModeActiveFlow.value = false
	}

	private fun onOpenReader(manga: Manga) {
		router.openReader(manga, null)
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

	private fun observeFoldHinge() {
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
					foldHingeWidthPxFlow.value = hingeWidth
				}
		}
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
