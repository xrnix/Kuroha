package app.kuroha.main.ui.welcome

import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.titleResId
import app.kuroha.core.nav.router
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.ui.sheet.SheetContentPadding
import app.kuroha.core.ui.sheet.SheetRows
import app.kuroha.core.util.ext.consume
import app.kuroha.core.util.ext.getDisplayName
import app.kuroha.core.util.ext.tryLaunch
import app.kuroha.databinding.SheetListModeBinding
import app.kuroha.settings.compose.KurohaTheme

@AndroidEntryPoint
class WelcomeSheet : BaseAdaptiveSheet<SheetListModeBinding>(), ActivityResultCallback<Uri?> {

	private val viewModel by viewModels<WelcomeViewModel>()

	private val backupSelectCall = registerForActivityResult(
		ActivityResultContracts.OpenDocument(),
		this,
	)

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetListModeBinding {
		return SheetListModeBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				SheetRows {
					WelcomeSheetContent()
				}
			}
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		viewBinding?.scrollView?.updatePadding(
			bottom = insets.getInsets(typeMask).bottom,
		)
		return insets.consume(v, typeMask, bottom = true)
	}

	override fun onActivityResult(result: Uri?) {
		if (result != null) {
			router.showBackupRestoreDialog(result)
		}
	}

	@OptIn(ExperimentalLayoutApi::class)
	@Composable
	private fun WelcomeSheetContent() {
		val locales by viewModel.locales.collectAsState()
		val types by viewModel.types.collectAsState()
		val colors = MaterialTheme.colorScheme
		val context = LocalContext.current

		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = SheetContentPadding)
				.padding(top = 12.dp, bottom = 20.dp),
		) {
			Text(
				text = stringResource(R.string.welcome),
				style = MaterialTheme.typography.titleLarge,
				fontWeight = FontWeight.SemiBold,
			)
			Spacer(Modifier.height(14.dp))
			Text(
				text = stringResource(R.string.languages),
				style = MaterialTheme.typography.labelLarge,
				color = colors.primary,
				fontWeight = FontWeight.SemiBold,
			)
			Spacer(Modifier.height(8.dp))
			FlowRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				locales.availableItems.forEach { locale ->
					val selected = locale in locales.selectedItems
					FilterChip(
						selected = selected,
						onClick = { viewModel.setLocaleChecked(locale, !selected) },
						label = { Text(locale.getDisplayName(context)) },
						shape = RoundedCornerShape(50),
						colors = FilterChipDefaults.filterChipColors(
							containerColor = colors.surfaceContainer,
							selectedContainerColor = colors.primary,
							selectedLabelColor = colors.onPrimary,
						),
						border = null,
					)
				}
			}
			Spacer(Modifier.height(14.dp))
			Text(
				text = stringResource(R.string.content_types),
				style = MaterialTheme.typography.labelLarge,
				color = colors.primary,
				fontWeight = FontWeight.SemiBold,
			)
			Spacer(Modifier.height(8.dp))
			FlowRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				types.availableItems.forEach { type ->
					val selected = type in types.selectedItems
					FilterChip(
						selected = selected,
						onClick = { viewModel.setTypeChecked(type, !selected) },
						label = { Text(stringResource(type.titleResId)) },
						shape = RoundedCornerShape(50),
						colors = FilterChipDefaults.filterChipColors(
							containerColor = colors.surfaceContainer,
							selectedContainerColor = colors.primary,
							selectedLabelColor = colors.onPrimary,
						),
						border = null,
					)
				}
			}
			Spacer(Modifier.height(16.dp))
			FlowRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				AssistChip(
					onClick = {
						if (!backupSelectCall.tryLaunch(arrayOf("*/*"))) {
							Toast.makeText(context, R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
						}
					},
					label = { Text(stringResource(R.string.restore_backup)) },
					shape = RoundedCornerShape(50),
				)
				AssistChip(
					onClick = { router.openSyncSettings() },
					label = { Text(stringResource(R.string.sync)) },
					shape = RoundedCornerShape(50),
				)
				AssistChip(
					onClick = { router.openDirectoriesSettings() },
					label = { Text(stringResource(R.string.local_manga_directories)) },
					shape = RoundedCornerShape(50),
				)
			}
		}
	}
}
