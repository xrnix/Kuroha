package app.kuroha.image.ui

import android.Manifest
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.lifecycle
import coil3.request.target
import coil3.target.GenericViewTarget
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.image.CoilMemoryCacheKey
import app.kuroha.core.model.MangaSource
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ShareHelper
import app.kuroha.core.util.ext.enqueueWith
import app.kuroha.core.util.ext.getDisplayIcon
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.getParcelableExtraCompat
import app.kuroha.core.util.ext.isAnimatedImage
import app.kuroha.core.util.ext.isZipUri
import app.kuroha.core.util.ext.mangaSourceExtra
import app.kuroha.core.util.ext.tryLaunch
import javax.inject.Inject

@AndroidEntryPoint
class ImageActivity : BaseComposeActivity() {

	@Inject
	lateinit var coil: ImageLoader

	private val viewModel: ImageViewModel by viewModels()

	private val permissionLauncher = registerForActivityResult(
		ActivityResultContracts.RequestPermission(),
	) { isGranted ->
		if (isGranted) {
			launchSaveDocument()
		}
	}

	private val saveLauncher = registerForActivityResult(
		ActivityResultContracts.CreateDocument("image/png"),
	) { uri ->
		if (uri != null) {
			viewModel.saveImage(uri)
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val imageUri = intent.data
		val source = MangaSource(intent.getStringExtra(AppRouter.KEY_SOURCE))
		val previewKey = intent.getParcelableExtraCompat<CoilMemoryCacheKey>(AppRouter.KEY_PREVIEW)?.data
		val isAnimated = imageUri?.toString()?.isAnimatedImage() == true

		setComposeContent {
			ImageViewerScreen(
				viewModel = viewModel,
				coil = coil,
				imageUri = imageUri,
				source = source,
				previewKey = previewKey,
				isAnimated = isAnimated,
				onBack = { finish() },
				onSave = ::requestSaveImage,
				onShare = { uri -> ShareHelper(this).shareImage(uri) },
			)
		}
	}

	private fun requestSaveImage() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
			permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
		} else {
			launchSaveDocument()
		}
	}

	private fun launchSaveDocument() {
		val name = intent.data?.let {
			if (it.isZipUri()) {
				it.fragment
			} else {
				it.lastPathSegment
			}?.substringBeforeLast('.')?.plus(".png")
		}
		if (name != null) {
			saveLauncher.tryLaunch(name)
		}
	}
}

@Composable
private fun ImageViewerScreen(
	viewModel: ImageViewModel,
	coil: ImageLoader,
	imageUri: Uri?,
	source: org.koitharu.kotatsu.parsers.model.MangaSource,
	previewKey: coil3.memory.MemoryCache.Key?,
	isAnimated: Boolean,
	onBack: () -> Unit,
	onSave: () -> Unit,
	onShare: (Uri) -> Unit,
) {
	val context = LocalContext.current
	val isSaving by viewModel.isLoading.collectAsState()
	val snackbarHostState = remember { SnackbarHostState() }
	var isImageLoading by remember { mutableStateOf(true) }
	var loadError by remember { mutableStateOf<Throwable?>(null) }
	var reloadTrigger by remember { mutableIntStateOf(0) }

	LaunchedEffect(viewModel) {
		viewModel.onError.collect { event ->
			val error = event.consume() ?: return@collect
			snackbarHostState.showSnackbar(error.getDisplayMessage(context.resources).toString())
		}
	}
	LaunchedEffect(viewModel) {
		viewModel.onImageSaved.collect { event ->
			val uri = event.consume() ?: return@collect
			val res = snackbarHostState.showSnackbar(
				message = context.getString(R.string.page_saved),
				actionLabel = context.getString(R.string.share),
				duration = SnackbarDuration.Long,
			)
			if (res == SnackbarResult.ActionPerformed) {
				onShare(uri)
			}
		}
	}

	Scaffold(
		snackbarHost = { SnackbarHost(snackbarHostState) },
		containerColor = Color.Black,
	) { padding ->
		Box(
			modifier = Modifier
				.fillMaxSize()
				.background(Color.Black)
				.padding(padding),
		) {
			if (isAnimated) {
				AsyncImage(
					model = ImageRequest.Builder(context)
						.data(imageUri)
						.memoryCacheKey(previewKey)
						.memoryCachePolicy(CachePolicy.READ_ONLY)
						.mangaSourceExtra(source)
						.listener(
							onStart = {
								isImageLoading = true
								loadError = null
							},
							onSuccess = { _, _ ->
								isImageLoading = false
								loadError = null
							},
							onError = { _, result ->
								isImageLoading = false
								loadError = result.throwable
							},
						)
						.build(),
					contentDescription = null,
					contentScale = ContentScale.Fit,
					modifier = Modifier.fillMaxSize(),
				)
			} else {
				AndroidView(
					factory = { ctx -> SubsamplingScaleImageView(ctx) },
					update = { ssiv ->
						val currentTag = ssiv.tag as? Int
						if (currentTag != reloadTrigger) {
							ssiv.tag = reloadTrigger
							ImageRequest.Builder(context)
								.data(imageUri)
								.memoryCacheKey(previewKey)
								.memoryCachePolicy(CachePolicy.READ_ONLY)
								.mangaSourceExtra(source)
								.listener(object : ImageRequest.Listener {
									override fun onStart(request: ImageRequest) {
										isImageLoading = true
										loadError = null
									}

									override fun onSuccess(request: ImageRequest, result: SuccessResult) {
										isImageLoading = false
										loadError = null
									}

									override fun onError(request: ImageRequest, result: ErrorResult) {
										isImageLoading = false
										loadError = result.throwable
									}
								})
								.target(SsivTarget(ssiv))
								.enqueueWith(coil)
						}
					},
					modifier = Modifier.fillMaxSize(),
				)
			}

			if (isImageLoading) {
				CircularProgressIndicator(
					modifier = Modifier.align(Alignment.Center),
				)
			}

			val err = loadError
			if (err != null) {
				Column(
					modifier = Modifier
						.align(Alignment.Center)
						.padding(24.dp),
					horizontalAlignment = Alignment.CenterHorizontally,
				) {
					Icon(
						painter = painterResource(err.getDisplayIcon()),
						contentDescription = null,
						tint = Color.White,
						modifier = Modifier.size(48.dp),
					)
					Spacer(modifier = Modifier.height(12.dp))
					Text(
						text = err.getDisplayMessage(context.resources).toString(),
						color = Color.White,
						style = MaterialTheme.typography.bodyMedium,
						textAlign = TextAlign.Center,
					)
					Spacer(modifier = Modifier.height(16.dp))
					Button(
						onClick = { reloadTrigger++ },
						shape = RoundedCornerShape(50),
					) {
						Text(text = stringResource(R.string.try_again))
					}
				}
			}

			Row(
				modifier = Modifier
					.fillMaxWidth()
					.statusBarsPadding()
					.padding(16.dp)
					.align(Alignment.TopCenter),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Surface(
					shape = CircleShape,
					color = Color.Black.copy(alpha = 0.55f),
				) {
					IconButton(onClick = onBack) {
						Icon(
							painter = painterResource(R.drawable.ic_arrow_back),
							contentDescription = null,
							tint = Color.White,
						)
					}
				}
				Spacer(modifier = Modifier.weight(1f))
				Surface(
					shape = CircleShape,
					color = Color.Black.copy(alpha = 0.55f),
				) {
					IconButton(
						onClick = onSave,
						enabled = !isSaving,
					) {
						if (isSaving) {
							CircularProgressIndicator(
								modifier = Modifier.size(20.dp),
								strokeWidth = 2.dp,
								color = Color.White,
							)
						} else {
							Icon(
								painter = painterResource(R.drawable.ic_save),
								contentDescription = stringResource(R.string.save),
								tint = Color.White,
							)
						}
					}
				}
			}
		}
	}
}

private class SsivTarget(
	override val view: SubsamplingScaleImageView,
) : GenericViewTarget<SubsamplingScaleImageView>() {

	override var drawable: Drawable? = null
		set(value) {
			field = value
			if (value != null) {
				view.setImage(ImageSource.bitmap(value.toBitmap()))
			} else {
				view.recycle()
			}
		}

	override fun equals(other: Any?): Boolean = (this === other) || (other is SsivTarget && view == other.view)
	override fun hashCode(): Int = view.hashCode()
}
