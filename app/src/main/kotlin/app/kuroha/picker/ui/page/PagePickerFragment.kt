package app.kuroha.picker.ui.page

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.prefs.AppSettings
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.details.ui.pager.pages.PageThumbnail
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.picker.ui.PageImagePickActivity
import org.koitharu.kotatsu.parsers.util.ifNullOrEmpty
import javax.inject.Inject

@AndroidEntryPoint
class PagePickerFragment : Fragment() {

	@Inject
	lateinit var settings: AppSettings

	private val viewModel by viewModels<PagePickerViewModel>()

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.onError.observeEvent(viewLifecycleOwner) { e ->
			Toast.makeText(requireContext(), e.getDisplayMessage(resources), Toast.LENGTH_SHORT).show()
		}
		viewModel.manga.observe(viewLifecycleOwner, Lifecycle.State.RESUMED) {
			activity?.title = it?.toManga()?.title.ifNullOrEmpty { getString(R.string.pick_manga_page) }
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
					PagePickerScreen(
						viewModel = viewModel,
						onPickPage = { item ->
							val manga = viewModel.manga.value?.toManga() ?: return@PagePickerScreen
							(activity as? PageImagePickActivity)?.onPagePicked(manga, item.page)
						},
					)
				}
			}
		}
	}
}

@Composable
private fun PagePickerScreen(
	viewModel: PagePickerViewModel,
	onPickPage: (PageThumbnail) -> Unit,
) {
	val context = LocalContext.current
	val thumbnails by viewModel.thumbnails.collectAsState()
	val isNoChapters by viewModel.isNoChapters.collectAsState(initial = false)
	val isLoading by viewModel.isLoading.collectAsState()
	val isLoadingDown by viewModel.isLoadingDown.collectAsState()

	Column(
		modifier = Modifier
			.fillMaxSize()
			.navigationBarsPadding(),
	) {
		Box(
			modifier = Modifier
				.fillMaxWidth()
				.weight(1f),
		) {
			when {
				isNoChapters -> {
					Text(
						text = stringResource(R.string.no_chapters_in_manga),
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
									Surface(
										shape = RoundedCornerShape(12.dp),
										modifier = Modifier
											.fillMaxWidth()
											.aspectRatio(2f / 3f)
											.clickable { onPickPage(item) },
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
