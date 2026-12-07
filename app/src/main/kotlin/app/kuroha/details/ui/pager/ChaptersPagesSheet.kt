package app.kuroha.details.ui.pager

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.viewpager2.widget.ViewPager2
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.exceptions.resolve.SnackbarErrorObserver
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.ui.sheet.ComposeSheetBinding
import app.kuroha.core.ui.util.ReversibleActionObserver
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.download.ui.worker.DownloadStartedObserver
import app.kuroha.settings.compose.KurohaTheme
import javax.inject.Inject

@AndroidEntryPoint
class ChaptersPagesSheet : BaseAdaptiveSheet<ComposeSheetBinding>() {

	@Inject
	lateinit var settings: AppSettings

	private val viewModel by ChaptersPagesViewModel.ActivityVMLazy(this)

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): ComposeSheetBinding {
		return ComposeSheetBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: ComposeSheetBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		disableFitToContents()

		val args = arguments ?: Bundle.EMPTY
		val adapter = ChaptersPagesAdapter(this, settings.isPagesTabEnabled)
		var defaultTab = args.getInt(AppRouter.KEY_TAB, settings.defaultDetailsTab)
		if (!adapter.isPagesTabEnabled) {
			defaultTab = (defaultTab - 1).coerceAtLeast(TAB_CHAPTERS)
		}

		if (dialog != null) {
			viewModel.onError.observeEvent(viewLifecycleOwner, SnackbarErrorObserver(binding.composeView, this))
			viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(binding.composeView))
			viewModel.onDownloadStarted.observeEvent(viewLifecycleOwner, DownloadStartedObserver(binding.composeView))
		}

		binding.composeView.setContent {
			KurohaTheme {
				ChaptersPagesContent(
					viewModel = viewModel,
					adapter = adapter,
					initialTab = defaultTab.coerceIn(0, (adapter.itemCount - 1).coerceAtLeast(0)),
					onPageChanged = { pos -> settings.lastDetailsTab = pos },
				)
			}
		}
	}

	companion object {
		const val TAB_CHAPTERS = 0
		const val TAB_PAGES = 1
		const val TAB_BOOKMARKS = 2
	}
}

@Composable
private fun ChaptersPagesContent(
	viewModel: ChaptersPagesViewModel,
	adapter: ChaptersPagesAdapter,
	initialTab: Int,
	onPageChanged: (Int) -> Unit,
) {
	val isReversed by viewModel.isChaptersReversed.collectAsState()
	val isGrid by viewModel.isChaptersInGridView.collectAsState()
	val isDownloadedOnly by viewModel.isDownloadedOnly.collectAsState()
	val newChaptersCount by viewModel.newChaptersCount.collectAsState()

	var selectedTab by remember { mutableIntStateOf(initialTab) }
	var pagerRef by remember { mutableStateOf<ViewPager2?>(null) }
	var searchOpen by remember { mutableStateOf(false) }
	var query by remember { mutableStateOf("") }

	val tabTitles = remember(adapter.isPagesTabEnabled, newChaptersCount) {
		buildList {
			val chLabel = if (newChaptersCount > 0) "Chapters ($newChaptersCount)" else null
			add(chLabel to R.string.chapters)
			if (adapter.isPagesTabEnabled) add(null to R.string.pages)
			add(null to R.string.bookmarks)
		}
	}

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.navigationBarsPadding(),
	) {
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 8.dp, vertical = 4.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (tabTitles.size > 1) {
				PrimaryTabRow(
					selectedTabIndex = selectedTab.coerceIn(0, tabTitles.lastIndex),
					modifier = Modifier.weight(1f),
				) {
					tabTitles.forEachIndexed { idx, (customLabel, resId) ->
						Tab(
							selected = idx == selectedTab,
							onClick = {
								selectedTab = idx
								pagerRef?.setCurrentItem(idx, true)
							},
							text = { Text(text = customLabel ?: stringResource(resId)) },
						)
					}
				}
			}
			if (selectedTab == 0) {
				IconButton(onClick = {
					searchOpen = !searchOpen
					if (!searchOpen) {
						query = ""
						viewModel.performChapterSearch(null)
					}
				}) {
					Icon(
						painter = painterResource(if (searchOpen) R.drawable.ic_close else R.drawable.ic_search),
						contentDescription = stringResource(R.string.search),
					)
				}
				IconButton(onClick = { viewModel.setChaptersReversed(!isReversed) }) {
					Icon(
						painter = painterResource(R.drawable.ic_sort_desc),
						contentDescription = null,
					)
				}
				IconButton(onClick = { viewModel.setChaptersInGridView(!isGrid) }) {
					Icon(
						painter = painterResource(if (isGrid) R.drawable.ic_list else R.drawable.ic_grid),
						contentDescription = null,
					)
				}
			}
		}

		if (searchOpen && selectedTab == 0) {
			OutlinedTextField(
				value = query,
				onValueChange = {
					query = it
					viewModel.performChapterSearch(it.trim().ifEmpty { null })
				},
				placeholder = { Text(stringResource(R.string.search)) },
				singleLine = true,
				shape = RoundedCornerShape(50),
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 6.dp),
			)
		}

		AndroidView(
			factory = { ctx ->
				ViewPager2(ctx).apply {
					id = R.id.pager
					layoutParams = ViewGroup.LayoutParams(
						ViewGroup.LayoutParams.MATCH_PARENT,
						ViewGroup.LayoutParams.MATCH_PARENT,
					)
					offscreenPageLimit = adapter.itemCount
					this.adapter = adapter
					setCurrentItem(initialTab, false)
					registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
						override fun onPageSelected(position: Int) {
							selectedTab = position
							onPageChanged(position)
						}
					})
					pagerRef = this
				}
			},
			modifier = Modifier
				.fillMaxWidth()
				.heightIn(min = 340.dp, max = 560.dp),
		)
	}
}
