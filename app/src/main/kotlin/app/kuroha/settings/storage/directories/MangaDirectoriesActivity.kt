package app.kuroha.settings.storage.directories

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.os.OpenDocumentTreeHelper
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.FileSize
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.tryLaunch
import app.kuroha.settings.storage.RequestStorageManagerPermissionContract

@AndroidEntryPoint
class MangaDirectoriesActivity : BaseComposeActivity() {

	private val viewModel: MangaDirectoriesViewModel by viewModels()
	private var snackbarMessage by mutableStateOf<String?>(null)

	private val pickFileTreeLauncher = OpenDocumentTreeHelper(
		activityResultCaller = this,
		flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
			or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
			or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
	) {
		if (it != null) viewModel.onCustomDirectoryPicked(it)
	}

	private val permissionRequestLauncher = registerForActivityResult(
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			RequestStorageManagerPermissionContract()
		} else {
			ActivityResultContracts.RequestPermission()
		},
	) {
		if (it) {
			viewModel.updateList()
			if (!pickFileTreeLauncher.tryLaunch(null)) {
				snackbarMessage = getString(R.string.operation_not_supported)
			}
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.onError.observeEvent(this) { e ->
			snackbarMessage = e.getDisplayMessage(resources)
		}
		setComposeContent {
			MangaDirectoriesScreen()
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun MangaDirectoriesScreen() {
		val items by viewModel.items.collectAsState()
		val isLoading by viewModel.isLoading.collectAsState()
		val colors = MaterialTheme.colorScheme
		val snackbarHostState = remember { SnackbarHostState() }

		LaunchedEffect(snackbarMessage) {
			val msg = snackbarMessage ?: return@LaunchedEffect
			snackbarHostState.showSnackbar(msg)
			snackbarMessage = null
		}

		Scaffold(
			topBar = {
				TopAppBar(
					title = { Text(stringResource(R.string.local_manga_directories)) },
					navigationIcon = {
						IconButton(onClick = { finishAfterTransition() }) {
							Icon(
								painter = painterResource(R.drawable.ic_arrow_back),
								contentDescription = null,
							)
						}
					},
				)
			},
			snackbarHost = { SnackbarHost(snackbarHostState) },
			floatingActionButton = {
				FloatingActionButton(
					onClick = {
						if (!permissionRequestLauncher.tryLaunch(Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
							snackbarMessage = getString(R.string.operation_not_supported)
						}
					},
				) {
					Icon(
						painter = painterResource(R.drawable.ic_add),
						contentDescription = stringResource(R.string.add),
					)
				}
			},
		) { padding ->
			Column(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding),
			) {
				if (isLoading) {
					LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
				}
				LazyColumn(
					modifier = Modifier.fillMaxSize(),
					contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp),
				) {
					items(items, key = { it.path.absolutePath }) { item ->
						Surface(
							color = colors.surfaceContainerLow,
							shape = RoundedCornerShape(18.dp),
							modifier = Modifier.fillMaxWidth(),
						) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text(
										text = item.title,
										style = MaterialTheme.typography.titleMedium,
										fontWeight = FontWeight.Medium,
										maxLines = 1,
										overflow = TextOverflow.Ellipsis,
									)
									Spacer(Modifier.height(2.dp))
									Text(
										text = item.path.path,
										style = MaterialTheme.typography.bodySmall,
										color = colors.onSurfaceVariant,
										maxLines = 2,
										overflow = TextOverflow.Ellipsis,
									)
									if (item.size >= 0L || item.available >= 0L) {
										Spacer(Modifier.height(4.dp))
										val sizeText = buildString {
											if (item.size >= 0L) {
												append(FileSize.BYTES.format(this@MangaDirectoriesActivity, item.size))
											}
											if (item.available >= 0L) {
												if (isNotEmpty()) append(" · ")
												append(
													getString(
														R.string.available_pattern,
														FileSize.BYTES.format(this@MangaDirectoriesActivity, item.available),
													),
												)
											}
										}
										Text(
											text = sizeText,
											style = MaterialTheme.typography.labelSmall,
											color = if (item.isAccessible) colors.primary else colors.error,
										)
									}
								}
								if (!item.isDefault && !item.isAppPrivate) {
									IconButton(onClick = { viewModel.onRemoveClick(item.path) }) {
										Icon(
											painter = painterResource(R.drawable.ic_delete),
											contentDescription = stringResource(R.string.remove),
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
