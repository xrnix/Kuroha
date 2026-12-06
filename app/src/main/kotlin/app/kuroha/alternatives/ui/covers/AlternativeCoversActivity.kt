package app.kuroha.alternatives.ui.covers

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.getTitle
import app.kuroha.core.model.parcelable.ParcelableManga
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.mangaSourceExtra
import org.koitharu.kotatsu.parsers.model.Manga

@AndroidEntryPoint
class AlternativeCoversActivity : BaseComposeActivity() {

	private val viewModel by viewModels<AlternativeCoversViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setComposeContent {
			AlternativeCoversScreen(
				viewModel = viewModel,
				onClose = { finish() },
				onApply = ::applySelection,
			)
		}
	}

	private fun applySelection() {
		val url = viewModel.selectedUrl.value ?: return
		viewModel.cancelSearch()
		setResult(RESULT_OK, Intent().putExtra(EXTRA_COVER_URL, url))
		finish()
	}

	class Contract : ActivityResultContract<Manga, String?>() {

		override fun createIntent(context: Context, input: Manga) =
			Intent(context, AlternativeCoversActivity::class.java)
				.putExtra(AppRouter.KEY_MANGA, ParcelableManga(input, withDescription = false))

		override fun parseResult(resultCode: Int, intent: Intent?): String? = if (resultCode == RESULT_OK) {
			intent?.getStringExtra(EXTRA_COVER_URL)
		} else {
			null
		}
	}

	private companion object {
		const val EXTRA_COVER_URL = "cover_url"
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlternativeCoversScreen(
	viewModel: AlternativeCoversViewModel,
	onClose: () -> Unit,
	onApply: () -> Unit,
) {
	val context = LocalContext.current
	val covers by viewModel.covers.collectAsState()
	val selectedUrl by viewModel.selectedUrl.collectAsState()
	val progress by viewModel.progress.collectAsState()
	val isRunning by viewModel.isRunning.collectAsState()

	val selected = covers.firstOrNull { it.coverUrl == selectedUrl }
	val showEmpty = covers.none { !it.isCurrent } && !isRunning
	val (completed, total) = progress

	Scaffold(
		topBar = {
			TopAppBar(
				title = {
					Column {
						Text(
							text = stringResource(R.string.alternative_covers),
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
						if (isRunning && total > 0) {
							Text(
								text = stringResource(R.string.alternative_covers_progress, completed, total),
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
					}
				},
				navigationIcon = {
					IconButton(onClick = onClose) {
						Icon(
							painter = painterResource(R.drawable.ic_close),
							contentDescription = stringResource(R.string.close),
						)
					}
				},
			)
		},
	) { padding ->
		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(padding)
				.navigationBarsPadding(),
		) {
			if (isRunning) {
				if (total > 0) {
					LinearProgressIndicator(
						progress = { (completed.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
						modifier = Modifier.fillMaxWidth(),
					)
				} else {
					LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
				}
			}

			Box(
				modifier = Modifier
					.fillMaxWidth()
					.weight(1f)
					.background(MaterialTheme.colorScheme.surfaceContainer)
					.padding(16.dp),
				contentAlignment = Alignment.Center,
			) {
				if (selectedUrl != null) {
					val previewSource = selected?.source ?: viewModel.manga.source
					AsyncImage(
						model = ImageRequest.Builder(context)
							.data(selectedUrl)
							.mangaSourceExtra(previewSource)
							.build(),
						contentDescription = null,
						contentScale = ContentScale.Fit,
						modifier = Modifier
							.fillMaxSize()
							.clip(RoundedCornerShape(16.dp)),
					)
				}
			}

			val statusText = when {
				selected == null -> ""
				selected.isCurrent -> stringResource(R.string.current_cover)
				else -> selected.source.getTitle(context)
			}
			Text(
				text = statusText,
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				textAlign = TextAlign.Center,
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 8.dp),
			)

			if (showEmpty) {
				Text(
					text = stringResource(R.string.no_alternative_covers),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					textAlign = TextAlign.Center,
					modifier = Modifier
						.fillMaxWidth()
						.padding(16.dp),
				)
			} else {
				LazyRow(
					contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
					horizontalArrangement = Arrangement.spacedBy(10.dp),
					modifier = Modifier.fillMaxWidth(),
				) {
					items(covers, key = { it.coverUrl }) { item ->
						Surface(
							shape = RoundedCornerShape(12.dp),
							border = if (item.isSelected) {
								BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
							} else {
								BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
							},
							modifier = Modifier
								.width(76.dp)
								.aspectRatio(2f / 3f)
								.clickable { viewModel.select(item.coverUrl) },
						) {
							AsyncImage(
								model = ImageRequest.Builder(context)
									.data(item.coverUrl)
									.mangaSourceExtra(item.source)
									.build(),
								contentDescription = null,
								contentScale = ContentScale.Crop,
								modifier = Modifier.fillMaxSize(),
							)
						}
					}
				}
			}

			Spacer(modifier = Modifier.height(8.dp))

			Button(
				onClick = onApply,
				enabled = selected != null && !selected.isCurrent,
				shape = RoundedCornerShape(50),
				modifier = Modifier
					.fillMaxWidth()
					.padding(horizontal = 16.dp, vertical = 12.dp)
					.height(52.dp),
			) {
				Text(text = stringResource(R.string.use_this_cover))
			}
		}
	}
}
