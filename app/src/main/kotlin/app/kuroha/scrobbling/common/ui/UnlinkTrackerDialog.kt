package app.kuroha.scrobbling.common.ui

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kuroha.R
import app.kuroha.core.ui.dialog.DialogButtonSpec
import app.kuroha.core.ui.dialog.DialogCornerAction
import app.kuroha.core.ui.dialog.ExpressiveButtonGrid
import app.kuroha.core.ui.dialog.ExpressiveDialogCard
import app.kuroha.core.ui.dialog.ExpressiveOptionGroupItem
import app.kuroha.core.ui.dialog.showComposeDialog
import app.kuroha.scrobbling.common.domain.model.ScrobblerService

/**
 * Unlink confirmation with Mihon's "Also remove from <tracker>" option. [removeByDefault] is for entries
 * the app itself just added; anything else may be a list entry the user built by hand.
 */
fun showUnlinkTrackerDialog(
	context: Context,
	service: ScrobblerService,
	removeByDefault: Boolean,
	onConfirm: (removeFromList: Boolean) -> Unit,
) {
	val trackerName = context.getString(service.titleResId)
	showComposeDialog(context) { dismiss ->
		var removeFromList by remember { mutableStateOf(removeByDefault) }
		ExpressiveDialogCard(
			icon = painterResource(R.drawable.ic_link_off),
			title = context.getString(R.string.unlink_tracker_title, trackerName),
			destructive = true,
			cornerAction = DialogCornerAction(
				icon = painterResource(R.drawable.ic_close),
				label = stringResource(android.R.string.cancel),
				onClick = dismiss,
			),
			footer = {
				ExpressiveButtonGrid(
					buttons = listOf(
						DialogButtonSpec(
							label = stringResource(R.string.unlink),
							primary = true,
							destructive = true,
							onClick = {
								dismiss()
								onConfirm(removeFromList)
							},
						),
					),
				)
			},
		) {
			ExpressiveOptionGroupItem(
				index = 0,
				count = 1,
				onClick = { removeFromList = !removeFromList },
			) {
				Checkbox(checked = removeFromList, onCheckedChange = null)
				Spacer(Modifier.width(12.dp))
				Text(
					text = stringResource(R.string.also_remove_from_tracker, trackerName),
					style = MaterialTheme.typography.bodyLarge,
					color = MaterialTheme.colorScheme.onSurface,
					modifier = Modifier.weight(1f),
				)
			}
		}
	}
}
