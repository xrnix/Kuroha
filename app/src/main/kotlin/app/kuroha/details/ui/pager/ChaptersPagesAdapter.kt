package app.kuroha.details.ui.pager

import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import app.kuroha.R
import app.kuroha.details.ui.pager.bookmarks.BookmarksFragment
import app.kuroha.details.ui.pager.chapters.ChaptersFragment
import app.kuroha.details.ui.pager.pages.PagesFragment

class ChaptersPagesAdapter(
	fragment: Fragment,
	val isPagesTabEnabled: Boolean,
) : FragmentStateAdapter(fragment),
	TabLayoutMediator.TabConfigurationStrategy {

	override fun getItemCount(): Int = if (isPagesTabEnabled) 3 else 2

	override fun createFragment(position: Int): Fragment = when (position) {
		0 -> ChaptersFragment()
		1 -> if (isPagesTabEnabled) PagesFragment() else BookmarksFragment()
		2 -> BookmarksFragment()
		else -> throw IllegalArgumentException("Invalid position $position")
	}

	override fun onConfigureTab(tab: TabLayout.Tab, position: Int) {
		val isPages = position == 1 && isPagesTabEnabled
		when {
			position == 0 -> tab.setIcon(R.drawable.ic_list).setContentDescription(R.string.chapters)
			isPages -> tab.setIcon(R.drawable.ic_grid).setContentDescription(R.string.pages)
			else -> tab.setIcon(R.drawable.ic_bookmark).setContentDescription(R.string.bookmarks)
		}
	}
}
