package org.koitharu.kotatsu.novel

import androidx.annotation.DrawableRes
import org.koitharu.kotatsu.R

/**
 * Configurable controls for the Novel Reader bottom floating toolbar
 * (mirrors Manga Reader's ReaderControl).
 */
enum class NovelBarControl(
	val label: String,
	@DrawableRes val iconRes: Int,
) {
	PREV_CHAPTER("Previous chapter", R.drawable.ic_prev),
	SLIDER("Progress slider", R.drawable.ic_slider),
	NEXT_CHAPTER("Next chapter", R.drawable.ic_action_skip),
	CHAPTERS("Chapters & highlights", R.drawable.ic_list),
	TIMER("Auto-scroll", R.drawable.ic_timer),
	TTS("Read aloud", R.drawable.ic_read_aloud),
	BOOKMARK("Bookmark", R.drawable.ic_bookmark),
	HIGHLIGHTS("Highlights", R.drawable.ic_edit),
	OPTIONS("Reader options", R.drawable.ic_more_vert);

	companion object {
		val DEFAULT: List<NovelBarControl> = listOf(
			PREV_CHAPTER,
			SLIDER,
			NEXT_CHAPTER,
			CHAPTERS,
		)

		val DEFAULT_LAYOUT: List<Pair<NovelBarControl, Boolean>> =
			DEFAULT.map { it to true } + entries.filterNot { it in DEFAULT }.map { it to false }

		fun parseLayout(raw: String?): List<Pair<NovelBarControl, Boolean>> {
			if (raw.isNullOrBlank()) return DEFAULT_LAYOUT
			val parsed = raw.split(',').mapNotNull { token ->
				val parts = token.split(':')
				val ctrl = entries.firstOrNull { it.name == parts.getOrNull(0) } ?: return@mapNotNull null
				val enabled = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: true
				ctrl to enabled
			}
			if (parsed.isEmpty()) return DEFAULT_LAYOUT
			val seen = parsed.map { it.first }.toSet()
			return parsed + entries.filterNot { it in seen }.map { it to (it in DEFAULT) }
		}

		fun serializeLayout(layout: List<Pair<NovelBarControl, Boolean>>): String =
			layout.joinToString(",") { (ctrl, enabled) -> "${ctrl.name}:$enabled" }
	}
}
