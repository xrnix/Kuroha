package app.kuroha.favourites.ui.categories.adapter

import androidx.annotation.StringRes
import app.kuroha.R
import app.kuroha.favourites.domain.model.Cover
import app.kuroha.list.ui.ListModelDiffCallback
import app.kuroha.list.ui.model.ListModel

data class AllCategoriesListModel(
	val id: Long = 0L,
	@StringRes val titleResId: Int = R.string.all_favourites,
	val mangaCount: Int,
	val covers: List<Cover>,
	val isVisible: Boolean,
	val isActionsEnabled: Boolean,
) : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean {
		return other is AllCategoriesListModel && other.id == id
	}

	override fun getChangePayload(previousState: ListModel): Any? = when {
		previousState !is AllCategoriesListModel -> super.getChangePayload(previousState)
		previousState.isVisible != isVisible -> ListModelDiffCallback.PAYLOAD_CHECKED_CHANGED
		previousState.isActionsEnabled != isActionsEnabled -> ListModelDiffCallback.PAYLOAD_ANYTHING_CHANGED
		else -> super.getChangePayload(previousState)
	}
}
