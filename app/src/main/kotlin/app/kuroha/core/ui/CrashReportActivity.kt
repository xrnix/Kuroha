package app.kuroha.core.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.DialogInterface
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.acra.ReportField
import org.acra.dialog.CrashReportDialog
import org.acra.dialog.CrashReportDialogHelper
import app.kuroha.R
import app.kuroha.core.ui.dialog.DialogCornerAction
import app.kuroha.core.ui.dialog.ExpressiveDialogCard
import app.kuroha.core.ui.dialog.ExpressivePillButton
import app.kuroha.settings.compose.KurohaTheme

class CrashReportActivity : CrashReportDialog() {

	override fun buildAndShowDialog(savedInstanceState: Bundle?) {
		val crashSummary = readCrashSummary()
		lateinit var alertDialog: AlertDialog
		val composeView = ComposeView(this).apply {
			setContent {
				KurohaTheme {
					var showDetails by remember { mutableStateOf(false) }
					val colors = MaterialTheme.colorScheme
					ExpressiveDialogCard(
						icon = painterResource(R.drawable.ic_error_large),
						title = stringResource(R.string.error_occurred),
						cornerAction = DialogCornerAction(
							icon = painterResource(R.drawable.ic_close),
							label = stringResource(R.string.close),
							onClick = { complete(alertDialog, DialogInterface.BUTTON_NEGATIVE) },
						),
						footer = {
							if (crashSummary.isNotBlank()) {
								ExpressivePillButton(
									text = stringResource(androidx.preference.R.string.copy),
									primary = false,
								) {
									val cm = getSystemService(ClipboardManager::class.java)
									cm?.setPrimaryClip(ClipData.newPlainText("Kuroha Crash Log", crashSummary))
									Toast.makeText(this@CrashReportActivity, R.string.crash_log_copied, Toast.LENGTH_SHORT).show()
								}
							}
							ExpressivePillButton(
								text = stringResource(R.string.restart_app),
								primary = true,
							) {
								val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
									addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
								}
								complete(alertDialog, DialogInterface.BUTTON_NEGATIVE)
								if (launchIntent != null) {
									startActivity(launchIntent)
								}
							}
						},
					) {
						if (crashSummary.isNotBlank()) {
							TextButton(onClick = { showDetails = !showDetails }) {
								Text(
									stringResource(
										if (showDetails) R.string.hide_crash_details else R.string.show_crash_details,
									),
								)
							}
							if (showDetails) {
								Spacer(Modifier.height(4.dp))
								Surface(
									color = colors.surfaceContainerLow,
									shape = RoundedCornerShape(14.dp),
									modifier = Modifier
										.fillMaxWidth()
										.heightIn(max = 260.dp),
								) {
									Text(
										text = crashSummary,
										style = MaterialTheme.typography.bodySmall,
										fontFamily = FontFamily.Monospace,
										color = colors.onSurface,
										modifier = Modifier
											.verticalScroll(rememberScrollState())
											.padding(12.dp),
									)
								}
							}
						}
					}
				}
			}
		}

		alertDialog = MaterialAlertDialogBuilder(this)
			.setView(composeView)
			.create()
		alertDialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
		alertDialog.setOnCancelListener { complete(alertDialog, DialogInterface.BUTTON_NEGATIVE) }
		alertDialog.setOnDismissListener { finish() }
		alertDialog.show()
	}

	private fun readCrashSummary(): String = runCatching {
		val data = CrashReportDialogHelper(this, intent).reportData
		val appVersion = data.getString(ReportField.APP_VERSION_NAME)
		val androidVersion = data.getString(ReportField.ANDROID_VERSION)
		val model = data.getString(ReportField.PHONE_MODEL)
		val stack = data.getString(ReportField.STACK_TRACE)
		buildString {
			if (!appVersion.isNullOrBlank()) appendLine("App: $appVersion")
			if (!androidVersion.isNullOrBlank() || !model.isNullOrBlank()) {
				appendLine("Device: ${listOfNotNull(model, androidVersion?.let { "Android $it" }).joinToString(" · ")}")
			}
			if (!stack.isNullOrBlank()) {
				if (isNotEmpty()) appendLine()
				append(stack.trim())
			}
		}.trim()
	}.getOrDefault("")

	private fun complete(alertDialog: AlertDialog, which: Int) {
		alertDialog.setOnDismissListener(null)
		alertDialog.dismiss()
		onClick(alertDialog, which)
	}
}
