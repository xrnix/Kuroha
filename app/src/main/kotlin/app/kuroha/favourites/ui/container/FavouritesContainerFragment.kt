package app.kuroha.favourites.ui.container

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.viewpager2.widget.ViewPager2
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.ui.util.ReversibleActionObserver
import app.kuroha.core.util.ext.addMenuProvider
import app.kuroha.core.util.ext.findCurrentPagerFragment
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.favourites.ui.list.FavouritesFilterSortSheet
import app.kuroha.favourites.ui.list.FavouritesListFragment
import app.kuroha.favourites.ui.list.LibraryGenreFilterSheet
import app.kuroha.main.ui.MainNavigationDelegate.TabTransition
import app.kuroha.settings.compose.KurohaTheme

@AndroidEntryPoint
class FavouritesContainerFragment : Fragment() {

	private val viewModel: FavouritesContainerViewModel by viewModels()

	var isTabsAttachDeferred = false
	private var pagerView: ViewPager2? = null

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		val pagerAdapter = FavouritesContainerAdapter(this)
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					FavouritesContainerScreen(
						viewModel = viewModel,
						pagerAdapter = pagerAdapter,
						onPagerReady = { pagerView = it },
						onManageClick = { router.openFavoriteCategories() },
					)
				}
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		addMenuProvider(FavouritesContainerMenuProvider(router, this))
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(view))
	}

	override fun onDestroyView() {
		pagerView = null
		super.onDestroyView()
	}

	fun showGenreFilterSheet() {
		val tag = LibraryGenreFilterSheet.TAG
		if (childFragmentManager.findFragmentByTag(tag) == null) {
			val categoryId = (findCurrentFragment() as? FavouritesListFragment)?.categoryId
				?: FavouritesListFragment.NO_ID
			LibraryGenreFilterSheet.newInstance(categoryId)
				.show(childFragmentManager, tag)
		}
	}

	fun showFilterSortSheet(initialTab: Int = FavouritesFilterSortSheet.TAB_DISPLAY) {
		when (val current = findCurrentFragment()) {
			is FavouritesListFragment -> current.showFilterSortSheet(initialTab)
			else -> {
				val tag = "FavouritesFilterSortSheet"
				if (childFragmentManager.findFragmentByTag(tag) == null) {
					FavouritesFilterSortSheet.newInstance(initialTab)
						.show(childFragmentManager, tag)
				}
			}
		}
	}

	fun showTabsInAppBar(transition: TabTransition) = Unit

	fun hideTabsFromAppBar(transition: TabTransition) = Unit

	private fun findCurrentFragment(): Fragment? {
		return childFragmentManager.findCurrentPagerFragment(pagerView ?: return null)
	}
}

@Composable
private fun FavouritesContainerScreen(
	viewModel: FavouritesContainerViewModel,
	pagerAdapter: FavouritesContainerAdapter,
	onPagerReady: (ViewPager2) -> Unit,
	onManageClick: () -> Unit,
) {
	val categories by viewModel.categories.collectAsState()
	val isEmpty by viewModel.isEmpty.collectAsState()
	var selectedTab by remember { mutableIntStateOf(0) }
	var pagerRef: ViewPager2? by remember { mutableStateOf(null) }

	LaunchedEffect(categories) {
		pagerAdapter.emit(categories)
		if (selectedTab >= categories.size && categories.isNotEmpty()) {
			selectedTab = 0
		}
	}

	Box(modifier = Modifier.fillMaxSize()) {
		Column(modifier = Modifier.fillMaxSize()) {
			if (categories.size > 1) {
				val safeTab = selectedTab.coerceIn(0, categories.lastIndex)
				PrimaryScrollableTabRow(
					selectedTabIndex = safeTab,
					edgePadding = 12.dp,
					containerColor = Color.Transparent,
					divider = {},
					modifier = Modifier.fillMaxWidth(),
				) {
					categories.forEachIndexed { index, cat ->
						Tab(
							selected = index == safeTab,
							onClick = {
								selectedTab = index
								pagerRef?.setCurrentItem(index, true)
							},
							text = {
								val label = when (cat.id) {
									FavouritesContainerViewModel.ID_LOCAL -> stringResource(R.string.on_device)
									FavouritesContainerViewModel.ID_BOOKMARKS -> stringResource(R.string.bookmarks)
									FavouritesContainerViewModel.ID_TRACKING -> stringResource(R.string.tracking)
									else -> cat.title.orEmpty().ifEmpty { stringResource(R.string.all_favourites) }
								}
								Text(
									text = label,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
								)
							},
						)
					}
				}
			}

			AndroidView(
				factory = { ctx ->
					ViewPager2(ctx).apply {
						id = R.id.pager
						layoutParams = ViewGroup.LayoutParams(
							ViewGroup.LayoutParams.MATCH_PARENT,
							ViewGroup.LayoutParams.MATCH_PARENT,
						)
						offscreenPageLimit = 1
						adapter = pagerAdapter
						registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
							override fun onPageSelected(position: Int) {
								selectedTab = position
							}
						})
						pagerRef = this
						onPagerReady(this)
					}
				},
				modifier = Modifier
					.fillMaxWidth()
					.weight(1f),
			)
		}

		if (isEmpty && categories.isEmpty()) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.padding(32.dp),
				contentAlignment = Alignment.Center,
			) {
				Column(
					horizontalAlignment = Alignment.CenterHorizontally,
					verticalArrangement = Arrangement.Center,
				) {
					Icon(
						painter = painterResource(R.drawable.ic_empty_favourites),
						contentDescription = null,
						tint = MaterialTheme.colorScheme.onSurfaceVariant,
						modifier = Modifier.size(56.dp),
					)
					Spacer(modifier = Modifier.height(14.dp))
					Text(
						text = stringResource(R.string.text_empty_holder_primary),
						style = MaterialTheme.typography.titleMedium,
						textAlign = TextAlign.Center,
					)
					Spacer(modifier = Modifier.height(6.dp))
					Text(
						text = stringResource(R.string.empty_favourite_categories),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						textAlign = TextAlign.Center,
					)
					Spacer(modifier = Modifier.height(16.dp))
					Button(onClick = onManageClick, shape = RoundedCornerShape(50)) {
						Text(text = stringResource(R.string.manage))
					}
				}
			}
		}
	}
}
