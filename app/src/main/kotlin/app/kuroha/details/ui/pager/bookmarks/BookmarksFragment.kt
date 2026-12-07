package app.kuroha.details.ui.pager.bookmarks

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import app.kuroha.R
import app.kuroha.bookmarks.domain.Bookmark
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
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.reader.ui.PageSaveHelper
import app.kuroha.reader.ui.ReaderNavigationCallback
import javax.inject.Inject

@AndroidEntryPoint
class BookmarksFragment : Fragment() {

	private val activityViewModel by ChaptersPagesViewModel.ActivityVMLazy(this)
	private val viewModel by viewModels<BookmarksViewModel>()

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var pageSaveHelperFactory: PageSaveHelper.Factory

	private lateinit var pageSaveHelper: PageSaveHelper

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		pageSaveHelper = pageSaveHelperFactory.create(this)
		activityViewModel.mangaDetails.observe(this, viewModel)
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.onError.observeEvent(viewLifecycleOwner) { e ->
			Toast.makeText(requireContext(), e.getDisplayMessage(resources), Toast.LENGTH_SHORT).show()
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
					BookmarksGridScreen(
						viewModel = viewModel,
						onOpenBookmark = ::openBookmark,
						onRemove = { ids -> viewModel.removeBookmarks(ids) },
						onSave = { ids -> viewModel.savePages(pageSaveHelper, ids) },
					)
				}
			}
		}
	}

	private fun openBookmark(item: Bookmark) {
		val listener = findParentCallback(ReaderNavigationCallback::class.java)
		if (listener != null && listener.onBookmarkSelected(item)) {
			dismissParentDialog()
		} else {
			val intent = ReaderIntent.Builder(requireContext())
				.manga(activityViewModel.getMangaOrNull() ?: return)
				.bookmark(item)
				.incognito()
				.build()
			router.openReader(intent)
		}
	}
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookmarksGridScreen(
	viewModel: BookmarksViewModel,
	onOpenBookmark: (Bookmark) -> Unit,
	onRemove: (Set<Long>) -> Unit,
	onSave: (Set<Long>) -> Unit,
) {
	val context = LocalContext.current
	val content by viewModel.content.collectAsState()
	var selectedIds by remember { mutableStateOf(emptySet<Long>()) }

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
						onSave(selectedIds)
						selectedIds = emptySet()
					}) {
						Icon(painterResource(R.drawable.ic_save), contentDescription = stringResource(R.string.save))
					}
					IconButton(onClick = {
						onRemove(selectedIds)
						selectedIds = emptySet()
					}) {
						Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.remove))
					}
				}
			}
		}

		val empty = content.singleOrNull() as? EmptyState
		val loading = content.singleOrNull() is LoadingState
		when {
			loading -> {
				Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
					CircularProgressIndicator()
				}
			}

			empty != null -> {
				Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
					Column(horizontalAlignment = Alignment.CenterHorizontally) {
						if (empty.icon != 0) {
							Icon(
								painter = painterResource(empty.icon),
								contentDescription = null,
								tint = MaterialTheme.colorScheme.onSurfaceVariant,
								modifier = Modifier.size(48.dp),
							)
							Spacer(modifier = Modifier.height(12.dp))
						}
						Text(
							text = stringResource(empty.textPrimary),
							style = MaterialTheme.typography.titleMedium,
							textAlign = TextAlign.Center,
						)
						if (empty.textSecondary != 0) {
							Spacer(modifier = Modifier.height(4.dp))
							Text(
								text = stringResource(empty.textSecondary),
								style = MaterialTheme.typography.bodyMedium,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								textAlign = TextAlign.Center,
							)
						}
					}
				}
			}

			else -> {
				LazyVerticalGrid(
					columns = GridCells.Adaptive(minSize = 112.dp),
					contentPadding = PaddingValues(12.dp),
					horizontalArrangement = Arrangement.spacedBy(8.dp),
					verticalArrangement = Arrangement.spacedBy(8.dp),
					modifier = Modifier.fillMaxSize(),
				) {
					items(
						items = content,
						key = { item ->
							when (item) {
								is Bookmark -> "bm_${item.pageId}_${item.chapterId}_${item.page}"
								is ListHeader -> "hdr_${item.hashCode()}"
								else -> item.hashCode()
							}
						},
						span = { item ->
							if (item is Bookmark) GridItemSpan(1) else GridItemSpan(maxLineSpan)
						},
					) { item ->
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

							is Bookmark -> {
								val isSelected = item.pageId in selectedIds
								Surface(
									shape = RoundedCornerShape(12.dp),
									border = if (isSelected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
									modifier = Modifier
										.fillMaxWidth()
										.aspectRatio(2f / 3f)
										.combinedClickable(
											onClick = {
												if (selectedIds.isNotEmpty()) {
													selectedIds = if (isSelected) selectedIds - item.pageId else selectedIds + item.pageId
												} else {
													onOpenBookmark(item)
												}
											},
											onLongClick = {
												selectedIds = if (isSelected) selectedIds - item.pageId else selectedIds + item.pageId
											},
										),
								) {
									Box(modifier = Modifier.fillMaxSize()) {
										AsyncImage(
											model = ImageRequest.Builder(context)
												.data(item.imageUrl)
												.mangaSourceExtra(item.manga.source)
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
												text = (item.page + 1).toString(),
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
}
