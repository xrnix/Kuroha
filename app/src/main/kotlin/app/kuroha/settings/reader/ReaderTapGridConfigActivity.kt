package app.kuroha.settings.reader

import android.content.DialogInterface
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.reader.domain.TapGridArea
import app.kuroha.reader.ui.tapgrid.TapAction

@AndroidEntryPoint
class ReaderTapGridConfigActivity : BaseComposeActivity() {

	private val viewModel: ReaderTapGridConfigViewModel by viewModels()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		setComposeContent {
			TapGridScreen()
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun TapGridScreen() {
		val content by viewModel.content.collectAsState()
		var menuExpanded by remember { mutableStateOf(false) }

		val rows = remember {
			listOf(
				listOf(TapGridArea.TOP_LEFT, TapGridArea.TOP_CENTER, TapGridArea.TOP_RIGHT),
				listOf(TapGridArea.CENTER_LEFT, TapGridArea.CENTER, TapGridArea.CENTER_RIGHT),
				listOf(TapGridArea.BOTTOM_LEFT, TapGridArea.BOTTOM_CENTER, TapGridArea.BOTTOM_RIGHT),
			)
		}

		Scaffold(
			topBar = {
				TopAppBar(
					title = { Text(stringResource(R.string.reader_actions)) },
					navigationIcon = {
						IconButton(onClick = { finishAfterTransition() }) {
							Icon(
								painter = painterResource(R.drawable.ic_arrow_back),
								contentDescription = null,
							)
						}
					},
					actions = {
						Box {
							IconButton(onClick = { menuExpanded = true }) {
								Icon(
									painter = painterResource(R.drawable.ic_more_horiz),
									contentDescription = stringResource(R.string.more),
								)
							}
							DropdownMenu(
								expanded = menuExpanded,
								onDismissRequest = { menuExpanded = false },
							) {
								DropdownMenuItem(
									text = { Text(stringResource(R.string.reset)) },
									onClick = {
										menuExpanded = false
										confirmReset()
									},
								)
								DropdownMenuItem(
									text = { Text(stringResource(R.string.disable_all)) },
									onClick = {
										menuExpanded = false
										viewModel.disableAll()
									},
								)
							}
						}
					},
				)
			},
		) { padding ->
			Column(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding)
					.padding(8.dp),
				verticalArrangement = Arrangement.spacedBy(8.dp),
			) {
				rows.forEach { rowAreas ->
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.weight(1f),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						rowAreas.forEach { area ->
							val actions = content[area]
							TapGridCell(
								actions = actions,
								onClick = { showActionSelector(area, isLongTap = false) },
								onLongClick = { showActionSelector(area, isLongTap = true) },
								modifier = Modifier
									.weight(1f)
									.fillMaxHeight(),
							)
						}
					}
				}
			}
		}
	}

	@Composable
	private fun TapGridCell(
		actions: ReaderTapGridConfigViewModel.TapActions?,
		onClick: () -> Unit,
		onLongClick: () -> Unit,
		modifier: Modifier = Modifier,
	) {
		val colors = MaterialTheme.colorScheme
		val tint = actions?.tapAction?.let { Color(it.color).copy(alpha = 0.16f) } ?: colors.surfaceContainerLow
		Surface(
			color = tint,
			shape = RoundedCornerShape(16.dp),
			border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
			modifier = modifier.combinedClickable(
				onClick = onClick,
				onLongClick = onLongClick,
			),
		) {
			Column(
				modifier = Modifier
					.fillMaxSize()
					.padding(8.dp),
				verticalArrangement = Arrangement.Center,
				horizontalAlignment = Alignment.CenterHorizontally,
			) {
				Text(
					text = stringResource(R.string.tap_action),
					style = MaterialTheme.typography.labelSmall,
					color = colors.onSurfaceVariant,
					textAlign = TextAlign.Center,
				)
				Text(
					text = actions?.tapAction.getText(),
					style = MaterialTheme.typography.bodySmall,
					fontWeight = FontWeight.SemiBold,
					textAlign = TextAlign.Center,
				)
				Spacer(Modifier.height(8.dp))
				Text(
					text = stringResource(R.string.long_tap_action),
					style = MaterialTheme.typography.labelSmall,
					color = colors.onSurfaceVariant,
					textAlign = TextAlign.Center,
				)
				Text(
					text = actions?.longTapAction.getText(),
					style = MaterialTheme.typography.bodySmall,
					fontWeight = FontWeight.SemiBold,
					textAlign = TextAlign.Center,
				)
			}
		}
	}

	private fun TapAction?.getText(): String = if (this != null) {
		getString(nameStringResId)
	} else {
		getString(R.string.none)
	}

	private fun showActionSelector(area: TapGridArea, isLongTap: Boolean) {
		val selectedItem = viewModel.content.value[area]?.run {
			if (isLongTap) longTapAction else tapAction
		}?.ordinal ?: -1
		val listener = DialogInterface.OnClickListener { dialog, which ->
			viewModel.setTapAction(area, isLongTap, TapAction.entries.getOrNull(which - 1))
			dialog.dismiss()
		}
		val names = arrayOfNulls<String>(TapAction.entries.size + 1)
		names[0] = getString(R.string.none)
		TapAction.entries.forEachIndexed { index, action -> names[index + 1] = getString(action.nameStringResId) }
		MaterialAlertDialogBuilder(this)
			.setSingleChoiceItems(names, selectedItem + 1, listener)
			.setTitle(if (isLongTap) R.string.long_tap_action else R.string.tap_action)
			.setIcon(R.drawable.ic_tap)
			.setNegativeButton(android.R.string.cancel, null)
			.show()
	}

	private fun confirmReset() {
		MaterialAlertDialogBuilder(this)
			.setTitle(R.string.reader_actions)
			.setMessage(R.string.config_reset_confirm)
			.setNegativeButton(android.R.string.cancel, null)
			.setPositiveButton(R.string.reset) { _, _ ->
				viewModel.reset()
			}.show()
	}
}
