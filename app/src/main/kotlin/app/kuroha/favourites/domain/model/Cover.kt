package app.kuroha.favourites.domain.model

import org.koitharu.kotatsu.parsers.model.MangaSource

data class Cover(
	val url: String?,
	val source: String,
) {
	val mangaSource: MangaSource by lazy { app.kuroha.core.model.MangaSource(source) }
}
