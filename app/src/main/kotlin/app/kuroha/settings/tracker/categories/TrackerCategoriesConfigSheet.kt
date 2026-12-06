package app.kuroha.settings.tracker.categories

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.ui.sheet.SheetContentPadding
import app.kuroha.core.ui.sheet.SheetRows
import app.kuroha.core.util.ext.consume
import app.kuroha.databinding.SheetListModeBinding
import app.kuroha.settings.compose.KurohaTheme

@AndroidEntryPoint
class TrackerCategoriesConfigSheet : BaseAdaptiveSheet<SheetListModeBinding>() {

	private val viewModel by viewModels<TrackerCategoriesConfigViewModel>()

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): SheetListModeBinding {
		return SheetListModeBinding.inflate(inflater, container, false)
	}

	override fun onViewBindingCreated(binding: SheetListModeBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				SheetRows {
					TrackerCategoriesContent()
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

	@Composable
	private fun TrackerCategoriesContent() {
		val categories by viewModel.content.collectAsState()
		val colors = MaterialTheme.colorScheme

		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = SheetContentPadding)
				.padding(top = 12.dp, bottom = 20.dp),
		) {
			Text(
				text = stringResource(R.string.favourites_categories),
				style = MaterialTheme.typography.titleLarge,
				fontWeight = FontWeight.SemiBold,
			)
			Spacer(Modifier.height(12.dp))
			categories.forEach { category ->
				Surface(
					color = colors.surfaceContainerLow,
					shape = RoundedCornerShape(16.dp),
					modifier = Modifier
						.fillMaxWidth()
						.padding(vertical = 3.dp)
						.clickable { viewModel.toggleItem(category) },
				) {
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 12.dp, vertical = 8.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Checkbox(
							checked = category.isTrackingEnabled,
							onCheckedChange = null,
						)
						Text(
							text = category.title,
							style = MaterialTheme.typography.bodyLarge,
							modifier = Modifier
								.weight(1f)
								.padding(start = 8.dp),
						)
					}
				}
			}
		}
	}
}
