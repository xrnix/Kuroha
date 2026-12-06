package app.kuroha.tracker.ui.feed.model

import app.kuroha.list.ui.ListModelDiffCallback
import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.MangaListModel

data class UpdatedMangaHeader(
	val list: List<MangaListModel>,
) : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean {
		return other is UpdatedMangaHeader
	}

	override fun getChangePayload(previousState: ListModel): Any {
		return ListModelDiffCallback.PAYLOAD_NESTED_LIST_CHANGED
	}
}
