package app.kuroha.scrobbling.common.ui.config

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.list.ui.model.EmptyState
import app.kuroha.scrobbling.common.domain.model.ScrobblingInfo
import app.kuroha.scrobbling.common.domain.model.ScrobblingStatus

@AndroidEntryPoint
class ScrobblerConfigActivity : BaseComposeActivity() {

	private val viewModel: ScrobblerConfigViewModel by viewModels()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.onLoggedOut.observeEvent(this) {
			finishAfterTransition()
		}
		setComposeContent {
			ScrobblerConfigScreen(
				viewModel = viewModel,
				onBack = { finish() },
				onOpenManga = { mangaId -> router.openDetails(mangaId) },
			)
		}
		processIntent(intent)
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		setIntent(intent)
		processIntent(intent)
	}

	private fun processIntent(intent: Intent) {
		if (intent.action == Intent.ACTION_VIEW) {
			val uri = intent.data ?: return
			val code = uri.getQueryParameter("code")
			if (!code.isNullOrEmpty()) {
				viewModel.onAuthCodeReceived(code)
			}
		}
	}

	companion object {
		fun serviceOf(uri: android.net.Uri): app.kuroha.scrobbling.common.domain.model.ScrobblerService? =
			app.kuroha.scrobbling.common.domain.model.ScrobblerService.entries.firstOrNull { uri.host?.contains(it.name, ignoreCase = true) == true }
		const val HOST_SHIKIMORI_AUTH = "shikimori-auth"
		const val HOST_ANILIST_AUTH = "anilist-auth"
		const val HOST_MAL_AUTH = "mal-auth"
		const val HOST_KITSU_AUTH = "kitsu-auth"
		const val HOST_MANGABAKA_AUTH = "mangabaka-auth"
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScrobblerConfigScreen(
	viewModel: ScrobblerConfigViewModel,
	onBack: () -> Unit,
	onOpenManga: (Long) -> Unit,
) {
	val context = LocalContext.current
	val content by viewModel.content.collectAsState()
	val user by viewModel.user.collectAsState()
	val isLoading by viewModel.isLoading.collectAsState()
	val statusLabels = stringArrayResource(R.array.scrobbling_statuses)
	val titleText = stringResource(viewModel.titleResId)
	val snackbarHostState = remember { SnackbarHostState() }
	var showUserDialog by remember { mutableStateOf(false) }

	LaunchedEffect(viewModel) {
		viewModel.onError.collect { event ->
			event?.consume { error -> snackbarHostState.showSnackbar(error.getDisplayMessage(context.resources).toString()) }
		}
	}

	if (showUserDialog) {
		AlertDialog(
			onDismissRequest = { showUserDialog = false },
			title = { Text(text = titleText) },
			text = {
				Text(text = stringResource(R.string.logged_in_as, user?.nickname.orEmpty()))
			},
			confirmButton = {
				Button(
					onClick = {
						showUserDialog = false
						viewModel.logout()
					},
					shape = RoundedCornerShape(50),
				) {
					Text(text = stringResource(R.string.logout))
				}
			},
			dismissButton = {
				TextButton(onClick = { showUserDialog = false }) {
					Text(text = stringResource(R.string.close))
				}
			},
		)
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text(text = titleText) },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(
							painter = painterResource(R.drawable.ic_arrow_back),
							contentDescription = null,
						)
					}
				},
				actions = {
					IconButton(onClick = { showUserDialog = true }) {
						val avatar = user?.avatar
						if (!avatar.isNullOrEmpty()) {
							AsyncImage(
								model = avatar,
								contentDescription = user?.nickname,
								contentScale = ContentScale.Crop,
								modifier = Modifier
									.size(30.dp)
									.clip(CircleShape),
							)
						} else {
							Icon(
								painter = painterResource(R.drawable.ic_more_horiz),
								contentDescription = null,
							)
						}
					}
				},
			)
		},
		snackbarHost = { SnackbarHost(snackbarHostState) },
	) { padding ->
		Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(padding),
		) {
			if (isLoading) {
				LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
			}

			val empty = content.singleOrNull() as? EmptyState
			if (empty != null) {
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(24.dp),
					contentAlignment = Alignment.Center,
				) {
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
			} else {
				LazyColumn(
					contentPadding = PaddingValues(16.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp),
					modifier = Modifier.fillMaxSize(),
				) {
					items(content, key = { item ->
						when (item) {
							is ScrobblingStatus -> "header_${item.ordinal}"
							is ScrobblingInfo -> "manga_${item.mangaId}_${item.targetId}"
							else -> item.hashCode()
						}
					}) { item ->
						when (item) {
							is ScrobblingStatus -> {
								Text(
									text = statusLabels.getOrNull(item.ordinal) ?: item.name,
									style = MaterialTheme.typography.titleSmall,
									fontWeight = FontWeight.SemiBold,
									color = MaterialTheme.colorScheme.primary,
									modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
								)
							}

							is ScrobblingInfo -> {
								Surface(
									shape = RoundedCornerShape(16.dp),
									color = MaterialTheme.colorScheme.surfaceContainerLow,
									modifier = Modifier
										.fillMaxWidth()
										.clickable { onOpenManga(item.mangaId) },
								) {
									Row(
										modifier = Modifier.padding(12.dp),
										verticalAlignment = Alignment.CenterVertically,
									) {
										AsyncImage(
											model = item.coverUrl,
											contentDescription = null,
											contentScale = ContentScale.Crop,
											modifier = Modifier
												.width(48.dp)
												.aspectRatio(2f / 3f)
												.clip(RoundedCornerShape(8.dp)),
										)
										Spacer(modifier = Modifier.width(12.dp))
										Column(modifier = Modifier.weight(1f)) {
											Text(
												text = item.title,
												style = MaterialTheme.typography.bodyLarge,
												fontWeight = FontWeight.Medium,
												maxLines = 2,
												overflow = TextOverflow.Ellipsis,
											)
											val subParts = buildList {
												if (item.chapter > 0) {
													add(
														if (item.totalChapters > 0) {
															"${item.chapter} / ${item.totalChapters}"
														} else {
															"Ch. ${item.chapter}"
														},
													)
												}
												if (item.rating > 0f) {
													add("★ ${(item.rating * 10).toInt() / 10f}")
												}
											}
											if (subParts.isNotEmpty()) {
												Spacer(modifier = Modifier.height(2.dp))
												Text(
													text = subParts.joinToString(" • "),
													style = MaterialTheme.typography.bodySmall,
													color = MaterialTheme.colorScheme.onSurfaceVariant,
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
}
