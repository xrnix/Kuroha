package app.kuroha.scrobbling

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.ElementsIntoSet
import okhttp3.OkHttpClient
import app.kuroha.BuildConfig
import app.kuroha.core.db.MangaDatabase
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.network.BaseHttpClient
import app.kuroha.core.network.CloudFlareInterceptor
import app.kuroha.core.network.CurlLoggingInterceptor
import app.kuroha.scrobbling.anilist.data.AniListAuthenticator
import app.kuroha.scrobbling.anilist.data.AniListInterceptor
import app.kuroha.scrobbling.anilist.domain.AniListScrobbler
import app.kuroha.scrobbling.common.data.ScrobblerStorage
import app.kuroha.scrobbling.common.data.TrackerRateLimitInterceptor
import app.kuroha.scrobbling.common.data.TrackerRateLimitRegistry
import app.kuroha.scrobbling.common.domain.Scrobbler
import app.kuroha.scrobbling.common.domain.model.ScrobblerService
import app.kuroha.scrobbling.common.domain.model.ScrobblerType
import app.kuroha.scrobbling.kitsu.data.KitsuAuthenticator
import app.kuroha.scrobbling.kitsu.data.KitsuInterceptor
import app.kuroha.scrobbling.kitsu.data.KitsuRepository
import app.kuroha.scrobbling.kitsu.domain.KitsuScrobbler
import app.kuroha.scrobbling.mal.data.MALAuthenticator
import app.kuroha.scrobbling.comick.data.ComickAuthenticator
import app.kuroha.scrobbling.comick.data.ComickInterceptor
import app.kuroha.scrobbling.comick.domain.ComickScrobbler
import app.kuroha.scrobbling.mal.data.MALInterceptor
import app.kuroha.scrobbling.mal.domain.MALScrobbler
import app.kuroha.scrobbling.mangabaka.data.MangaBakaAuthenticator
import app.kuroha.scrobbling.mangabaka.data.MangaBakaInterceptor
import app.kuroha.scrobbling.mangabaka.domain.MangaBakaScrobbler
import app.kuroha.scrobbling.shikimori.data.ShikimoriAuthenticator
import app.kuroha.scrobbling.shikimori.data.ShikimoriInterceptor
import app.kuroha.scrobbling.shikimori.domain.ShikimoriScrobbler
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object ScrobblingModule {

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.SHIKIMORI)
	fun provideShikimoriHttpClient(
		@BaseHttpClient baseHttpClient: OkHttpClient,
		authenticator: ShikimoriAuthenticator,
		@ScrobblerType(ScrobblerService.SHIKIMORI) storage: ScrobblerStorage,
		rateLimits: TrackerRateLimitRegistry,
	): OkHttpClient = baseHttpClient.newBuilder().apply {
		authenticator(authenticator)
		addInterceptor(ShikimoriInterceptor(storage))
		addInterceptor(TrackerRateLimitInterceptor(rateLimits.limiter(ScrobblerService.SHIKIMORI)))
		addInterceptor(CloudFlareInterceptor())
	}.build()

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.MAL)
	fun provideMALHttpClient(
		@BaseHttpClient baseHttpClient: OkHttpClient,
		authenticator: MALAuthenticator,
		@ScrobblerType(ScrobblerService.MAL) storage: ScrobblerStorage,
		rateLimits: TrackerRateLimitRegistry,
	): OkHttpClient = baseHttpClient.newBuilder().apply {
		authenticator(authenticator)
		addInterceptor(MALInterceptor(storage))
		addInterceptor(TrackerRateLimitInterceptor(rateLimits.limiter(ScrobblerService.MAL)))
		addInterceptor(CloudFlareInterceptor())
	}.build()

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.ANILIST)
	fun provideAniListHttpClient(
		@BaseHttpClient baseHttpClient: OkHttpClient,
		authenticator: AniListAuthenticator,
		@ScrobblerType(ScrobblerService.ANILIST) storage: ScrobblerStorage,
		rateLimits: TrackerRateLimitRegistry,
	): OkHttpClient = baseHttpClient.newBuilder().apply {
		authenticator(authenticator)
		addInterceptor(AniListInterceptor(storage))
		addInterceptor(TrackerRateLimitInterceptor(rateLimits.limiter(ScrobblerService.ANILIST)))
		addInterceptor(CloudFlareInterceptor())
	}.build()

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.MANGABAKA)
	fun provideMangaBakaHttpClient(
		@BaseHttpClient baseHttpClient: OkHttpClient,
		authenticator: MangaBakaAuthenticator,
		@ScrobblerType(ScrobblerService.MANGABAKA) storage: ScrobblerStorage,
		rateLimits: TrackerRateLimitRegistry,
	): OkHttpClient = baseHttpClient.newBuilder().apply {
		authenticator(authenticator)
		addInterceptor(MangaBakaInterceptor(storage))
		addInterceptor(TrackerRateLimitInterceptor(rateLimits.limiter(ScrobblerService.MANGABAKA)))
		addInterceptor(CloudFlareInterceptor())
	}.build()

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.COMICK)
	fun provideComickHttpClient(
		@BaseHttpClient baseHttpClient: OkHttpClient,
		authenticator: ComickAuthenticator,
		@ScrobblerType(ScrobblerService.COMICK) storage: ScrobblerStorage,
		rateLimits: TrackerRateLimitRegistry,
	): OkHttpClient = baseHttpClient.newBuilder().apply {
		authenticator(authenticator)
		addInterceptor(ComickInterceptor(storage))
		addInterceptor(TrackerRateLimitInterceptor(rateLimits.limiter(ScrobblerService.COMICK)))
		addInterceptor(CloudFlareInterceptor())
	}.build()

	@Provides
	@Singleton
	fun provideKitsuRepository(
		@ApplicationContext context: Context,
		@ScrobblerType(ScrobblerService.KITSU) storage: ScrobblerStorage,
		database: MangaDatabase,
		authenticator: KitsuAuthenticator,
		rateLimits: TrackerRateLimitRegistry,
		settings: AppSettings,
	): KitsuRepository {
		val okHttp = OkHttpClient.Builder().apply {
			authenticator(authenticator)
			addInterceptor(KitsuInterceptor(storage))
			addInterceptor(TrackerRateLimitInterceptor(rateLimits.limiter(ScrobblerService.KITSU)))
			addInterceptor(CloudFlareInterceptor())
			if (BuildConfig.DEBUG) {
				addInterceptor(CurlLoggingInterceptor())
			}
		}.build()
		return KitsuRepository(context, okHttp, storage, database, settings)
	}

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.ANILIST)
	fun provideAniListStorage(
		@ApplicationContext context: Context,
	): ScrobblerStorage = ScrobblerStorage(context, ScrobblerService.ANILIST)

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.SHIKIMORI)
	fun provideShikimoriStorage(
		@ApplicationContext context: Context,
	): ScrobblerStorage = ScrobblerStorage(context, ScrobblerService.SHIKIMORI)

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.MAL)
	fun provideMALStorage(
		@ApplicationContext context: Context,
	): ScrobblerStorage = ScrobblerStorage(context, ScrobblerService.MAL)

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.KITSU)
	fun provideKitsuStorage(
		@ApplicationContext context: Context,
	): ScrobblerStorage = ScrobblerStorage(context, ScrobblerService.KITSU)

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.MANGABAKA)
	fun provideMangaBakaStorage(
		@ApplicationContext context: Context,
	): ScrobblerStorage = ScrobblerStorage(context, ScrobblerService.MANGABAKA)

	@Provides
	@Singleton
	@ScrobblerType(ScrobblerService.COMICK)
	fun provideComickStorage(
		@ApplicationContext context: Context,
	): ScrobblerStorage = ScrobblerStorage(context, ScrobblerService.COMICK)

	@Provides
	@ElementsIntoSet
	fun provideScrobblers(
		shikimoriScrobbler: ShikimoriScrobbler,
		aniListScrobbler: AniListScrobbler,
		malScrobbler: MALScrobbler,
		kitsuScrobbler: KitsuScrobbler,
		mangaBakaScrobbler: MangaBakaScrobbler,
		comickScrobbler: ComickScrobbler,
	): Set<@JvmSuppressWildcards Scrobbler> = setOf(
		shikimoriScrobbler,
		aniListScrobbler,
		malScrobbler,
		kitsuScrobbler,
		mangaBakaScrobbler,
		comickScrobbler,
	)
}
