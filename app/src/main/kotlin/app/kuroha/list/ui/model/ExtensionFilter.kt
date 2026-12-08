package app.kuroha.list.ui.model

import app.kuroha.list.domain.ListFilterOption

data class ExtensionFilter(
	val options: List<ListFilterOption.Source>,
	val selectedOptions: Set<ListFilterOption.Source>,
) {

	val isActive: Boolean
		get() = selectedOptions.isNotEmpty()
}
