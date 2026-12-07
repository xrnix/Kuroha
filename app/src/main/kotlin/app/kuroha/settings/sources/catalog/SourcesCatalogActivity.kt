package app.kuroha.settings.sources.catalog

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.itemsIndexed
import app.kuroha.core.parser.favicon.faviconUri
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.lifecycleScope
import coil3.compose.AsyncImage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import app.kuroha.BuildConfig
import app.kuroha.R
import app.kuroha.core.model.ContentWarning
import app.kuroha.core.model.MangaSource
import app.kuroha.core.model.titleResId
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.nav.router
import app.kuroha.core.network.BaseHttpClient
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.ui.BaseComposeActivity
import app.kuroha.core.ui.dialog.showConfirmDialog
import app.kuroha.core.util.LocaleComparator
import app.kuroha.core.util.ext.getDisplayName
import app.kuroha.core.util.ext.observe
import app.kuroha.core.util.ext.observeEvent
import app.kuroha.core.util.ext.toLocale
import app.kuroha.extensions.install.ExtensionUpdateWorker
import app.kuroha.extensions.install.ShizukuExtensionInstaller
import app.kuroha.extensions.runtime.getExternalExtensionLanguageLabel
import app.kuroha.list.ui.model.ButtonFooter
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.LoadingState
import app.kuroha.mihon.MihonExtensionLoader
import app.kuroha.settings.compose.ChoiceDialog
import app.kuroha.settings.compose.MultiChoiceDialog
import app.kuroha.settings.compose.PillSegmentedToggle
import app.kuroha.settings.compose.TonalFilterPill
import java.io.File
import java.io.IOException
import java.util.Locale
import javax.inject.Inject

internal const val EXTENSION_APK_PREFIX = "extension_"

@AndroidEntryPoint
class SourcesCatalogActivity : BaseComposeActivity() {

	@Inject
	lateinit var settings: AppSettings

	@Inject
	lateinit var shizukuInstaller: ShizukuExtensionInstaller

	@Inject
	lateinit var extensionUpdateScheduler: ExtensionUpdateWorker.Scheduler

	@Inject
	lateinit var storeManager: ExtensionStoreManager

	@Inject
	@BaseHttpClient
	lateinit var httpClient: OkHttpClient

	private val viewModel by viewModels<SourcesCatalogViewModel>()
	private val isAutoMigrate by lazy(LazyThreadSafetyMode.NONE) {
		intent?.getBooleanExtra(AppRouter.KEY_SOURCE_CATALOG_AUTO_MIGRATE, false) == true
	}

	private val pendingInstallQueue = ArrayDeque<SourcesCatalogViewModel.InstallRequest>()
	private val pendingDownloadedInstalls = ArrayDeque<Long>()
	private val downloadRequestsById = HashMap<Long, PendingDownload>()
	private var nextDownloadId = 1L
	private var activeInstallerPackage: String? = null
	private var activeInstallerFileName: String? = null
	private var activeInstallerDownloadId = 0L
	private var activeInstallerStoreId: String? = null
	private var activeInstallerMode: ExtensionInstallMode? = null
	private var isInstallerActive = false
	private var pendingUninstallPackage: String? = null
	private var pendingReplacementDownloadId: Long? = null

	private var selectedPageId by mutableStateOf(ExtensionCatalogPage.Available.id)
	private var localesDialogState by mutableStateOf<LocalesDialogState?>(null)
	private var showCategoriesDialog by mutableStateOf(false)
	private var showContentRatingDialog by mutableStateOf(false)

	private data class LocalesDialogState(
		val keys: List<String?>,
		val labels: List<String>,
		val selectedIndex: Int,
	)

	private val installPermissionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
		if (!canInstallPackages()) {
			Toast.makeText(this, R.string.extension_install_permission_required_message, Toast.LENGTH_LONG).show()
			closeExtensionManagerToExplore()
			return@registerForActivityResult
		}
		processInstallQueue()
		processDownloadedInstallerQueue()
	}

	private val packageInstallerLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
		finishActiveInstaller(refresh = true, installSucceeded = result.resultCode == RESULT_OK)
		processDownloadedInstallerQueue()
	}

	private val uninstallLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
		val replacementDownloadId = pendingReplacementDownloadId
		pendingReplacementDownloadId = null
		if (replacementDownloadId != null) {
			val pending = downloadRequestsById[replacementDownloadId]
			val isRemoved = pending?.packageName?.let { packageName ->
				runCatching { packageManager.getPackageInfo(packageName, 0) }.isFailure
			} == true
			if (isRemoved) {
				downloadRequestsById[replacementDownloadId] = pending.copy(systemRemovalCompleted = true)
				pendingDownloadedInstalls.addFirst(replacementDownloadId)
			} else {
				viewModel.clearExtensionInProgress(pending?.packageName)
				removeDownloadedApk(pending?.fileName)
				downloadRequestsById.remove(replacementDownloadId)
			}
			processDownloadedInstallerQueue()
			return@registerForActivityResult
		}
		viewModel.clearExtensionInProgress(pendingUninstallPackage)
		pendingUninstallPackage?.takeIf { packageName ->
			runCatching { packageManager.getPackageInfo(packageName, 0) }.isFailure
		}?.let { packageName ->
			storeManager.removeOwner(ExtensionInstallMode.SYSTEM, packageName)
		}
		pendingUninstallPackage = null
		viewModel.refresh()
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		clearOldApks()

		viewModel.hasUpdates.observe(this) { hasUpdates ->
			if (hasUpdates) {
				if (settings.isPrivateInstallEnabled ||
					(settings.isShizukuInstallerEnabled && settings.isAutoUpdateExtensionsEnabled)
				) {
					lifecycleScope.launch { extensionUpdateScheduler.startNow() }
				}
			}
		}
		viewModel.onOpenPackageInstaller.observeEvent(this) { requests ->
			for (request in requests) {
				confirmAndEnqueueInstall(request)
			}
		}
		viewModel.onOpenUninstall.observeEvent(this) { pkg ->
			if (settings.isPrivateInstallEnabled) {
				MihonExtensionLoader.uninstallPrivateExtension(this, pkg)
				storeManager.removeOwner(ExtensionInstallMode.SANDBOX, pkg)
				viewModel.clearExtensionInProgress(pkg)
				viewModel.onPrivateExtensionChanged()
				return@observeEvent
			}
			val uri = Uri.fromParts("package", pkg, null)
			val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
				Intent.ACTION_DELETE
			} else {
				@Suppress("DEPRECATION")
				Intent.ACTION_UNINSTALL_PACKAGE
			}
			try {
				pendingUninstallPackage = pkg
				viewModel.setExtensionInProgress(pkg, true)
				uninstallLauncher.launch(Intent(action, uri))
			} catch (_: ActivityNotFoundException) {
				pendingUninstallPackage = null
				viewModel.clearExtensionInProgress(pkg)
				Toast.makeText(this, R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
			}
		}
		viewModel.onShowMessage.observeEvent(this) { msg ->
			Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
		}

		if (!settings.isShizukuInstallerEnabled && !settings.isPrivateInstallEnabled) {
			ensureInstallPermissionAccess()
		}
		if (isAutoMigrate && settings.isPrivateInstallEnabled && savedInstanceState == null) {
			lifecycleScope.launch {
				viewModel.isRefreshing.value = true
				val count = withContext(Dispatchers.IO) { viewModel.reloadAndCheckMigration() }
				viewModel.isRefreshing.value = false
				if (count <= 0) return@launch
				if (!viewModel.hasExternalRepoConfigured()) {
					Toast.makeText(this@SourcesCatalogActivity, R.string.private_extensions_no_repo, Toast.LENGTH_LONG).show()
					return@launch
				}
				showConfirmDialog(
					context = this@SourcesCatalogActivity,
					icon = R.drawable.ic_migrate,
					title = getString(R.string.private_extensions_migration_title),
					message = getString(R.string.private_extensions_migration_message, count),
				) {
					viewModel.performMigration()
				}
			}
		}

		setComposeContent {
			SourcesCatalogScreen()
		}
	}

	@OptIn(ExperimentalMaterial3Api::class)
	@Composable
	private fun SourcesCatalogScreen() {
		val scope = rememberCoroutineScope()
		val snackbarHostState = remember { SnackbarHostState() }
		val pages by viewModel.pages.collectAsState()
		val contentUpdate by viewModel.content.collectAsState()
		val isRefreshing by viewModel.isRefreshing.collectAsState()
		val appliedFilter by viewModel.appliedFilter.collectAsState()
		val contentTypes by viewModel.contentTypes.collectAsState()
		val locales by viewModel.locales.collectAsState()
		val contentFilter by viewModel.contentFilter.collectAsState()

		var searchOpen by remember { mutableStateOf(false) }
		var searchQuery by remember { mutableStateOf("") }
		val pageContents = remember { mutableStateMapOf<String, List<ListModel>>() }

		LaunchedEffect(contentUpdate) {
			pageContents[contentUpdate.pageId] = contentUpdate.items
		}

		LaunchedEffect(viewModel) {
			viewModel.onExtensionInstalled.collect { event ->
				event?.consume { sourceName ->
					val source = MangaSource(sourceName)
					val res = snackbarHostState.showSnackbar(
						message = getString(R.string.extension_installed),
						actionLabel = getString(R.string.action_open),
						duration = SnackbarDuration.Long,
					)
					if (res == SnackbarResult.ActionPerformed) {
						router.openList(source, null, null)
					}
				}
			}
		}

		localesDialogState?.let { state ->
			ChoiceDialog(
				title = getString(R.string.languages),
				entries = state.labels,
				selectedIndex = state.selectedIndex,
				onSelect = { index -> viewModel.setLocale(state.keys.getOrNull(index)) },
				onDismiss = { localesDialogState = null },
				icon = R.drawable.ic_language,
			)
		}

		if (showCategoriesDialog && contentTypes.isNotEmpty()) {
			val entries = contentTypes.map { getString(it.titleResId) }
			val selectedIndices = contentTypes.indices.filter { contentTypes[it] in appliedFilter.types }.toSet()
			MultiChoiceDialog(
				title = stringResource(R.string.categories),
				entries = entries,
				selectedIndices = selectedIndices,
				onConfirm = { indices ->
					viewModel.setContentTypes(indices.mapTo(HashSet()) { contentTypes[it] })
				},
				onDismiss = { showCategoriesDialog = false },
				icon = R.drawable.ic_tag,
			)
		}

		if (showContentRatingDialog) {
			val warningOptions = remember { listOf(ContentWarning.NSFW, ContentWarning.MIXED, ContentWarning.SAFE) }
			val entries = warningOptions.map { getString(it.filterTitleResId) }
			val selectedIndex = warningOptions.indexOf(contentFilter).coerceAtLeast(0)
			ChoiceDialog(
				title = getString(R.string.content_filter_all),
				entries = entries,
				selectedIndex = selectedIndex,
				onSelect = { index -> viewModel.setContentFilter(warningOptions[index]) },
				onDismiss = { showContentRatingDialog = false },
				icon = R.drawable.ic_nsfw,
			)
		}

		val visiblePages = remember(pages) { pages.filter { it != ExtensionCatalogPage.Empty } }
		val showFilters = remember(pages) { shouldShowCatalogFilters(pages) }
		val pagerState = rememberPagerState(pageCount = { pages.size.coerceAtLeast(1) })

		LaunchedEffect(pages) {
			val idx = pages.indexOfFirst { it.id == selectedPageId }.let { if (it >= 0) it else 0 }
			pages.getOrNull(idx)?.let { p ->
				selectedPageId = p.id
				viewModel.selectPage(p.id)
			}
			if (idx in pages.indices && pagerState.currentPage != idx) {
				pagerState.scrollToPage(idx)
			}
		}

		LaunchedEffect(pagerState.currentPage, pages) {
			pages.getOrNull(pagerState.currentPage)?.let { p ->
				selectedPageId = p.id
				viewModel.selectPage(p.id)
			}
		}

		Scaffold(
			topBar = {
				TopAppBar(
					title = { Text(text = stringResource(R.string.extensions_catalog)) },
					navigationIcon = {
						IconButton(onClick = { finish() }) {
							Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
						}
					},
					actions = {
						IconButton(onClick = {
							searchOpen = !searchOpen
							if (!searchOpen) {
								searchQuery = ""
								viewModel.performSearch(null)
							}
						}) {
							Icon(
								painter = painterResource(if (searchOpen) R.drawable.ic_close else R.drawable.ic_search),
								contentDescription = stringResource(R.string.search),
							)
						}
						IconButton(onClick = { router.openExtensionStores() }) {
							Icon(
								painter = painterResource(R.drawable.ic_storefront),
								contentDescription = stringResource(R.string.extension_stores),
							)
						}
					},
				)
			},
			snackbarHost = { SnackbarHost(snackbarHostState) },
		) { padding ->
			Column(
				modifier = Modifier
					.fillMaxSize()
					.padding(padding),
			) {
				if (searchOpen) {
					OutlinedTextField(
						value = searchQuery,
						onValueChange = {
							searchQuery = it
							viewModel.performSearch(it.trim())
						},
						placeholder = { Text(stringResource(R.string.search)) },
						singleLine = true,
						shape = RoundedCornerShape(50),
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 16.dp, vertical = 6.dp),
					)
				}

				if (visiblePages.isNotEmpty() || showFilters) {
					Column(
						verticalArrangement = Arrangement.spacedBy(10.dp),
						modifier = Modifier
							.fillMaxWidth()
							.padding(horizontal = 16.dp, vertical = 8.dp),
					) {
						if (showFilters) {
							Row(
								horizontalArrangement = Arrangement.spacedBy(8.dp),
								verticalAlignment = Alignment.CenterVertically,
								modifier = Modifier
									.fillMaxWidth()
									.horizontalScroll(rememberScrollState()),
							) {
								if (locales.size > 1) {
									val localeLabel = appliedFilter.locale?.let(::getExternalExtensionLanguageLabel)
										?: (null as Locale?).getDisplayName(this@SourcesCatalogActivity)
									TonalFilterPill(
										selected = appliedFilter.locale != null,
										label = localeLabel,
										leadingIconRes = R.drawable.ic_language,
										onClick = ::openLocalesDialog,
									)
								}
								if (contentTypes.isNotEmpty()) {
									val catLabel = if (appliedFilter.types.isEmpty()) {
										stringResource(R.string.categories)
									} else {
										"${stringResource(R.string.categories)} (${appliedFilter.types.size})"
									}
									TonalFilterPill(
										selected = appliedFilter.types.isNotEmpty(),
										label = catLabel,
										leadingIconRes = R.drawable.ic_tag,
										onClick = { showCategoriesDialog = true },
									)
								}
								TonalFilterPill(
									selected = contentFilter != ContentWarning.NSFW,
									label = stringResource(contentFilter.filterTitleResId),
									leadingIconRes = R.drawable.ic_nsfw,
									onClick = { showContentRatingDialog = true },
								)
							}
						}

						if (visiblePages.isNotEmpty()) {
							val options = visiblePages.map { page ->
								val label = when (page) {
									ExtensionCatalogPage.Available -> getString(R.string.installed)
									is ExtensionCatalogPage.Store -> page.title
									ExtensionCatalogPage.Empty -> ""
								}
								page.id to label
							}
							if (options.size <= 3) {
								PillSegmentedToggle(
									options = options,
									selected = selectedPageId,
									onSelect = { pageId ->
										selectedPageId = pageId
										viewModel.selectPage(pageId)
										val idx = pages.indexOfFirst { it.id == pageId }
										if (idx >= 0) scope.launch { pagerState.animateScrollToPage(idx) }
									},
								)
							} else {
								Row(
									horizontalArrangement = Arrangement.spacedBy(8.dp),
									modifier = Modifier
										.fillMaxWidth()
										.horizontalScroll(rememberScrollState()),
								) {
									options.forEach { (pageId, label) ->
										val isSelected = pageId == selectedPageId
										val cs = MaterialTheme.colorScheme
										Surface(
											onClick = {
												selectedPageId = pageId
												viewModel.selectPage(pageId)
												val idx = pages.indexOfFirst { it.id == pageId }
												if (idx >= 0) scope.launch { pagerState.animateScrollToPage(idx) }
											},
											shape = CircleShape,
											color = if (isSelected) cs.primary else cs.surfaceContainerHigh,
											contentColor = if (isSelected) cs.onPrimary else cs.onSurfaceVariant,
										) {
											Text(
												text = label,
												style = MaterialTheme.typography.labelLarge,
												fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
												maxLines = 1,
												overflow = TextOverflow.Ellipsis,
												modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
											)
										}
									}
								}
							}
						}
					}
				}

				HorizontalPager(
					state = pagerState,
					modifier = Modifier
						.fillMaxWidth()
						.weight(1f),
				) { pageIdx ->
					val page = pages.getOrNull(pageIdx)
					val items = page?.let { pageContents[it.id] }.orEmpty()
					val listState = rememberLazyListState()
					val showScrollTop by remember {
						derivedStateOf { listState.firstVisibleItemIndex >= 6 }
					}

					Box(modifier = Modifier.fillMaxSize()) {
						PullToRefreshBox(
							isRefreshing = isRefreshing,
							onRefresh = { viewModel.refresh() },
							modifier = Modifier.fillMaxSize(),
						) {
							LazyColumn(
								state = listState,
								contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
								modifier = Modifier.fillMaxSize(),
							) {
								itemsIndexed(items, key = { idx, item ->
									when (item) {
										is SourceCatalogItem.Extension -> "ext_${idx}_${item.packageName}_${item.action}_${item.storeId}"
										is SourceCatalogItem.Hint -> "hint_${idx}_${item.title}"
										is ListHeader -> "hdr_${idx}_${item.hashCode()}"
										is ButtonFooter -> "btn_${idx}_${item.textResId}"
										else -> "o_${idx}_${item.javaClass.simpleName}"
									}
								}) { index, item ->
									when (item) {
										is ListHeader -> {
											Text(
												text = item.getText(this@SourcesCatalogActivity)?.toString().orEmpty(),
												style = MaterialTheme.typography.titleSmall,
												fontWeight = FontWeight.SemiBold,
												color = MaterialTheme.colorScheme.onSurface,
												modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp),
											)
										}

										is ButtonFooter -> {
											FilledTonalButton(
												onClick = { viewModel.updateAllExtensions() },
												shape = RoundedCornerShape(50),
												modifier = Modifier.fillMaxWidth(),
											) {
												Text(text = stringResource(item.textResId))
											}
										}

										is SourceCatalogItem.Extension -> {
											val prevIsExt = items.getOrNull(index - 1) is SourceCatalogItem.Extension
											val nextIsExt = items.getOrNull(index + 1) is SourceCatalogItem.Extension
											val topCorner = if (prevIsExt) 4.dp else 16.dp
											val bottomCorner = if (nextIsExt) 4.dp else 16.dp
											val bottomGap = if (nextIsExt) 3.dp else 12.dp
											ExtensionCatalogRow(
												item = item,
												shape = RoundedCornerShape(topStart = topCorner, topEnd = topCorner, bottomStart = bottomCorner, bottomEnd = bottomCorner),
												bottomGap = bottomGap,
												onOpen = {
													item.sourceName?.let { router.openList(MangaSource(it), null, null) }
												},
												onAction = { viewModel.onInstallEntryClick(item) },
												onSettings = {
													item.sourceName?.let { router.openSourceSettings(MangaSource(it)) }
												},
												onToggleHide = {
													viewModel.setExtensionHidden(item.packageName, !item.isHidden)
												},
											)
										}

										is SourceCatalogItem.Hint -> {
											Column(
												modifier = Modifier
													.fillMaxWidth()
													.padding(24.dp),
												horizontalAlignment = Alignment.CenterHorizontally,
											) {
												if (item.icon != 0) {
													Icon(
														painter = painterResource(item.icon),
														contentDescription = null,
														tint = MaterialTheme.colorScheme.onSurfaceVariant,
														modifier = Modifier.size(48.dp),
													)
													Spacer(modifier = Modifier.height(12.dp))
												}
												Text(
													text = stringResource(item.title),
													style = MaterialTheme.typography.titleMedium,
													textAlign = TextAlign.Center,
												)
												if (item.text != 0) {
													Spacer(modifier = Modifier.height(4.dp))
													Text(
														text = stringResource(item.text),
														style = MaterialTheme.typography.bodyMedium,
														color = MaterialTheme.colorScheme.onSurfaceVariant,
														textAlign = TextAlign.Center,
													)
												}
											}
										}

										is LoadingState -> {
											Box(
												modifier = Modifier
													.fillMaxWidth()
													.padding(32.dp),
												contentAlignment = Alignment.Center,
											) {
												CircularProgressIndicator()
											}
										}
									}
								}
							}
						}

						if (showScrollTop) {
							SmallFloatingActionButton(
								onClick = { scope.launch { listState.animateScrollToItem(0) } },
								modifier = Modifier
									.align(Alignment.BottomEnd)
									.padding(16.dp),
							) {
								Icon(painterResource(R.drawable.ic_arrow_up), contentDescription = null)
							}
						}
					}
				}
			}
		}
	}

	@Composable
	private fun ExtensionCatalogRow(
		item: SourceCatalogItem.Extension,
		shape: RoundedCornerShape = RoundedCornerShape(16.dp),
		bottomGap: androidx.compose.ui.unit.Dp = 8.dp,
		onOpen: () -> Unit,
		onAction: () -> Unit,
		onSettings: () -> Unit,
		onToggleHide: () -> Unit,
	) {
		val isInstalled = item.sourceName != null
		Surface(
			shape = shape,
			color = MaterialTheme.colorScheme.surfaceContainer,
			modifier = Modifier
				.fillMaxWidth()
				.padding(bottom = bottomGap)
				.clip(shape)
				.clickable(enabled = isInstalled, onClick = onOpen),
		) {
			Row(
				modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
				verticalAlignment = Alignment.CenterVertically,
			) {
				val iconModel: Any? = item.iconUrl ?: item.sourceIconName?.let { MangaSource(it).faviconUri() }
				if (iconModel != null) {
					AsyncImage(
						model = iconModel,
						contentDescription = null,
						contentScale = ContentScale.Crop,
						modifier = Modifier
							.size(44.dp)
							.clip(RoundedCornerShape(12.dp))
							.background(MaterialTheme.colorScheme.surfaceContainerHigh),
					)
					Spacer(modifier = Modifier.width(12.dp))
				}
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = item.title,
						style = MaterialTheme.typography.bodyLarge,
						fontWeight = FontWeight.Medium,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
					if (item.subtitle.isNotBlank()) {
						Text(
							text = item.subtitle,
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = 1,
							overflow = TextOverflow.Ellipsis,
						)
					}
				}
				if (isInstalled) {
					IconButton(onClick = onToggleHide, modifier = Modifier.size(36.dp)) {
						Icon(
							painter = painterResource(if (item.isHidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
							contentDescription = null,
							modifier = Modifier.size(18.dp),
						)
					}
					IconButton(onClick = onSettings, modifier = Modifier.size(36.dp)) {
						Icon(
							painter = painterResource(R.drawable.ic_settings),
							contentDescription = stringResource(R.string.settings),
							modifier = Modifier.size(18.dp),
						)
					}
				}
				Spacer(modifier = Modifier.width(4.dp))
				if (item.isInProgress) {
					CircularProgressIndicator(
						modifier = Modifier
							.padding(horizontal = 8.dp)
							.size(22.dp),
						strokeWidth = 2.dp,
					)
				} else {
					FilledTonalButton(
						onClick = onAction,
						shape = RoundedCornerShape(50),
						contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
						modifier = Modifier.height(34.dp),
					) {
						Icon(
							painter = painterResource(item.action.iconRes),
							contentDescription = stringResource(item.action.titleRes),
							modifier = Modifier.size(16.dp),
						)
					}
				}
			}
		}
	}

	private fun openLocalesDialog() {
		val locales = viewModel.locales.value.mapTo(ArrayList(viewModel.locales.value.size)) {
			it to it?.toLocale()
		}
		locales.sortWith(compareBy(nullsFirst(LocaleComparator())) { it.second })
		val keys = locales.map { it.first }
		val labels = locales.map { lc ->
			lc.first?.let(::getExternalExtensionLanguageLabel) ?: lc.second.getDisplayName(this)
		}
		val currentLocale = viewModel.appliedFilter.value.locale
		val checkedIndex = keys.indexOf(currentLocale).coerceAtLeast(0)
		localesDialogState = LocalesDialogState(
			keys = keys,
			labels = labels,
			selectedIndex = checkedIndex,
		)
	}

	private fun enqueueInstall(request: SourcesCatalogViewModel.InstallRequest) {
		val alreadyQueued = pendingInstallQueue.any { it.packageName == request.packageName && it.mode == request.mode } ||
			downloadRequestsById.values.any { it.packageName == request.packageName && it.mode == request.mode } ||
			(activeInstallerPackage == request.packageName && activeInstallerMode == request.mode)
		if (alreadyQueued) return
		pendingInstallQueue += request
		viewModel.setExtensionInProgress(request.packageName, true)
		processInstallQueue()
	}

	private fun confirmAndEnqueueInstall(request: SourcesCatalogViewModel.InstallRequest) {
		val replacement = request.replacement
		if (replacement == null) {
			enqueueInstall(request)
			return
		}
		val keepCurrent = { viewModel.clearExtensionInProgress(request.packageName) }
		keepCurrent()
		showConfirmDialog(
			context = this,
			icon = R.drawable.ic_storefront,
			title = getString(R.string.replace_extension_store_title),
			message = getString(
				R.string.replace_extension_store_message,
				request.packageName,
				replacement.currentStoreName,
				replacement.newStoreName,
			),
			confirmLabel = getString(R.string.replace_store),
			secondaryLabel = getString(R.string.keep_current_store),
			onSecondary = keepCurrent,
			onCancel = keepCurrent,
		) {
			enqueueInstall(request)
		}
	}

	private fun processInstallQueue() {
		if (!settings.isPrivateInstallEnabled && !settings.isShizukuInstallerEnabled && !canInstallPackages()) {
			requestInstallPackagesPermission()
			return
		}
		downloadAndInstallExtension(pendingInstallQueue.removeFirstOrNull() ?: return)
	}

	private fun downloadAndInstallExtension(requestModel: SourcesCatalogViewModel.InstallRequest) {
		val downloadId = nextDownloadId++
		val fileName = "$EXTENSION_APK_PREFIX${requestModel.packageName}.apk"
		downloadRequestsById[downloadId] = PendingDownload(
			packageName = requestModel.packageName,
			fileName = fileName,
			storeId = requestModel.storeId,
			mode = requestModel.mode,
			isProviderReplacement = requestModel.replacement != null,
		)
		Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show()
		lifecycleScope.launch {
			val result = runCatching {
				withContext(Dispatchers.IO) { downloadApk(requestModel.url, fileName) }
			}
			if (result.isSuccess) {
				pendingDownloadedInstalls += downloadId
				processDownloadedInstallerQueue()
			} else {
				viewModel.clearExtensionInProgress(downloadRequestsById.remove(downloadId)?.packageName)
				Toast.makeText(this@SourcesCatalogActivity, R.string.extension_download_failed, Toast.LENGTH_LONG).show()
			}
		}
		processInstallQueue()
	}

	private fun downloadApk(url: String, fileName: String) {
		val destination = File(cacheDir, fileName)
		val tmp = File(cacheDir, "$fileName.tmp")
		try {
			val request = Request.Builder().url(url).get().build()
			httpClient.newCall(request).execute().use { response ->
				if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
				response.body.byteStream().use { input ->
					tmp.outputStream().buffered().use { output -> input.copyTo(output) }
				}
			}
			if (!tmp.renameTo(destination)) tmp.copyTo(destination, overwrite = true)
		} finally {
			tmp.delete()
		}
	}

	private fun installDownloadedApk(downloadId: Long) {
		val pendingDownload = downloadRequestsById.remove(downloadId)
		val apkFile = getDownloadedApkFile(pendingDownload?.fileName)
		val archive = apkFile?.let(::getArchivePackageInfo)
		if (
			pendingDownload == null ||
			apkFile == null ||
			!apkFile.isFile ||
			archive == null ||
			archive.packageName != pendingDownload.packageName ||
			!MihonExtensionLoader.isPackageAnExtensionStatic(archive) ||
			MihonExtensionLoader.getSignatures(archive).isEmpty()
		) {
			viewModel.clearExtensionInProgress(pendingDownload?.packageName)
			removeDownloadedApk(pendingDownload?.fileName)
			Toast.makeText(this, R.string.shizuku_invalid_package, Toast.LENGTH_LONG).show()
			processDownloadedInstallerQueue()
			return
		}
		val expectedPackage = pendingDownload.packageName
		if (pendingDownload.mode == ExtensionInstallMode.SANDBOX && apkFile.isFile) {
			activeInstallerPackage = expectedPackage
			activeInstallerStoreId = pendingDownload.storeId
			activeInstallerMode = pendingDownload.mode
			activeInstallerFileName = pendingDownload.fileName
			activeInstallerDownloadId = downloadId
			isInstallerActive = true
			lifecycleScope.launch {
				val success = MihonExtensionLoader.installPrivateExtensionFile(
					this@SourcesCatalogActivity,
					apkFile,
					replaceExistingProvider = pendingDownload.isProviderReplacement,
					expectedPackageName = expectedPackage,
				)
				if (success) {
					finishActiveInstaller(refresh = false, installSucceeded = true)
					viewModel.onPrivateExtensionChanged()
				} else {
					Toast.makeText(
						this@SourcesCatalogActivity,
						getString(R.string.private_extension_install_failed, expectedPackage),
						Toast.LENGTH_LONG,
					).show()
					finishActiveInstaller(refresh = false, installSucceeded = false)
				}
				processDownloadedInstallerQueue()
			}
			return
		}
		if (
			pendingDownload.mode == ExtensionInstallMode.SYSTEM &&
			pendingDownload.isProviderReplacement &&
			!pendingDownload.systemRemovalCompleted &&
			apkFile.isFile &&
			needsSystemRemovalForReplacement(expectedPackage, apkFile)
		) {
			downloadRequestsById[downloadId] = pendingDownload
			pendingReplacementDownloadId = downloadId
			launchSystemUninstall(expectedPackage)
			return
		}
		if (settings.isShizukuInstallerEnabled && apkFile.isFile) {
			activeInstallerPackage = expectedPackage
			activeInstallerStoreId = pendingDownload.storeId
			activeInstallerMode = pendingDownload.mode
			activeInstallerFileName = pendingDownload.fileName
			activeInstallerDownloadId = downloadId
			isInstallerActive = true
			lifecycleScope.launch {
				when (val result = shizukuInstaller.install(apkFile, expectedPackage)) {
					ShizukuExtensionInstaller.InstallResult.Success -> {
						finishActiveInstaller(refresh = true, installSucceeded = true)
					}
					ShizukuExtensionInstaller.InstallResult.Unavailable -> {
						Toast.makeText(this@SourcesCatalogActivity, R.string.shizuku_not_running, Toast.LENGTH_LONG).show()
						finishActiveInstaller(refresh = false, installSucceeded = false)
					}
					ShizukuExtensionInstaller.InstallResult.InvalidPackage -> {
						Toast.makeText(this@SourcesCatalogActivity, R.string.shizuku_invalid_package, Toast.LENGTH_LONG).show()
						finishActiveInstaller(refresh = false, installSucceeded = false)
					}
					is ShizukuExtensionInstaller.InstallResult.Failure -> {
						Toast.makeText(
							this@SourcesCatalogActivity,
							getString(R.string.shizuku_install_failed, result.message.orEmpty()),
							Toast.LENGTH_LONG,
						).show()
						finishActiveInstaller(refresh = false, installSucceeded = false)
					}
				}
				processDownloadedInstallerQueue()
			}
			return
		}
		downloadRequestsById[downloadId] = pendingDownload
		installDownloadedApkWithSystem(downloadId)
	}

	private fun installDownloadedApkWithSystem(downloadId: Long) {
		if (!canInstallPackages()) {
			pendingDownloadedInstalls.addFirst(downloadId)
			requestInstallPackagesPermission()
			return
		}
		val pendingDownload = downloadRequestsById.remove(downloadId)
		activeInstallerPackage = pendingDownload?.packageName
		activeInstallerStoreId = pendingDownload?.storeId
		activeInstallerMode = pendingDownload?.mode
		activeInstallerFileName = pendingDownload?.fileName
		activeInstallerDownloadId = downloadId
		isInstallerActive = true
		val apkUri = getDownloadedApkUri(pendingDownload?.fileName) ?: run {
			finishActiveInstaller(refresh = false, installSucceeded = false)
			return
		}
		val installIntent = createInstallIntent(apkUri)
		try {
			grantInstallerUriPermissions(installIntent, apkUri)
			packageInstallerLauncher.launch(installIntent)
		} catch (_: ActivityNotFoundException) {
			isInstallerActive = false
			viewModel.clearExtensionInProgress(activeInstallerPackage)
			removeDownloadedApk(activeInstallerFileName)
			activeInstallerPackage = null
			activeInstallerFileName = null
			activeInstallerDownloadId = 0L
			Toast.makeText(this, R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
		} catch (_: SecurityException) {
			isInstallerActive = false
			pendingDownload?.let { downloadRequestsById[downloadId] = it }
			pendingDownloadedInstalls.addFirst(downloadId)
			activeInstallerPackage = null
			activeInstallerFileName = null
			activeInstallerDownloadId = 0L
			requestInstallPackagesPermission()
			Toast.makeText(this, R.string.extension_install_permission_required_message, Toast.LENGTH_LONG).show()
		}
	}

	@Suppress("DEPRECATION")
	@SuppressLint("RequestInstallPackagesPolicy")
	private fun createInstallIntent(apkUri: Uri): Intent {
		val installIntent = Intent(Intent.ACTION_INSTALL_PACKAGE)
			.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
			.setDataAndType(apkUri, "application/vnd.android.package-archive")
			.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
			.putExtra(Intent.EXTRA_RETURN_RESULT, true)
		findPackageInstallerPackage(installIntent)?.let(installIntent::setPackage)
		return installIntent
	}

	private fun getDownloadedApkUri(fileName: String?): Uri? =
		getDownloadedApkFile(fileName)?.takeIf { it.isFile }?.let { file ->
			FileProvider.getUriForFile(this, "${BuildConfig.APPLICATION_ID}.files", file)
		}

	private fun getDownloadedApkFile(fileName: String?): File? =
		if (fileName.isNullOrBlank()) null else File(cacheDir, fileName).takeIf { it.exists() }

	@Suppress("DEPRECATION")
	private fun getArchivePackageInfo(apkFile: File): PackageInfo? {
		val flags = PackageManager.GET_META_DATA or
			PackageManager.GET_CONFIGURATIONS or
			PackageManager.GET_SIGNATURES or
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else 0
		return packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags)
	}

	@Suppress("DEPRECATION")
	private fun needsSystemRemovalForReplacement(packageName: String, apkFile: File): Boolean {
		val flags = PackageManager.GET_SIGNATURES or
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else 0
		val installed = runCatching { packageManager.getPackageInfo(packageName, flags) }.getOrNull() ?: return false
		val archive = packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return true
		val signerChanged = MihonExtensionLoader.getSignatures(installed).toSet() !=
			MihonExtensionLoader.getSignatures(archive).toSet()
		val isDowngrade = PackageInfoCompat.getLongVersionCode(archive) <
			PackageInfoCompat.getLongVersionCode(installed)
		return signerChanged || isDowngrade
	}

	private fun launchSystemUninstall(packageName: String) {
		val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			Intent.ACTION_DELETE
		} else {
			@Suppress("DEPRECATION")
			Intent.ACTION_UNINSTALL_PACKAGE
		}
		try {
			uninstallLauncher.launch(Intent(action, Uri.fromParts("package", packageName, null)))
		} catch (_: ActivityNotFoundException) {
			val downloadId = pendingReplacementDownloadId
			pendingReplacementDownloadId = null
			val pending = downloadId?.let(downloadRequestsById::remove)
			viewModel.clearExtensionInProgress(pending?.packageName)
			removeDownloadedApk(pending?.fileName)
			Toast.makeText(this, R.string.operation_not_supported, Toast.LENGTH_SHORT).show()
		}
	}

	@Suppress("DEPRECATION")
	private fun grantInstallerUriPermissions(installIntent: Intent, apkUri: Uri) {
		val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
		for (resolveInfo in packageManager.queryIntentActivities(installIntent, PackageManager.MATCH_DEFAULT_ONLY)) {
			val targetPackage = resolveInfo.activityInfo?.packageName ?: continue
			grantUriPermission(targetPackage, apkUri, flags)
		}
	}

	@Suppress("DEPRECATION")
	private fun findPackageInstallerPackage(installIntent: Intent): String? =
		packageManager.queryIntentActivities(installIntent, PackageManager.MATCH_DEFAULT_ONLY)
			.firstOrNull { resolveInfo ->
				val targetPackage = resolveInfo.activityInfo?.packageName ?: return@firstOrNull false
				targetPackage.contains("packageinstaller", ignoreCase = true) ||
					targetPackage.contains("package.installer", ignoreCase = true)
			}?.activityInfo?.packageName

	private fun finishActiveInstaller(
		packageName: String? = activeInstallerPackage,
		downloadId: Long = activeInstallerDownloadId,
		refresh: Boolean,
		installSucceeded: Boolean = false,
	) {
		val isCurrentInstaller = activeInstallerDownloadId == 0L || downloadId == 0L || activeInstallerDownloadId == downloadId
		if (isCurrentInstaller) isInstallerActive = false
		viewModel.clearExtensionInProgress(packageName)
		if (installSucceeded && packageName != null && activeInstallerStoreId != null && activeInstallerMode != null) {
			storeManager.setOwner(activeInstallerMode!!, packageName, activeInstallerStoreId!!)
		}
		if (installSucceeded && packageName != null) {
			viewModel.notifyExtensionInstalled(packageName)
		}
		removeDownloadedApk(activeInstallerFileName)
		if (isCurrentInstaller) {
			activeInstallerPackage = null
			activeInstallerFileName = null
			activeInstallerDownloadId = 0L
			activeInstallerStoreId = null
			activeInstallerMode = null
		}
		if (refresh) viewModel.refresh()
	}

	private fun removeDownloadedApk(fileName: String?) {
		getDownloadedApkFile(fileName)?.delete()
	}

	private fun processDownloadedInstallerQueue() {
		if (isInstallerActive) return
		while (!isInstallerActive) {
			val downloadId = pendingDownloadedInstalls.removeFirstOrNull() ?: break
			installDownloadedApk(downloadId)
		}
	}

	private fun canInstallPackages(): Boolean =
		Build.VERSION.SDK_INT < Build.VERSION_CODES.O || packageManager.canRequestPackageInstalls()

	private fun requestInstallPackagesPermission() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
		installPermissionLauncher.launch(
			Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
		)
	}

	private fun ensureInstallPermissionAccess() {
		if (canInstallPackages()) return
		showConfirmDialog(
			context = this,
			icon = R.drawable.ic_shield,
			title = getString(R.string.extension_install_permission_required_title),
			message = getString(R.string.extension_install_permission_required_message),
			cancelable = false,
			onCancel = ::closeExtensionManagerToExplore,
		) {
			requestInstallPackagesPermission()
		}
	}

	private fun closeExtensionManagerToExplore() {
		startActivity(
			AppRouter.homeIntent(this)
				.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
		)
		finish()
	}

	private fun clearOldApks() {
		try {
			cacheDir.listFiles()?.forEach { file ->
				if (file.name.startsWith(EXTENSION_APK_PREFIX) && System.currentTimeMillis() - file.lastModified() > STALE_APK_AGE_MS) {
					file.delete()
				}
			}
		} catch (_: Exception) {
		}
	}

	private data class PendingDownload(
		val packageName: String,
		val fileName: String,
		val storeId: String,
		val mode: ExtensionInstallMode,
		val isProviderReplacement: Boolean,
		val systemRemovalCompleted: Boolean = false,
	)

	private companion object {
		const val STALE_APK_AGE_MS = 24L * 60L * 60L * 1000L
	}
}
