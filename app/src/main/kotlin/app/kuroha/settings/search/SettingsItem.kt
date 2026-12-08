package app.kuroha.settings.search

import androidx.fragment.app.Fragment
import app.kuroha.list.ui.model.ListModel

data class SettingsItem(
	val key: String,
	val title: CharSequence,
	val breadcrumbs: List<String>,
	val searchText: String,
	val fragmentClass: Class<out Fragment>,
) : ListModel {

	override fun areItemsTheSame(other: ListModel): Boolean {
		return other is SettingsItem && other.key == key && other.fragmentClass == fragmentClass
	}
}
