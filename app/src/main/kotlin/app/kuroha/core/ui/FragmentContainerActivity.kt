package app.kuroha.core.ui

import android.os.Bundle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.fragment.app.Fragment
import androidx.fragment.app.commit
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.ui.compose.FragmentContainerHost
import app.kuroha.core.ui.compose.SupportActionBarHost

@AndroidEntryPoint
abstract class FragmentContainerActivity(private val fragmentClass: Class<out Fragment>) :
	BaseComposeActivity() {

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		getOrCreateFragmentContainer(R.id.container)
		setComposeContent {
			Scaffold(
				topBar = {
					SupportActionBarHost(
						activity = this,
						showHomeAsUp = true,
						showUpAsClose = false,
					)
				},
			) { padding ->
				FragmentContainerHost(
					containerId = R.id.container,
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					val fm = supportFragmentManager
					if (fm.findFragmentById(R.id.container) == null) {
						fm.commit {
							setReorderingAllowed(true)
							replace(R.id.container, fragmentClass, getFragmentExtras())
						}
					}
				}
			}
		}
	}

	protected open fun getFragmentExtras(): Bundle? = intent.extras
}
