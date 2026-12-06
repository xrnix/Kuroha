package app.kuroha.filter.ui.tags

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.withCreationCallback
import app.kuroha.R
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.ui.sheet.BaseAdaptiveSheet
import app.kuroha.core.ui.sheet.SheetContentPadding
import app.kuroha.core.ui.sheet.SheetRows
import app.kuroha.core.util.ext.consume
import app.kuroha.databinding.SheetListModeBinding
import app.kuroha.filter.ui.FilterCoordinator
import app.kuroha.filter.ui.model.TagCatalogItem
import app.kuroha.settings.compose.KurohaTheme

@AndroidEntryPoint
class TagsCatalogSheet : BaseAdaptiveSheet<SheetListModeBinding>() {

	private val viewModel by viewModels<TagsCatalogViewModel>(
		extrasProducer = {
			defaultViewModelCreationExtras.withCreationCallback<TagsCatalogViewModel.Factory> { factory ->
				factory.create(
					filter = FilterCoordinator.require(this),
					isExcludeTag = requireArguments().getBoolean(AppRouter.KEY_EXCLUDE),
				)
			}
		},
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
					TagsCatalogContent()
				}
			}
		}
		disableFitToContents()
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		viewBinding?.scrollView?.updatePadding(
			bottom = insets.getInsets(typeMask).bottom,
		)
		return insets.consume(v, typeMask, bottom = true)
	}

	@OptIn(ExperimentalLayoutApi::class)
	@Composable
	private fun TagsCatalogContent() {
		val items by viewModel.content.collectAsState()
		val query by viewModel.searchQuery.collectAsState()
		val colors = MaterialTheme.colorScheme
		val tagItems = items.filterIsInstance<TagCatalogItem>()

		Column(
			modifier = Modifier
				.fillMaxWidth()
				.padding(horizontal = SheetContentPadding)
				.padding(top = 12.dp, bottom = 20.dp),
		) {
			OutlinedTextField(
				value = query,
				onValueChange = { viewModel.searchQuery.value = it },
				label = { Text(stringResource(R.string.search)) },
				singleLine = true,
				shape = RoundedCornerShape(20.dp),
				modifier = Modifier.fillMaxWidth(),
			)
			Spacer(Modifier.height(12.dp))
			FlowRow(
				horizontalArrangement = Arrangement.spacedBy(8.dp),
				verticalArrangement = Arrangement.spacedBy(6.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				tagItems.forEach { item ->
					FilterChip(
						selected = item.isChecked,
						onClick = { viewModel.handleTagClick(item.tag, item.isChecked) },
						label = {
							Text(
								text = item.tag.title,
								fontWeight = if (item.isChecked) FontWeight.SemiBold else FontWeight.Normal,
							)
						},
						leadingIcon = if (item.isChecked) {
							{
								Icon(
									painter = painterResource(R.drawable.ic_check),
									contentDescription = null,
									modifier = Modifier.size(16.dp),
								)
							}
						} else {
							null
						},
						shape = RoundedCornerShape(50),
						colors = FilterChipDefaults.filterChipColors(
							containerColor = colors.surfaceContainer,
							labelColor = colors.onSurfaceVariant,
							selectedContainerColor = colors.primary,
							selectedLabelColor = colors.onPrimary,
							selectedLeadingIconColor = colors.onPrimary,
						),
						border = null,
					)
				}
			}
		}
	}
}
