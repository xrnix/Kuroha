package app.kuroha.filter.ui.mihon

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.withCreationCallback
import app.kuroha.R
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.ui.sheet.ComposeSheetBinding
import app.kuroha.filter.ui.FilterCoordinator
import app.kuroha.filter.ui.mihon.model.SortOptionModel
import app.kuroha.filter.ui.mihon.model.SortSectionModel
import app.kuroha.list.ui.sort.SortRow
import app.kuroha.settings.compose.KurohaTheme

@AndroidEntryPoint
class MihonSortSheet : BaseAdaptiveSheet<ComposeSheetBinding>() {

	private val viewModel by viewModels<MihonSortViewModel>(
		extrasProducer = {
			defaultViewModelCreationExtras.withCreationCallback<MihonSortViewModel.Factory> { factory ->
				factory.create(FilterCoordinator.require(this))
			}
		},
	)

	override fun onCreateViewBinding(inflater: LayoutInflater, container: ViewGroup?): ComposeSheetBinding {
		return ComposeSheetBinding.inflate(inflater, container, false)
	}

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
		val items by viewModel.content.collectAsState()
		Column(
			modifier = Modifier
				.navigationBarsPadding()
				.verticalScroll(rememberScrollState())
				.padding(vertical = 8.dp),
		) {
			Text(
				text = stringResource(R.string.sort_order),
				style = MaterialTheme.typography.titleMedium,
				modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
			)
			items.forEach { item ->
				when (item) {
					is SortSectionModel -> {
						Row(
							modifier = Modifier
								.fillMaxWidth()
								.clickable { viewModel.onSectionClick() }
								.padding(horizontal = 20.dp, vertical = 12.dp),
							verticalAlignment = Alignment.CenterVertically,
						) {
							Text(
								text = item.title,
								style = MaterialTheme.typography.labelLarge,
								color = MaterialTheme.colorScheme.primary,
								modifier = Modifier.weight(1f),
							)
							Icon(
								painter = painterResource(if (item.isExpanded) R.drawable.ic_arrow_up else R.drawable.ic_arrow_down),
								contentDescription = null,
								tint = MaterialTheme.colorScheme.primary,
							)
						}
					}
					is SortOptionModel -> {
						SortRow(
							title = item.title,
							isSelected = item.indicator != SortOptionModel.Indicator.NONE,
							isAscending = item.indicator == SortOptionModel.Indicator.ASCENDING,
							hasDirection = item.indicator == SortOptionModel.Indicator.ASCENDING ||
								item.indicator == SortOptionModel.Indicator.DESCENDING,
							onClick = { viewModel.onOptionClick(item) },
						)
					}
				}
			}
		}
	}
}
