package app.kuroha.core.ui.util

import android.graphics.Rect
import android.view.View
import androidx.core.view.MenuProvider
import app.kuroha.core.ui.menu.MenuPopup
import app.kuroha.core.util.ext.HapticEffect
import app.kuroha.core.util.ext.adjustPopupMenuIcons
import app.kuroha.core.util.ext.hapticFeedback
import app.kuroha.core.util.ext.setOptionalIconsVisibleCompat

class PopupMenuMediator(
	private val provider: MenuProvider,
) : View.OnLongClickListener, View.OnContextClickListener {

	override fun onContextClick(v: View): Boolean = onLongClick(v)

	override fun onLongClick(v: View): Boolean = show(v, bounds = null)

	fun show(v: View, bounds: Rect? = null): Boolean {
		val menu = MenuPopup(v, bounds)
		menu.menu.setOptionalIconsVisibleCompat(true)
		provider.onCreateMenu(menu.menu, menu.menuInflater)
		provider.onPrepareMenu(menu.menu)
		if (!menu.menu.hasVisibleItems()) {
			return false
		}
		menu.menu.adjustPopupMenuIcons(v.resources)
		v.hapticFeedback(HapticEffect.LONG_PRESS)
		menu.setForceShowIcon(true)
		menu.setOnMenuItemClickListener(provider::onMenuItemSelected)
		menu.setOnDismissListener { provider.onMenuClosed(menu.menu) }
		menu.show()
		return true
	}

	fun attach(view: View) {
		view.setOnLongClickListener(this)
		view.setOnContextClickListener(this)
	}
}
