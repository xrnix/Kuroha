package app.kuroha.list.ui.model

import app.kuroha.list.domain.ListFilterOption

data class CategoryFilter(
	val options: List<ListFilterOption.Favorite>,
	val selectedOptions: Set<ListFilterOption.Favorite>,
) {

	val isActive: Boolean
		get() = selectedOptions.isNotEmpty()
}
