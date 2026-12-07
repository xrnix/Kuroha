package app.kuroha.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentFactory
import androidx.fragment.app.commit
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.transition.MaterialSharedAxis
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.MangaSource
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.compose.FragmentContainerHost
import app.kuroha.core.ui.compose.SupportActionBarHost
import app.kuroha.core.util.ext.buildBundle
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.settings.about.AboutSettingsFragment
import app.kuroha.settings.discord.DiscordSettingsFragment
import app.kuroha.settings.search.SettingsItem
import app.kuroha.settings.search.SettingsSearchFragment
import app.kuroha.settings.search.SettingsSearchViewModel
import app.kuroha.settings.sources.SourceSettingsFragment
import app.kuroha.settings.sources.SourcesSettingsFragment
import app.kuroha.settings.sources.manage.SourcesManageFragment
import app.kuroha.settings.tracker.TrackerSettingsFragment
import app.kuroha.sync.SyncFeature

@AndroidEntryPoint
class SettingsActivity :
	BaseComposeActivity(),
	PreferenceFragmentCompat.OnPreferenceStartFragmentCallback {

	private val viewModel: SettingsSearchViewModel by viewModels()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.onNavigateToPreference.observeEvent(this, ::navigateToPreference)

		getOrCreateFragmentContainer(R.id.container)
		getOrCreateFragmentContainer(R.id.container_search)
		setComposeContent {
			val isSearchActive by viewModel.isSearchActive.collectAsState()
			Scaffold(
				topBar = {
					SupportActionBarHost(
						activity = this,
						showHomeAsUp = true,
						showUpAsClose = false,
					)
				},
			) { padding ->
				Box(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					FragmentContainerHost(
						containerId = R.id.container,
						modifier = Modifier.fillMaxSize(),
					) {
						if (supportFragmentManager.findFragmentById(R.id.container) == null) {
							openDefaultFragment()
						}
					}

					if (isSearchActive) {
						Surface(
							color = MaterialTheme.colorScheme.surface,
							modifier = Modifier.fillMaxSize(),
						) {
							FragmentContainerHost(
								containerId = R.id.container_search,
								modifier = Modifier.fillMaxSize(),
							) {
								if (supportFragmentManager.findFragmentById(R.id.container_search) == null) {
									supportFragmentManager.commitNow {
										setReorderingAllowed(true)
										replace(R.id.container_search, SettingsSearchFragment::class.java, null)
									}
								}
							}
						}
					}
				}
			}
		}
	}

	override fun onPreferenceStartFragment(
		caller: PreferenceFragmentCompat,
		pref: Preference,
	): Boolean {
		val fragmentName = pref.fragment ?: return false
		openFragment(
			fragmentClass = FragmentFactory.loadFragmentClass(classLoader, fragmentName),
			args = pref.peekExtras(),
			isFromRoot = false,
		)
		return true
	}

	fun setSectionTitle(title: CharSequence?) {
		setTitle(title ?: getString(R.string.settings))
	}

	fun openFragment(fragmentClass: Class<out Fragment>, args: Bundle?, isFromRoot: Boolean) {
		viewModel.discardSearch()
		val fm = supportFragmentManager
		val current = fm.findFragmentById(R.id.container)
		current?.apply {
			exitTransition = MaterialSharedAxis(MaterialSharedAxis.X, true)
			reenterTransition = MaterialSharedAxis(MaterialSharedAxis.X, false)
		}
		val fragment = fm.fragmentFactory.instantiate(classLoader, fragmentClass.name).apply {
			arguments = args
			enterTransition = MaterialSharedAxis(MaterialSharedAxis.X, true)
			returnTransition = MaterialSharedAxis(MaterialSharedAxis.X, false)
		}
		fm.commit {
			setReorderingAllowed(true)
			replace(R.id.container, fragment)
			addToBackStack(null)
		}
	}

	private fun openDefaultFragment() {
		val fragment = when (intent?.action) {
			AppRouter.ACTION_READER -> ReaderSettingsFragment()
			AppRouter.ACTION_SUGGESTIONS -> SuggestionsSettingsFragment()
			AppRouter.ACTION_TRACKER -> TrackerSettingsFragment()
			AppRouter.ACTION_SYNC -> SyncFeature.createSettingsFragment()
			AppRouter.ACTION_SOURCES -> SourcesSettingsFragment()
			AppRouter.ACTION_MANAGE_SOURCES -> SourcesManageFragment()
			AppRouter.ACTION_MANAGE_DISCORD -> DiscordSettingsFragment()
			AppRouter.ACTION_PROXY -> ProxySettingsFragment()
			AppRouter.ACTION_MANAGE_DOWNLOADS -> DownloadsSettingsFragment()
			AppRouter.ACTION_SOURCE -> SourceSettingsFragment.newInstance(
				MangaSource(intent.getStringExtra(AppRouter.KEY_SOURCE)),
			)

			Intent.ACTION_VIEW -> {
				when (intent.data?.host) {
					HOST_ABOUT -> AboutSettingsFragment()
					else -> null
				}
			}

			else -> null
		} ?: RootSettingsFragment()
		supportFragmentManager.commit {
			setReorderingAllowed(true)
			replace(R.id.container, fragment)
		}
	}

	private fun navigateToPreference(item: SettingsItem) {
		val args = buildBundle(1) {
			putString(ARG_PREF_KEY, item.key)
		}
		openFragment(item.fragmentClass, args, true)
		app.kuroha.settings.compose.SettingsSearchHighlight.request(item.title.toString())
	}

	companion object {
		private const val HOST_ABOUT = "about"
		const val ARG_PREF_KEY = "pref_key"
	}
}
