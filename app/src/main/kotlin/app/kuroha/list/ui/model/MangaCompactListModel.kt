package app.kuroha.list.ui.model

import app.kuroha.core.ui.model.MangaOverride
import org.koitharu.kotatsu.parsers.model.Manga

data class MangaCompactListModel(
	override val manga: Manga,
	override val override: MangaOverride?,
	val subtitle: String,
	override val counter: Int,
	val isPinned: Boolean = false,
) : MangaListModel()
