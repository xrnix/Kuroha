package app.kuroha.core.ui.dialog

import android.os.Bundle
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.github.AppUpdateRepository
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.nav.router
import app.kuroha.core.ui.ComposeAlertDialogFragment
import app.kuroha.core.util.ext.copyToClipboard
import app.kuroha.core.util.ext.getCauseUrl
import app.kuroha.core.util.ext.isHttpUrl
import app.kuroha.core.util.ext.isReportable
import app.kuroha.core.util.ext.report
import app.kuroha.core.util.ext.requireSerializable
import javax.inject.Inject

@AndroidEntryPoint
class ErrorDetailsDialog : ComposeAlertDialogFragment() {

	private lateinit var exception: Throwable

	@Inject
	lateinit var appUpdateRepository: AppUpdateRepository

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val args = requireArguments()
		exception = args.requireSerializable(AppRouter.KEY_ERROR)
	}

	@Composable
	override fun Content() {
		val colors = MaterialTheme.colorScheme
		val causeUrl = exception.getCauseUrl()?.takeIf { it.isHttpUrl() }
		val disclaimerRes = when {
			appUpdateRepository.isUpdateAvailable -> R.string.error_disclaimer_app_outdated
			exception.isReportable() -> R.string.error_disclaimer_report
			else -> 0
		}

		ExpressiveDialogCard(
			icon = painterResource(R.drawable.ic_error_large),
			title = stringResource(R.string.error_details),
			cornerAction = DialogCornerAction(
				icon = painterResource(R.drawable.ic_close),
				label = stringResource(R.string.close),
				onClick = ::dismiss,
			),
			footer = {
				ExpressivePillButton(
					text = stringResource(androidx.preference.R.string.copy),
					primary = false,
				) {
					context?.copyToClipboard(getString(R.string.error), exception.stackTraceToString())
				}
				if (appUpdateRepository.isUpdateAvailable) {
					ExpressivePillButton(
						text = stringResource(R.string.update),
						primary = true,
					) {
						router.openAppUpdate()
						dismiss()
					}
				} else if (exception.isReportable()) {
					ExpressivePillButton(
						text = stringResource(R.string.report),
						primary = true,
					) {
						exception.report(silent = true)
						dismiss()
					}
				}
			},
		) {
			val summary = exception.message.orEmpty().ifBlank { exception.javaClass.simpleName }
			Surface(
				color = colors.surfaceContainerLow,
				shape = RoundedCornerShape(16.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				Text(
					text = summary,
					style = MaterialTheme.typography.bodyMedium,
					color = colors.onSurface,
					modifier = Modifier.padding(14.dp),
				)
			}

			if (causeUrl != null) {
				Spacer(Modifier.height(12.dp))
				Text(
					text = stringResource(R.string.error_disclaimer_manga),
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
				)
				Spacer(Modifier.height(8.dp))
				ExpressivePillButton(
					text = stringResource(R.string.open_in_browser),
					primary = false,
				) {
					router.openBrowser(
						url = causeUrl,
						source = null,
						title = null,
					)
				}
			}

			if (disclaimerRes != 0) {
				Spacer(Modifier.height(12.dp))
				Text(
					text = stringResource(disclaimerRes),
					style = MaterialTheme.typography.bodySmall,
					color = colors.onSurfaceVariant,
				)
			}
		}
	}
}
