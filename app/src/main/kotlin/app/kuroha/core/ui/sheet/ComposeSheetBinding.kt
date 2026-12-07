package app.kuroha.core.ui.sheet

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.viewbinding.ViewBinding

class ComposeSheetBinding(
	val composeView: ComposeView,
) : ViewBinding {

	override fun getRoot(): ComposeView = composeView

	companion object {
		fun inflate(
			inflater: LayoutInflater,
			parent: ViewGroup? = null,
			attachToParent: Boolean = false,
		): ComposeSheetBinding {
			val view = ComposeView(inflater.context).apply {
				layoutParams = ViewGroup.LayoutParams(
					ViewGroup.LayoutParams.MATCH_PARENT,
					ViewGroup.LayoutParams.WRAP_CONTENT,
				)
				setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			}
			if (attachToParent && parent != null) {
				parent.addView(view)
			}
			return ComposeSheetBinding(view)
		}
	}
}
