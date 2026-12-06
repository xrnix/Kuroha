package app.kuroha.settings.about.changelog

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import com.google.android.material.textview.MaterialTextView
import dagger.hilt.android.AndroidEntryPoint
import io.noties.markwon.Markwon
import app.kuroha.R
import app.kuroha.core.exceptions.resolve.DialogErrorObserver
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.settings.compose.KurohaTheme

@AndroidEntryPoint
class ChangelogFragment : Fragment() {

	private val viewModel: ChangelogViewModel by viewModels()

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				ChangelogScreen()
			}
		}
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		super.onViewCreated(view, savedInstanceState)
		viewModel.onError.observeEvent(viewLifecycleOwner, DialogErrorObserver(view, this))
	}

	override fun onResume() {
		super.onResume()
		activity?.setTitle(R.string.changelog)
	}

	@Composable
	private fun ChangelogScreen() {
		val isLoading by viewModel.isLoading.collectAsState()
		val rawMarkdown by viewModel.changelog.collectAsState()
		val context = LocalContext.current
		val markwon = remember(context) { Markwon.create(context) }
		val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
		val linkColor = MaterialTheme.colorScheme.primary.toArgb()

		Box(modifier = Modifier.fillMaxSize()) {
			if (isLoading && rawMarkdown == null) {
				LoadingIndicator(modifier = Modifier.align(Alignment.Center))
			} else if (rawMarkdown != null) {
				val spanned = remember(rawMarkdown) { markwon.toMarkdown(rawMarkdown.orEmpty()) }
				AndroidView(
					factory = { ctx ->
						MaterialTextView(ctx).apply {
							setTextColor(textColor)
							setLinkTextColor(linkColor)
							setTextIsSelectable(true)
						}
					},
					update = { tv ->
						tv.setTextColor(textColor)
						tv.setLinkTextColor(linkColor)
						markwon.setParsedMarkdown(tv, spanned)
					},
					modifier = Modifier
						.fillMaxWidth()
						.verticalScroll(rememberScrollState())
						.padding(horizontal = 16.dp, vertical = 16.dp),
				)
			}
		}
	}
}
