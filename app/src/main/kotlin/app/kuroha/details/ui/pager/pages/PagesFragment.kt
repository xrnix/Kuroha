package app.kuroha.details.ui.pager.pages

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import app.kuroha.R
import app.kuroha.core.nav.ReaderIntent
import app.kuroha.core.nav.dismissParentDialog
import app.kuroha.core.nav.router
import app.kuroha.core.prefs.AppSettings
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.core.util.ext.findParentCallback
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.details.ui.pager.ChaptersPagesViewModel
import app.kuroha.details.ui.pager.EmptyMangaReason
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.reader.ui.PageSaveHelper
import app.kuroha.reader.ui.ReaderNavigationCallback
import app.kuroha.reader.ui.ReaderState
import app.kuroha.reader.ui.pager.ReaderPage
import javax.inject.Inject

@AndroidEntryPoint
class PagesFragment : Fragment() {

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var pageSaveHelperFactory: PageSaveHelper.Factory

	private val parentViewModel by ChaptersPagesViewModel.ActivityVMLazy(this)
	private val viewModel by viewModels<PagesViewModel>()
	private lateinit var pageSaveHelper: PageSaveHelper

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		pageSaveHelper = pageSaveHelperFactory.create(this)
		combine(
			parentViewModel.mangaDetails,
			parentViewModel.readingState,
			parentViewModel.selectedBranch,
		) { details, readingState, branch ->
			if (details != null && (details.isLoaded || details.chapters.isNotEmpty())) {
				PagesViewModel.State(details.filterChapters(branch), readingState, branch)
			} else {
				null
			}
		}.flowOn(Dispatchers.Default)
			.observe(this, viewModel::updateState)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.onError.observeEvent(viewLifecycleOwner) { e ->
			Toast.makeText(requireContext(), e.getDisplayMessage(resources), Toast.LENGTH_SHORT).show()
		}
		viewModel.onPageSaved.observeEvent(viewLifecycleOwner) {
			Toast.makeText(requireContext(), R.string.page_saved, Toast.LENGTH_SHORT).show()
		}
	}

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					PagesGridScreen(
						viewModel = viewModel,
						parentViewModel = parentViewModel,
						onOpenPage = ::openPage,
						onSavePages = { pages -> viewModel.savePages(pageSaveHelper, pages) },
					)
				}
			}
		}
	}

	private fun openPage(item: PageThumbnail) {
		val listener = findParentCallback(ReaderNavigationCallback::class.java)
		if (listener != null && listener.onPageSelected(item.page)) {
			dismissParentDialog()
		} else {
			router.openReader(
				ReaderIntent.Builder(requireContext())
					.manga(parentViewModel.getMangaOrNull() ?: return)
					.state(ReaderState(item.page.chapterId, item.page.index, 0))
					.build(),
			)
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PagesGridScreen(
	viewModel: PagesViewModel,
	parentViewModel: ChaptersPagesViewModel,
	onOpenPage: (PageThumbnail) -> Unit,
	onSavePages: (Set<ReaderPage>) -> Unit,
) {
	val context = LocalContext.current
	val thumbnails by viewModel.thumbnails.collectAsState()
	val isLoading by viewModel.isLoading.collectAsState()
	val isLoadingUp by viewModel.isLoadingUp.collectAsState()
	val isLoadingDown by viewModel.isLoadingDown.collectAsState()
	val emptyReason by parentViewModel.emptyReason.collectAsState()

	var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
	var scrolledToCurrent by remember { mutableStateOf(false) }
	val gridState = rememberLazyGridState()

	LaunchedEffect(thumbnails) {
		if (!scrolledToCurrent && thumbnails.isNotEmpty()) {
			val idx = thumbnails.indexOfFirst { it is PageThumbnail && it.isCurrent }
			if (idx > 0) {
				gridState.scrollToItem(idx)
			}
			scrolledToCurrent = true
		}
	}

	Column(
		modifier = Modifier
			.fillMaxSize()
			.navigationBarsPadding(),
	) {
		if (selectedIds.isNotEmpty()) {
			Surface(
				color = MaterialTheme.colorScheme.secondaryContainer,
				modifier = Modifier.fillMaxWidth(),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					IconButton(onClick = { selectedIds = emptySet() }) {
						Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.close))
					}
					Text(
						text = selectedIds.size.toString(),
						style = MaterialTheme.typography.titleMedium,
						modifier = Modifier.weight(1f),
					)
					IconButton(onClick = {
						val pages = thumbnails.mapNotNull { (it as? PageThumbnail)?.page }
							.filterTo(HashSet()) { it.id in selectedIds }
						onSavePages(pages)
						selectedIds = emptySet()
					}) {
						Icon(painterResource(R.drawable.ic_save), contentDescription = stringResource(R.string.save))
					}
				}
			}
		}

		if (isLoadingUp) {
			LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
		}

		Box(
			modifier = Modifier
				.fillMaxWidth()
				.weight(1f),
		) {
			val reason: EmptyMangaReason? = emptyReason
			when {
				reason != null -> {
					Text(
						text = stringResource(reason.msgResId),
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant,
						textAlign = TextAlign.Center,
						modifier = Modifier
							.align(Alignment.Center)
							.padding(24.dp),
					)
				}

				isLoading && thumbnails.isEmpty() -> {
					CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
				}

				else -> {
					LazyVerticalGrid(
						state = gridState,
						columns = GridCells.Adaptive(minSize = 104.dp),
						contentPadding = PaddingValues(12.dp),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
						verticalArrangement = Arrangement.spacedBy(8.dp),
						modifier = Modifier.fillMaxSize(),
					) {
						itemsIndexed(
							items = thumbnails,
							key = { idx, item ->
								when (item) {
									is PageThumbnail -> "pg_${item.page.chapterId}_${item.page.id}_${item.page.index}"
									is ListHeader -> "hdr_${idx}_${item.hashCode()}"
									else -> "o_$idx"
								}
							},
							span = { _, item ->
								if (item is PageThumbnail) GridItemSpan(1) else GridItemSpan(maxLineSpan)
							},
						) { index, item ->
							if (index == 0) {
								LaunchedEffect(thumbnails.size) { viewModel.loadPrevChapter() }
							}
							if (index >= thumbnails.lastIndex - 3) {
								LaunchedEffect(thumbnails.size) { viewModel.loadNextChapter() }
							}
							when (item) {
								is ListHeader -> {
									Text(
										text = item.getText(context)?.toString().orEmpty(),
										style = MaterialTheme.typography.titleSmall,
										fontWeight = FontWeight.SemiBold,
										color = MaterialTheme.colorScheme.primary,
										modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
									)
								}

								is PageThumbnail -> {
									val isSelected = item.page.id in selectedIds
									Surface(
										shape = RoundedCornerShape(12.dp),
										border = when {
											isSelected -> BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
											item.isCurrent -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
											else -> null
										},
										modifier = Modifier
											.fillMaxWidth()
											.aspectRatio(2f / 3f)
											.combinedClickable(
												onClick = {
													if (selectedIds.isNotEmpty()) {
														selectedIds = if (isSelected) selectedIds - item.page.id else selectedIds + item.page.id
													} else {
														onOpenPage(item)
													}
												},
												onLongClick = {
													selectedIds = if (isSelected) selectedIds - item.page.id else selectedIds + item.page.id
												},
											),
									) {
										Box(modifier = Modifier.fillMaxSize()) {
											AsyncImage(
												model = ImageRequest.Builder(context)
													.data(item.page.toMangaPage())
													.mangaSourceExtra(item.page.source)
													.build(),
												contentDescription = null,
												contentScale = ContentScale.Crop,
												modifier = Modifier
													.fillMaxSize()
													.clip(RoundedCornerShape(12.dp)),
											)
											Surface(
												shape = RoundedCornerShape(topStart = 8.dp),
												color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
												modifier = Modifier.align(Alignment.BottomEnd),
											) {
												Text(
													text = item.number.toString(),
													style = MaterialTheme.typography.labelSmall,
													modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
												)
											}
										}
									}
								}
							}
						}
					}
				}
			}
		}

		if (isLoadingDown) {
			LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
		}
	}
}
