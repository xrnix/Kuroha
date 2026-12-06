package app.kuroha.settings.about

import android.Manifest
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.text.buildSpannedString
import com.google.android.material.textview.MaterialTextView
import dagger.hilt.android.AndroidEntryPoint
import io.noties.markwon.Markwon
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.FileSize
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.printStackTraceDebug

@AndroidEntryPoint
class AppUpdateActivity : BaseComposeActivity() {

	private val viewModel: AppUpdateViewModel by viewModels()
	private lateinit var downloadReceiver: UpdateDownloadReceiver
	private var errorMessage by mutableStateOf<String?>(null)

	private val permissionRequest = registerForActivityResult(
		ActivityResultContracts.RequestPermission(),
	) {
		if (it) {
			viewModel.startDownload()
		} else {
			openInBrowser()
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		downloadReceiver = UpdateDownloadReceiver(viewModel)
		ContextCompat.registerReceiver(
			this,
			downloadReceiver,
			IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
			ContextCompat.RECEIVER_EXPORTED,
		)
		viewModel.onError.observeEvent(this) { e ->
			errorMessage = e.getDisplayMessage(resources)
		}
		viewModel.onDownloadDone.observeEvent(this) { intent ->
			try {
				startActivity(intent)
			} catch (e: ActivityNotFoundException) {
				e.printStackTraceDebug()
			}
		}
		setComposeContent {
			AppUpdateScreen()
		}
	}

	override fun onDestroy() {
		unregisterReceiver(downloadReceiver)
		super.onDestroy()
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun AppUpdateScreen() {
		val version by viewModel.nextVersion.collectAsState()
		val isLoading by viewModel.isLoading.collectAsState()
		val downloadProgress by viewModel.downloadProgress.collectAsState()
		val downloadState by viewModel.downloadState.collectAsState()
		val context = LocalContext.current
		val colors = MaterialTheme.colorScheme
		val markwon = remember(context) { Markwon.create(context) }

		val stateError = when (downloadState) {
			DownloadManager.STATUS_FAILED -> stringResource(R.string.error_occurred)
			DownloadManager.STATUS_PAUSED -> stringResource(R.string.downloads_paused)
			else -> null
		}
		val displayError = errorMessage ?: stateError

		Scaffold(
			topBar = {
				TopAppBar(
					title = { Text(stringResource(R.string.app_update_available)) },
					navigationIcon = {
						IconButton(onClick = { finishAfterTransition() }) {
							Icon(
								painter = painterResource(R.drawable.ic_close),
								contentDescription = stringResource(R.string.close),
							)
						}
					},
				)
			},
			bottomBar = {
				Surface(
					color = colors.surfaceContainerLow,
					tonalElevation = 2.dp,
				) {
					Column(
						modifier = Modifier
							.fillMaxWidth()
							.navigationBarsPadding()
							.padding(horizontal = 16.dp, vertical = 12.dp),
					) {
						if (isLoading) {
							if (downloadProgress > 0f) {
								LinearProgressIndicator(
									progress = { downloadProgress.coerceIn(0f, 1f) },
									modifier = Modifier
										.fillMaxWidth()
										.padding(bottom = 10.dp),
								)
							} else {
								LinearProgressIndicator(
									modifier = Modifier
										.fillMaxWidth()
										.padding(bottom = 10.dp),
								)
							}
						}
						if (!displayError.isNullOrBlank()) {
							Text(
								text = displayError,
								style = MaterialTheme.typography.bodySmall,
								color = colors.error,
								modifier = Modifier.padding(bottom = 8.dp),
							)
						}
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(12.dp),
						) {
							OutlinedButton(
								onClick = { finishAfterTransition() },
								shape = RoundedCornerShape(50),
								modifier = Modifier.weight(1f),
							) {
								Text(stringResource(android.R.string.cancel))
							}
							Button(
								onClick = { doUpdate() },
								enabled = !isLoading && version != null,
								shape = RoundedCornerShape(50),
								modifier = Modifier.weight(1f),
							) {
								Text(stringResource(R.string.update))
							}
						}
					}
				}
			},
		) { padding ->
			Column(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding)
					.verticalScroll(rememberScrollState())
					.padding(horizontal = 16.dp, vertical = 12.dp),
			) {
				if (version == null) {
					Text(
						text = stringResource(R.string.loading_),
						style = MaterialTheme.typography.bodyLarge,
						color = colors.onSurfaceVariant,
					)
				} else {
					val v = version!!
					val textColor = colors.onSurface.toArgb()
					val linkColor = colors.primary.toArgb()
					val spanned = remember(v) {
						buildSpannedString {
							append(getString(R.string.new_version_s, v.name))
							appendLine()
							append(getString(R.string.size_s, FileSize.BYTES.format(context, v.apkSize)))
							appendLine()
							appendLine()
							append(markwon.toMarkdown(v.description))
						}
					}
					AndroidView(
						factory = { ctx ->
							MaterialTextView(ctx).apply {
								setTextColor(textColor)
								setLinkTextColor(linkColor)
								setTextIsSelectable(true)
							}
						},
						update = { tv ->
							tv.setTextColor(textColor)
							tv.setLinkTextColor(linkColor)
							markwon.setParsedMarkdown(tv, spanned)
						},
						modifier = Modifier.fillMaxWidth(),
					)
				}
				Spacer(Modifier.height(16.dp))
			}
		}
	}

	private fun doUpdate() {
		errorMessage = null
		viewModel.installIntent.value?.let { intent ->
			try {
				startActivity(intent)
			} catch (e: Exception) {
				errorMessage = e.getDisplayMessage(resources)
			}
			return
		}
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
			permissionRequest.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
		} else {
			viewModel.startDownload()
		}
	}

	private fun openInBrowser() {
		val latestVersion = viewModel.nextVersion.value ?: return
		if (!router.openExternalBrowser(latestVersion.url, getString(R.string.open_in_browser))) {
			Toast.makeText(this, R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
		}
	}

	private class UpdateDownloadReceiver(
		private val viewModel: AppUpdateViewModel,
	) : BroadcastReceiver() {

		override fun onReceive(context: Context, intent: Intent) {
			when (intent.action) {
				DownloadManager.ACTION_DOWNLOAD_COMPLETE -> {
					viewModel.onDownloadComplete(intent)
				}
			}
		}
	}
}
