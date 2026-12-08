package app.kuroha.core.parser

import androidx.collection.LongObjectMap
import androidx.collection.MutableLongObjectMap
import androidx.core.net.toUri
import androidx.room.withTransaction
import dagger.Reusable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import app.kuroha.core.db.MangaDatabase
import app.kuroha.core.db.TABLE_FAVOURITES
import app.kuroha.core.db.TABLE_FAVOURITE_CATEGORIES
import app.kuroha.core.db.TABLE_PREFERENCES
import app.kuroha.core.db.entity.ContentRating
import app.kuroha.core.db.entity.MangaEntity
import app.kuroha.core.db.entity.MangaPrefsEntity
import app.kuroha.core.db.entity.toEntities
import app.kuroha.core.db.entity.toEntity
import app.kuroha.core.db.entity.toManga
import app.kuroha.core.db.entity.toMangaChapters
import app.kuroha.core.db.entity.toMangaTags
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import app.kuroha.core.model.LocalMangaSource
import app.kuroha.core.model.ScanlatorMerge
import app.kuroha.core.model.MangaSource as ResolveMangaSource
import app.kuroha.core.model.isLocal
import app.kuroha.core.nav.MangaIntent
import app.kuroha.core.os.AppShortcutManager
import app.kuroha.core.prefs.ReaderMode
import app.kuroha.core.ui.model.MangaOverride
import app.kuroha.core.util.ext.toFileOrNull
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.parsers.model.MangaTag
import org.koitharu.kotatsu.parsers.util.nullIfEmpty
import app.kuroha.reader.domain.ReaderColorFilter
import javax.inject.Inject
import javax.inject.Provider

@Reusable
class MangaDataRepository @Inject constructor(
	private val db: MangaDatabase,
	private val resolverProvider: Provider<MangaLinkResolver>,
	private val appShortcutManagerProvider: Provider<AppShortcutManager>,
) {

	suspend fun saveReaderMode(manga: Manga, mode: ReaderMode) {
		db.withTransaction {
			storeMangaLocked(manga, replaceExisting = false)
			val entity = db.getPreferencesDao().find(manga.id) ?: newEntity(manga.id)
			db.getPreferencesDao().upsert(entity.copy(mode = mode.id))
		}
	}

	suspend fun saveColorFilter(manga: Manga, colorFilter: ReaderColorFilter?) {
		db.withTransaction {
			storeMangaLocked(manga, replaceExisting = false)
			val entity = db.getPreferencesDao().find(manga.id) ?: newEntity(manga.id)
			db.getPreferencesDao().upsert(
				entity.copy(
					cfBrightness = colorFilter?.brightness ?: 0f,
					cfContrast = colorFilter?.contrast ?: 0f,
					cfInvert = colorFilter?.isInverted == true,
					cfGrayscale = colorFilter?.isGrayscale == true,
					cfBookEffect = colorFilter?.isBookBackground == true,
				),
			)
		}
	}

	suspend fun resetColorFilters() {
		db.getPreferencesDao().resetColorFilters()
	}

	suspend fun getReaderMode(mangaId: Long): ReaderMode? {
		return db.getPreferencesDao().find(mangaId)?.let { ReaderMode.valueOf(it.mode) }
	}

	suspend fun getColorFilter(mangaId: Long): ReaderColorFilter? {
		return db.getPreferencesDao().find(mangaId)?.getColorFilterOrNull()
	}

	suspend fun getScanlatorMerge(mangaId: Long): ScanlatorMerge {
		val entity = db.getPreferencesDao().find(mangaId) ?: return ScanlatorMerge.None
		if (entity.mergeScanlators) {
			return ScanlatorMerge.All
		}
		val branches = entity.mergedScanlators?.let {
			runCatching { Json.decodeFromString(scanlatorsSerializer, it) }.getOrNull()
		}
		return if (branches != null && branches.size >= 2) ScanlatorMerge.Some(branches.toSet()) else ScanlatorMerge.None
	}

	suspend fun setScanlatorMerge(manga: Manga, merge: ScanlatorMerge) {
		db.withTransaction {
			storeMangaLocked(manga, replaceExisting = false)
			val entity = db.getPreferencesDao().find(manga.id) ?: newEntity(manga.id)
			db.getPreferencesDao().upsert(
				entity.copy(
					mergeScanlators = merge == ScanlatorMerge.All,
					mergedScanlators = (merge as? ScanlatorMerge.Some)?.let {
						Json.encodeToString(scanlatorsSerializer, it.branches.toList())
					},
				),
			)
		}
	}

	suspend fun getOverride(mangaId: Long): MangaOverride? {
		return db.getPreferencesDao().find(mangaId)?.getOverrideOrNull()
	}

	suspend fun getOverrides(): LongObjectMap<MangaOverride> {
		val entities = db.getPreferencesDao().getOverrides()
		val map = MutableLongObjectMap<MangaOverride>(entities.size)
		for (entity in entities) {
			map[entity.mangaId] = entity.getOverrideOrNull() ?: continue
		}
		return map
	}

	suspend fun setOverride(manga: Manga, override: MangaOverride?): MangaOverride? {
		return db.withTransaction {
			storeMangaLocked(manga, replaceExisting = false)
			val dao = db.getPreferencesDao()
			val source = db.getMangaDao().find(manga.id)?.manga ?: manga.toEntity()
			val entity = dao.find(manga.id) ?: newEntity(manga.id)
			val normalizedOverride = override.normalizedAgainst(source)
			dao.upsert(
				entity.copy(
					titleOverride = normalizedOverride?.title?.nullIfEmpty(),
					descriptionOverride = normalizedOverride?.description?.nullIfEmpty(),
					coverUrlOverride = normalizedOverride?.coverUrl?.nullIfEmpty(),
					contentRatingOverride = normalizedOverride?.contentRating?.name,
				),
			)
			normalizedOverride
		}
	}

	fun observeColorFilter(mangaId: Long): Flow<ReaderColorFilter?> {
		return db.getPreferencesDao().observe(mangaId)
			.map { it?.getColorFilterOrNull() }
			.distinctUntilChanged()
	}

	suspend fun findMangaById(mangaId: Long, withChapters: Boolean): Manga? {
		val chapters = if (withChapters) {
			db.getChaptersDao().findAll(mangaId).takeUnless { it.isEmpty() }
		} else {
			null
		}
		return db.getMangaDao().find(mangaId)?.toManga(chapters)
	}

	suspend fun findMangaByPublicUrl(publicUrl: String): Manga? {
		return db.getMangaDao().findByPublicUrl(publicUrl)?.toManga()
	}

	suspend fun resolveIntent(intent: MangaIntent, withChapters: Boolean): Manga? = when {
		intent.manga != null -> {
			val direct = intent.manga.copy(source = ResolveMangaSource(intent.manga.source.name))
			// List/history/favourite items are intentionally lightweight. Prefer the full database
			// snapshot for every remote manga, not just dynamically loaded extension sources, so the
			// detail screen can render its previously fetched metadata and chapters immediately.
			val resolved = if (!direct.isLocal) {
				findMangaById(direct.id, withChapters)?.let { stored ->
					stored.copy(source = ResolveMangaSource(stored.source.name))
				} ?: direct
			} else {
				direct
			}
			resolved.withCachedChaptersIfNeeded(withChapters)
		}
		intent.mangaId != 0L -> findMangaById(intent.mangaId, withChapters)
		intent.uri != null -> resolverProvider.get().resolve(intent.uri).withCachedChaptersIfNeeded(withChapters)
		else -> null
	}

	suspend fun storeManga(
		manga: Manga,
		replaceExisting: Boolean,
		stripAppliedOverride: Boolean = true,
		detailsFetched: Boolean = false,
	) = db.withTransaction {
		storeMangaLocked(manga, replaceExisting, stripAppliedOverride, detailsFetched)
	}

	suspend fun getDetailsUpdatedAt(mangaId: Long): Long {
		return db.getMangaDao().getDetailsUpdatedAt(mangaId) ?: 0L
	}

	suspend fun gcChaptersCache() {
		db.getChaptersDao().gc()
	}

	suspend fun findTags(source: MangaSource): Set<MangaTag> {
		return db.getTagsDao().findTags(source.name).toMangaTags()
	}

	suspend fun cleanupLocalManga() {
		val dao = db.getMangaDao()
		val broken = dao.findAllBySource(LocalMangaSource.name)
			.filter { x -> x.manga.url.toUri().toFileOrNull()?.exists() == false }
		if (broken.isNotEmpty()) {
			dao.delete(broken.map { it.manga })
		}
	}

	suspend fun cleanupDatabase() {
		db.withTransaction {
			gcChaptersCache()
			val idsFromShortcuts = appShortcutManagerProvider.get().getMangaShortcuts()
			db.getMangaDao().cleanup(idsFromShortcuts)
		}
	}

	fun observeOverridesTrigger(emitInitialState: Boolean) = db.invalidationTracker.createFlow(
		tables = arrayOf(TABLE_PREFERENCES),
		emitInitialState = emitInitialState,
	)

	fun observeFavoritesTrigger(emitInitialState: Boolean) = db.invalidationTracker.createFlow(
		tables = arrayOf(TABLE_FAVOURITES, TABLE_FAVOURITE_CATEGORIES),
		emitInitialState = emitInitialState,
	)

	private suspend fun Manga.withCachedChaptersIfNeeded(flag: Boolean): Manga = if (flag && !isLocal && chapters.isNullOrEmpty()) {
		val cachedChapters = db.getChaptersDao().findAll(id)
		if (cachedChapters.isEmpty()) {
			this
		} else {
			copy(chapters = cachedChapters.toMangaChapters())
		}
	} else {
		this
	}

	private suspend fun storeMangaLocked(
		manga: Manga,
		replaceExisting: Boolean,
		stripAppliedOverride: Boolean = true,
		detailsFetched: Boolean = false,
	) {
		val mangaDao = db.getMangaDao()
		val existing = mangaDao.find(manga.id)?.manga
		if (!replaceExisting && existing != null) {
			return
		}
		// Avoid storing local manga if a remote one is already stored.
		if (manga.isLocal && existing != null && existing.source != manga.source.name) {
			return
		}
		val override = if (stripAppliedOverride) {
			db.getPreferencesDao().find(manga.id)?.getOverrideOrNull()
		} else {
			null
		}
		val sourceManga = manga.withoutAppliedOverride(existing, override)
		val tags = sourceManga.tags.toEntities()
		db.getTagsDao().upsert(tags)
		val entity = sourceManga.toEntity().copy(
			detailsUpdatedAt = if (detailsFetched) System.currentTimeMillis() else existing?.detailsUpdatedAt ?: 0L,
		)
		mangaDao.upsert(entity, tags)
		if (!sourceManga.isLocal) {
			sourceManga.chapters?.let { chapters ->
				db.getChaptersDao().replaceAll(sourceManga.id, chapters.withIndex().toEntities(sourceManga.id))
			}
		}
	}

	private fun Manga.withoutAppliedOverride(existing: MangaEntity?, override: MangaOverride?): Manga {
		if (existing == null || override == null) {
			return this
		}
		var result = this
		if (!override.title.isNullOrEmpty() && title == override.title) {
			result = result.copy(title = existing.title)
		}
		if (!override.description.isNullOrEmpty() && description == override.description) {
			result = result.copy(description = existing.description)
		}
		if (!override.coverUrl.isNullOrEmpty()) {
			result = result.copy(
				coverUrl = if (coverUrl == override.coverUrl) existing.coverUrl else coverUrl,
				largeCoverUrl = if (largeCoverUrl == override.coverUrl) existing.largeCoverUrl else largeCoverUrl,
			)
		}
		if (override.contentRating != null && contentRating == override.contentRating) {
			result = result.copy(contentRating = ContentRating(existing.contentRating))
		}
		// Lightweight list cards do not carry a description. Never let storing one erase the
		// complete detail snapshot that was fetched from the source.
		if (description == null && chapters == null && existing.description != null) {
			result = result.copy(description = existing.description)
		}
		return result
	}

	private fun MangaOverride?.normalizedAgainst(source: MangaEntity): MangaOverride? {
		if (this == null) {
			return null
		}
		val normalized = copy(
			title = title?.trim()?.nullIfEmpty()?.takeUnless { it == source.title },
			description = description?.trim()?.nullIfEmpty()?.takeUnless { it == source.description },
			coverUrl = coverUrl?.nullIfEmpty()?.takeUnless { it == source.coverUrl || it == source.largeCoverUrl },
			contentRating = contentRating?.takeUnless { it == ContentRating(source.contentRating) },
		)
		return if (
			normalized.title.isNullOrEmpty() &&
			normalized.description.isNullOrEmpty() &&
			normalized.coverUrl.isNullOrEmpty() &&
			normalized.contentRating == null
		) {
			null
		} else {
			normalized
		}
	}

	private fun MangaPrefsEntity.getColorFilterOrNull(): ReaderColorFilter? {
		return if (cfBrightness != 0f || cfContrast != 0f || cfInvert || cfGrayscale || cfBookEffect) {
			ReaderColorFilter(
				brightness = cfBrightness,
				contrast = cfContrast,
				isInverted = cfInvert,
				isGrayscale = cfGrayscale,
				isBookBackground = cfBookEffect
			)
		} else {
			null
		}
	}

	private fun MangaPrefsEntity.getOverrideOrNull(): MangaOverride? {
		return if (titleOverride.isNullOrEmpty() && coverUrlOverride.isNullOrEmpty() &&
			descriptionOverride.isNullOrEmpty() && contentRatingOverride.isNullOrEmpty()
		) {
			null
		} else {
			MangaOverride(
				coverUrl = coverUrlOverride?.nullIfEmpty(),
				title = titleOverride?.nullIfEmpty(),
				description = descriptionOverride?.nullIfEmpty(),
				contentRating = ContentRating(contentRatingOverride),
			)
		}
	}

	private fun newEntity(mangaId: Long) = MangaPrefsEntity(
		mangaId = mangaId,
		mode = -1,
		cfBrightness = ReaderColorFilter.EMPTY.brightness,
		cfContrast = ReaderColorFilter.EMPTY.contrast,
		cfInvert = ReaderColorFilter.EMPTY.isInverted,
		cfGrayscale = ReaderColorFilter.EMPTY.isGrayscale,
		cfBookEffect = ReaderColorFilter.EMPTY.isBookBackground,
		titleOverride = null,
		descriptionOverride = null,
		coverUrlOverride = null,
		contentRatingOverride = null,
		mergeScanlators = false,
	)

	suspend fun findAllMangaBySource(source: MangaSource): List<Manga> {
		return db.getMangaDao().findAllBySource(source.name).map { it.toManga() }
	}

	suspend fun findLibraryMangaBySource(source: MangaSource): List<Manga> {
		return db.getMangaDao().findLibraryBySource(source.name).map { it.toManga() }
	}

}

private val scanlatorsSerializer = ListSerializer(String.serializer().nullable)
