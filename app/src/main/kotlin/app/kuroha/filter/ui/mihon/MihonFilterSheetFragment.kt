package app.kuroha.filter.ui.mihon

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.viewModels
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.withCreationCallback
import app.kuroha.R
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.databinding.SheetListModeBinding
import app.kuroha.filter.ui.FilterCoordinator
import app.kuroha.settings.compose.KurohaTheme

@AndroidEntryPoint
class MihonFilterSheetFragment : BaseAdaptiveSheet<SheetListModeBinding>() {

	private val viewModel by viewModels<MihonFilterViewModel>(
		extrasProducer = {
			defaultViewModelCreationExtras.withCreationCallback<MihonFilterViewModel.Factory> { factory ->
				factory.create(FilterCoordinator.require(this))
			}
		},
	)

	override fun onApplyWindowInsets(v: android.view.View, insets: androidx.core.view.WindowInsetsCompat): androidx.core.view.WindowInsetsCompat = insets

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetListModeBinding {
		return SheetListModeBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		val filter = FilterCoordinator.require(this)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				val items by viewModel.items.collectAsState()
				val isLoading by viewModel.isLoading.collectAsState()
				val isEmpty by viewModel.isEmptyState.collectAsState()
				val snapshot by filter.observe().collectAsState(initial = filter.snapshot())
				val canReset = snapshot.listFilter.tags.isNotEmpty() || !snapshot.listFilter.query.isNullOrEmpty()

				Column(
					modifier = Modifier
						.fillMaxWidth()
						.navigationBarsPadding(),
				) {
					Box(
						modifier = Modifier
							.fillMaxWidth()
							.weight(1f, fill = false)
							.heightIn(min = 200.dp, max = 540.dp),
					) {
						MihonFilterContent(
							items = items,
							isLoading = isLoading,
							isEmpty = isEmpty,
							listener = viewModel,
							contentPadding = PaddingValues(bottom = 12.dp),
							onContentHeight = {},
							onScrolledDown = { isScrolledDown ->
								(dialog as? BottomSheetDialog)?.behavior?.isDraggable = !isScrolledDown
							},
						)
					}
					HorizontalDivider()
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 16.dp, vertical = 10.dp),
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						OutlinedButton(
							onClick = { viewModel.reset() },
							enabled = canReset,
							shape = RoundedCornerShape(50),
							modifier = Modifier.weight(1f),
						) {
							Text(text = stringResource(R.string.reset))
						}
						Button(
							onClick = { dismiss() },
							shape = RoundedCornerShape(50),
							modifier = Modifier.weight(1f),
						) {
							Text(text = stringResource(R.string.done))
						}
					}
				}
			}
		}
	}

	override fun onStart() {
		super.onStart()
		(dialog as? BottomSheetDialog)?.behavior?.state = BottomSheetBehavior.STATE_HALF_EXPANDED
	}
}
