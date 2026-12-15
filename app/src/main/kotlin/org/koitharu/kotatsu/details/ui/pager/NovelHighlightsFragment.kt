package org.koitharu.kotatsu.details.ui.pager

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.Fragment
import dagger.hilt.android.AndroidEntryPoint
import org.json.JSONArray
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.ReaderIntent
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.reader.ui.ReaderState
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import java.io.File

private data class OverviewHighlightItem(
	val id: String,
	val bookTitle: String,
	val chapterIndex: Int,
	val chapterTitle: String,
	val blockIndex: Int,
	val excerpt: String,
	val createdAt: Long,
)

@AndroidEntryPoint
class NovelHighlightsFragment : Fragment() {

	private val viewModel by ChaptersPagesViewModel.ActivityVMLazy(this)

	override fun onCreateView(
		inflater: LayoutInflater,
		container: ViewGroup?,
		savedInstanceState: Bundle?,
	): View = ComposeView(requireContext()).apply {
		setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
		setContent {
			KurohaTheme {
				NovelHighlightsTabContent(
					viewModel = viewModel,
					onOpenChapter = { chapterIndex ->
						val details = viewModel.mangaDetails.value ?: return@NovelHighlightsTabContent
						val manga = details.toManga()
						val chapter = details.allChapters.getOrNull(chapterIndex)
						val builder = ReaderIntent.Builder(requireContext()).manga(manga)
						if (chapter != null) {
							builder.state(ReaderState(chapter.id, 0, 0))
						}
						router.openReader(builder.build())
					},
				)
			}
		}
	}
}

@Composable
private fun NovelHighlightsTabContent(
	viewModel: ChaptersPagesViewModel,
	onOpenChapter: (Int) -> Unit,
) {
	val context = LocalContext.current
	val cs = MaterialTheme.colorScheme
	val details by viewModel.mangaDetails.collectAsState()
	val bookTitle = details?.toManga()?.title.orEmpty()
	var reloadTick by remember { mutableIntStateOf(0) }
	val file = remember(context) { File(context.filesDir, "novel_addon_data/novel_highlights.json") }

	val highlights = remember(bookTitle, reloadTick) {
		if (!file.isFile || bookTitle.isBlank()) emptyList()
		else runCatching {
			val arr = JSONArray(file.readText())
			buildList {
				for (i in 0 until arr.length()) {
					val o = arr.optJSONObject(i) ?: continue
					if (o.optString("bookTitle") != bookTitle) continue
					add(
						OverviewHighlightItem(
							id = o.optString("id"),
							bookTitle = o.optString("bookTitle"),
							chapterIndex = o.optInt("chapterIndex"),
							chapterTitle = o.optString("chapterTitle"),
							blockIndex = o.optInt("blockIndex"),
							excerpt = o.optString("excerpt"),
							createdAt = o.optLong("createdAt"),
						),
					)
				}
			}.sortedByDescending { it.createdAt }
		}.getOrElse { emptyList() }
	}

	fun deleteHighlight(id: String) {
		runCatching {
			if (!file.isFile) return
			val arr = JSONArray(file.readText())
			val out = JSONArray()
			for (i in 0 until arr.length()) {
				val o = arr.optJSONObject(i) ?: continue
				if (o.optString("id") != id) out.put(o)
			}
			file.writeText(out.toString())
			reloadTick++
		}
	}

	if (highlights.isEmpty()) {
		Box(
			modifier = Modifier.fillMaxSize(),
			contentAlignment = Alignment.Center,
		) {
			Column(
				horizontalAlignment = Alignment.CenterHorizontally,
				verticalArrangement = Arrangement.spacedBy(8.dp),
				modifier = Modifier.padding(24.dp),
			) {
				Icon(
					painter = painterResource(R.drawable.ic_edit),
					contentDescription = null,
					tint = cs.onSurfaceVariant.copy(alpha = 0.7f),
					modifier = Modifier.size(32.dp),
				)
				Text(
					text = "No highlights yet. Long-press any paragraph while reading to highlight it.",
					style = MaterialTheme.typography.bodyMedium,
					color = cs.onSurfaceVariant,
					textAlign = TextAlign.Center,
				)
			}
		}
	} else {
		LazyColumn(
			modifier = Modifier.fillMaxSize(),
			verticalArrangement = Arrangement.spacedBy(2.dp),
			contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
		) {
			itemsIndexed(
				items = highlights,
				key = { _, item -> item.id },
			) { pos, item ->
				val outer = 24.dp
				val inner = 4.dp
				val shape = when {
					highlights.size <= 1 -> RoundedCornerShape(outer)
					pos == 0 -> RoundedCornerShape(topStart = outer, topEnd = outer, bottomStart = inner, bottomEnd = inner)
					pos == highlights.lastIndex -> RoundedCornerShape(topStart = inner, topEnd = inner, bottomStart = outer, bottomEnd = outer)
					else -> RoundedCornerShape(inner)
				}
				Surface(
					onClick = { onOpenChapter(item.chapterIndex) },
					shape = shape,
					color = cs.surfaceContainer,
					modifier = Modifier.fillMaxWidth(),
				) {
					Row(
						modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
						verticalAlignment = Alignment.CenterVertically,
					) {
						Box(
							modifier = Modifier
								.padding(end = 12.dp)
								.width(4.dp)
								.height(36.dp)
								.clip(CircleShape)
								.background(cs.tertiary),
						)
						Column(modifier = Modifier.weight(1f)) {
							Text(
								text = item.excerpt,
								style = MaterialTheme.typography.bodyMedium,
								color = cs.onSurface,
								maxLines = 3,
								overflow = TextOverflow.Ellipsis,
							)
							Spacer(Modifier.height(4.dp))
							Text(
								text = "${item.chapterTitle} · #${item.chapterIndex + 1}",
								style = MaterialTheme.typography.bodySmall,
								color = cs.onSurfaceVariant,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis,
							)
						}
						IconButton(onClick = { deleteHighlight(item.id) }) {
							Icon(
								painter = painterResource(R.drawable.ic_delete),
								contentDescription = "Remove highlight",
								tint = cs.onSurfaceVariant,
								modifier = Modifier.size(20.dp),
							)
						}
					}
				}
			}
		}
	}
}
