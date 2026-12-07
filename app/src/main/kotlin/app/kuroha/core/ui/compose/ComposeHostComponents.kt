package app.kuroha.core.ui.compose

import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnAttach
import androidx.fragment.app.FragmentContainerView
import com.google.android.material.appbar.MaterialToolbar
import app.kuroha.R
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ext.findActivity

@Composable
fun SupportActionBarHost(
	activity: AppCompatActivity,
	showHomeAsUp: Boolean = true,
	showUpAsClose: Boolean = false,
	modifier: Modifier = Modifier,
	onToolbarCreated: ((MaterialToolbar) -> Unit)? = null,
) {
	val surfaceColor = MaterialTheme.colorScheme.surface.toArgb()
	val onSurfaceColor = MaterialTheme.colorScheme.onSurface.toArgb()
	AndroidView(
		factory = { ctx ->
			MaterialToolbar(ctx).apply {
				id = R.id.toolbar
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				setBackgroundColor(surfaceColor)
				setTitleTextColor(onSurfaceColor)
				setSubtitleTextColor(onSurfaceColor)
				this.title = activity.title
				activity.setSupportActionBar(this)
				activity.supportActionBar?.apply {
					setDisplayHomeAsUpEnabled(showHomeAsUp)
					if (showUpAsClose) {
						setHomeAsUpIndicator(R.drawable.ic_close)
					}
				}
				setNavigationOnClickListener {
					activity.onBackPressedDispatcher.onBackPressed()
				}
				onToolbarCreated?.invoke(this)
			}
		},
		modifier = modifier
			.fillMaxWidth()
			.statusBarsPadding(),
	)
}

@Composable
fun FragmentContainerHost(
	containerId: Int,
	modifier: Modifier = Modifier,
	onContainerReady: (FragmentContainerView) -> Unit,
) {
	AndroidView(
		factory = { ctx ->
			val activity = ctx.findActivity() as? BaseComposeActivity
			val container = activity?.getOrCreateFragmentContainer(containerId)
				?: FragmentContainerView(ctx).apply {
					id = containerId
					layoutParams = ViewGroup.LayoutParams(
						ViewGroup.LayoutParams.MATCH_PARENT,
						ViewGroup.LayoutParams.MATCH_PARENT,
					)
				}
			container.apply {
				doOnAttach {
					onContainerReady(this)
				}
			}
		},
		modifier = modifier,
	)
}
