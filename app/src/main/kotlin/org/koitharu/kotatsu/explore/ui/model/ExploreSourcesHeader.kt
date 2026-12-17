package org.koitharu.kotatsu.explore.ui.model

import org.koitharu.kotatsu.list.ui.model.ListModel

data class ExploreSourcesHeader(
	val showNovelToggle: Boolean,
	val isNovelSelected: Boolean,
) : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean {
		return other is ExploreSourcesHeader
	}

	override fun getChangePayload(previousState: ListModel): Any = Unit
}
