package app.kuroha.settings.override

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.text.parseAsHtml
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.filterNotNull
import app.kuroha.R
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.dialog.showTextInputDialog
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.isHttpUrl
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.tryLaunch
import app.kuroha.picker.ui.PageImagePickContract
import app.kuroha.scrobbling.common.domain.model.ScrobblingInfo
import javax.inject.Inject

@AndroidEntryPoint
class OverrideConfigActivity : BaseComposeActivity(), ActivityResultCallback<Uri?> {

	@Inject
	lateinit var coil: ImageLoader

	private val viewModel: OverrideConfigViewModel by viewModels()

	private val isImportSheetShown = mutableStateOf(false)
	private val titleText = mutableStateOf<String?>(null)
	private val descriptionText = mutableStateOf<String?>(null)
	private val errorText = mutableStateOf<String?>(null)
	private var snackbarMessage by mutableStateOf<String?>(null)

	private val pickCoverFileLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument(), this)
	private val pickPageLauncher = registerForActivityResult(PageImagePickContract(), this)
	private val pickCoverGalleryLauncher = registerForActivityResult(
		ActivityResultContracts.PickVisualMedia(),
	) { uri ->
		if (uri != null) {
			viewModel.updateCover(uri.toString())
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.data.filterNotNull().observe(this) { (_, override) ->
			if (titleText.value == null) {
				titleText.value = override.title.orEmpty()
				descriptionText.value = ""
			}
		}
		viewModel.onSaved.observeEvent(this) {
			setResult(RESULT_OK)
			finish()
		}
		viewModel.onError.observeEvent(this) { errorText.value = it.getDisplayMessage(resources) }

		setComposeContent {
			val data by viewModel.data.collectAsState()
			val isLoading by viewModel.isLoading.collectAsState()
			val trackers by viewModel.trackers.collectAsState()
			val snackbarHostState = remember { SnackbarHostState() }

			LaunchedEffect(snackbarMessage) {
				val msg = snackbarMessage ?: return@LaunchedEffect
				snackbarHostState.showSnackbar(msg)
				snackbarMessage = null
			}

			Scaffold(
				topBar = {
					TopAppBar(
						title = { Text(stringResource(R.string.edit)) },
						navigationIcon = {
							IconButton(onClick = { finishAfterTransition() }) {
								Icon(
									painter = painterResource(R.drawable.ic_close),
									contentDescription = stringResource(R.string.close),
								)
							}
						},
						actions = {
							IconButton(
								onClick = {
									if (trackers.isEmpty()) {
										snackbarMessage = getString(R.string.import_from_tracker_empty)
									} else {
										isImportSheetShown.value = true
									}
								},
							) {
								Icon(
									painter = painterResource(R.drawable.ic_download),
									contentDescription = stringResource(R.string.import_from_tracker),
									modifier = Modifier.alpha(if (trackers.isNotEmpty()) 1f else 0.38f),
								)
							}
							TextButton(onClick = ::save) {
								Text(stringResource(R.string.save))
							}
						},
					)
				},
				snackbarHost = { SnackbarHost(snackbarHostState) },
			) { padding ->
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					data?.let { (manga, override) ->
						OverrideEditScreen(
							manga = manga,
							coverUrl = override.coverUrl,
							title = titleText.value.orEmpty(),
							description = descriptionText.value.orEmpty(),
							originalDescription = remember(manga) {
								manga.description?.parseAsHtml()?.toString()?.trim()
							},
							isLoading = isLoading,
							error = errorText.value,
							bottomInset = 0.dp,
							imageLoader = coil,
							onTitleChange = { titleText.value = it },
							onDescriptionChange = { descriptionText.value = it },
							onCoverPick = ::onCoverPick,
							onCoverReset = { viewModel.updateCover(null) },
						)
						if (isImportSheetShown.value) {
							TrackerImportSheet(
								manga = manga,
								trackers = trackers,
								imageLoader = coil,
								onImport = { tracker, fields ->
									applyImport(tracker, fields)
									isImportSheetShown.value = false
								},
								onDismiss = { isImportSheetShown.value = false },
							)
						}
					}
				}
			}
		}
	}

	private fun applyImport(tracker: ScrobblingInfo, fields: Set<ImportField>) {
		if (ImportField.COVER in fields) {
			viewModel.updateCover(tracker.coverUrl)
		}
		if (ImportField.TITLE in fields) {
			titleText.value = tracker.title
		}
		if (ImportField.DESCRIPTION in fields) {
			descriptionText.value = tracker.description?.toString().orEmpty()
		}
	}

	private fun save() {
		errorText.value = null
		viewModel.save(
			title = titleText.value?.trim(),
			description = descriptionText.value?.trim(),
		)
	}

	override fun onActivityResult(result: Uri?) {
		if (result != null) {
			if (result.host?.startsWith(packageName) != true) {
				contentResolver.takePersistableUriPermission(result, Intent.FLAG_GRANT_READ_URI_PERMISSION)
			}
			viewModel.updateCover(result.toString())
		}
	}

	private fun onCoverPick(source: CoverSource) {
		when (source) {
			CoverSource.GALLERY -> if (
				!pickCoverGalleryLauncher.tryLaunch(
					PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
				)
			) {
				showNotSupported()
			}

			CoverSource.FILE -> if (!pickCoverFileLauncher.tryLaunch(arrayOf("image/*"))) {
				showNotSupported()
			}

			CoverSource.PAGE -> pickPageLauncher.launch(viewModel.data.value?.first)

			CoverSource.URL -> showCoverUrlDialog()
		}
	}

	private fun showNotSupported() {
		snackbarMessage = getString(R.string.operation_not_supported)
	}

	private fun showCoverUrlDialog() {
		showTextInputDialog(
			context = this,
			icon = R.drawable.ic_images,
			title = getString(R.string.pick_cover_url),
			initialValue = viewModel.data.value?.second?.coverUrl?.takeIf { it.isHttpUrl() }.orEmpty(),
			hint = getString(R.string.url),
			keyboardType = KeyboardType.Uri,
			isValid = { true },
		) { text ->
			val url = text.trim()
			if (url.isHttpUrl()) {
				viewModel.updateCover(url)
			} else {
				snackbarMessage = getString(R.string.invalid_url)
			}
		}
	}
}
