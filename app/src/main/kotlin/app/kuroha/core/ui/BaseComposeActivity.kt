package app.kuroha.core.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.CallSuper
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ActionMode
import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentContainerView
import app.kuroha.R
import app.kuroha.core.exceptions.resolve.ExceptionResolver
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.ui.util.ActionModeDelegate
import app.kuroha.main.ui.protect.ScreenshotPolicyHelper
import app.kuroha.settings.compose.KurohaTheme
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

interface ActionModeDelegateOwner {
	val actionModeDelegate: ActionModeDelegate
}

abstract class BaseComposeActivity :
	AppCompatActivity(),
	ActionModeDelegateOwner,
	ScreenshotPolicyHelper.ContentContainer {

	override val actionModeDelegate = ActionModeDelegate()

	protected lateinit var exceptionResolver: ExceptionResolver
		private set

	private lateinit var entryPoint: BaseActivityEntryPoint
	private val registeredFragmentContainers = mutableMapOf<Int, FragmentContainerView>()

	/**
	 * If true (default), apply the app's color-scheme theme overlay and edge-to-edge on top of
	 * the manifest theme. Override to false for translucent/hidden activities.
	 */
	protected open val applyColorSchemeTheme: Boolean = true

	internal fun getOrCreateFragmentContainer(@IdRes id: Int): FragmentContainerView {
		return registeredFragmentContainers.getOrPut(id) {
			FragmentContainerView(this).apply {
				this.id = id
				layoutParams = android.view.ViewGroup.LayoutParams(
					android.view.ViewGroup.LayoutParams.MATCH_PARENT,
					android.view.ViewGroup.LayoutParams.MATCH_PARENT,
				)
			}
		}.also { existing ->
			(existing.parent as? android.view.ViewGroup)?.removeView(existing)
		}
	}

	internal fun registerFragmentContainer(@IdRes id: Int, container: FragmentContainerView) {
		registeredFragmentContainers[id] = container
	}

	@Suppress("UNCHECKED_CAST")
	override fun <T : View?> findViewById(@IdRes id: Int): T {
		val found = super.findViewById<T>(id)
		if (found != null) return found
		return registeredFragmentContainers[id] as T
	}

	override fun attachBaseContext(newBase: Context) {
		entryPoint = EntryPointAccessors.fromApplication<BaseActivityEntryPoint>(newBase.applicationContext)
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
			AppCompatDelegate.setApplicationLocales(entryPoint.settings.appLocales)
		}
		super.attachBaseContext(applyUiScale(newBase, entryPoint.settings))
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		val settings = entryPoint.settings
		if (applyColorSchemeTheme) {
			setTheme(settings.colorScheme.styleResId)
			if (settings.isAmoledTheme) {
				setTheme(R.style.ThemeOverlay_Kotatsu_Amoled)
			}
			enableEdgeToEdge()
		}
		putDataToExtras(intent)
		exceptionResolver = entryPoint.exceptionResolverFactory.create(this)
		super.onCreate(savedInstanceState)
	}

	override fun onPostCreate(savedInstanceState: Bundle?) {
		super.onPostCreate(savedInstanceState)
		onBackPressedDispatcher.addCallback(actionModeDelegate)
	}

	override fun onDestroy() {
		registeredFragmentContainers.clear()
		super.onDestroy()
	}

	override fun onNewIntent(intent: Intent) {
		putDataToExtras(intent)
		super.onNewIntent(intent)
	}

	override fun onSupportNavigateUp(): Boolean {
		val fm = supportFragmentManager
		if (fm.isStateSaved) {
			return false
		}
		if (fm.backStackEntryCount > 0) {
			fm.popBackStack()
		} else {
			finishAfterTransition()
		}
		return true
	}

	@CallSuper
	override fun onSupportActionModeStarted(mode: ActionMode) {
		super.onSupportActionModeStarted(mode)
		actionModeDelegate.onSupportActionModeStarted(mode, window)
	}

	@CallSuper
	override fun onSupportActionModeFinished(mode: ActionMode) {
		super.onSupportActionModeFinished(mode)
		actionModeDelegate.onSupportActionModeFinished(mode, window)
	}

	override fun isNsfwContent(): Flow<Boolean> = flowOf(false)

	protected fun setComposeContent(content: @Composable () -> Unit) {
		setContent {
			KurohaTheme(content = content)
		}
	}

	private fun putDataToExtras(intent: Intent?) {
		intent?.putExtra(AppRouter.KEY_DATA, intent.data)
	}
}
