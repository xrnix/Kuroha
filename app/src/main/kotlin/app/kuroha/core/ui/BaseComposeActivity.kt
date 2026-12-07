package app.kuroha.core.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.CallSuper
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.view.ActionMode
import androidx.compose.runtime.Composable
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

	/**
	 * If true (default), apply the app's color-scheme theme overlay and edge-to-edge on top of
	 * the manifest theme. Override to false for translucent/hidden activities.
	 */
	protected open val applyColorSchemeTheme: Boolean = true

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
