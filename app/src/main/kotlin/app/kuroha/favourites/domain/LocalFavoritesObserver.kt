package app.kuroha.favourites.domain

import dagger.Reusable
import kotlinx.coroutines.flow.Flow
import app.kuroha.core.db.MangaDatabase
import app.kuroha.core.db.entity.toManga
import app.kuroha.core.db.entity.toMangaTags
import app.kuroha.favourites.data.FavouriteManga
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.domain.ListSortOrder
import app.kuroha.local.data.index.LocalMangaIndex
import app.kuroha.local.domain.LocalObserveMapper
import org.koitharu.kotatsu.parsers.model.Manga
import javax.inject.Inject

@Reusable
class LocalFavoritesObserver @Inject constructor(
	localMangaIndex: LocalMangaIndex,
	private val db: MangaDatabase,
) : LocalObserveMapper<FavouriteManga, Manga>(localMangaIndex) {

	fun observeAll(
		order: ListSortOrder,
		filterOptions: Set<ListFilterOption>,
		limit: Int
	): Flow<List<Manga>> = db.getFavouritesDao().observeAll(order, filterOptions, limit).mapToLocal()

	fun observeAll(
		categoryId: Long,
		order: ListSortOrder,
		filterOptions: Set<ListFilterOption>,
		limit: Int
	): Flow<List<Manga>> = db.getFavouritesDao().observeAll(categoryId, order, filterOptions, limit).mapToLocal()

	override fun toManga(e: FavouriteManga) = e.manga.toManga(e.tags.toMangaTags(), null)

	override fun toResult(e: FavouriteManga, manga: Manga) = manga
}
