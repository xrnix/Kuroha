package app.kuroha.core.ui.model

import org.koitharu.kotatsu.parsers.model.ContentRating

data class MangaOverride(
	val coverUrl: String?,
	val title: String?,
	val description: String? = null,
	val contentRating: ContentRating?,
)
