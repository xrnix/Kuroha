package org.koitharu.kotatsu.core.ui.util

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.ViewGroup
import android.view.Window
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.view.ActionMode
import androidx.appcompat.widget.ActionBarContextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.koitharu.kotatsu.core.util.ext.getThemeColor
import com.google.android.material.R as materialR

class ActionModeDelegate : OnBackPressedCallback(false) {

	private var activeActionMode: ActionMode? = null
	private var listeners: MutableList<ActionModeListener>? = null
	private var defaultStatusBarColor = Color.TRANSPARENT

	val isActionModeStarted: Boolean
		get() = activeActionMode != null

	override fun handleOnBackPressed() {
		finishActionMode()
	}

	fun onSupportActionModeStarted(mode: ActionMode, window: Window?) {
		activeActionMode = mode
		isEnabled = true
		listeners?.forEach { it.onActionModeStarted(mode) }
		if (window != null) {
			val ctx = window.context
			val density = ctx.resources.displayMetrics.density
			val surfaceColor = ctx.getThemeColor(materialR.attr.colorSurfaceContainerHigh)
			val strokeColor = ColorUtils.setAlphaComponent(
				ctx.getThemeColor(materialR.attr.colorOutlineVariant),
				(255 * 0.45f).toInt(),
			)
			defaultStatusBarColor = window.statusBarColor
			window.statusBarColor = Color.TRANSPARENT
			val insets = ViewCompat.getRootWindowInsets(window.decorView)
				?.getInsets(WindowInsetsCompat.Type.systemBars()) ?: return
			window.decorView.findViewById<ActionBarContextView?>(androidx.appcompat.R.id.action_mode_bar)?.apply {
				val pill = GradientDrawable().apply {
					shape = GradientDrawable.RECTANGLE
					cornerRadius = 28f * density
					setColor(surfaceColor)
					setStroke((1f * density).toInt().coerceAtLeast(1), strokeColor)
				}
				background = pill
				clipToOutline = true
				elevation = 6f * density
				val hMargin = (12f * density).toInt()
				val vMargin = (6f * density).toInt()
				val hPad = (8f * density).toInt()
				updatePadding(left = hPad, right = hPad)
				updateLayoutParams<ViewGroup.MarginLayoutParams> {
					topMargin = insets.top + vMargin
					leftMargin = insets.left + hMargin
					rightMargin = insets.right + hMargin
				}
			}
		}
	}

	fun onSupportActionModeFinished(mode: ActionMode, window: Window?) {
		activeActionMode = null
		isEnabled = false
		listeners?.forEach { it.onActionModeFinished(mode) }
		if (window != null) {
			window.statusBarColor = defaultStatusBarColor
		}
	}

	fun addListener(listener: ActionModeListener) {
		if (listeners == null) {
			listeners = ArrayList()
		}
		checkNotNull(listeners).add(listener)
	}

	fun removeListener(listener: ActionModeListener) {
		listeners?.remove(listener)
	}

	fun addListener(listener: ActionModeListener, owner: LifecycleOwner) {
		addListener(listener)
		owner.lifecycle.addObserver(ListenerLifecycleObserver(listener))
	}

	fun finishActionMode() {
		activeActionMode?.finish()
	}

	private inner class ListenerLifecycleObserver(
		private val listener: ActionModeListener,
	) : DefaultLifecycleObserver {

		override fun onDestroy(owner: LifecycleOwner) {
			super.onDestroy(owner)
			removeListener(listener)
		}
	}
}
