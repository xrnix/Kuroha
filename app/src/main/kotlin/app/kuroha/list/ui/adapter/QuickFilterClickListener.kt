package app.kuroha.list.ui.adapter

import app.kuroha.list.domain.ListFilterOption
import app.kuroha.list.domain.ListSortOrder

interface QuickFilterClickListener {

	fun onFilterOptionClick(option: ListFilterOption)

	fun onSortChipClick() = Unit

	fun onSortOptionClick(order: ListSortOrder) = Unit
}
