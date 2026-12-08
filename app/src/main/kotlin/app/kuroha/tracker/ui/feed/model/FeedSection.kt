package app.kuroha.tracker.ui.feed.model

import android.content.Context
import app.kuroha.R
import app.kuroha.core.ui.model.DateTimeAgo
import app.kuroha.list.ui.model.ListModel

/** Plain date heading above a grouped day of feed updates. */
data class FeedSection(
	val key: String,
	val date: DateTimeAgo?,
) : ListModel {

	fun getTitle(context: Context): String = date?.format(context) ?: context.getString(R.string.unknown)

	override fun areItemsTheSame(other: ListModel): Boolean = other is FeedSection && other.key == key
}
