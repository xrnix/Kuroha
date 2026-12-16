package org.koitharu.kotatsu.novel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.model.parcelable.ParcelableManga
import org.koitharu.kotatsu.core.model.unwrap
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.nav.ReaderIntent
import org.koitharu.kotatsu.core.parser.MangaRepository
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.BaseActivityEntryPoint
import org.koitharu.kotatsu.core.ui.util.SystemUiController
import org.koitharu.kotatsu.history.data.HistoryRepository
import org.koitharu.kotatsu.novel.addon.NovelAddonEngine
import org.koitharu.kotatsu.novel.addon.NovelAddonManager
import org.koitharu.kotatsu.novel.addon.NovelAddonStatus
import org.koitharu.kotatsu.novel.addon.NovelChapterItem
import org.koitharu.kotatsu.novel.addon.NovelReaderCallbacks
import org.koitharu.kotatsu.novel.addon.NovelReaderState
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.parsers.model.MangaChapter
import org.koitharu.kotatsu.reader.ui.ReaderState
import org.koitharu.kotatsu.settings.compose.KurohaTheme
import java.io.File
import javax.inject.Inject

@AndroidEntryPoint
class NovelReaderActivity : ComponentActivity() {

	@Inject
	lateinit var addonManager: NovelAddonManager

	@Inject
	lateinit var repositoryFactory: MangaRepository.Factory

	@Inject
	lateinit var historyRepository: HistoryRepository

	private val readerState = MutableStateFlow(
		NovelReaderState(
			bookTitle = "",
			chapterTitle = "",
			chapterIndex = 0,
			chapters = emptyList(),
			htmlContent = null,
			isLoading = true,
		),
	)

	private var currentManga: Manga? = null
	private var currentMangaChapters: List<MangaChapter> = emptyList()
	private var currentEpubFile: File? = null
	private var loadJob: Job? = null
	private var saveJob: Job? = null
	private var pendingFontCallback: ((String?) -> Unit)? = null
	private val volumeKeyEvents = MutableSharedFlow<Int>(extraBufferCapacity = 8)
	@Volatile
	private var volumeKeyNavEnabled: Boolean = false

	override fun dispatchKeyEvent(event: KeyEvent): Boolean {
		if (volumeKeyNavEnabled && event.action == KeyEvent.ACTION_DOWN) {
			when (event.keyCode) {
				KeyEvent.KEYCODE_VOLUME_UP -> {
					volumeKeyEvents.tryEmit(-1)
					return true
				}
				KeyEvent.KEYCODE_VOLUME_DOWN -> {
					volumeKeyEvents.tryEmit(1)
					return true
				}
			}
		}
		return super.dispatchKeyEvent(event)
	}

	private val fontPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
		val callback = pendingFontCallback
		pendingFontCallback = null
		if (uri == null) {
			callback?.invoke(null)
			return@registerForActivityResult
		}
		lifecycleScope.launch {
			val savedPath = withContext(Dispatchers.IO) { copyFontToAddonDir(uri) }
			callback?.invoke(savedPath)
		}
	}

	private val callbacks = object : NovelReaderCallbacks {
		override fun onBack() {
			finish()
		}

		override fun onSelectChapter(index: Int) {
			loadChapter(index, initialOffset = 0)
		}

		override fun onCharOffsetChanged(chapterIndex: Int, charOffset: Int, progressFraction: Float) {
			persistProgressDebounced(chapterIndex, charOffset, progressFraction)
		}

		override fun onRetry() {
			loadChapter(readerState.value.chapterIndex, initialOffset = readerState.value.initialCharOffset)
		}

		override fun onPickCustomFont(onFontPicked: (String?) -> Unit) {
			pendingFontCallback = onFontPicked
			fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream", "*/*"))
		}
	}

	override fun onCreate(savedInstanceState: Bundle?) {
		val appSettings = EntryPointAccessors.fromApplication(
			applicationContext,
			BaseActivityEntryPoint::class.java,
		).settings
		setTheme(appSettings.colorScheme.styleResId)
		if (appSettings.isAmoledTheme) {
			setTheme(R.style.ThemeOverlay_Kotatsu_Amoled)
		}
		super.onCreate(savedInstanceState)
		enableEdgeToEdge()
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			window.attributes = window.attributes.apply {
				layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
			}
		}
		SystemUiController(window).setSystemUiVisible(false)

		setContent {
			KurohaTheme {
				val addonStatus by addonManager.status.collectAsState()
				val uiState by readerState.collectAsState()
				val engine = addonManager.getEngineOrNull()

				if (engine != null) {
					KurohaNovelReaderScreen(
						addonDataDir = File(filesDir, "novel_addon_data"),
						state = uiState,
						callbacks = callbacks,
						volumeKeyEvents = volumeKeyEvents,
						onVolumeKeyNavChanged = { volumeKeyNavEnabled = it },
						onFetchChapterHtml = { idx -> fetchChapterHtml(idx) },
						onActiveChapterChanged = { idx, title ->
							readerState.update { cur ->
								if (cur.chapterIndex == idx) cur else cur.copy(chapterIndex = idx, chapterTitle = title)
							}
						},
					)
				} else {
					AddonRequiredScreen(
						status = addonStatus,
						onInstall = {
							lifecycleScope.launch {
								val result = addonManager.downloadAndInstall()
								if (result.isSuccess) {
									initializeFromIntent()
								}
							}
						},
						onEnable = {
							addonManager.setEnabled(true)
							initializeFromIntent()
						},
						onBack = { finish() },
					)
				}
			}
		}

		if (addonManager.getEngineOrNull() != null) {
			initializeFromIntent()
		}
	}

	private fun initializeFromIntent() {
		val engine = addonManager.getEngineOrNull() ?: return
		val epubPath = intent.getStringExtra(EXTRA_EPUB_PATH)
		val epubUri = intent.data?.takeIf { it.scheme == "content" || it.scheme == "file" }
		val parcelableManga = IntentCompat.getParcelableExtra(intent, AppRouter.KEY_MANGA, ParcelableManga::class.java)
		val initialState = IntentCompat.getParcelableExtra(intent, ReaderIntent.EXTRA_STATE, ReaderState::class.java)

		when {
			!epubPath.isNullOrBlank() -> openLocalEpub(engine, File(epubPath))
			epubUri != null -> openLocalEpubUri(engine, epubUri)
			parcelableManga != null && parcelableManga.manga.source.name == NovelMangaSource.LOCAL_EPUB.name ->
				openLocalEpub(engine, File(parcelableManga.manga.url))
			parcelableManga != null -> openWebNovel(engine, parcelableManga.manga, initialState)
			else -> readerState.update {
				it.copy(isLoading = false, errorMessage = "No novel or EPUB provided")
			}
		}
	}

	private fun openLocalEpubUri(engine: NovelAddonEngine, uri: Uri) {
		loadJob?.cancel()
		loadJob = lifecycleScope.launch {
			readerState.update { it.copy(isLoading = true, errorMessage = null) }
			val file = withContext(Dispatchers.IO) { copyEpubToStorage(uri) }
			if (file == null) {
				readerState.update { it.copy(isLoading = false, errorMessage = "Unable to read EPUB file") }
			} else {
				openLocalEpub(engine, file)
			}
		}
	}

	private fun openLocalEpub(engine: NovelAddonEngine, file: File) {
		currentManga = null
		currentMangaChapters = emptyList()
		currentEpubFile = file
		loadJob?.cancel()
		loadJob = lifecycleScope.launch {
			readerState.update { it.copy(isLoading = true, errorMessage = null) }
			runCatching {
				val book = withContext(Dispatchers.IO) { engine.parseEpub(file) }
				if (book.isDrmProtected) {
					throw IllegalStateException("This EPUB is DRM-protected and cannot be opened.")
				}
				if (book.chapters.isEmpty()) {
					throw IllegalStateException("No readable chapters found in this EPUB.")
				}
				val chapters = book.chapters.mapIndexed { idx, ch ->
					NovelChapterItem(
						name = ch.title,
						path = ch.href,
						chapterNumber = (idx + 1).toFloat(),
						depth = ch.depth,
					)
				}
				val prefs = getSharedPreferences(EPUB_PREFS, MODE_PRIVATE)
				val key = file.absolutePath.hashCode().toString()
				val savedChapter = prefs.getInt("ch_$key", 0).coerceIn(0, chapters.lastIndex)
				val savedOffset = prefs.getInt("off_$key", 0).coerceAtLeast(0)
				saveRecentEpub(file, book.title)
				readerState.update {
					it.copy(
						bookTitle = book.title,
						chapters = chapters,
						chapterIndex = savedChapter,
						chapterTitle = chapters[savedChapter].name,
					)
				}
				loadChapter(savedChapter, initialOffset = savedOffset)
			}.onFailure { err ->
				readerState.update {
					it.copy(isLoading = false, errorMessage = err.message ?: "Failed to open EPUB")
				}
			}
		}
	}

	private fun openWebNovel(engine: NovelAddonEngine, manga: Manga, initialState: ReaderState?) {
		currentEpubFile = null
		currentManga = manga
		loadJob?.cancel()
		loadJob = lifecycleScope.launch {
			readerState.update {
				it.copy(
					bookTitle = manga.title,
					isLoading = true,
					errorMessage = null,
				)
			}
			runCatching {
				val resolvedManga = if (manga.chapters.isNullOrEmpty()) {
					withContext(Dispatchers.IO) {
						repositoryFactory.create(manga.source).getDetails(manga)
					}
				} else {
					manga
				}
				currentManga = resolvedManga
				val mangaChapters = resolvedManga.chapters.orEmpty()
				if (mangaChapters.isEmpty()) {
					throw IllegalStateException("No chapters available for ${resolvedManga.title}")
				}
				currentMangaChapters = mangaChapters
				val novelChapters = mangaChapters.map { ch ->
					NovelChapterItem(
						name = ch.title ?: "Chapter ${ch.number}",
						path = ch.url,
						chapterNumber = ch.number,
					)
				}
				val history = withContext(Dispatchers.IO) { historyRepository.getOne(resolvedManga) }
				val targetChapterId = initialState?.chapterId ?: history?.chapterId
				val startIdx = targetChapterId?.let { id ->
					mangaChapters.indexOfFirst { it.id == id }.takeIf { it >= 0 }
				} ?: 0
				val startOffset = when {
					initialState != null -> initialState.scroll
					history != null && mangaChapters[startIdx].id == history.chapterId -> history.scroll
					else -> 0
				}.coerceAtLeast(0)

				val siteUrl = (resolvedManga.source.unwrap() as? NovelMangaSource)?.siteUrl
				readerState.update {
					it.copy(
						bookTitle = resolvedManga.title,
						chapters = novelChapters,
						chapterIndex = startIdx,
						chapterTitle = novelChapters[startIdx].name,
						baseUrl = siteUrl,
					)
				}
				loadChapter(startIdx, initialOffset = startOffset)
			}.onFailure { err ->
				readerState.update {
					it.copy(isLoading = false, errorMessage = err.message ?: "Failed to load novel")
				}
			}
		}
	}

	private suspend fun fetchChapterHtml(index: Int): Result<String> = runCatching {
		val engine = addonManager.getEngineOrNull()
			?: throw IllegalStateException("Novel add-on not available")
		val chapter = readerState.value.chapters.getOrNull(index)
			?: throw IndexOutOfBoundsException("Chapter $index out of bounds")
		withContext(Dispatchers.IO) {
			val epub = currentEpubFile
			val manga = currentManga
			when {
				epub != null -> engine.readEpubChapterHtml(epub, chapter.path)
				manga != null -> {
					val source = manga.source.unwrap() as? NovelMangaSource
						?: throw IllegalStateException("Not a novel source")
					NovelMangaRepository.getOrFetchChapterHtml(engine, source.pluginId, chapter.path)
				}
				else -> throw IllegalStateException("No active book")
			}
		}
	}

	private fun loadChapter(index: Int, initialOffset: Int) {
		val engine = addonManager.getEngineOrNull() ?: return
		val chapters = readerState.value.chapters
		if (index !in chapters.indices) return
		val chapter = chapters[index]

		loadJob?.cancel()
		loadJob = lifecycleScope.launch {
			readerState.update {
				it.copy(
					chapterIndex = index,
					chapterTitle = chapter.name,
					isLoading = true,
					errorMessage = null,
					initialCharOffset = initialOffset,
				)
			}
			runCatching {
				val html = withContext(Dispatchers.IO) {
					val epub = currentEpubFile
					val manga = currentManga
					when {
						epub != null -> engine.readEpubChapterHtml(epub, chapter.path)
						manga != null -> {
							val source = manga.source.unwrap() as? NovelMangaSource
								?: throw IllegalStateException("Not a novel source")
							NovelMangaRepository.getOrFetchChapterHtml(engine, source.pluginId, chapter.path)
						}
						else -> throw IllegalStateException("No active book")
					}
				}
				readerState.update {
					it.copy(
						htmlContent = html,
						isLoading = false,
						errorMessage = null,
					)
				}
				persistProgressImmediate(index, initialOffset, 0f)
				// Prefetch the next 2 chapters in the background so turning pages feels instant.
				if (currentEpubFile == null) {
					val source = currentManga?.source?.unwrap() as? NovelMangaSource
					if (source != null) {
						lifecycleScope.launch(Dispatchers.IO) {
							for (nextIndex in (index + 1)..(index + 2)) {
								val nextChapter = chapters.getOrNull(nextIndex) ?: break
								runCatching {
									NovelMangaRepository.prefetchChapterHtml(engine, source.pluginId, nextChapter.path)
								}
							}
						}
					}
				}
			}.onFailure { err ->
				readerState.update {
					it.copy(
						isLoading = false,
						errorMessage = err.message ?: "Failed to load chapter",
					)
				}
			}
		}
	}

	private fun persistProgressDebounced(chapterIndex: Int, charOffset: Int, progressFraction: Float) {
		saveJob?.cancel()
		saveJob = lifecycleScope.launch {
			delay(600L)
			persistProgressImmediate(chapterIndex, charOffset, progressFraction)
		}
	}

	private suspend fun persistProgressImmediate(chapterIndex: Int, charOffset: Int, progressFraction: Float) {
		val epub = currentEpubFile
		if (epub != null) {
			val key = epub.absolutePath.hashCode().toString()
			getSharedPreferences(EPUB_PREFS, MODE_PRIVATE).edit {
				putInt("ch_$key", chapterIndex)
				putInt("off_$key", charOffset)
			}
			return
		}
		val manga = currentManga ?: return
		val chapter = currentMangaChapters.getOrNull(chapterIndex) ?: return
		val total = currentMangaChapters.size.coerceAtLeast(1)
		val overallPercent = ((chapterIndex + progressFraction.coerceIn(0f, 1f)) / total.toFloat()).coerceIn(0f, 1f)
		withContext(Dispatchers.IO) {
			runCatching {
				historyRepository.addOrUpdate(
					manga = manga,
					chapterId = chapter.id,
					page = 0,
					scroll = charOffset.coerceAtLeast(0),
					percent = overallPercent,
					force = false,
				)
			}
		}
	}

	private fun copyEpubToStorage(uri: Uri): File? = runCatching {
		val dir = File(filesDir, "novel_addon_data/epubs").apply { mkdirs() }
		val name = "book_${uri.toString().hashCode().toUInt().toString(16)}.epub"
		val dest = File(dir, name)
		contentResolver.openInputStream(uri)?.use { input ->
			dest.outputStream().use { output -> input.copyTo(output) }
		} ?: return null
		dest
	}.getOrNull()

	private fun copyFontToAddonDir(uri: Uri): String? = runCatching {
		val dir = File(filesDir, "novel_addon_data/fonts").apply { mkdirs() }
		val name = "custom_${System.currentTimeMillis()}.ttf"
		val dest = File(dir, name)
		contentResolver.openInputStream(uri)?.use { input ->
			dest.outputStream().use { output -> input.copyTo(output) }
		} ?: return null
		dest.absolutePath
	}.getOrNull()

	private fun saveRecentEpub(file: File, title: String) {
		val prefs = getSharedPreferences(EPUB_PREFS, MODE_PRIVATE)
		val existing = prefs.getStringSet(KEY_RECENT_EPUBS, emptySet()).orEmpty().toMutableSet()
		existing.removeAll { it.startsWith("${file.absolutePath}|") }
		existing.add("${file.absolutePath}|$title")
		prefs.edit { putStringSet(KEY_RECENT_EPUBS, existing) }
	}

	companion object {
		const val EXTRA_EPUB_PATH = "extra_epub_path"
		const val EPUB_PREFS = "kuroha_epub_progress"
		const val KEY_RECENT_EPUBS = "recent_epubs"

		fun newEpubIntent(context: Context, path: String): Intent =
			Intent(context, NovelReaderActivity::class.java)
				.putExtra(EXTRA_EPUB_PATH, path)

		fun newEpubUriIntent(context: Context, uri: Uri): Intent =
			Intent(context, NovelReaderActivity::class.java)
				.setData(uri)
	}
}

@Composable
private fun AddonRequiredScreen(
	status: NovelAddonStatus,
	onInstall: () -> Unit,
	onEnable: () -> Unit,
	onBack: () -> Unit,
) {
	Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
		Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
			Column(
				horizontalAlignment = Alignment.CenterHorizontally,
				verticalArrangement = Arrangement.spacedBy(12.dp),
			) {
				Text(
					text = "Novel Reader Add-on Required",
					style = MaterialTheme.typography.headlineSmall,
					textAlign = TextAlign.Center,
				)
				Text(
					text = when (status) {
						is NovelAddonStatus.Downloading -> "Downloading add-on… ${(status.progress * 100).toInt()}%"
						is NovelAddonStatus.Installed -> "The Novel Reader add-on is installed but currently disabled."
						is NovelAddonStatus.Error -> "Error: ${status.message}"
						NovelAddonStatus.NotInstalled -> "Install the optional Novel Reader add-on to read web novels and local EPUB files."
					},
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					textAlign = TextAlign.Center,
				)
				Spacer(Modifier.height(8.dp))
				when (status) {
					is NovelAddonStatus.Downloading -> Unit
					is NovelAddonStatus.Installed -> Button(onClick = onEnable) { Text("Enable Add-on") }
					else -> Button(onClick = onInstall) { Text("Install Add-on") }
				}
				OutlinedButton(onClick = onBack) {
					Text("Go Back")
				}
			}
		}
	}
}
