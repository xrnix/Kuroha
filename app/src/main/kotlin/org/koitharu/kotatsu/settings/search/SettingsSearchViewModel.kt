package org.koitharu.kotatsu.settings.search

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import org.koitharu.kotatsu.core.ui.BaseViewModel
import org.koitharu.kotatsu.core.util.ext.MutableEventFlow
import org.koitharu.kotatsu.core.util.ext.call
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.min

@HiltViewModel
class SettingsSearchViewModel @Inject constructor(
	private val searchHelper: SettingsSearchHelper,
) : BaseViewModel() {

	private val query = MutableStateFlow<String?>(null)
	private val indexedSettings by lazy {
		searchHelper.inflatePreferences().map { IndexedSettingsItem.from(it) }
	}

	val queryText: StateFlow<String> = query.map { it.orEmpty() }
		.stateIn(viewModelScope, SharingStarted.Eagerly, "")

	val content: StateFlow<List<SettingsItem>> = query.map { q ->
		when {
			q == null -> emptyList()
			q.isBlank() -> indexedSettings.map { it.item }
			else -> searchIntelligent(q, indexedSettings)
		}
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Lazily, emptyList())

	val isSearchActive: StateFlow<Boolean> = query.map {
		it != null
	}.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Lazily, query.value != null)

	val onNavigateToPreference = MutableEventFlow<SettingsItem>()
	val currentQuery: String
		get() = query.value.orEmpty()

	fun onQueryChanged(value: String) {
		if (query.value != null) {
			query.value = value
		}
	}

	fun discardSearch() {
		query.value = null
	}

	fun startSearch() {
		query.value = query.value.orEmpty()
	}

	fun navigateToPreference(item: SettingsItem) {
		discardSearch()
		onNavigateToPreference.call(item)
	}

	private fun searchIntelligent(
		rawQuery: String,
		items: List<IndexedSettingsItem>,
	): List<SettingsItem> {
		val normalizedQuery = normalizeText(rawQuery)
		if (normalizedQuery.isEmpty()) return items.map { it.item }
		val tokens = normalizedQuery.split(' ').filter { it.isNotEmpty() }
		if (tokens.isEmpty()) return items.map { it.item }

		val scored = ArrayList<Pair<SettingsItem, Int>>(items.size)
		for (entry in items) {
			val score = scoreEntry(normalizedQuery, tokens, entry)
			if (score > 0) {
				scored.add(entry.item to score)
			}
		}
		scored.sortWith(
			compareByDescending<Pair<SettingsItem, Int>> { it.second }
				.thenBy { it.first.title.toString().lowercase() },
		)
		return scored.map { it.first }
	}

	private fun scoreEntry(
		fullQuery: String,
		tokens: List<String>,
		entry: IndexedSettingsItem,
	): Int {
		var totalScore = 0

		// Phrase-level boosts
		when {
			entry.titleNorm == fullQuery -> totalScore += 1000
			entry.titleNorm.startsWith(fullQuery) -> totalScore += 650
			entry.titleNorm.contains(fullQuery) -> totalScore += 420
			entry.breadcrumbsNorm.contains(fullQuery) -> totalScore += 220
			entry.summaryNorm.contains(fullQuery) -> totalScore += 180
			entry.keywordsNorm.contains(fullQuery) -> totalScore += 160
		}

		// Multi-token intelligent matching (every token must match via exact, prefix, substring, or typo tolerance)
		var allTokensMatched = true
		var tokenScoreSum = 0
		for (token in tokens) {
			val tokenScore = scoreToken(token, entry)
			if (tokenScore <= 0) {
				allTokensMatched = false
				break
			}
			tokenScoreSum += tokenScore
		}

		if (!allTokensMatched) {
			// Allow fuzzy match on single-token full query even if spacing differed (e.g. "web view" vs "webview")
			val compactQuery = fullQuery.replace(" ", "")
			if (compactQuery.length >= 4 && entry.compactAll.contains(compactQuery)) {
				return totalScore + 260
			}
			return 0
		}

		return totalScore + tokenScoreSum
	}

	private fun scoreToken(token: String, entry: IndexedSettingsItem): Int {
		// 1. Title matches (highest priority)
		for (w in entry.titleWords) {
			if (w == token) return 160
			if (w.startsWith(token)) return 120
		}
		if (entry.titleNorm.contains(token)) return 85

		// 2. Breadcrumb matches
		for (w in entry.breadcrumbWords) {
			if (w == token) return 75
			if (w.startsWith(token)) return 60
		}
		if (entry.breadcrumbsNorm.contains(token)) return 50

		// 3. Summary matches
		for (w in entry.summaryWords) {
			if (w == token) return 65
			if (w.startsWith(token)) return 52
		}
		if (entry.summaryNorm.contains(token)) return 42

		// 4. Keyword / synonym / preference key matches
		for (w in entry.keywordWords) {
			if (w == token) return 58
			if (w.startsWith(token)) return 45
		}
		if (entry.keywordsNorm.contains(token)) return 36

		// 5. Fuzzy typo tolerance (Levenshtein distance <= 1 for 4..6 chars, <= 2 for >= 7 chars)
		val maxDist = when {
			token.length >= 7 -> 2
			token.length >= 4 -> 1
			else -> 0
		}
		if (maxDist > 0) {
			for (w in entry.titleWords) {
				val d = boundedLevenshtein(token, w, maxDist)
				if (d <= maxDist) return 55 - d * 15
			}
			for (w in entry.breadcrumbWords) {
				val d = boundedLevenshtein(token, w, maxDist)
				if (d <= maxDist) return 32 - d * 8
			}
			for (w in entry.keywordWords) {
				val d = boundedLevenshtein(token, w, maxDist)
				if (d <= maxDist) return 26 - d * 6
			}
			for (w in entry.summaryWords) {
				val d = boundedLevenshtein(token, w, maxDist)
				if (d <= maxDist) return 24 - d * 6
			}
		}

		return 0
	}

	private class IndexedSettingsItem(
		val item: SettingsItem,
		val titleNorm: String,
		val titleWords: List<String>,
		val breadcrumbsNorm: String,
		val breadcrumbWords: List<String>,
		val summaryNorm: String,
		val summaryWords: List<String>,
		val keywordsNorm: String,
		val keywordWords: List<String>,
		val compactAll: String,
	) {
		companion object {
			fun from(item: SettingsItem): IndexedSettingsItem {
				val tNorm = normalizeText(item.title.toString())
				val bNorm = normalizeText(item.breadcrumbs.joinToString(" "))
				val sNorm = normalizeText(item.summary?.toString().orEmpty())
				val kNorm = normalizeText(item.keywords)
				return IndexedSettingsItem(
					item = item,
					titleNorm = tNorm,
					titleWords = tNorm.split(' ').filter { it.isNotEmpty() },
					breadcrumbsNorm = bNorm,
					breadcrumbWords = bNorm.split(' ').filter { it.isNotEmpty() },
					summaryNorm = sNorm,
					summaryWords = sNorm.split(' ').filter { it.isNotEmpty() },
					keywordsNorm = kNorm,
					keywordWords = kNorm.split(' ').filter { it.isNotEmpty() },
					compactAll = (tNorm + bNorm + sNorm + kNorm).replace(" ", ""),
				)
			}
		}
	}

	private companion object {
		private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{Nd}]+")

		fun normalizeText(input: String): String {
			if (input.isBlank()) return ""
			return NON_ALNUM_REGEX.replace(input.lowercase(), " ").trim()
		}

		fun boundedLevenshtein(a: String, b: String, maxDist: Int): Int {
			val lenA = a.length
			val lenB = b.length
			if (abs(lenA - lenB) > maxDist) return maxDist + 1
			if (a == b) return 0
			var prev = IntArray(lenB + 1) { it }
			var curr = IntArray(lenB + 1)
			for (i in 1..lenA) {
				curr[0] = i
				var rowMin = i
				val ca = a[i - 1]
				for (j in 1..lenB) {
					val cost = if (ca == b[j - 1]) 0 else 1
					val v = min(
						min(curr[j - 1] + 1, prev[j] + 1),
						prev[j - 1] + cost,
					)
					curr[j] = v
					if (v < rowMin) rowMin = v
				}
				if (rowMin > maxDist) return maxDist + 1
				val tmp = prev
				prev = curr
				curr = tmp
			}
			return prev[lenB]
		}
	}
}
