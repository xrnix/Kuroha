package app.kuroha.favourites.ui.categories

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.ui.sheet.ComposeSheetBinding
import app.kuroha.favourites.domain.model.CategoriesOrder
import app.kuroha.list.ui.sort.SortRow
import app.kuroha.settings.compose.KurohaTheme

/** Order of the favourite categories themselves, opened from the categories manager. */
@AndroidEntryPoint
class CategoriesOrderSheet : BaseAdaptiveSheet<ComposeSheetBinding>() {

	private val viewModel by viewModels<CategoriesOrderViewModel>()

	override fun onCreateViewBinding(
		inflater: LayoutInflater,
		container: ViewGroup?,
	) = ComposeSheetBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: ComposeSheetBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		binding.composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		binding.composeView.setContent {
			KurohaTheme {
				Content()
			}
		}
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat = insets

	@Composable
	private fun Content() {
		val current by viewModel.order.collectAsState()
		Column(
			modifier = Modifier
				.navigationBarsPadding()
				.padding(vertical = 8.dp),
		) {
			Text(
				text = stringResource(R.string.category_order),
				style = MaterialTheme.typography.titleMedium,
				modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
			)
			CategoriesOrder.Type.entries.forEach { type ->
				SortRow(
					title = stringResource(type.titleResId),
					isSelected = current.type == type,
					isAscending = current.isAscending,
					hasDirection = type != CategoriesOrder.Type.RANDOM,
					onClick = { viewModel.onTypeClick(type) },
				)
			}
		}
	}
}
