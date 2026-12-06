package app.kuroha.stats.ui

import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.dialog.showConfirmDialog
import app.kuroha.core.ui.util.ReversibleActionObserver
import app.kuroha.core.util.ext.observeEvent
import javax.inject.Inject

@AndroidEntryPoint
class StatsActivity : BaseComposeActivity() {

	@Inject
	lateinit var coil: ImageLoader

	private val viewModel: StatsViewModel by viewModels()

	@OptIn(ExperimentalMaterial3Api::class)
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.onActionDone.observeEvent(this, ReversibleActionObserver(window.decorView))

		setComposeContent {
			val stats by viewModel.stats.collectAsState()
			val isLoading by viewModel.isLoading.collectAsState()
			val period by viewModel.period.collectAsState()
			val selectedCategories by viewModel.selectedCategories.collectAsState()
			val categories by viewModel.favoriteCategories.collectAsState(emptyList())

			Scaffold(
				topBar = {
					TopAppBar(
						title = { Text(stringResource(R.string.reading_stats)) },
						navigationIcon = {
							IconButton(onClick = { finishAfterTransition() }) {
								Icon(
									painter = painterResource(R.drawable.ic_arrow_back),
									contentDescription = null,
								)
							}
						},
						actions = {
							IconButton(onClick = { showClearConfirmDialog() }) {
								Icon(
									painter = painterResource(R.drawable.ic_delete),
									contentDescription = stringResource(R.string.clear_stats),
								)
							}
						},
					)
				},
			) { padding ->
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					StatsScreen(
						stats = stats,
						isLoading = isLoading,
						period = period,
						categories = categories,
						selectedCategories = selectedCategories,
						imageLoader = coil,
						bottomInset = 0.dp,
						onPeriodChange = { viewModel.period.value = it },
						onCategoryToggle = viewModel::toggleCategory,
						onCategoriesClear = viewModel::clearCategories,
						onMangaClick = { router.openDetails(it) },
					)
				}
			}
		}
	}

	private fun showClearConfirmDialog() {
		showConfirmDialog(
			context = this,
			icon = R.drawable.ic_delete,
			title = getString(R.string.clear_stats),
			message = getString(R.string.clear_stats_confirm),
			confirmLabel = getString(R.string.clear),
			onConfirm = viewModel::clearStats,
		)
	}
}
