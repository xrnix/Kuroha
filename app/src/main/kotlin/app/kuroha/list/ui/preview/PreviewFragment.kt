package app.kuroha.list.ui.preview

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.filter.ui.FilterCoordinator
import app.kuroha.search.ui.MangaListActivity
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.util.ifNullOrEmpty

@AndroidEntryPoint
class PreviewFragment : Fragment() {

	companion object {
		fun newInstance(manga: org.koitharu.kotatsu.parsers.model.Manga) = PreviewFragment().apply {
			arguments = android.os.Bundle(1).apply {
				putParcelable(app.kuroha.core.nav.AppRouter.KEY_MANGA, app.kuroha.core.model.parcelable.ParcelableManga(manga))
			}
		}
	}


	private val viewModel: PreviewViewModel by viewModels()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					PreviewScreen(
						viewModel = viewModel,
						showClose = activity is MangaListActivity,
						onClose = ::closeSelf,
						onOpenDetails = { router.openDetails(viewModel.manga.value) },
						onRead = { router.openReader(viewModel.manga.value) },
						onAuthorClick = { author ->
							router.showAuthorDialog(author = author, source = viewModel.manga.value.source)
						},
						onCoverClick = { url ->
							router.openImage(
								url = url,
								source = viewModel.manga.value.source,
								anchor = this,
							)
						},
						onTagClick = { tag ->
							val filter = FilterCoordinator.find(this@PreviewFragment)
							if (filter == null) {
								router.openList(tag)
							} else {
								filter.toggleTag(tag, true)
								closeSelf()
							}
						},
					)
				}
			}
		}
	}

	private fun closeSelf() {
		(activity as? MangaListActivity)?.hidePreview()
	}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PreviewScreen(
	viewModel: PreviewViewModel,
	showClose: Boolean,
	onClose: () -> Unit,
	onOpenDetails: () -> Unit,
	onRead: () -> Unit,
	onAuthorClick: (String) -> Unit,
	onCoverClick: (String) -> Unit,
	onTagClick: (MangaTag) -> Unit,
) {
	val context = LocalContext.current
	val manga by viewModel.manga.collectAsState()
	val footer by viewModel.footer.collectAsState()
	val tagsChips by viewModel.tagsChips.collectAsState()
	val description by viewModel.description.collectAsState()

	Surface(
		color = MaterialTheme.colorScheme.surface,
		modifier = Modifier.fillMaxSize(),
	) {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(16.dp),
		) {
			Row(
				modifier = Modifier.fillMaxWidth(),
				verticalAlignment = Alignment.Top,
			) {
				val coverUrl = manga.largeCoverUrl.ifNullOrEmpty { manga.coverUrl }
				AsyncImage(
					model = ImageRequest.Builder(context)
						.data(coverUrl)
						.mangaSourceExtra(manga.source)
						.build(),
					contentDescription = null,
					contentScale = ContentScale.Crop,
					modifier = Modifier
						.width(100.dp)
						.aspectRatio(2f / 3f)
						.clip(RoundedCornerShape(14.dp))
						.clickable(enabled = coverUrl != null) {
							if (coverUrl != null) onCoverClick(coverUrl)
						},
				)
				Spacer(modifier = Modifier.width(14.dp))
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = manga.title,
						style = MaterialTheme.typography.titleMedium,
						fontWeight = FontWeight.SemiBold,
						maxLines = 3,
						overflow = TextOverflow.Ellipsis,
					)
					val altTitle = manga.altTitles.firstOrNull()
					if (!altTitle.isNullOrBlank()) {
						Spacer(modifier = Modifier.height(2.dp))
						Text(
							text = altTitle,
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = 2,
							overflow = TextOverflow.Ellipsis,
						)
					}
					val author = manga.authors.firstOrNull()
					if (!author.isNullOrBlank()) {
						Spacer(modifier = Modifier.height(4.dp))
						Text(
							text = author,
							style = MaterialTheme.typography.labelLarge,
							color = MaterialTheme.colorScheme.primary,
							modifier = Modifier.clickable { onAuthorClick(author) },
						)
					}
					if (manga.hasRating) {
						Spacer(modifier = Modifier.height(4.dp))
						Text(
							text = "★ ${(manga.rating * 50).toInt() / 10f} / 5",
							style = MaterialTheme.typography.labelMedium,
							color = MaterialTheme.colorScheme.secondary,
						)
					}
				}
				if (showClose) {
					IconButton(onClick = onClose) {
						Icon(
							painter = painterResource(R.drawable.ic_close),
							contentDescription = stringResource(R.string.close),
						)
					}
				}
			}

			Spacer(modifier = Modifier.height(12.dp))

			Column(
				modifier = Modifier
					.fillMaxWidth()
					.weight(1f)
					.verticalScroll(rememberScrollState()),
			) {
				if (tagsChips.isNotEmpty()) {
					FlowRow(
						horizontalArrangement = Arrangement.spacedBy(6.dp),
						verticalArrangement = Arrangement.spacedBy(4.dp),
						modifier = Modifier.fillMaxWidth(),
					) {
						tagsChips.forEach { chip ->
							val tag = chip.data as? MangaTag
							AssistChip(
								onClick = { if (tag != null) onTagClick(tag) },
								label = { Text(text = chip.title?.toString().orEmpty()) },
							)
						}
					}
					Spacer(modifier = Modifier.height(10.dp))
				}

				val descText = when {
					description == null -> stringResource(R.string.loading_)
					description!!.isBlank() -> stringResource(R.string.no_description)
					else -> description!!.toString()
				}
				Text(
					text = descText,
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
				)
			}

			Spacer(modifier = Modifier.height(12.dp))

			Row(
				modifier = Modifier.fillMaxWidth(),
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				OutlinedButton(
					onClick = onOpenDetails,
					shape = RoundedCornerShape(50),
					modifier = Modifier.weight(1f),
				) {
					Text(text = stringResource(R.string.details))
				}
				val readLabel = when {
					footer == null -> stringResource(R.string.loading_)
					footer!!.isIncognito -> stringResource(R.string.incognito)
					footer!!.isInProgress() -> stringResource(R.string._continue)
					else -> stringResource(R.string.read)
				}
				Button(
					onClick = onRead,
					enabled = footer != null,
					shape = RoundedCornerShape(50),
					modifier = Modifier.weight(1f),
				) {
					Text(text = readLabel)
				}
			}
		}
	}
}
