package app.kuroha.search.ui.multi

import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.core.exceptions.resolve.SnackbarErrorObserver
import app.kuroha.core.nav.router
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.util.ShareHelper
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.list.ui.model.MangaListModel
import org.koitharu.kotatsu.parsers.model.Manga
import app.kuroha.search.domain.SearchKind
import javax.inject.Inject

@AndroidEntryPoint
class SearchActivity : BaseComposeActivity() {

	@Inject
	lateinit var coil: ImageLoader

	private val viewModel by viewModels<SearchViewModel>()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)

		val actions = object : SearchResultsActions {
			override fun onBackClick() {
				onSupportNavigateUp()
			}

			override fun onSearchKindChanged(kind: SearchKind) {
				viewModel.setSearchKind(kind)
			}

			override fun onNovelScopeChanged(isNovel: Boolean) {
				viewModel.setNovelScope(isNovel)
			}

			override fun onPinnedOnlyChanged(enabled: Boolean) {
				viewModel.setPinnedOnly(enabled)
			}

			override fun onLocalOnlyChanged(enabled: Boolean) {
				viewModel.setLocalOnly(enabled)
			}

			override fun onClearFilters() {
				viewModel.clearFilters()
			}

			override fun onRetry() {
				viewModel.retryActiveScope()
			}

			override fun onSourceMoreClick(section: SearchResultsListModel) {
				if (section.listFilter == null) {
					router.openSearch(section.source, viewModel.query)
				} else {
					router.openList(section.source, section.listFilter, section.sortOrder)
				}
			}

			override fun onMangaClick(item: MangaListModel) {
				router.openDetails(item.toMangaWithOverride())
			}

			override fun onReadClick(manga: Manga) {
				router.openReader(manga)
			}

			override fun onShareSelected(ids: Set<Long>) {
				val items = viewModel.getItems(ids)
				if (items.isNotEmpty()) {
					ShareHelper(this@SearchActivity).shareMangaLinks(items)
				}
			}

			override fun onFavouriteSelected(ids: Set<Long>) {
				val items = viewModel.getItems(ids)
				if (items.isNotEmpty()) {
					router.showFavoriteDialog(items)
				}
			}

			override fun onSaveSelected(ids: Set<Long>) {
				val items = viewModel.getItems(ids)
				if (items.isNotEmpty()) {
					router.showDownloadDialog(items, window.decorView)
				}
			}
		}

		setComposeContent {
			val kind by viewModel.kind.collectAsState()
			val isNovelScope by viewModel.novelScope.collectAsState()
			val pinnedOnly by viewModel.pinnedOnly.collectAsState()
			val localOnly by viewModel.localOnly.collectAsState()
			val gridScale by viewModel.gridScale.collectAsState()
			val isTitleTapToReadEnabled by viewModel.isTitleTapToReadEnabled.collectAsState()
			val mangaState by viewModel.mangaState.collectAsState()
			val novelState by viewModel.novelState.collectAsState()
			val rememberedActions = remember { actions }

			SearchResultsScreen(
				query = viewModel.query,
				kind = kind,
				isNovelScope = isNovelScope,
				pinnedOnly = pinnedOnly,
				localOnly = localOnly,
				gridScale = gridScale,
				isTitleTapToReadEnabled = isTitleTapToReadEnabled,
				mangaState = mangaState,
				novelState = novelState,
				imageLoader = coil,
				actions = rememberedActions,
			)
		}

		viewModel.onError.observeEvent(this, SnackbarErrorObserver(window.decorView, null))
	}
}
