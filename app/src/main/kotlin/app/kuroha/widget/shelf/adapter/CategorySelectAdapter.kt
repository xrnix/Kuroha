package app.kuroha.widget.shelf.adapter

import app.kuroha.core.ui.BaseListAdapter
import app.kuroha.core.ui.list.OnListItemClickListener
import app.kuroha.widget.shelf.model.CategoryItem

class CategorySelectAdapter(
	clickListener: OnListItemClickListener<CategoryItem>
) : BaseListAdapter<CategoryItem>() {

	init {
		delegatesManager.addDelegate(categorySelectItemAD(clickListener))
	}
}
