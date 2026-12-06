package app.kuroha.settings.search

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.settings.compose.KurohaTheme

@AndroidEntryPoint
class SettingsSearchFragment : Fragment() {

	private val viewModel: SettingsSearchViewModel by activityViewModels()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View {
		return ComposeView(requireContext()).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			setContent {
				KurohaTheme {
					SettingsSearchScreen(
						viewModel = viewModel,
						onItemClick = { viewModel.navigateToPreference(it) },
					)
				}
			}
		}
	}
}

@Composable
private fun SettingsSearchScreen(
	viewModel: SettingsSearchViewModel,
	onItemClick: (SettingsItem) -> Unit,
) {
	val items by viewModel.content.collectAsState()
	val listState = rememberLazyListState()

	LaunchedEffect(items.size) {
		listState.scrollToItem(0)
	}

	LazyColumn(
		state = listState,
		contentPadding = PaddingValues(16.dp),
		verticalArrangement = Arrangement.spacedBy(8.dp),
		modifier = Modifier
			.fillMaxSize()
			.imePadding()
			.navigationBarsPadding(),
	) {
		items(items, key = { "${it.fragmentClass.name}_${it.key}" }) { item ->
			Surface(
				shape = RoundedCornerShape(16.dp),
				color = MaterialTheme.colorScheme.surfaceContainerLow,
				modifier = Modifier
					.fillMaxWidth()
					.clickable { onItemClick(item) },
			) {
				Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
					Text(
						text = item.title.toString(),
						style = MaterialTheme.typography.bodyLarge,
						fontWeight = FontWeight.Medium,
					)
					if (item.breadcrumbs.isNotEmpty()) {
						Spacer(modifier = Modifier.height(2.dp))
						Text(
							text = item.breadcrumbs.joinToString(" › "),
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
						)
					}
				}
			}
		}
	}
}
