package app.kuroha.core.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import dagger.hilt.android.EntryPointAccessors
import app.kuroha.R
import app.kuroha.settings.compose.KurohaTheme

abstract class BaseComposeActivity : AppCompatActivity() {

	override fun attachBaseContext(newBase: Context) {
		val settings = EntryPointAccessors.fromApplication<BaseActivityEntryPoint>(newBase.applicationContext).settings
		super.attachBaseContext(applyUiScale(newBase, settings))
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		val settings = EntryPointAccessors.fromApplication<BaseActivityEntryPoint>(applicationContext).settings
		setTheme(settings.colorScheme.styleResId)
		if (settings.isAmoledTheme) {
			setTheme(R.style.ThemeOverlay_Kotatsu_Amoled)
		}
		enableEdgeToEdge()
		super.onCreate(savedInstanceState)
	}

	protected fun setComposeContent(content: @Composable () -> Unit) {
		setContent {
			KurohaTheme(content = content)
		}
	}
}
