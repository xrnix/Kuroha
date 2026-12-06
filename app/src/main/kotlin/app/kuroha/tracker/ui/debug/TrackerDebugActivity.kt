package app.kuroha.tracker.ui.debug

import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.tracker.data.TrackEntity

@AndroidEntryPoint
class TrackerDebugActivity : BaseComposeActivity() {

	private val viewModel by viewModels<TrackerDebugViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setComposeContent {
			TrackerDebugScreen()
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun TrackerDebugScreen() {
		val items by viewModel.content.collectAsState()
		val colors = MaterialTheme.colorScheme

		Scaffold(
			topBar = {
				TopAppBar(
					title = { Text(stringResource(R.string.debug)) },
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
		) { padding ->
			LazyColumn(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding),
				contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				items(items, key = { it.manga.id }) { item ->
					Surface(
						color = colors.surfaceContainerLow,
						shape = RoundedCornerShape(16.dp),
						modifier = Modifier
							.fillMaxWidth()
							.clickable { router.openDetails(item.manga) },
					) {
						Column(modifier = Modifier.padding(14.dp)) {
							Row(
								modifier = Modifier.fillMaxWidth(),
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Text(
									text = item.manga.title,
									style = MaterialTheme.typography.titleSmall,
									fontWeight = FontWeight.SemiBold,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									modifier = Modifier.weight(1f),
								)
								if (item.newChapters > 0) {
									Text(
										text = "+${item.newChapters}",
										style = MaterialTheme.typography.labelMedium,
										color = colors.primary,
										fontWeight = FontWeight.SemiBold,
									)
								}
							}
							Spacer(Modifier.height(4.dp))
							Text(
								text = buildString {
									append(item.manga.source.name)
									append(" · ")
									append(
										item.lastCheckTime?.let {
											DateUtils.getRelativeDateTimeString(
												this@TrackerDebugActivity,
												it.toEpochMilli(),
												DateUtils.MINUTE_IN_MILLIS,
												DateUtils.WEEK_IN_MILLIS,
												0,
											)
										} ?: getString(R.string.never),
									)
								},
								style = MaterialTheme.typography.bodySmall,
								color = colors.onSurfaceVariant,
							)
							if (item.lastResult == TrackEntity.RESULT_FAILED || !item.lastError.isNullOrBlank()) {
								Spacer(Modifier.height(4.dp))
								Text(
									text = item.lastError ?: stringResource(R.string.error),
									style = MaterialTheme.typography.bodySmall,
									color = colors.error,
									maxLines = 3,
									overflow = TextOverflow.Ellipsis,
								)
							}
						}
					}
				}
			}
		}
	}
}
