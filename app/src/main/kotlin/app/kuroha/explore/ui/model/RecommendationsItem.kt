package app.kuroha.explore.ui.model

import app.kuroha.list.ui.model.ListModel
import app.kuroha.list.ui.model.MangaCompactListModel

data class RecommendationsItem(
	val manga: List<MangaCompactListModel>
) : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean {
		return other is RecommendationsItem
	}
}
