package app.kuroha.settings

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentFactory
import androidx.fragment.app.FragmentManager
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
	private var detailSectionTitle by mutableStateOf<String?>(null)

	private val isDualPane: Boolean
		get() = resources.configuration.screenWidthDp >= 600

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		viewModel.onNavigateToPreference.observeEvent(this, ::navigateToPreference)

		getOrCreateFragmentContainer(R.id.container_master)
		getOrCreateFragmentContainer(R.id.container)
		getOrCreateFragmentContainer(R.id.container_search)
		setComposeContent {
			val isSearchActive by viewModel.isSearchActive.collectAsState()
			val dualPane = LocalConfiguration.current.screenWidthDp >= 600
			val cs = MaterialTheme.colorScheme

			if (dualPane) {
				// Matches layout-w600dp-land/activity_settings.xml:
				// Left master pane = 40% clamped to 320..400dp with its own toolbar; right detail pane = remaining width with section header
				Box(
					modifier = Modifier
						.fillMaxSize()
						.background(cs.background),
				) {
					Row(modifier = Modifier.fillMaxSize()) {
						Column(
							modifier = Modifier
								.weight(0.4f)
								.widthIn(min = 320.dp, max = 400.dp)
								.fillMaxHeight(),
						) {
							SupportActionBarHost(
								activity = this@SettingsActivity,
								showHomeAsUp = true,
								showUpAsClose = false,
							)
							FragmentContainerHost(
								containerId = R.id.container_master,
								modifier = Modifier
									.fillMaxWidth()
									.weight(1f),
							) {
								if (supportFragmentManager.findFragmentById(R.id.container_master) == null) {
									supportFragmentManager.commit {
										setReorderingAllowed(true)
										replace(R.id.container_master, RootSettingsFragment::class.java, null)
									}
								}
							}
						}

						VerticalDivider(thickness = 1.dp, color = cs.surfaceDim)

						Column(
							modifier = Modifier
								.weight(0.6f)
								.fillMaxHeight()
								.statusBarsPadding(),
						) {
							detailSectionTitle?.takeIf { it.isNotBlank() }?.let { header ->
								Text(
									text = header,
									style = MaterialTheme.typography.titleSmall,
									color = cs.onSurface,
									maxLines = 1,
									overflow = TextOverflow.Ellipsis,
									modifier = Modifier
										.fillMaxWidth()
										.padding(horizontal = 24.dp, vertical = 16.dp),
								)
							}
							FragmentContainerHost(
								containerId = R.id.container,
								modifier = Modifier
									.fillMaxWidth()
									.weight(1f),
							) {
								if (supportFragmentManager.findFragmentById(R.id.container) == null) {
									openDefaultFragment(dualPane = true)
								}
							}
						}
					}

					if (isSearchActive) {
						Surface(
							color = cs.surface,
							modifier = Modifier
								.fillMaxSize()
								.statusBarsPadding()
								.padding(top = 56.dp),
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
			} else {
				Scaffold(
					topBar = {
						SupportActionBarHost(
							activity = this@SettingsActivity,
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
								openDefaultFragment(dualPane = false)
							}
						}

						if (isSearchActive) {
							Surface(
								color = cs.surface,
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
	}

	override fun onPreferenceStartFragment(
		caller: PreferenceFragmentCompat,
		pref: Preference,
	): Boolean {
		val fragmentName = pref.fragment ?: return false
		openFragment(
			fragmentClass = FragmentFactory.loadFragmentClass(classLoader, fragmentName),
			args = pref.peekExtras(),
			isFromRoot = caller is RootSettingsFragment,
		)
		return true
	}

	fun setSectionTitle(title: CharSequence?) {
		if (isDualPane) {
			detailSectionTitle = title?.toString()
		} else {
			setTitle(title ?: getString(R.string.settings))
		}
	}

	fun openFragment(fragmentClass: Class<out Fragment>, args: Bundle?, isFromRoot: Boolean) {
		viewModel.discardSearch()
		val fm = supportFragmentManager
		val current = fm.findFragmentById(R.id.container)
		if (isDualPane && isFromRoot) {
			fm.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
		}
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
			if (!(isDualPane && isFromRoot)) {
				addToBackStack(null)
			}
		}
	}

	private fun openDefaultFragment(dualPane: Boolean) {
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
		} ?: if (dualPane) AppearanceSettingsFragment() else RootSettingsFragment()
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
