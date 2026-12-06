package app.kuroha.widget.recent

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.prefs.AppWidgetConfig
import app.kuroha.core.ui.BaseComposeActivity

@AndroidEntryPoint
class RecentWidgetConfigActivity : BaseComposeActivity() {

	private lateinit var config: AppWidgetConfig
	private var hasBackground by mutableStateOf(true)

	@OptIn(ExperimentalMaterial3Api::class)
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val appWidgetId = intent?.getIntExtra(
			AppWidgetManager.EXTRA_APPWIDGET_ID,
			AppWidgetManager.INVALID_APPWIDGET_ID,
		) ?: AppWidgetManager.INVALID_APPWIDGET_ID
		if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
			finishAfterTransition()
			return
		}
		config = AppWidgetConfig(this, RecentWidgetProvider::class.java, appWidgetId)
		hasBackground = config.hasBackground

		setComposeContent {
			Scaffold(
				topBar = {
					TopAppBar(
						title = { Text(stringResource(R.string.history)) },
						navigationIcon = {
							IconButton(onClick = { finishAfterTransition() }) {
								Icon(
									painter = painterResource(R.drawable.ic_close),
									contentDescription = stringResource(R.string.close),
								)
							}
						},
						actions = {
							TextButton(
								onClick = {
									config.hasBackground = hasBackground
									updateWidget()
									setResult(
										RESULT_OK,
										Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, config.widgetId),
									)
									finish()
								},
							) {
								Text(stringResource(R.string.done))
							}
						},
					)
				},
			) { padding ->
				Row(
					modifier = Modifier
						.fillMaxWidth()
						.padding(padding)
						.padding(horizontal = 16.dp, vertical = 16.dp),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Text(
						text = stringResource(R.string.background),
						style = MaterialTheme.typography.bodyLarge,
						modifier = Modifier.weight(1f),
					)
					Switch(
						checked = hasBackground,
						onCheckedChange = { hasBackground = it },
					)
				}
			}
		}
	}

	private fun updateWidget() {
		val intent = Intent(this, RecentWidgetProvider::class.java)
		intent.action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
		val ids = intArrayOf(config.widgetId)
		intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
		sendBroadcast(intent)
	}
}
