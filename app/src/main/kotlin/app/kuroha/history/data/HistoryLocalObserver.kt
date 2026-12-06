package app.kuroha.history.data

import dagger.Reusable
import app.kuroha.core.db.MangaDatabase
import app.kuroha.core.db.entity.toManga
import app.kuroha.core.db.entity.toMangaTags
import app.kuroha.history.domain.model.MangaWithHistory
import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.domain.ListSortOrder
import app.kuroha.local.data.index.LocalMangaIndex
import app.kuroha.local.domain.LocalObserveMapper
import org.koitharu.kotatsu.parsers.model.Manga
import javax.inject.Inject

@Reusable
class HistoryLocalObserver @Inject constructor(
	localMangaIndex: LocalMangaIndex,
	private val db: MangaDatabase,
) : LocalObserveMapper<HistoryWithManga, MangaWithHistory>(localMangaIndex) {

	fun observeAll(
		order: ListSortOrder,
		filterOptions: Set<ListFilterOption>,
		limit: Int
	) = db.getHistoryDao().observeAll(order, filterOptions, limit).mapToLocal()

	override fun toManga(e: HistoryWithManga) = e.manga.toManga(e.tags.toMangaTags(), null)

	override fun toResult(e: HistoryWithManga, manga: Manga) = MangaWithHistory(
		manga = manga,
		history = e.history.toMangaHistory(),
	)
}
