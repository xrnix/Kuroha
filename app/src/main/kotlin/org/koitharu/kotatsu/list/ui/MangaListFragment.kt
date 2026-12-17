package org.koitharu.kotatsu.list.ui

import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.annotation.CallSuper
import androidx.appcompat.view.ActionMode
import androidx.collection.ArraySet
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import coil3.ImageLoader
import coil3.request.Disposable
import coil3.size.Scale
import coil3.size.Size
import coil3.size.SizeResolver
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.exceptions.resolve.ExceptionResolver
import org.koitharu.kotatsu.core.exceptions.resolve.SnackbarErrorObserver
import org.koitharu.kotatsu.core.image.buildCoverRequest
import org.koitharu.kotatsu.core.model.isLocal
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.prefs.ListMode
import org.koitharu.kotatsu.core.ui.BaseFragment
import org.koitharu.kotatsu.core.ui.list.FitHeightGridLayoutManager
import org.koitharu.kotatsu.core.ui.list.FitHeightLinearLayoutManager
import org.koitharu.kotatsu.core.ui.list.ListSelectionController
import org.koitharu.kotatsu.core.ui.list.PaginationScrollListener
import org.koitharu.kotatsu.core.ui.list.fastscroll.FastScroller
import org.koitharu.kotatsu.core.ui.util.RecyclerViewOwner
import org.koitharu.kotatsu.core.ui.util.ReversibleActionObserver
import org.koitharu.kotatsu.core.ui.widgets.TipView
import org.koitharu.kotatsu.core.util.ShareHelper
import org.koitharu.kotatsu.core.util.ext.addMenuProvider
import org.koitharu.kotatsu.core.util.ext.consumeAll
import org.koitharu.kotatsu.core.util.ext.findAppCompatDelegate
import org.koitharu.kotatsu.core.util.ext.isAnimatedImage
import org.koitharu.kotatsu.core.util.ext.observe
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.core.util.ext.roundTopCorners
import org.koitharu.kotatsu.core.util.ext.viewLifecycleScope
import org.koitharu.kotatsu.databinding.FragmentListBinding
import org.koitharu.kotatsu.list.domain.ListFilterOption
import org.koitharu.kotatsu.list.domain.QuickFilterListener
import org.koitharu.kotatsu.list.ui.adapter.ListItemType
import org.koitharu.kotatsu.list.ui.adapter.MangaListAdapter
import org.koitharu.kotatsu.list.ui.adapter.MangaListListener
import org.koitharu.kotatsu.list.ui.adapter.TypedListSpacingDecoration
import org.koitharu.kotatsu.list.ui.model.ListHeader
import org.koitharu.kotatsu.list.ui.model.ListModel
import org.koitharu.kotatsu.list.ui.model.MangaGridModel
import org.koitharu.kotatsu.list.ui.model.MangaListModel
import org.koitharu.kotatsu.list.ui.size.DynamicItemSizeResolver
import org.koitharu.kotatsu.main.ui.owners.AppBarOwner
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.search.ui.MangaListActivity
import javax.inject.Inject

@AndroidEntryPoint
abstract class MangaListFragment :
	BaseFragment<FragmentListBinding>(),
	PaginationScrollListener.Callback,
	MangaListListener,
	RecyclerViewOwner,
	SwipeRefreshLayout.OnRefreshListener,
	ListSelectionController.Callback,
	FastScroller.FastScrollListener {

	@Inject
	lateinit var coil: ImageLoader

	@Inject
	lateinit var settings: AppSettings

	private var listAdapter: MangaListAdapter? = null
	private var paginationListener: PaginationScrollListener? = null
	private val coverPrefetchDisposables = mutableListOf<Disposable>()
	private var itemSizeResolver: DynamicItemSizeResolver? = null
	private var currentListMode: ListMode? = null
	private var submittedModels: List<ListModel> = emptyList()
	private var selectionController: ListSelectionController? = null
	private var spanResolver: GridSpanResolver? = null
	private val spanSizeLookup = SpanSizeLookup()
	open val isSwipeRefreshEnabled = true

	protected abstract val viewModel: MangaListViewModel

	protected val selectedItemsIds: Set<Long>
		get() = selectionController?.snapshot().orEmpty()

	protected val selectedItems: Set<Manga>
		get() = collectSelectedItems()

	override val recyclerView: RecyclerView?
		get() = viewBinding?.recyclerView

	override fun onCreateViewBinding(
		inflater: LayoutInflater,
		container: ViewGroup?,
	) = FragmentListBinding.inflate(inflater, container, false)

	override fun onViewBindingCreated(binding: FragmentListBinding, savedInstanceState: Bundle?) {
		super.onViewBindingCreated(binding, savedInstanceState)
		listAdapter = onCreateAdapter()
		spanResolver = GridSpanResolver(binding.root.resources)
		selectionController = ListSelectionController(
			appCompatDelegate = checkNotNull(findAppCompatDelegate()),
			decoration = MangaSelectionDecoration(binding.root.context),
			registryOwner = this,
			callback = this,
		)
		paginationListener = PaginationScrollListener(4, this)
		with(binding.recyclerView) {
			setHasFixedSize(true)
			setItemViewCacheSize(20)
			(itemAnimator as? androidx.recyclerview.widget.SimpleItemAnimator)?.supportsChangeAnimations = false
			adapter = listAdapter
			checkNotNull(selectionController).attachToRecyclerView(this)
			addItemDecoration(TypedListSpacingDecoration(context, false))
			addOnScrollListener(checkNotNull(paginationListener))
			addOnScrollListener(object : RecyclerView.OnScrollListener() {
				override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
					super.onScrolled(recyclerView, dx, dy)
					prefetchUpcomingCovers()
				}

				override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
					super.onScrollStateChanged(recyclerView, newState)
					if (newState == RecyclerView.SCROLL_STATE_IDLE) {
						prefetchUpcomingCovers()
					}
				}
			})
			fastScroller.setFastScrollListener(this@MangaListFragment)
		}
		with(binding.swipeRefreshLayout) {
			setOnRefreshListener(this@MangaListFragment)
			isEnabled = isSwipeRefreshEnabled
		}
		addMenuProvider(MangaListMenuProvider(this))

		viewModel.listMode.observe(viewLifecycleOwner, ::onListModeChanged)
		viewModel.gridScale.observe(viewLifecycleOwner, ::onGridScaleChanged)
		viewModel.isLoading.observe(viewLifecycleOwner, ::onLoadingStateChanged)
		viewModel.content.observe(viewLifecycleOwner, ::onListChanged)
		viewModel.onError.observeEvent(viewLifecycleOwner, SnackbarErrorObserver(binding.recyclerView, this))
		viewModel.onActionDone.observeEvent(viewLifecycleOwner, ReversibleActionObserver(binding.recyclerView))
	}

	override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
		val typeMask = WindowInsetsCompat.Type.systemBars()
		val barsInsets = insets.getInsets(typeMask)
		val basePadding = v.resources.getDimensionPixelOffset(R.dimen.list_spacing_normal)
		val left = barsInsets.left + basePadding
		val right = barsInsets.right + basePadding
		val bottom = barsInsets.bottom + basePadding
		viewBinding?.recyclerView?.let { rv ->
			if (rv.paddingLeft != left || rv.paddingTop != basePadding || rv.paddingRight != right || rv.paddingBottom != bottom) {
				rv.setPadding(left, basePadding, right, bottom)
			}
		}
		return insets.consumeAll(typeMask)
	}

	override fun onDestroyView() {
		cancelCoverPrefetch()
		submittedModels = emptyList()
		listAdapter = null
		paginationListener = null
		selectionController = null
		spanResolver = null
		spanSizeLookup.invalidateCache()
		super.onDestroyView()
	}

	override fun onItemClick(item: MangaListModel, view: View) {
		if (selectionController?.onItemClick(item.id) != true) {
			val manga = item.toMangaWithOverride()
			if ((activity as? MangaListActivity)?.showPreview(manga) != true) {
				router.openDetails(manga)
			}
		}
	}

	override fun onItemLongClick(item: MangaListModel, view: View): Boolean {
		return selectionController?.onItemLongClick(view, item.id) == true
	}

	override fun onItemContextClick(item: MangaListModel, view: View): Boolean {
		return selectionController?.onItemContextClick(view, item.id) == true
	}

	override fun onReadClick(manga: Manga, view: View) {
		if (selectionController?.onItemClick(manga.id) != true) {
			router.openReader(manga)
		}
	}

	override fun onTagClick(manga: Manga, tag: MangaTag, view: View) {
		if (selectionController?.onItemClick(manga.id) != true) {
			router.showTagDialog(tag)
		}
	}

	@CallSuper
	override fun onRefresh() {
		requireViewBinding().swipeRefreshLayout.isRefreshing = true
		viewModel.onRefresh()
	}

	private suspend fun onListChanged(list: List<ListModel>) {
		submittedModels = list
		listAdapter?.emit(list)
		spanSizeLookup.invalidateCache()
		viewBinding?.recyclerView?.let {
			paginationListener?.postInvalidate(it)
		}
		prefetchUpcomingCovers()
	}

	private fun cancelCoverPrefetch() {
		coverPrefetchDisposables.forEach { it.dispose() }
		coverPrefetchDisposables.clear()
	}

	/**
	 * Warms the Coil caches with covers just beyond the last visible item, using the same shared
	 * request builder and target sizes as binding, so later binds hit the memory cache instead of
	 * decoding mid-fling. Grid and compact list only: detailed-list width comes from a
	 * ConstraintLayout ratio, so its measured size cannot be reproduced exactly here.
	 */
	private fun prefetchUpcomingCovers() {
		val recyclerView = viewBinding?.recyclerView ?: return
		if (recyclerView.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
			return
		}
		val mode = currentListMode ?: return
		if (mode == ListMode.DETAILED_LIST) {
			return
		}
		val layoutManager = recyclerView.layoutManager ?: return
		val linearLayoutManager = layoutManager as? LinearLayoutManager ?: return
		val lastVisible = linearLayoutManager.findLastVisibleItemPosition()
		if (lastVisible == RecyclerView.NO_POSITION || submittedModels.isEmpty()) {
			return
		}
		val endPosition = minOf(lastVisible + COVER_PREFETCH_COUNT, submittedModels.lastIndex)
		if (endPosition <= lastVisible) {
			return
		}
		val context = context ?: return
		coverPrefetchDisposables.removeAll { it.job?.isCompleted == true }
		val seenUrls = HashSet<String>()
		for (position in (lastVisible + 1)..endPosition) {
			val model = submittedModels.getOrNull(position) as? MangaListModel ?: continue
			val coverUrl = model.coverUrl ?: continue
			if (!seenUrls.add(coverUrl)) {
				continue
			}
			val sizeResolver: SizeResolver
			val allowRgb565: Boolean
			val applyTrim: Boolean
			when (mode) {
				ListMode.GRID, ListMode.COVER_ONLY -> {
					val gridModel = model as? MangaGridModel ?: continue
					val resolver = itemSizeResolver ?: return
					val margin = resources.getDimensionPixelOffset(
						if (gridModel.isGridSpacingIncreased) {
							R.dimen.grid_spacing_outer_large
						} else {
							R.dimen.grid_spacing_outer
						},
					)
					val coverWidth = resolver.cellWidth - margin * 2
					if (coverWidth <= 0) {
						continue
					}
					sizeResolver = SizeResolver(Size(coverWidth, coverWidth * 18 / 13))
					allowRgb565 = true
					applyTrim = false
				}

				ListMode.LIST -> {
					val coverSize = Math.round(
						TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 48f, resources.displayMetrics),
					)
					if (coverSize <= 0) {
						continue
					}
					sizeResolver = SizeResolver(Size(coverSize, coverSize))
					allowRgb565 = false
					applyTrim = !coverUrl.isAnimatedImage()
				}

				else -> return
			}
			val request = buildCoverRequest(
				context = context,
				coverUrl = coverUrl,
				manga = model.manga,
				sizeResolver = sizeResolver,
				scale = Scale.FILL,
				allowRgb565 = allowRgb565,
				applyTrim = applyTrim,
			).build()
			coverPrefetchDisposables += coil.enqueue(request)
		}
	}

	private fun resolveException(e: Throwable) {
		if (ExceptionResolver.canResolve(e)) {
			viewLifecycleScope.launch {
				// The list error state already means an automatic attempt was made or skipped,
				// so go straight to the manual resolver instead of retrying it silently again.
				if (exceptionResolver.resolve(e, tryAutoResolve = false)) {
					viewModel.onRetry()
				}
			}
		} else {
			viewModel.onRetry()
		}
	}

	@CallSuper
	protected open fun onLoadingStateChanged(isLoading: Boolean) {
		requireViewBinding().swipeRefreshLayout.isEnabled = requireViewBinding().swipeRefreshLayout.isRefreshing ||
			isSwipeRefreshEnabled && !isLoading
		if (!isLoading) {
			requireViewBinding().swipeRefreshLayout.isRefreshing = false
		}
	}

	protected open fun onCreateAdapter(): MangaListAdapter {
		val resolver = DynamicItemSizeResolver(resources, viewLifecycleOwner, settings, adjustWidth = false)
		itemSizeResolver = resolver
		return MangaListAdapter(
			listener = this,
			sizeResolver = resolver,
		)
	}

	override fun onFilterOptionClick(option: ListFilterOption) {
		selectionController?.clear()
		(viewModel as? QuickFilterListener)?.toggleFilterOption(option)
	}

	override fun onFilterClick(view: View?) = Unit

	override fun onEmptyActionClick() = Unit

	override fun onListHeaderClick(item: ListHeader, view: View) = Unit

	override fun onPrimaryButtonClick(tipView: TipView) = Unit

	override fun onSecondaryButtonClick(tipView: TipView) = Unit

	override fun onRetryClick(error: Throwable) {
		resolveException(error)
	}

	private fun onGridScaleChanged(scale: Float) {
		spanSizeLookup.invalidateCache()
		spanResolver?.setGridSize(scale, requireViewBinding().recyclerView)
	}

	private fun onListModeChanged(mode: ListMode) {
		cancelCoverPrefetch()
		currentListMode = mode
		spanSizeLookup.invalidateCache()
		with(requireViewBinding().recyclerView) {
			if (mode == ListMode.GRID || mode == ListMode.COVER_ONLY) {
				roundTopCorners(
					radius = resources.getDimension(R.dimen.cover_corner_large),
					extraInset = resources.getDimensionPixelOffset(R.dimen.grid_spacing_outer),
				)
			} else {
				roundTopCorners(radius = resources.getDimension(R.dimen.tile_corner))
			}
			val currentLm = layoutManager
			when (mode) {
				ListMode.LIST,
				ListMode.DETAILED_LIST -> {
					removeOnLayoutChangeListener(spanResolver)
					if (currentLm == null || currentLm::class.java != FitHeightLinearLayoutManager::class.java) {
						layoutManager = FitHeightLinearLayoutManager(context)
					}
				}

				ListMode.COVER_ONLY,
				ListMode.GRID -> {
					if (currentLm !is FitHeightGridLayoutManager) {
						removeOnLayoutChangeListener(spanResolver)
						layoutManager = FitHeightGridLayoutManager(context, checkNotNull(spanResolver).spanCount).also {
							it.spanSizeLookup = spanSizeLookup
						}
						addOnLayoutChangeListener(spanResolver)
					}
				}
			}
		}
	}

	@CallSuper
	override fun onPrepareActionMode(controller: ListSelectionController, mode: ActionMode?, menu: Menu): Boolean {
		val hasNoLocal = selectedItems.none { it.isLocal }
		val hasSingleSource = selectedItems.map { it.source }.distinct().size == 1
		val isSingleSelection = controller.count == 1
		menu.findItem(R.id.action_save)?.isVisible = hasNoLocal
		menu.findItem(R.id.action_replace_source)?.isVisible = hasNoLocal && hasSingleSource
		menu.findItem(R.id.action_edit_override)?.isVisible = isSingleSelection
		return super.onPrepareActionMode(controller, mode, menu)
	}

	override fun onCreateActionMode(
		controller: ListSelectionController,
		menuInflater: MenuInflater,
		menu: Menu
	): Boolean {
		return menu.hasVisibleItems()
	}

	override fun onActionItemClicked(controller: ListSelectionController, mode: ActionMode?, item: MenuItem): Boolean {
		return when (item.itemId) {
			R.id.action_select_all -> {
				val ids = listAdapter?.items?.mapNotNull {
					(it as? MangaListModel)?.id
				} ?: return false
				selectionController?.addAll(ids)
				true
			}

			R.id.action_share -> {
				ShareHelper(requireContext()).shareMangaLinks(selectedItems)
				mode?.finish()
				true
			}

			R.id.action_favourite -> {
				router.showFavoriteDialog(selectedItems)
				mode?.finish()
				true
			}

			R.id.action_save -> {
				router.showDownloadDialog(selectedItems, viewBinding?.recyclerView)
				mode?.finish()
				true
			}

			R.id.action_edit_override -> {
				router.openMangaOverrideConfig(selectedItems.singleOrNull() ?: return false)
				mode?.finish()
				true
			}

			R.id.action_replace_source -> {
				router.openSourceReplacement(selectedItems.toList())
				mode?.finish()
				true
			}

			else -> false
		}
	}

	override fun onSelectionChanged(controller: ListSelectionController, count: Int) {
		viewBinding?.recyclerView?.invalidateItemDecorations()
	}

	override fun onFastScrollStart(fastScroller: FastScroller) {
		(activity as? AppBarOwner)?.appBar?.setExpanded(false, true)
		requireViewBinding().swipeRefreshLayout.isEnabled = false
	}

	override fun onFastScrollStop(fastScroller: FastScroller) {
		requireViewBinding().swipeRefreshLayout.isEnabled = isSwipeRefreshEnabled
	}

	private fun collectSelectedItems(): Set<Manga> {
		val checkedIds = selectionController?.peekCheckedIds() ?: return emptySet()
		val items = listAdapter?.items ?: return emptySet()
		val result = ArraySet<Manga>(checkedIds.size)
		for (item in items) {
			if (item is MangaListModel && item.id in checkedIds) {
				result.add(item.manga)
			}
		}
		return result
	}

	private inner class SpanSizeLookup : GridLayoutManager.SpanSizeLookup() {

		init {
			isSpanIndexCacheEnabled = true
			isSpanGroupIndexCacheEnabled = true
		}

		override fun getSpanSize(position: Int): Int {
			val total = (viewBinding?.recyclerView?.layoutManager as? GridLayoutManager)?.spanCount ?: return 1
			return when (listAdapter?.getItemViewType(position)) {
				ListItemType.MANGA_GRID.ordinal -> 1
				else -> total
			}
		}

		fun invalidateCache() {
			invalidateSpanGroupIndexCache()
			invalidateSpanIndexCache()
		}
	}

	private companion object {
		const val COVER_PREFETCH_COUNT = 10
	}
}
