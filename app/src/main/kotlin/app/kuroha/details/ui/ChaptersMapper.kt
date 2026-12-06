package app.kuroha.details.ui

import android.content.Context
import app.kuroha.R
import app.kuroha.bookmarks.domain.Bookmark
import app.kuroha.details.data.MangaDetails
import app.kuroha.details.ui.model.ChapterListItem
import app.kuroha.details.ui.model.toListItem
import app.kuroha.list.ui.model.ListHeader
import app.kuroha.list.ui.model.ListModel
import org.koitharu.kotatsu.parsers.util.mapToSet

fun MangaDetails.mapChapters(
	currentChapterId: Long,
	isCompleted: Boolean = false,
	newCount: Int,
	branch: String?,
	bookmarks: List<Bookmark>,
	isGrid: Boolean,
	isDownloadedOnly: Boolean,
): List<ChapterListItem> {
	val remoteChapters = chapters[branch].orEmpty()
	val localChapters = local?.manga?.getChapters(branch).orEmpty()
	if (remoteChapters.isEmpty() && localChapters.isEmpty()) {
		return emptyList()
	}
	val bookmarked = bookmarks.mapToSet { it.chapterId }
	val newFrom = if (newCount == 0 || remoteChapters.isEmpty()) Int.MAX_VALUE else remoteChapters.size - newCount
	val ids = buildSet(maxOf(remoteChapters.size, localChapters.size)) {
		remoteChapters.mapTo(this) { it.id }
		localChapters.mapTo(this) { it.id }
	}
	val result = ArrayList<ChapterListItem>(ids.size)
	val localMap = if (localChapters.isNotEmpty()) {
		localChapters.associateByTo(LinkedHashMap(localChapters.size)) { it.id }
	} else {
		null
	}
	var isUnread = currentChapterId !in ids
	if (!isDownloadedOnly || local?.manga?.chapters == null) {
		for (chapter in remoteChapters) {
			val local = localMap?.remove(chapter.id)
			val isCurrentMatch = chapter.id == currentChapterId
			if (isCurrentMatch && !isCompleted) {
				isUnread = true
			}
			result += (local ?: chapter).toListItem(
				isCurrent = isCurrentMatch && !isCompleted,
				isUnread = isUnread,
				isNew = isUnread && result.size >= newFrom,
				isDownloaded = local != null,
				isBookmarked = chapter.id in bookmarked,
				isGrid = isGrid,
			)
			if (isCurrentMatch && isCompleted) {
				isUnread = true
			}
		}
	}
	if (!localMap.isNullOrEmpty()) {
		for (chapter in localMap.values) {
			val isCurrentMatch = chapter.id == currentChapterId
			if (isCurrentMatch && !isCompleted) {
				isUnread = true
			}
			result += chapter.toListItem(
				isCurrent = isCurrentMatch && !isCompleted,
				isUnread = isUnread,
				isNew = false,
				isDownloaded = !isLocal,
				isBookmarked = chapter.id in bookmarked,
				isGrid = isGrid,
			)
			if (isCurrentMatch && isCompleted) {
				isUnread = true
			}
		}
	}
	return result
}

fun List<ChapterListItem>.withVolumeHeaders(context: Context): MutableList<ListModel> {
	var prevVolume = 0
	val result = ArrayList<ListModel>((size * 1.4).toInt())
	for (item in this) {
		val chapter = item.chapter
		if (chapter.volume != prevVolume) {
			val text = if (chapter.volume == 0) {
				context.getString(R.string.volume_unknown)
			} else {
				context.getString(R.string.volume_, chapter.volume)
			}
			result.add(ListHeader(text))
			prevVolume = chapter.volume
		}
		result.add(item)
	}
	return result
}
