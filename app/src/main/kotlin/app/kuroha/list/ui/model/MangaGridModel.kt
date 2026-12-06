package app.kuroha.list.ui.model

import app.kuroha.core.ui.model.MangaOverride
import app.kuroha.list.domain.ReadingProgress
import app.kuroha.list.ui.ListModelDiffCallback.Companion.PAYLOAD_ANYTHING_CHANGED
import app.kuroha.list.ui.ListModelDiffCallback.Companion.PAYLOAD_PROGRESS_CHANGED
import org.koitharu.kotatsu.parsers.model.Manga

data class MangaGridModel(
	override val manga: Manga,
	override val override: MangaOverride?,
	override val counter: Int,
	val progress: ReadingProgress?,
	val isFavorite: Boolean,
	val isSaved: Boolean,
	val isTitleHidden: Boolean = false,
	val isTitleOverCover: Boolean = true,
	val isGridSpacingIncreased: Boolean = false,
	val isPinned: Boolean = false,
) : MangaListModel() {

	override fun getChangePayload(previousState: ListModel): Any? = when {
		previousState !is MangaGridModel || !isSameManga(previousState.manga) -> null

		previousState.progress != progress -> PAYLOAD_PROGRESS_CHANGED
		previousState.isFavorite != isFavorite ||
			previousState.isSaved != isSaved ||
			previousState.isTitleHidden != isTitleHidden ||
			previousState.isTitleOverCover != isTitleOverCover ||
			previousState.isGridSpacingIncreased != isGridSpacingIncreased ||
			previousState.isPinned != isPinned -> PAYLOAD_ANYTHING_CHANGED

		else -> super.getChangePayload(previousState)
	}
}
