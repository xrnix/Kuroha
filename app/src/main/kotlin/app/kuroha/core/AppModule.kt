package app.kuroha.core

import android.app.Application
import android.content.Context
import android.os.Build
import android.provider.SearchRecentSuggestions
import android.text.Html
import androidx.collection.arraySetOf
import androidx.core.content.ContextCompat
import androidx.room.InvalidationTracker
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.allowRgb565
import coil3.svg.SvgDecoder
import coil3.util.DebugLogger
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ElementsIntoSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.OkHttpClient
import app.kuroha.BuildConfig
import app.kuroha.backups.domain.BackupObserver
import app.kuroha.core.db.MangaDatabase
import app.kuroha.core.exceptions.resolve.CaptchaAutoResolveCoordinator
import app.kuroha.core.exceptions.resolve.CaptchaHandler
import app.kuroha.core.image.AvifImageDecoder
import app.kuroha.core.image.CbzFetcher
import app.kuroha.core.image.MihonImageFetcher
import app.kuroha.mihon.MihonExtensionManager
import app.kuroha.core.image.JxlImageDecoder
import app.kuroha.core.image.MangaSourceHeaderInterceptor
import app.kuroha.core.network.MangaHttpClient
import app.kuroha.core.network.imageproxy.ImageProxyInterceptor
import app.kuroha.core.network.webview.WebViewExecutor
import app.kuroha.core.os.AppShortcutManager
import app.kuroha.core.os.NetworkState
import app.kuroha.core.parser.MangaLoaderContextImpl
import app.kuroha.core.parser.favicon.FaviconFetcher
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.ui.image.CoilImageGetter
import app.kuroha.core.ui.util.ActivityRecreationHandle
import app.kuroha.core.ui.util.ForegroundActivityHolder
import app.kuroha.core.util.AcraScreenLogger
import app.kuroha.core.util.FileSize
import app.kuroha.core.util.ext.connectivityManager
import app.kuroha.core.util.ext.isLowRamDevice
import app.kuroha.details.ui.pager.pages.MangaPageFetcher
import app.kuroha.details.ui.pager.pages.MangaPageKeyer
import app.kuroha.local.data.CacheDir
import app.kuroha.local.data.FaviconCache
import app.kuroha.local.data.LocalStorageCache
import app.kuroha.local.data.LocalStorageChanges
import app.kuroha.local.data.PageCache
import app.kuroha.local.domain.model.LocalManga
import app.kuroha.main.domain.CoverRestoreInterceptor
import app.kuroha.main.ui.protect.AppProtectHelper
import app.kuroha.main.ui.protect.ScreenshotPolicyHelper
import org.koitharu.kotatsu.parsers.MangaLoaderContext
import app.kuroha.search.ui.MangaSuggestionsProvider
import app.kuroha.widget.WidgetUpdater
import javax.inject.Provider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface AppModule {

	@Binds
	fun bindMangaLoaderContext(mangaLoaderContextImpl: MangaLoaderContextImpl): MangaLoaderContext

	@Binds
	fun bindImageGetter(coilImageGetter: CoilImageGetter): Html.ImageGetter

	companion object {

		@Provides
		@LocalizedAppContext
		fun provideLocalizedContext(
			@ApplicationContext context: Context,
		): Context = ContextCompat.getContextForLanguage(context)

		@Provides
		@Singleton
		fun provideNetworkState(
			@ApplicationContext context: Context,
			settings: AppSettings,
		) = NetworkState(context.connectivityManager, settings)

		@Provides
		@Singleton
		fun provideMangaDatabase(
			@ApplicationContext context: Context,
		): MangaDatabase = MangaDatabase(context)

		@Provides
		@Singleton
		fun provideCoil(
			@LocalizedAppContext context: Context,
			@MangaHttpClient okHttpClientProvider: Provider<OkHttpClient>,
			faviconFetcherFactory: FaviconFetcher.Factory,
			imageProxyInterceptor: ImageProxyInterceptor,
			pageFetcherFactory: MangaPageFetcher.Factory,
			coverRestoreInterceptor: CoverRestoreInterceptor,
			networkStateProvider: Provider<NetworkState>,
			captchaHandler: CaptchaHandler,
			mihonExtensionManagerProvider: Provider<MihonExtensionManager>,
			webViewExecutorProvider: Provider<WebViewExecutor>,
		): ImageLoader {
			val diskCacheFactory = {
				val rootDir = context.externalCacheDir ?: context.cacheDir
				DiskCache.Builder()
					.directory(rootDir.resolve(CacheDir.THUMBS.dir))
					.maxSizePercent(0.1)
					.maximumMaxSizeBytes(1024L * 1024 * 1024)
					.build()
			}
			val okHttpClientLazy = lazy {
				okHttpClientProvider.get().newBuilder().cache(null).build()
			}
			return ImageLoader.Builder(context)
				.fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(8))
				.decoderCoroutineContext(Dispatchers.IO.limitedParallelism(3))
				.diskCache(diskCacheFactory)
				.allowRgb565(context.isLowRamDevice())
				.eventListener(captchaHandler)
				.components {
					// Must precede OkHttpNetworkFetcherFactory so Mihon-source covers/posters are
					// fetched through the extension's own HttpSource.client + headers.
					add(
						MihonImageFetcher.Factory(
							extensionManager = mihonExtensionManagerProvider,
						),
					)
					add(
						OkHttpNetworkFetcherFactory(
							callFactory = okHttpClientLazy::value,
							connectivityChecker = { networkStateProvider.get() },
						),
					)
					if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
						add(AnimatedImageDecoder.Factory())
					} else {
						add(GifDecoder.Factory())
					}
					add(SvgDecoder.Factory())
					add(CbzFetcher.Factory())
					add(AvifImageDecoder.Factory())
					add(JxlImageDecoder.Factory())
					add(faviconFetcherFactory)
					add(MangaPageKeyer())
					add(pageFetcherFactory)
					add(imageProxyInterceptor)
					add(coverRestoreInterceptor)
					add(MangaSourceHeaderInterceptor(webViewExecutorProvider))
				}.build()
		}

		@Provides
		fun provideSearchSuggestions(
			@ApplicationContext context: Context,
		): SearchRecentSuggestions = MangaSuggestionsProvider.createSuggestions(context)

		@Provides
		@ElementsIntoSet
		fun provideDatabaseObservers(
			widgetUpdater: WidgetUpdater,
			appShortcutManager: AppShortcutManager,
			backupObserver: BackupObserver,
		): Set<@JvmSuppressWildcards InvalidationTracker.Observer> = arraySetOf(
			widgetUpdater,
			appShortcutManager,
			backupObserver,
		)

		@Provides
		@ElementsIntoSet
		fun provideActivityLifecycleCallbacks(
			appProtectHelper: AppProtectHelper,
			activityRecreationHandle: ActivityRecreationHandle,
			acraScreenLogger: AcraScreenLogger,
			screenshotPolicyHelper: ScreenshotPolicyHelper,
			foregroundActivityHolder: ForegroundActivityHolder,
			captchaAutoResolveCoordinator: CaptchaAutoResolveCoordinator,
		): Set<@JvmSuppressWildcards Application.ActivityLifecycleCallbacks> = arraySetOf(
			appProtectHelper,
			activityRecreationHandle,
			acraScreenLogger,
			screenshotPolicyHelper,
			foregroundActivityHolder,
			captchaAutoResolveCoordinator,
		)

		@Provides
		@Singleton
		@LocalStorageChanges
		fun provideMutableLocalStorageChangesFlow(): MutableSharedFlow<LocalManga?> = MutableSharedFlow()

		@Provides
		@LocalStorageChanges
		fun provideLocalStorageChangesFlow(
			@LocalStorageChanges flow: MutableSharedFlow<LocalManga?>,
		): SharedFlow<LocalManga?> = flow.asSharedFlow()

		@Provides
		fun provideWorkManager(
			@ApplicationContext context: Context,
		): WorkManager = WorkManager.getInstance(context)

		@Provides
		@Singleton
		@PageCache
		fun providePageCache(
			@ApplicationContext context: Context,
		) = LocalStorageCache(
			context = context,
			dir = CacheDir.PAGES,
			defaultSize = FileSize.MEGABYTES.convert(200, FileSize.BYTES),
			minSize = FileSize.MEGABYTES.convert(20, FileSize.BYTES),
		)

		@Provides
		@Singleton
		@FaviconCache
		fun provideFaviconCache(
			@ApplicationContext context: Context,
		) = LocalStorageCache(
			context = context,
			dir = CacheDir.FAVICONS,
			defaultSize = FileSize.MEGABYTES.convert(8, FileSize.BYTES),
			minSize = FileSize.MEGABYTES.convert(2, FileSize.BYTES),
		)
	}
}
