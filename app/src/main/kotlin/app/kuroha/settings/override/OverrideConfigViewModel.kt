package app.kuroha.settings.override

import android.content.Context
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import kotlinx.coroutines.withContext
import okio.buffer
import okio.sink
import app.kuroha.core.model.parcelable.ParcelableManga
import app.kuroha.core.nav.AppRouter
import app.kuroha.core.parser.MangaDataRepository
import app.kuroha.core.ui.BaseViewModel
import app.kuroha.core.ui.model.MangaOverride
import app.kuroha.core.util.MimeTypes
import app.kuroha.core.util.ext.MutableEventFlow
import app.kuroha.core.util.ext.call
import app.kuroha.core.util.ext.isFileUri
import app.kuroha.core.util.ext.isNetworkUri
import app.kuroha.core.util.ext.openSource
import app.kuroha.core.util.ext.require
import app.kuroha.core.util.ext.toFileOrNull
import app.kuroha.core.util.ext.toMimeTypeOrNull
import app.kuroha.core.util.ext.toUriOrNull
import org.koitharu.kotatsu.parsers.model.Manga
import app.kuroha.scrobbling.common.domain.Scrobbler
import app.kuroha.scrobbling.common.domain.model.ScrobblingInfo
import org.koitharu.kotatsu.parsers.util.md5
import java.io.File
import javax.inject.Inject

private const val DIR_COVERS = "covers"

@HiltViewModel
class OverrideConfigViewModel @Inject constructor(
	savedStateHandle: SavedStateHandle,
	@ApplicationContext private val context: Context,
	private val dataRepository: MangaDataRepository,
	scrobblers: Set<@JvmSuppressWildcards Scrobbler>,
) : BaseViewModel() {

	private val manga = savedStateHandle.require<ParcelableManga>(AppRouter.KEY_MANGA).manga

	val data = MutableStateFlow<Pair<Manga, MangaOverride>?>(null)
	val onSaved = MutableEventFlow<Unit>()

	/**
	 * Every tracker this manga is linked to, with the metadata it holds. Empty until the trackers
	 * answer — each entry needs a network round trip — which is what greys out the import action.
	 */
	val trackers: StateFlow<List<ScrobblingInfo>> = combine(
		scrobblers.map { it.observeScrobblingInfo(manga.id) },
	) { info -> info.filterNotNull() }
		// A tracker that cannot be reached just leaves the import action greyed out; it is not the
		// editor's problem, and an error banner over the fields would be noise.
		.catch { emit(emptyList()) }
		.stateIn(viewModelScope + Dispatchers.Default, SharingStarted.Eagerly, emptyList())

	init {
		launchLoadingJob(Dispatchers.Default) {
			// Always use the pristine DB-stored manga so that the editor shows the true
			// source title/cover, regardless of whether the caller already had an override applied.
			val sourceManga = dataRepository.findMangaById(manga.id, false) ?: manga
			data.value = sourceManga to (dataRepository.getOverride(manga.id) ?: emptyOverride())
		}
	}

	fun save(title: String?, @Suppress("UNUSED_PARAMETER") description: String?) {
		launchLoadingJob(Dispatchers.Default) {
			val (sourceManga, draftOverride) = checkNotNull(data.value)
			val previousCover = dataRepository.getOverride(sourceManga.id)?.coverUrl
			val override = draftOverride.copy(
				title = title,
				coverUrl = draftOverride.coverUrl?.cachedFile(),
			)
			dataRepository.setOverride(sourceManga, override)
			deleteStaleCachedCover(previousCover, override.coverUrl)
			onSaved.call(Unit)
		}
	}

	fun updateCover(coverUri: String?) {
		val snapshot = data.value ?: return
		data.value = snapshot.first to snapshot.second.copy(
			coverUrl = coverUri,
		)
	}

	private suspend fun String.cachedFile(): String {
		val uri = toUriOrNull()
		if (uri == null || uri.isFileUri() || uri.isNetworkUri()) {
			// Remote (http/https) covers are kept as-is so Discord and lists can load them directly.
			return this
		}
		val cacheDir = context.getExternalFilesDir(DIR_COVERS) ?: return this
		val cr = context.contentResolver
		val ext = cr.getType(uri)?.toMimeTypeOrNull()?.let {
			MimeTypes.getExtension(it)
		}
		val fileName = buildString {
			append(this@cachedFile.md5())
			if (!ext.isNullOrEmpty()) {
				append('.')
				append(ext)
			}
		}
		return withContext(Dispatchers.IO) {
			val dest = File(cacheDir, fileName)
			cr.openSource(uri).use { source ->
				dest.sink().buffer().use { sink ->
					sink.writeAll(source)
				}
			}
			dest
		}.toUri().toString()
	}

	private suspend fun deleteStaleCachedCover(oldCover: String?, newCover: String?) {
		if (oldCover.isNullOrEmpty() || oldCover == newCover) {
			return
		}
		withContext(Dispatchers.IO) {
			runCatching {
				val cacheDir = context.getExternalFilesDir(DIR_COVERS)?.canonicalFile ?: return@runCatching
				val file = oldCover.toUriOrNull()?.toFileOrNull()?.canonicalFile ?: return@runCatching
				if (file.parentFile?.canonicalPath == cacheDir.canonicalPath) {
					file.delete()
				}
			}
		}
	}

	private fun emptyOverride() = MangaOverride(null, null, null, null)
}
