package app.kuroha.main.ui.owners

import android.view.View

interface BottomNavOwner {

	val bottomNav: View?

	/** A still view at the top of the nav bar's resting spot, so snackbars never end up under the bar. */
	val snackbarAnchor: View?
}
