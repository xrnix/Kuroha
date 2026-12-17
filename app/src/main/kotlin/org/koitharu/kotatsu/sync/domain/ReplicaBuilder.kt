package org.koitharu.kotatsu.sync.domain

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import org.koitharu.kotatsu.backups.data.model.MangaBackup
import org.koitharu.kotatsu.sync.domain.CustomCoverCodec
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.model.LocalMangaSource
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.util.ext.toFileOrNull
import org.koitharu.kotatsu.core.util.ext.toUriOrNull
import org.koitharu.kotatsu.mihon.MihonExtensionLoader
import org.koitharu.kotatsu.novel.NovelMangaSource
import org.koitharu.kotatsu.novel.NovelSyncStorage
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.reader.data.erase.HiddenImagesDatabase
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionInstallMode
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreManager
import org.koitharu.kotatsu.sync.data.db.SyncRowEntity
import org.koitharu.kotatsu.sync.data.db.SyncTriggers
import org.koitharu.kotatsu.sync.data.model.FeedKeys
import org.koitharu.kotatsu.sync.data.model.RBookmark
import org.koitharu.kotatsu.sync.data.model.RCategory
import org.koitharu.kotatsu.sync.data.model.RFavourite
import org.koitharu.kotatsu.sync.data.model.RFeed
import org.koitharu.kotatsu.sync.data.model.RHiddenImage
import org.koitharu.kotatsu.sync.data.model.RHistory
import org.koitharu.kotatsu.sync.data.model.RInstalledExtension
import org.koitharu.kotatsu.sync.data.model.RInstalledNovelPlugin
import org.koitharu.kotatsu.sync.data.model.RMangaPrefs
import org.koitharu.kotatsu.sync.data.model.RNovelBookmark
import org.koitharu.kotatsu.sync.data.model.RNovelHighlight
import org.koitharu.kotatsu.sync.data.model.RNovelReaderPrefs
import org.koitharu.kotatsu.sync.data.model.RPref
import org.koitharu.kotatsu.sync.data.model.RScrobbling
import org.koitharu.kotatsu.sync.data.model.RSource
import org.koitharu.kotatsu.sync.data.model.RSourcePreset
import org.koitharu.kotatsu.sync.data.model.RStats
import org.koitharu.kotatsu.sync.data.model.RTombstone
import org.koitharu.kotatsu.sync.data.model.Replica
import org.koitharu.kotatsu.sync.data.model.SyncContent
import org.koitharu.kotatsu.sync.data.model.SyncRecord
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Turns the local database (plus already-detected prefs) into this device's [Replica]. */
@Singleton
class ReplicaBuilder @Inject constructor(
	@ApplicationContext private val context: Context,
	private val database: MangaDatabase,
	private val coverCodec: CustomCoverCodec,
	private val appSettings: AppSettings,
	private val extensionLoader: MihonExtensionLoader,
	private val storeManager: ExtensionStoreManager,
	private val hiddenImagesDatabase: HiddenImagesDatabase,
	private val novelAddonManager: NovelAddonManager,
) {

	/** A local custom cover that has to exist in the sync store as `cover_<hash>`; read again on upload. */
	class Cover(val hash: String, val extension: String?, val url: String)

	class Local(val replica: Replica, val covers: List<Cover>)

	private class CoverInfo(val stamp: Long?, val hash: String, val extension: String?)

	// Builds run every few minutes while reading; don't re-read and re-hash unchanged cover files.
	private val coverInfos = HashMap<String, CoverInfo>()

	/**
	 * Local category id → cross-device uid. Guarantees every category has a distinct uid: a category
	 * the triggers never saw (the pre-populated one) gets its title uid, and a uid shared by two local
	 * categories (e.g. a renamed one and a new one taking its old name) stays with the older category.
	 */
	suspend fun categoryUids(): Map<Int, String> {
		val dao = database.getSyncDao()
		val rows = dao.findRows(SyncTriggers.CATEGORIES).associateBy { it.pk }
		val result = HashMap<Int, String>()
		val used = HashSet<String>()
		for (category in database.getFavouriteCategoriesDao().findAllForSync().sortedBy { it.categoryId }) {
			val pk = category.categoryId.toString()
			val row = rows[pk]
			var uid = row?.syncKey ?: ("t:" + category.title.trim(' '))
			if (!used.add(uid)) {
				uid = UUID.randomUUID().toString().replace("-", "")
				used += uid
			}
			when {
				row == null -> dao.upsertRow(SyncRowEntity(SyncTriggers.CATEGORIES, pk, 0L, false, uid))
				row.syncKey != uid -> dao.setKey(SyncTriggers.CATEGORIES, pk, uid)
			}
			result[category.categoryId] = uid
		}
		return result
	}

	suspend fun build(
		deviceId: String,
		content: Set<SyncContent>,
		categoryUids: Map<Int, String>,
		prefs: List<RPref>,
	): Local {
		val syncDao = database.getSyncDao()
		val tombstones = ArrayList<RTombstone>()
		val mangaIds = HashSet<Long>()

		suspend fun versions(table: String): Map<String, SyncRowEntity> {
			val rows = syncDao.findRows(table)
			for (row in rows) {
				if (!row.isDeleted) continue
				val key = when (table) {
					SyncTriggers.FAVOURITES -> {
						row.pk.substringAfter(':').toIntOrNull()
							?.let { categoryUids[it] }
							?.let { row.pk.substringBefore(':') + ':' + it }
					}

					SyncTriggers.CATEGORIES -> row.syncKey
					SyncTriggers.FEED -> row.syncKey?.let(FeedKeys::ofRaw)
					else -> row.pk
				} ?: continue
				tombstones += RTombstone(table, key, row.version)
			}
			return rows.associateBy { it.pk }
		}

		var categories = emptyList<RCategory>()
		var favourites = emptyList<RFavourite>()
		if (SyncContent.FAVOURITES in content) {
			val v = versions(SyncTriggers.CATEGORIES)
			categories = database.getFavouriteCategoriesDao().findAllForSync().mapNotNull { c ->
				RCategory(
					uid = categoryUids[c.categoryId] ?: return@mapNotNull null,
					title = c.title,
					sortKey = c.sortKey,
					order = c.order,
					track = c.track,
					downloadNewChapters = c.downloadNewChapters,
					isVisibleInLibrary = c.isVisibleInLibrary,
					createdAt = c.createdAt,
					deletedAt = c.deletedAt,
					v = v[c.categoryId.toString()]?.version ?: 0L,
				)
			}
			val fv = versions(SyncTriggers.FAVOURITES)
			val catDefaultDeleteV = HashMap<Long, Long>()
			for (t in tombstones) {
				if (t.table == SyncTriggers.FAVOURITES && t.recordKey.endsWith(":cat_default")) {
					t.recordKey.substringBefore(':').toLongOrNull()?.let { mid ->
						catDefaultDeleteV.merge(mid, t.v, ::maxOf)
					}
				}
			}
			val rawFavourites = database.getFavouritesDao().findAllForSync().mapNotNull { f ->
				mangaIds += f.mangaId
				val uid = categoryUids[f.categoryId.toInt()] ?: return@mapNotNull null
				val version = fv["${f.mangaId}:${f.categoryId}"]?.version ?: 0L
				if (uid == "cat_default" && f.deletedAt != 0L) {
					catDefaultDeleteV.merge(f.mangaId, maxOf(version, f.deletedAt), ::maxOf)
				}
				RFavourite(
					mangaId = f.mangaId,
					categoryUid = uid,
					sortKey = f.sortKey,
					isPinned = f.isPinned,
					createdAt = f.createdAt,
					deletedAt = f.deletedAt,
					v = version,
				)
			}
			// Keep cat_default moves safe: when moving a manga from cat_default to a named
			// category, ensure the live named-category RFavourite has v >= any cat_default tombstone.
			favourites = rawFavourites.map { f ->
				val minV = if (f.deletedAt == 0L && f.categoryUid != "cat_default") catDefaultDeleteV[f.mangaId] else null
				if (minV != null && f.v < minV) f.copy(v = minV) else f
			}
		}

		var history = emptyList<RHistory>()
		if (SyncContent.HISTORY in content) {
			val v = versions(SyncTriggers.HISTORY)
			history = database.getHistoryDao().findAllForSync().map { h ->
				mangaIds += h.mangaId
				RHistory(
					mangaId = h.mangaId,
					createdAt = h.createdAt,
					updatedAt = h.updatedAt,
					chapterId = h.chapterId,
					page = h.page,
					scroll = h.scroll,
					percent = h.percent,
					chaptersCount = h.chaptersCount,
					deletedAt = h.deletedAt,
					v = v[h.mangaId.toString()]?.version ?: 0L,
				)
			}
		}

		var stats = emptyList<RStats>()
		if (SyncContent.STATS in content) {
			val v = versions(SyncTriggers.STATS)
			stats = syncDao.findAllStats().map { s ->
				RStats(s.mangaId, s.startedAt, s.duration, s.pages, s.chapters, v["${s.mangaId}:${s.startedAt}"]?.version ?: 0L)
			}
		}

		var bookmarks = emptyList<RBookmark>()
		if (SyncContent.BOOKMARKS in content) {
			val v = versions(SyncTriggers.BOOKMARKS)
			bookmarks = syncDao.findAllBookmarks().map { b ->
				mangaIds += b.mangaId
				RBookmark(
					mangaId = b.mangaId,
					pageId = b.pageId,
					chapterId = b.chapterId,
					page = b.page,
					scroll = b.scroll,
					imageUrl = b.imageUrl,
					createdAt = b.createdAt,
					percent = b.percent,
					v = v["${b.mangaId}:${b.pageId}"]?.version ?: 0L,
				)
			}
		}

		var scrobblings = emptyList<RScrobbling>()
		if (SyncContent.TRACKING in content) {
			val v = versions(SyncTriggers.SCROBBLINGS)
			scrobblings = syncDao.findAllScrobblings().map { s ->
				RScrobbling(
					scrobbler = s.scrobbler,
					id = s.id,
					mangaId = s.mangaId,
					targetId = s.targetId,
					status = s.status,
					chapter = s.chapter,
					comment = s.comment,
					rating = s.rating,
					v = v["${s.scrobbler}:${s.id}:${s.mangaId}"]?.version ?: 0L,
				)
			}
		}

		var feed = emptyList<RFeed>()
		if (SyncContent.FEED in content) {
			val v = versions(SyncTriggers.FEED)
			feed = database.getTrackLogsDao().findAllForSync().map { log ->
				mangaIds += log.mangaId
				RFeed(log.mangaId, log.chapters, log.chapterIds, log.createdAt, log.isUnread, v[log.id.toString()]?.version ?: 0L)
			}.distinctBy { it.key } // duplicates are collapsed by the applier's feed normalization
		}

		var mangaPrefs = emptyList<RMangaPrefs>()
		val covers = ArrayList<Cover>()
		if (SyncContent.CUSTOM_COVERS in content) {
			val v = versions(SyncTriggers.MANGA_PREFS)
			mangaPrefs = syncDao.findAllMangaPrefs().map { p ->
				mangaIds += p.mangaId
				val cover = coverInfo(p.coverUrlOverride)
				val coverHash = cover?.hash
				if (cover != null) {
					covers += Cover(cover.hash, cover.extension, checkNotNull(p.coverUrlOverride))
				}
				RMangaPrefs(
					mangaId = p.mangaId,
					mode = p.mode,
					cfBrightness = p.cfBrightness,
					cfContrast = p.cfContrast,
					cfInvert = p.cfInvert,
					cfGrayscale = p.cfGrayscale,
					cfBookEffect = p.cfBookEffect,
					titleOverride = p.titleOverride,
					descriptionOverride = p.descriptionOverride,
					coverUrl = p.coverUrlOverride.takeIf { cover == null && coverCodec.isPortableCoverUrl(it) },
					coverHash = coverHash,
					coverExtension = cover?.extension,
					contentRatingOverride = p.contentRatingOverride,
					mergeScanlators = p.mergeScanlators,
					mergedScanlators = p.mergedScanlators,
					v = v[p.mangaId.toString()]?.version ?: 0L,
				)
			}
		}

		val sources = if (SyncContent.SETTINGS in content) {
			val sv = versions(SyncTriggers.SOURCES)
			syncDao.findAllSources().map { s ->
				RSource(
					source = s.source,
					isEnabled = s.isEnabled,
					sortKey = s.sortKey,
					isPinned = s.isPinned,
					v = sv[s.source]?.version ?: 0L,
				)
			}.sortedByKey()
		} else {
			emptyList()
		}

		val sourcePresets = if (SyncContent.SETTINGS in content) {
			runCatchingCancellable {
				database.getSourcePresetsDao().findAll().map { p ->
					RSourcePreset(
						title = p.title,
						languages = p.languages,
						sources = p.sources,
						sortKey = p.sortKey,
						createdAt = p.createdAt,
						deletedAt = p.deletedAt,
					)
				}.sortedBy { it.key }
			}.getOrDefault(emptyList())
		} else {
			emptyList()
		}

		val isSandboxed = appSettings.isPrivateInstallEnabled
		val installedExtensions = if (SyncContent.SETTINGS in content) {
			runCatchingCancellable {
				val mode = if (isSandboxed) ExtensionInstallMode.SANDBOX else ExtensionInstallMode.SYSTEM
				extensionLoader.getInstalledExtensions(context, privateMode = isSandboxed)
					.map { ext ->
						val ownerUrl = storeManager.owner(mode, ext)?.indexUrl
						RInstalledExtension(
							pkgName = ext.pkgName,
							name = ext.appName,
							lang = ext.lang,
							repoUrl = ownerUrl,
							sandboxed = isSandboxed,
						)
					}
					.sortedBy { it.pkgName }
			}.getOrDefault(emptyList())
		} else {
			emptyList()
		}

		val hiddenImages = if (SyncContent.SETTINGS in content) {
			runCatchingCancellable {
				hiddenImagesDatabase.getDao().observeAll().first()
					.filter { it.parentId == null }
					.map { h ->
						RHiddenImage(
							hashHorizontal = h.hashHorizontal,
							hashVertical = h.hashVertical,
							mean = h.mean,
							aspect = h.aspect,
							xStart = h.xStart,
							xEnd = h.xEnd,
							createdAt = h.createdAt,
							mangaTitle = h.mangaTitle,
							pageId = h.pageId,
							yStart = h.yStart,
							padTop = h.padTop,
							padBottom = h.padBottom,
							removesRows = h.removesRows,
						)
					}
					.sortedBy { it.dedupeKey }
			}.getOrDefault(emptyList())
		} else {
			emptyList()
		}

		// Manga/EPUBs imported from local files point at this device's storage and can't open anywhere else.
		val localOnly = HashSet<Long>().apply {
			syncDao.findMangaIds(LocalMangaSource.name).forEach { add(it) }
			syncDao.findMangaIds(NovelMangaSource.LOCAL_EPUB.name).forEach { add(it) }
		}
		mangaIds.removeAll(localOnly)
		val manga = mangaIds.chunked(500).flatMap { syncDao.findManga(it) }.map(::MangaBackup).sortedBy { it.id }

		val novelBookmarks = if (SyncContent.BOOKMARKS in content) {
			runCatchingCancellable { NovelSyncStorage.readBookmarks(context) }.getOrDefault(emptyList())
		} else {
			emptyList()
		}
		val novelHighlights = if (SyncContent.BOOKMARKS in content) {
			runCatchingCancellable { NovelSyncStorage.readHighlights(context) }.getOrDefault(emptyList())
		} else {
			emptyList()
		}
		val novelReaderPrefs = if (SyncContent.SETTINGS in content) {
			runCatchingCancellable { NovelSyncStorage.readReaderPrefs(context) }.getOrNull()
		} else {
			null
		}
		val installedNovelPlugins = if (SyncContent.SETTINGS in content && novelAddonManager.isEnabled) {
			runCatchingCancellable {
				novelAddonManager.getEngineOrNull()?.getInstalledPlugins().orEmpty()
					.map { p ->
						RInstalledNovelPlugin(
							id = p.id,
							name = p.name,
							lang = p.lang,
							version = p.version,
							site = p.site,
							iconUrl = p.iconUrl,
							scriptUrl = p.scriptUrl,
						)
					}
					.sortedBy { it.id }
			}.getOrDefault(emptyList())
		} else {
			emptyList()
		}

		val replica = Replica(
			deviceId = deviceId,
			deviceName = Build.MODEL.orEmpty(),
			content = content.mapTo(sortedSetOf()) { it.key },
			manga = manga,
			categories = categories.sortedByKey(),
			favourites = favourites.filterNot { it.mangaId in localOnly }.sortedByKey(),
			history = history.filterNot { it.mangaId in localOnly }.sortedByKey(),
			bookmarks = bookmarks.filterNot { it.mangaId in localOnly }.sortedByKey(),
			scrobblings = scrobblings.filterNot { it.mangaId in localOnly }.sortedByKey(),
			stats = stats.filterNot { it.mangaId in localOnly }.sortedByKey(),
			feed = feed.filterNot { it.mangaId in localOnly }.sortedByKey(),
			mangaPrefs = mangaPrefs.filterNot { it.mangaId in localOnly }.sortedByKey(),
			prefs = if (SyncContent.SETTINGS in content) prefs.sortedByKey() else emptyList(),
			sources = sources,
			tombstones = tombstones.sortedWith(compareBy({ it.table }, { it.recordKey })),
			sourcePresets = sourcePresets,
			installedExtensions = installedExtensions,
			sandboxedExtensions = if (SyncContent.SETTINGS in content) isSandboxed else null,
			hiddenImages = hiddenImages,
			novelBookmarks = novelBookmarks,
			novelHighlights = novelHighlights,
			novelReaderPrefs = novelReaderPrefs,
			installedNovelPlugins = installedNovelPlugins,
		)
		return Local(replica, covers.distinctBy { it.hash })
	}

	suspend fun coverBytes(cover: Cover): ByteArray? = coverCodec.readRaw(cover.url)?.bytes

	private suspend fun coverInfo(url: String?): CoverInfo? {
		if (url == null) return null
		val file = url.toUriOrNull()?.toFileOrNull()?.takeIf { it.isFile }
		val stamp = file?.let { it.length() * 31 + it.lastModified() }
		coverInfos[url]?.let { if (stamp != null && it.stamp == stamp) return it }
		val raw = coverCodec.readRaw(url) ?: return null
		return CoverInfo(stamp, CustomCoverCodec.sha256(raw.bytes), raw.extension).also { coverInfos[url] = it }
	}

	private fun <T : SyncRecord> List<T>.sortedByKey() = sortedBy { it.key }
}
