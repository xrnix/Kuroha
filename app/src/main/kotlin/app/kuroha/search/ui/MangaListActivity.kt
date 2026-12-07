package app.kuroha.search.ui

import android.content.res.Configuration
import android.os.Bundle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.commit
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.model.LocalMangaSource
import app.kuroha.core.model.MangaSource
import app.kuroha.core.model.getTitle
import app.kuroha.core.model.parcelable.ParcelableMangaListFilter
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.compose.FragmentContainerHost
import app.kuroha.core.ui.compose.SupportActionBarHost
import app.kuroha.core.ui.model.titleRes
import app.kuroha.core.util.ext.getParcelableExtraCompat
import app.kuroha.core.util.ext.getSerializableExtraCompat
import app.kuroha.core.util.ext.observe
import app.kuroha.filter.ui.FilterCoordinator
import app.kuroha.filter.ui.FilterHeaderFragment
import app.kuroha.list.ui.preview.PreviewFragment
import app.kuroha.local.ui.LocalListFragment
import app.kuroha.remotelist.ui.RemoteListFragment
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaListFilter
import org.koitharu.kotatsu.parsers.model.SortOrder

@AndroidEntryPoint
class MangaListActivity :
	BaseComposeActivity(),
	FilterCoordinator.Owner {

	override val filterCoordinator: FilterCoordinator
		get() = checkNotNull(findFilterOwner()) {
			"Cannot find FilterCoordinator.Owner fragment in ${supportFragmentManager.fragments}"
		}.filterCoordinator

	private lateinit var source: MangaSource
	private var isFilterHeaderVisibleState by mutableStateOf(true)
	private var sortOrderTitleRes by mutableStateOf(0)
	private var previewManga by mutableStateOf<Manga?>(null)

	private val isDualPane: Boolean
		get() = resources.configuration.screenWidthDp >= 600 &&
			resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val filter = intent.getParcelableExtraCompat<ParcelableMangaListFilter>(AppRouter.KEY_FILTER)?.filter
		val sortOrder = intent.getSerializableExtraCompat<SortOrder>(AppRouter.KEY_SORT_ORDER)
		source = MangaSource(intent.getStringExtra(AppRouter.KEY_SOURCE))
		title = source.getTitle(this)

		getOrCreateFragmentContainer(R.id.container)
		getOrCreateFragmentContainer(R.id.container_filter_header)
		getOrCreateFragmentContainer(R.id.container_preview)
		setComposeContent {
			val cfg = LocalConfiguration.current
			val wideLandscape = cfg.screenWidthDp >= 600 && cfg.orientation == Configuration.ORIENTATION_LANDSCAPE
			Scaffold(
				topBar = {
					Column(modifier = Modifier.fillMaxWidth()) {
						SupportActionBarHost(
							activity = this@MangaListActivity,
							showHomeAsUp = true,
							showUpAsClose = false,
						)
						if (isFilterHeaderVisibleState) {
							Row(
								modifier = Modifier
									.fillMaxWidth()
									.height(52.dp),
								verticalAlignment = Alignment.CenterVertically,
							) {
								if (sortOrderTitleRes != 0) {
									FilledTonalButton(
										onClick = { router.showFilterSheet() },
										shape = RoundedCornerShape(50),
										contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
										modifier = Modifier.padding(start = 12.dp, end = 4.dp),
									) {
										androidx.compose.material3.Icon(
											painter = androidx.compose.ui.res.painterResource(R.drawable.ic_filter_menu),
											contentDescription = null,
											modifier = Modifier.padding(end = 6.dp),
										)
										Text(text = stringResource(sortOrderTitleRes), maxLines = 1)
									}
								}
								FragmentContainerHost(
									containerId = R.id.container_filter_header,
									modifier = Modifier
										.weight(1f)
										.height(52.dp),
								) {
									if (findFilterOwner() != null &&
										supportFragmentManager.findFragmentById(R.id.container_filter_header) == null
									) {
										supportFragmentManager.commit {
											setReorderingAllowed(true)
											replace(R.id.container_filter_header, FilterHeaderFragment::class.java, null)
										}
									}
								}
							}
						}
					}
				},
			) { padding ->
				Row(
					modifier = Modifier
						.fillMaxSize()
						.padding(padding),
				) {
					FragmentContainerHost(
						containerId = R.id.container,
						modifier = Modifier
							.weight(1f)
							.fillMaxHeight(),
					) {
						initList(source, filter, sortOrder)
					}

					if (wideLandscape && previewManga != null) {
						VerticalDivider()
						FragmentContainerHost(
							containerId = R.id.container_preview,
							modifier = Modifier
								.width(360.dp)
								.fillMaxHeight(),
						) {
							previewManga?.let { m ->
								supportFragmentManager.commit {
									setReorderingAllowed(true)
									replace(R.id.container_preview, PreviewFragment.newInstance(m))
								}
							}
						}
					}
				}
			}
		}
	}

	fun setFilterHeaderVisible(isVisible: Boolean) {
		isFilterHeaderVisibleState = isVisible
	}

	fun showPreview(manga: Manga): Boolean {
		if (!isDualPane) return false
		previewManga = manga
		if (supportFragmentManager.findFragmentById(R.id.container_preview) != null) {
			supportFragmentManager.commit {
				setReorderingAllowed(true)
				replace(R.id.container_preview, PreviewFragment.newInstance(manga))
			}
		}
		return true
	}

	fun hidePreview(): Boolean {
		if (previewManga == null) return false
		previewManga = null
		supportFragmentManager.findFragmentById(R.id.container_preview)?.let { f ->
			supportFragmentManager.commit {
				setReorderingAllowed(true)
				remove(f)
			}
		}
		return true
	}

	private fun initList(source: MangaSource, filter: MangaListFilter?, sortOrder: SortOrder?) {
		val fm = supportFragmentManager
		val existingFragment = fm.findFragmentById(R.id.container)
		if (existingFragment is FilterCoordinator.Owner) {
			initFilter(existingFragment)
		} else {
			fm.commit {
				setReorderingAllowed(true)
				val fragment = if (source == LocalMangaSource) {
					LocalListFragment()
				} else {
					RemoteListFragment.newInstance(source)
				}
				replace(R.id.container, fragment)
				runOnCommit { initFilter(fragment) }
				if (filter != null || sortOrder != null) {
					runOnCommit {
						if (sortOrder != null) fragment.filterCoordinator.setSortOrder(sortOrder)
						if (filter != null) fragment.filterCoordinator.setAdjusted(filter)
					}
				}
			}
		}
	}

	private fun initFilter(filterOwner: FilterCoordinator.Owner) {
		if (supportFragmentManager.findFragmentById(R.id.container_filter_header) == null) {
			supportFragmentManager.commit {
				setReorderingAllowed(true)
				replace(R.id.container_filter_header, FilterHeaderFragment::class.java, null)
			}
		}
		filterOwner.filterCoordinator.observe().observe(this) { snapshot ->
			sortOrderTitleRes = snapshot.sortOrder.titleRes
		}
	}

	private fun findFilterOwner(): FilterCoordinator.Owner? {
		return supportFragmentManager.findFragmentById(R.id.container) as? FilterCoordinator.Owner
	}
}
