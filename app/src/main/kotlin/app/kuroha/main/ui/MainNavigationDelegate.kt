package app.kuroha.main.ui

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.annotation.AnimatorRes
import androidx.annotation.IdRes
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import app.kuroha.R
import app.kuroha.bookmarks.ui.AllBookmarksFragment
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.NavItem
import app.kuroha.core.ui.util.PredictiveBackCallback
import app.kuroha.core.ui.util.RecyclerViewOwner
import app.kuroha.core.util.ext.buildBundle
import app.kuroha.core.util.ext.isAnimationsEnabled
import app.kuroha.core.util.ext.smoothScrollToTop
import app.kuroha.discover.ui.DiscoverFragment
import app.kuroha.explore.ui.ExploreFragment
import app.kuroha.favourites.ui.container.FavouritesContainerFragment
import app.kuroha.history.ui.HistoryListFragment
import app.kuroha.local.ui.LocalListFragment
import app.kuroha.main.ui.nav.FloatingNavBarItem
import app.kuroha.suggestions.ui.SuggestionsFragment
import app.kuroha.tracker.ui.feed.FeedFragment
import app.kuroha.tracker.ui.updates.UpdatesFragment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.LinkedList

class MainNavigationDelegate(
	private val context: Context,
	private val fragmentManager: FragmentManager,
	private val settings: AppSettings,
	private val rootViewProvider: () -> View?,
	private val isRailProvider: () -> Boolean,
) : PredictiveBackCallback(false) {

	private val listeners = LinkedList<OnFragmentChangedListener>()
	private val badges = mutableMapOf<Int, Int>()
	private val hiddenIds = mutableSetOf<Int>()

	private val _navItems = MutableStateFlow<List<FloatingNavBarItem>>(emptyList())
	val navItems: StateFlow<List<FloatingNavBarItem>> = _navItems.asStateFlow()

	private val _selectedItemId = MutableStateFlow(0)
	val selectedItemId: StateFlow<Int> = _selectedItemId.asStateFlow()

	private val _showLabels = MutableStateFlow(settings.isNavLabelsVisible)
	val showLabels: StateFlow<Boolean> = _showLabels.asStateFlow()

	var onExploreReselected: (() -> Unit)? = null

	val primaryFragment: Fragment?
		get() = fragmentManager.fragments.lastOrNull {
			it.isAdded && !it.isHidden && getItemId(it) != 0
		}

	override val backPreviewTarget: View?
		get() = rootViewProvider()

	override fun onBackConfirmed() {
		val first = _navItems.value.firstOrNull()?.id ?: return
		onItemSelected(first)
	}

	fun onCreate(lifecycleOwner: LifecycleOwner, savedInstanceState: Bundle?) {
		rebuildItems()
		observeSettings(lifecycleOwner)
		val fragment = primaryFragment
		if (fragment != null) {
			normalizeFragmentLifecycles(fragment)
			val itemId = getItemId(fragment)
			_selectedItemId.value = itemId
			onFragmentChanged(fragment, fromUser = false)
		} else {
			val itemId = _navItems.value.firstOrNull()?.id ?: R.id.nav_favorites
			_selectedItemId.value = itemId
			selectFragmentForItem(itemId)
		}
	}

	fun onItemSelected(@IdRes itemId: Int) {
		_selectedItemId.value = itemId
		selectFragmentForItem(itemId)
	}

	fun onItemReselected(@IdRes itemId: Int) {
		if (itemId == R.id.nav_explore || itemId == R.id.nav_sources) {
			onExploreReselected?.invoke()
		}
		onNavigationItemReselected()
	}

	fun addOnFragmentChangedListener(listener: OnFragmentChangedListener) {
		listeners.add(listener)
	}

	fun removeOnFragmentChangedListener(listener: OnFragmentChangedListener) {
		listeners.remove(listener)
	}

	fun setCounter(item: NavItem, counter: Int) {
		if (counter <= 0) {
			badges.remove(item.id)
		} else {
			badges[item.id] = counter
		}
		rebuildItems()
	}

	fun syncSelectedItem() {
		primaryFragment?.let { f ->
			val itemId = getItemId(f)
			if (itemId != 0 && _selectedItemId.value != itemId) {
				_selectedItemId.value = itemId
			}
		}
	}

	private fun rebuildItems() {
		val list = settings.mainNavItems
			.take(MAX_ITEM_COUNT)
			.filter { it.id !in hiddenIds }
			.map { item ->
				FloatingNavBarItem(
					id = item.id,
					titleRes = item.title,
					icon = item.icon,
					badgeCount = badges[item.id] ?: 0,
				)
			}
		_navItems.value = list
		if (list.isNotEmpty() && list.none { it.id == _selectedItemId.value }) {
			onItemSelected(list.first().id)
		}
	}

	private fun setItemVisibility(@IdRes id: Int, isVisible: Boolean) {
		val changed = if (isVisible) hiddenIds.remove(id) else hiddenIds.add(id)
		if (changed) {
			rebuildItems()
		}
	}

	private fun selectFragmentForItem(@IdRes itemId: Int): Boolean {
		val fragmentClass = when (itemId) {
			R.id.nav_history -> HistoryListFragment::class.java
			R.id.nav_favorites -> FavouritesContainerFragment::class.java
			R.id.nav_explore -> DiscoverFragment::class.java
			R.id.nav_sources -> ExploreFragment::class.java
			R.id.nav_feed -> FeedFragment::class.java
			R.id.nav_local -> LocalListFragment::class.java
			R.id.nav_suggestions -> SuggestionsFragment::class.java
			R.id.nav_bookmarks -> AllBookmarksFragment::class.java
			R.id.nav_updated -> UpdatesFragment::class.java
			else -> return false
		}
		if (!setPrimaryFragment(fragmentClass, targetItemId = itemId)) {
			onNavigationItemReselected()
		}
		return true
	}

	private fun getItemId(fragment: Fragment) = when (fragment) {
		is HistoryListFragment -> R.id.nav_history
		is FavouritesContainerFragment -> R.id.nav_favorites
		is DiscoverFragment -> R.id.nav_explore
		is ExploreFragment -> R.id.nav_sources
		is FeedFragment -> R.id.nav_feed
		is LocalListFragment -> R.id.nav_local
		is SuggestionsFragment -> R.id.nav_suggestions
		is AllBookmarksFragment -> R.id.nav_bookmarks
		is UpdatesFragment -> R.id.nav_updated
		else -> 0
	}

	private fun setPrimaryFragment(
		fragmentClass: Class<out Fragment>,
		targetItemId: Int = 0,
	): Boolean {
		if (fragmentManager.isStateSaved) {
			return false
		}
		val current = primaryFragment
		if (fragmentClass.isInstance(current)) {
			return false
		}
		val transition = resolveTabTransition(current, targetItemId)
		val transaction = fragmentManager.beginTransaction().setReorderingAllowed(true)
		if (transition != TabTransition.NONE) {
			transaction.setCustomAnimations(transition.enterAnimator, transition.exitAnimator)
		}
		if (current != null) {
			transaction.hide(current)
			transaction.setMaxLifecycle(current, Lifecycle.State.STARTED)
		}
		val tag = fragmentClass.name
		val existing = fragmentManager.findFragmentByTag(tag)
		val shownFragment: Fragment
		if (existing != null) {
			shownFragment = existing
			existing.view?.run {
				alpha = 1f
				translationX = 0f
				translationY = 0f
				scaleX = 1f
				scaleY = 1f
			}
			transaction.show(existing)
		} else {
			shownFragment = instantiateFragment(fragmentClass).apply {
				arguments = buildBundle(1) {
					putBoolean(AppRouter.KEY_IS_BOTTOMTAB, true)
				}
			}
			transaction.add(R.id.container, shownFragment, tag)
		}
		if (shownFragment is FavouritesContainerFragment && transition != TabTransition.NONE) {
			shownFragment.isTabsAttachDeferred = true
		}
		transaction.setMaxLifecycle(shownFragment, Lifecycle.State.RESUMED)
		transaction.runOnCommit {
			val shown = primaryFragment ?: shownFragment
			shown.resetContentToTop()
			onFragmentChanged(shown, fromUser = true, transition)
		}
		transaction.commit()
		return true
	}

	private fun resolveTabTransition(current: Fragment?, @IdRes targetItemId: Int): TabTransition {
		if (current == null || !context.isAnimationsEnabled) {
			return TabTransition.NONE
		}
		val visibleItems = _navItems.value.map { it.id }
		val isForward = visibleItems.indexOf(targetItemId) >= visibleItems.indexOf(getItemId(current))
		val isRtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
		return when {
			isRailProvider() -> if (isForward) TabTransition.UP else TabTransition.DOWN
			isForward != isRtl -> TabTransition.LEFT
			else -> TabTransition.RIGHT
		}
	}

	private fun Fragment.resetContentToTop() {
		val recyclerView = (this as? RecyclerViewOwner)?.recyclerView ?: run {
			(view as? NestedScrollView)?.scrollTo(0, 0)
			return
		}
		when (val lm = recyclerView.layoutManager) {
			is LinearLayoutManager -> lm.scrollToPositionWithOffset(0, 0)
			else -> recyclerView.scrollToPosition(0)
		}
	}

	private fun normalizeFragmentLifecycles(active: Fragment) {
		if (fragmentManager.isStateSaved) {
			return
		}
		val transaction = fragmentManager.beginTransaction().setReorderingAllowed(true)
		var hasChanges = false
		for (f in fragmentManager.fragments) {
			if (getItemId(f) == 0) {
				continue
			}
			transaction.setMaxLifecycle(
				f,
				if (f === active) Lifecycle.State.RESUMED else Lifecycle.State.STARTED,
			)
			hasChanges = true
		}
		if (hasChanges) {
			transaction.commitNow()
		}
	}

	private fun onNavigationItemReselected() {
		val fragment = primaryFragment
		val recyclerView = (fragment as? RecyclerViewOwner)?.recyclerView ?: run {
			(fragment?.view as? NestedScrollView)?.smoothScrollTo(0, 0)
			return
		}
		recyclerView.smoothScrollToTop()
	}

	private fun onFragmentChanged(
		fragment: Fragment,
		fromUser: Boolean,
		transition: TabTransition = TabTransition.NONE,
	) {
		val firstId = _navItems.value.firstOrNull()?.id
		isEnabled = getItemId(fragment) != firstId
		listeners.forEach { it.onFragmentChanged(fragment, fromUser, transition) }
	}

	private fun instantiateFragment(fragmentClass: Class<out Fragment>): Fragment {
		return fragmentManager.fragmentFactory.instantiate(context.classLoader, fragmentClass.name)
	}

	private fun observeSettings(lifecycleOwner: LifecycleOwner) {
		setItemVisibility(R.id.nav_suggestions, settings.isSuggestionsEnabled)
		setItemVisibility(R.id.nav_feed, settings.isTrackerEnabled)
		_showLabels.value = settings.isNavLabelsVisible
		settings.observe(
			AppSettings.KEY_TRACKER_ENABLED,
			AppSettings.KEY_SUGGESTIONS,
			AppSettings.KEY_NAV_LABELS,
			AppSettings.KEY_NAV_MAIN,
		)
			.onEach {
				setItemVisibility(R.id.nav_suggestions, settings.isSuggestionsEnabled)
				setItemVisibility(R.id.nav_feed, settings.isTrackerEnabled)
				_showLabels.value = settings.isNavLabelsVisible
				rebuildItems()
			}.launchIn(lifecycleOwner.lifecycleScope)
	}

	enum class TabTransition(
		@AnimatorRes val enterAnimator: Int,
		@AnimatorRes val exitAnimator: Int,
		val slideX: Int,
		val slideY: Int,
	) {
		NONE(0, 0, 0, 0),
		LEFT(R.animator.nav_tab_enter_from_right, R.animator.nav_tab_exit_to_left, -1, 0),
		RIGHT(R.animator.nav_tab_enter_from_left, R.animator.nav_tab_exit_to_right, 1, 0),
		UP(R.animator.nav_tab_enter_from_bottom, R.animator.nav_tab_exit_to_top, 0, -1),
		DOWN(R.animator.nav_tab_enter_from_top, R.animator.nav_tab_exit_to_bottom, 0, 1),
	}

	fun interface OnFragmentChangedListener {

		fun onFragmentChanged(fragment: Fragment, fromUser: Boolean, transition: TabTransition)
	}

	companion object {

		const val MAX_ITEM_COUNT = 6

		const val COMFORTABLE_ITEM_COUNT = 4
	}
}
