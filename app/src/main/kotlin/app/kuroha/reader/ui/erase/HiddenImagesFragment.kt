package app.kuroha.reader.ui.erase

import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import app.kuroha.R
import app.kuroha.core.ui.BaseViewModel
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.list.ui.model.ListModel
import app.kuroha.reader.data.erase.HiddenImageEntity
import app.kuroha.reader.data.erase.HiddenImagesRepository
import javax.inject.Inject

private data class HiddenImageItem(val entity: HiddenImageEntity) : ListModel {
	override fun areItemsTheSame(other: ListModel) = other is HiddenImageItem && other.entity.id == entity.id
}

private data object NothingHidden : ListModel {
	override fun areItemsTheSame(other: ListModel) = other is NothingHidden
}

@HiltViewModel
class HiddenImagesViewModel @Inject constructor(
	private val repository: HiddenImagesRepository,
) : BaseViewModel() {

	val content = repository.observeAll()
		.map { list -> list.ifEmpty { null }?.map<HiddenImageEntity, ListModel> { HiddenImageItem(it) } ?: listOf(NothingHidden) }
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.WhileSubscribed(5000), emptyList())

	fun showAgain(id: Long) {
		launchJob(Dispatchers.Default) {
			repository.delete(id)
		}
	}

	fun hideAgain(entity: HiddenImageEntity) {
		launchJob(Dispatchers.Default) {
			repository.restore(entity)
		}
	}
}

@AndroidEntryPoint
class HiddenImagesFragment : Fragment() {

	private val viewModel by viewModels<HiddenImagesViewModel>()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					HiddenImagesScreen(viewModel = viewModel)
				}
			}
		}
	}

	override fun onResume() {
		super.onResume()
		activity?.setTitle(R.string.hidden_images)
	}
}

@Composable
private fun HiddenImagesScreen(viewModel: HiddenImagesViewModel) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val content by viewModel.content.collectAsState()
	val snackbarHostState = remember { SnackbarHostState() }

	Scaffold(
		snackbarHost = { SnackbarHost(snackbarHostState) },
	) { padding ->
		if (content.singleOrNull() is NothingHidden) {
			Box(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding)
					.padding(24.dp),
				contentAlignment = Alignment.Center,
			) {
				Text(
					text = stringResource(R.string.hidden_images_empty),
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					textAlign = TextAlign.Center,
				)
			}
		} else {
			LazyColumn(
				contentPadding = PaddingValues(16.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
				modifier = Modifier
					.fillMaxSize()
					.padding(padding)
					.navigationBarsPadding(),
			) {
				items(content.filterIsInstance<HiddenImageItem>(), key = { it.entity.id }) { item ->
					val entity = item.entity
					val bitmap = remember(entity.id, entity.thumbnail) {
						entity.thumbnail?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
					}
					Surface(
						shape = RoundedCornerShape(16.dp),
						color = MaterialTheme.colorScheme.surfaceContainerLow,
						modifier = Modifier.fillMaxWidth(),
					) {
						Row(
							modifier = Modifier.padding(12.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							if (bitmap != null) {
								Image(
									bitmap = bitmap,
									contentDescription = null,
									contentScale = ContentScale.Crop,
									modifier = Modifier
										.width(52.dp)
										.aspectRatio(2f / 3f)
										.clip(RoundedCornerShape(8.dp)),
								)
								Spacer(modifier = Modifier.width(12.dp))
							}
							Column(modifier = Modifier.weight(1f)) {
								Text(
									text = entity.mangaTitle.orEmpty(),
									style = MaterialTheme.typography.bodyLarge,
									fontWeight = FontWeight.Medium,
									maxLines = 2,
									overflow = TextOverflow.Ellipsis,
								)
								Text(
									text = DateUtils.getRelativeTimeSpanString(entity.createdAt).toString(),
									style = MaterialTheme.typography.bodySmall,
									color = MaterialTheme.colorScheme.onSurfaceVariant,
								)
							}
							Spacer(modifier = Modifier.width(8.dp))
							FilledTonalButton(
								onClick = {
									viewModel.showAgain(entity.id)
									scope.launch {
										val res = snackbarHostState.showSnackbar(
											message = context.getString(R.string.hidden_images_shown),
											actionLabel = context.getString(R.string.undo),
											duration = SnackbarDuration.Long,
										)
										if (res == SnackbarResult.ActionPerformed) {
											viewModel.hideAgain(entity)
										}
									}
								},
								shape = RoundedCornerShape(50),
							) {
								Text(text = stringResource(R.string.show))
							}
						}
					}
				}
			}
		}
	}
}
