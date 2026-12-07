package app.kuroha.settings.nav

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.prefs.NavItem
import app.kuroha.settings.compose.KurohaTheme
import app.kuroha.settings.nav.model.NavItemAddModel
import app.kuroha.settings.nav.model.NavItemConfigModel

@AndroidEntryPoint
class NavConfigFragment : Fragment() {

	private val viewModel by viewModels<NavConfigViewModel>()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					NavConfigScreen(viewModel = viewModel)
				}
			}
		}
	}

	override fun onResume() {
		super.onResume()
		activity?.setTitle(R.string.main_screen_sections)
	}
}

@Composable
private fun NavConfigScreen(viewModel: NavConfigViewModel) {
	val content by viewModel.content.collectAsState()
	val navModels = content.filterIsInstance<NavItemConfigModel>()
	val addModel = content.filterIsInstance<NavItemAddModel>().firstOrNull()
	var showAddDialog by remember { mutableStateOf(false) }

	if (showAddDialog) {
		val available = viewModel.availableItems
		AlertDialog(
			onDismissRequest = { showAddDialog = false },
			title = { Text(text = stringResource(R.string.add)) },
			text = {
				Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
					available.forEach { item: NavItem ->
						Surface(
							shape = RoundedCornerShape(12.dp),
							color = MaterialTheme.colorScheme.surfaceContainerLow,
							modifier = Modifier
								.fillMaxWidth()
								.clickable {
									viewModel.addItem(item)
									showAddDialog = false
								},
						) {
							Row(
								modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								Icon(
									painter = painterResource(item.icon),
									contentDescription = null,
									modifier = Modifier.size(22.dp),
								)
								Spacer(modifier = Modifier.width(12.dp))
								Text(
									text = stringResource(item.title),
									style = MaterialTheme.typography.bodyLarge,
								)
							}
						}
					}
				}
			},
			confirmButton = {},
			dismissButton = {
				TextButton(onClick = { showAddDialog = false }) {
					Text(text = stringResource(android.R.string.cancel))
				}
			},
		)
	}

	LazyColumn(
		contentPadding = PaddingValues(16.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp),
		modifier = Modifier
			.fillMaxSize()
			.navigationBarsPadding(),
	) {
		itemsIndexed(navModels, key = { _, model -> model.item.name }) { index, model ->
			Surface(
				shape = RoundedCornerShape(16.dp),
				color = MaterialTheme.colorScheme.surfaceContainerLow,
				modifier = Modifier.fillMaxWidth(),
			) {
				Row(
					modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
					verticalAlignment = Alignment.CenterVertically,
				) {
					Icon(
						painter = painterResource(model.item.icon),
						contentDescription = null,
						tint = MaterialTheme.colorScheme.primary,
						modifier = Modifier.size(24.dp),
					)
					Spacer(modifier = Modifier.width(12.dp))
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = stringResource(model.item.title),
							style = MaterialTheme.typography.bodyLarge,
						)
						if (model.disabledHintResId != 0) {
							Text(
								text = stringResource(model.disabledHintResId),
								style = MaterialTheme.typography.bodySmall,
								color = MaterialTheme.colorScheme.error,
							)
						}
					}
					IconButton(
						onClick = { viewModel.reorder(index, index - 1) },
						enabled = index > 0,
					) {
						Icon(
							painter = painterResource(R.drawable.ic_arrow_up),
							contentDescription = null,
						)
					}
					IconButton(
						onClick = { viewModel.reorder(index, index + 1) },
						enabled = index < navModels.lastIndex,
					) {
						Icon(
							painter = painterResource(R.drawable.ic_expand_more),
							contentDescription = null,
						)
					}
					IconButton(onClick = { viewModel.removeItem(model.item) }) {
						Icon(
							painter = painterResource(R.drawable.ic_close),
							contentDescription = stringResource(R.string.remove),
						)
					}
				}
			}
		}

		if (addModel != null && addModel.canAdd) {
			item(key = "add_button") {
				Button(
					onClick = { showAddDialog = true },
					shape = RoundedCornerShape(50),
					modifier = Modifier
						.fillMaxWidth()
						.padding(top = 6.dp),
				) {
					Icon(
						painter = painterResource(R.drawable.ic_add),
						contentDescription = null,
						modifier = Modifier.size(18.dp),
					)
					Spacer(modifier = Modifier.width(8.dp))
					Text(text = stringResource(R.string.add))
				}
			}
		}
	}
}
