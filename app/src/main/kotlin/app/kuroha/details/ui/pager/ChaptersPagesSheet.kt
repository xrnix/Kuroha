package app.kuroha.details.ui.pager

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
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
					isSheetDialog = dialog != null,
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

private data class SheetIconTab(
	val iconRes: Int,
	val descRes: Int,
)

@Composable
private fun ChaptersPagesContent(
	viewModel: ChaptersPagesViewModel,
	adapter: ChaptersPagesAdapter,
	initialTab: Int,
	isSheetDialog: Boolean,
	onPageChanged: (Int) -> Unit,
) {
	val cs = MaterialTheme.colorScheme
	val isReversed by viewModel.isChaptersReversed.collectAsState()
	val isGrid by viewModel.isChaptersInGridView.collectAsState()

	var selectedTab by remember { mutableIntStateOf(initialTab) }
	var pagerRef by remember { mutableStateOf<ViewPager2?>(null) }
	var searchOpen by remember { mutableStateOf(false) }
	var query by remember { mutableStateOf("") }

	val tabs = remember(adapter.isPagesTabEnabled) {
		buildList {
			add(SheetIconTab(R.drawable.ic_list, R.string.chapters))
			if (adapter.isPagesTabEnabled) {
				add(SheetIconTab(R.drawable.ic_grid, R.string.pages))
			}
			add(SheetIconTab(R.drawable.ic_bookmark, R.string.bookmarks))
		}
	}

	Column(
		modifier = Modifier
			.fillMaxWidth()
			.then(if (isSheetDialog) Modifier.fillMaxHeight(0.88f) else Modifier.fillMaxHeight())
			.navigationBarsPadding(),
	) {
		if (isSheetDialog) {
			Box(
				modifier = Modifier
					.fillMaxWidth()
					.padding(top = 10.dp, bottom = 4.dp),
				contentAlignment = Alignment.Center,
			) {
				Box(
					modifier = Modifier
						.width(36.dp)
						.height(4.dp)
						.clip(RoundedCornerShape(50))
						.background(cs.onSurfaceVariant.copy(alpha = 0.4f)),
				)
			}
		}

		// Original sheet_chapters_pages toolbar: compact icon-pill tabs on the left, chapter actions on the right
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = 12.dp, vertical = 6.dp),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (tabs.size > 1) {
				Row(
					horizontalArrangement = Arrangement.spacedBy(4.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					tabs.forEachIndexed { idx, tab ->
						val isSelected = idx == selectedTab
						Surface(
							shape = RoundedCornerShape(50),
							color = if (isSelected) cs.surfaceContainerHigh else Color.Transparent,
							modifier = Modifier
								.width(56.dp)
								.height(40.dp)
								.clip(RoundedCornerShape(50))
								.clickable {
									selectedTab = idx
									pagerRef?.setCurrentItem(idx, true)
								},
						) {
							Box(contentAlignment = Alignment.Center) {
								Icon(
									painter = painterResource(tab.iconRes),
									contentDescription = stringResource(tab.descRes),
									tint = if (isSelected) cs.onSurface else cs.onSurfaceVariant,
									modifier = Modifier.size(22.dp),
								)
							}
						}
					}
				}
			}

			Spacer(modifier = Modifier.weight(1f))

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
						tint = cs.onSurface,
					)
				}
				IconButton(onClick = { viewModel.setChaptersReversed(!isReversed) }) {
					Icon(
						painter = painterResource(R.drawable.ic_arrow_up),
						contentDescription = null,
						tint = cs.onSurface,
						modifier = Modifier.rotate(if (isReversed) 0f else 180f),
					)
				}
				IconButton(onClick = { viewModel.setChaptersInGridView(!isGrid) }) {
					Icon(
						painter = painterResource(if (isGrid) R.drawable.ic_list else R.drawable.ic_grid),
						contentDescription = null,
						tint = cs.onSurface,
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
				.weight(1f),
		)
	}
}
