package app.kuroha.list.ui.size

import android.view.View
import android.widget.TextView
import app.kuroha.core.ui.widgets.IconsView
import app.kuroha.history.ui.util.ReadingProgressView

interface ItemSizeResolver {

	val cellWidth: Int

	fun attachToView(
		view: View,
		textView: TextView?,
		progressView: ReadingProgressView?,
		iconsView: IconsView? = null,
	)
}
