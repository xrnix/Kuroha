package app.kuroha.core.ui.widgets

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.kuroha.R
import app.kuroha.settings.compose.KurohaTheme

class ZoomControl @JvmOverloads constructor(
	context: Context,
	attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

	var listener: ZoomControlListener? = null

	init {
		addView(
			ComposeView(context).apply {
				setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
				setContent {
					KurohaTheme {
						ZoomControlContent(
							onZoomIn = { listener?.onZoomIn() },
							onZoomOut = { listener?.onZoomOut() },
						)
					}
				}
			},
			LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT),
		)
	}

	interface ZoomControlListener {

		fun onZoomIn()

		fun onZoomOut()
	}
}

@Composable
private fun ZoomControlContent(
	onZoomIn: () -> Unit,
	onZoomOut: () -> Unit,
) {
	Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
		FilledTonalIconButton(onClick = onZoomIn) {
			Icon(
				painter = painterResource(R.drawable.ic_zoom_in),
				contentDescription = stringResource(R.string.zoom_in),
			)
		}
		FilledTonalIconButton(onClick = onZoomOut) {
			Icon(
				painter = painterResource(R.drawable.ic_zoom_out),
				contentDescription = stringResource(R.string.zoom_out),
			)
		}
	}
}
