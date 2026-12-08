package app.kuroha.favourites.ui.container

import app.kuroha.list.ui.model.ListModel

data class FavouriteTabModel(
	val id: Long,
	val title: String?,
	val count: Int = 0,
) : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean {
		return other is FavouriteTabModel && other.id == id
	}
}
