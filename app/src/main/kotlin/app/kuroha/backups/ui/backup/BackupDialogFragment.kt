package app.kuroha.backups.ui.backup

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.viewModels
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.ui.ComposeAlertDialogFragment
import app.kuroha.core.ui.dialog.ExpressiveDialogCard
import app.kuroha.core.ui.dialog.ExpressivePillButton
import app.kuroha.core.util.ext.getDisplayMessage
import app.kuroha.core.util.ext.observeEvent

@AndroidEntryPoint
class BackupDialogFragment : ComposeAlertDialogFragment() {

	private val viewModel by viewModels<BackupViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		isCancelable = false
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.onBackupDone.observeEvent(viewLifecycleOwner, ::onBackupDone)
		viewModel.onError.observeEvent(viewLifecycleOwner, ::onError)
	}

	@Composable
	override fun Content() {
		val progress by viewModel.progress.collectAsState()

		ExpressiveDialogCard(
			icon = painterResource(R.drawable.ic_backup_restore),
			title = stringResource(R.string.create_backup),
			message = stringResource(R.string.processing_),
			footer = {
				ExpressivePillButton(
					text = stringResource(android.R.string.cancel),
					primary = false,
				) {
					dismiss()
				}
			},
		) {
			Spacer(Modifier.height(8.dp))
			if (progress.isIndeterminate || progress.total <= 0) {
				LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
			} else {
				LinearProgressIndicator(
					progress = { (progress.progress.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) },
					modifier = Modifier.fillMaxWidth(),
				)
			}
		}
	}

	private fun onError(e: Throwable) {
		MaterialAlertDialogBuilder(context ?: return)
			.setNegativeButton(R.string.close, null)
			.setTitle(R.string.error)
			.setMessage(e.getDisplayMessage(resources))
			.show()
		dismiss()
	}

	private fun onBackupDone(uri: Uri) {
		Toast.makeText(requireContext(), R.string.backup_saved, Toast.LENGTH_SHORT).show()
		dismiss()
	}
}
