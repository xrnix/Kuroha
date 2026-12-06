package app.kuroha.favourites.ui.categories

import android.view.View
import androidx.recyclerview.widget.RecyclerView
import app.kuroha.core.model.FavouriteCategory
import app.kuroha.core.ui.list.OnListItemClickListener

interface FavouriteCategoriesListListener : OnListItemClickListener<FavouriteCategory?> {

	fun onDragHandleTouch(holder: RecyclerView.ViewHolder): Boolean

	fun onEditClick(item: FavouriteCategory, view: View)

	fun onShowAllClick(id: Long, isChecked: Boolean)

	fun onSpecialItemClick(id: Long, view: View)

	fun onSpecialEditClick(id: Long, view: View)

	fun onSpecialItemLongClick(id: Long, view: View): Boolean
}
