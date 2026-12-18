package org.koitharu.kotatsu.reader.translate

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.util.Log
import android.util.LruCache
import androidx.core.net.toFile
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.koitharu.kotatsu.core.parser.rust.KurohaRustBridge
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.util.ext.isFileUri
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

@Singleton
class PageTranslationManager @Inject constructor(
	@ApplicationContext private val context: Context,
	private val ocrEngine: MangaOcrEngine,
	private val translator: MangaTranslator,
	val glossaryStore: TranslationGlossaryStore,
	private val settings: AppSettings,
) {

	@EntryPoint
	@InstallIn(SingletonComponent::class)
	interface Accessor {
		fun pageTranslationManager(): PageTranslationManager
	}

	private val cache = LruCache<String, PageTranslationResult>(96)
	private val inFlight = ConcurrentHashMap<String, Deferred<PageTranslationResult>>()
	private val detectedScriptByMangaId = ConcurrentHashMap<Long, String>()
	private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
	private val pretranslateSemaphore = Semaphore(2)

	fun getCached(
		pageId: Long,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
		engine: TranslationEngine,
	): PageTranslationResult? = cache.get(cacheKey(pageId, sourceLang, targetLang, engine))

	fun clearCache() {
		cache.evictAll()
		detectedScriptByMangaId.clear()
	}

	/**
	 * Fire-and-forget low-priority background pre-translation on [managerScope].
	 * Survives scroll-driven [pretranslateUpcoming] updates so an in-progress pre-translation
	 * for page N+1 finishes and is immediately reused when the user reaches page N+1.
	 */
	fun schedulePretranslate(
		pageId: Long,
		imageUri: Uri,
		region: Rect?,
		sourceLocaleHint: String?,
		mangaId: Long,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
		engine: TranslationEngine,
	) {
		val key = cacheKey(pageId, sourceLang, targetLang, engine)
		if (cache.get(key) != null || inFlight.containsKey(key)) return
		managerScope.launch {
			pretranslatePage(
				pageId = pageId,
				imageUri = imageUri,
				region = region,
				sourceLocaleHint = sourceLocaleHint,
				mangaId = mangaId,
				sourceLang = sourceLang,
				targetLang = targetLang,
				engine = engine,
			)
		}
	}

	/**
	 * Low-priority background pre-translation for upcoming pages. Shares [inFlight] and [cache]
	 * with [translatePage] so foreground page turns never duplicate work and never wait behind
	 * background pre-translation permits.
	 */
	suspend fun pretranslatePage(
		pageId: Long,
		imageUri: Uri,
		region: Rect?,
		sourceLocaleHint: String?,
		mangaId: Long,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
		engine: TranslationEngine,
	) {
		val key = cacheKey(pageId, sourceLang, targetLang, engine)
		if (cache.get(key) != null || inFlight.containsKey(key)) return
		pretranslateSemaphore.withPermit {
			if (cache.get(key) != null || inFlight.containsKey(key)) return@withPermit
			runCatching {
				translatePage(
					pageId = pageId,
					imageUri = imageUri,
					region = region,
					sourceLocaleHint = sourceLocaleHint,
					mangaId = mangaId,
					sourceLang = sourceLang,
					targetLang = targetLang,
					engine = engine,
				)
			}
		}
	}

	suspend fun translatePage(
		pageId: Long,
		imageUri: Uri,
		region: Rect?,
		sourceLocaleHint: String?,
		mangaId: Long,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
		engine: TranslationEngine,
	): PageTranslationResult {
		val key = cacheKey(pageId, sourceLang, targetLang, engine)
		cache.get(key)?.let { return it }

		val existing = inFlight[key]
		if (existing != null && existing.isActive) {
			return existing.await()
		}
		val deferred = managerScope.async {
			try {
				val res = runPipeline(
					pageId = pageId,
					imageUri = imageUri,
					region = region,
					sourceLocaleHint = sourceLocaleHint,
					mangaId = mangaId,
					sourceLang = sourceLang,
					targetLang = targetLang,
					engine = engine,
				)
				if (res.errorMessage == null) {
					cache.put(key, res)
				}
				res
			} finally {
				inFlight.remove(key)
			}
		}
		val prev = inFlight.putIfAbsent(key, deferred)
		if (prev != null && prev.isActive) {
			deferred.cancel()
			return prev.await()
		}
		return deferred.await()
	}

	private suspend fun runPipeline(
		pageId: Long,
		imageUri: Uri,
		region: Rect?,
		sourceLocaleHint: String?,
		mangaId: Long,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
		engine: TranslationEngine,
	): PageTranslationResult = withContext(Dispatchers.Default) {
		if (!ocrEngine.isAddonInstalled()) {
			return@withContext PageTranslationResult(
				pageId = pageId,
				imageWidth = 0,
				imageHeight = 0,
				bubbles = emptyList(),
				sourceLang = sourceLang.googleCode,
				targetLang = targetLang.googleCode,
				engine = engine,
				errorMessage = "Install Translate Add-on in Settings → Services → Add-ons",
			)
		}
		val t0 = System.currentTimeMillis()
		val decoded = decodeForOcr(imageUri, region)
			?: return@withContext PageTranslationResult(
				pageId = pageId,
				imageWidth = 0,
				imageHeight = 0,
				bubbles = emptyList(),
				sourceLang = sourceLang.googleCode,
				targetLang = targetLang.googleCode,
				engine = engine,
				errorMessage = "Could not decode page image",
			)

		val (bitmap, sourceWidth, sourceHeight, scaleX, scaleY) = decoded
		try {
			// Reuse per-series detected script so pages 2..N skip AUTO multi-script probing
			val effectiveLocaleHint = if (sourceLang == TranslationSourceLang.AUTO && mangaId != 0L) {
				detectedScriptByMangaId[mangaId] ?: sourceLocaleHint
			} else {
				sourceLocaleHint
			}

			// Slice very tall webtoon strips so ML Kit preserves full resolution on every panel
			val (detectedScript, ocrBubbles) = if (bitmap.height > STRIP_SLICE_THRESHOLD) {
				recognizeTallStrip(bitmap, sourceLang, effectiveLocaleHint)
			} else {
				ocrEngine.recognizeBubbles(bitmap, sourceLang, effectiveLocaleHint)
			}

			if (sourceLang == TranslationSourceLang.AUTO && mangaId != 0L && ocrBubbles.isNotEmpty() &&
				(detectedScript == "ko" || detectedScript == "ja" || detectedScript == "zh")
			) {
				detectedScriptByMangaId[mangaId] = detectedScript
			}

			if (ocrBubbles.isEmpty()) {
				return@withContext PageTranslationResult(
					pageId = pageId,
					imageWidth = sourceWidth,
					imageHeight = sourceHeight,
					bubbles = emptyList(),
					sourceLang = detectedScript,
					targetLang = targetLang.googleCode,
					engine = engine,
				)
			}

			// Rust native bubble background analysis + smart flood-expansion (<2 ms)
			val analyzed = analyzeBubblesWithRust(bitmap, ocrBubbles)

			// Translate all bubbles in a single contextual batch
			val translatedTexts = translator.translateBatch(
				texts = ocrBubbles.map { it.text },
				detectedScript = detectedScript,
				sourceLang = sourceLang,
				targetLang = targetLang,
				engine = engine,
				apiKey = settings.readerTranslateApiKey,
				cloudApiKey = settings.readerTranslateCloudApiKey,
				geminiModel = settings.readerTranslateGeminiModel,
				customEndpoint = settings.readerTranslateCustomEndpoint,
				customModel = settings.readerTranslateCustomModel,
				mangaId = mangaId,
				style = settings.readerTranslateStyle,
			)

			val bubbles = ocrBubbles.mapIndexed { idx, ocr ->
				val meta = analyzed[idx]
				val rawScaled = RectF(
					ocr.rawRect.left * scaleX,
					ocr.rawRect.top * scaleY,
					ocr.rawRect.right * scaleX,
					ocr.rawRect.bottom * scaleY,
				)
				val expScaled = RectF(
					meta.expLeft * scaleX,
					meta.expTop * scaleY,
					meta.expRight * scaleX,
					meta.expBottom * scaleY,
				)
				TranslatedBubble(
					id = ocr.id,
					originalText = ocr.text,
					translatedText = translatedTexts.getOrElse(idx) { ocr.text },
					rawRect = rawScaled,
					bubbleRect = expScaled,
					bgColor = meta.bgColor,
					fgColor = meta.fgColor,
					isSolid = meta.isSolid,
					needsOutline = meta.needsOutline,
					isVertical = ocr.isVertical,
					isOval = meta.isOval,
				)
			}

			val elapsed = System.currentTimeMillis() - t0
			Log.i(TAG, "Translated page $pageId ($detectedScript->${targetLang.googleCode}, ${bubbles.size} bubbles) in ${elapsed}ms")

			PageTranslationResult(
				pageId = pageId,
				imageWidth = sourceWidth,
				imageHeight = sourceHeight,
				bubbles = bubbles,
				sourceLang = detectedScript,
				targetLang = targetLang.googleCode,
				engine = engine,
			)
		} catch (ce: CancellationException) {
			throw ce
		} catch (e: Throwable) {
			Log.w(TAG, "Translation failed for page $pageId", e)
			PageTranslationResult(
				pageId = pageId,
				imageWidth = sourceWidth,
				imageHeight = sourceHeight,
				bubbles = emptyList(),
				sourceLang = sourceLang.googleCode,
				targetLang = targetLang.googleCode,
				engine = engine,
				errorMessage = e.message ?: "Translation failed",
			)
		} finally {
			bitmap.recycle()
		}
	}

	private suspend fun recognizeTallStrip(
		fullBitmap: Bitmap,
		sourceLang: TranslationSourceLang,
		sourceLocaleHint: String?,
	): Pair<String, List<OcrBubble>> {
		val sliceHeight = 1600
		val overlap = 320
		val allLines = ArrayList<AddonOcrLine>()
		var script = sourceLang.mlKitCode ?: "ja"
		var scriptLocked = sourceLang != TranslationSourceLang.AUTO
		var y = 0

		while (y < fullBitmap.height) {
			val h = min(sliceHeight, fullBitmap.height - y)
			val isFirstSlice = y == 0
			val isLastSlice = y + h >= fullBitmap.height
			val slice = Bitmap.createBitmap(fullBitmap, 0, y, fullBitmap.width, h)
			try {
				val sliceLang = if (scriptLocked) {
					when (script) {
						"ja" -> TranslationSourceLang.JAPANESE
						"ko" -> TranslationSourceLang.KOREAN
						"zh" -> TranslationSourceLang.CHINESE
						else -> TranslationSourceLang.ENGLISH
					}
				} else {
					sourceLang
				}
				val (s, sliceLines) = ocrEngine.recognizeRawLines(slice, sliceLang, sourceLocaleHint)
				if (sliceLines.isNotEmpty() && !scriptLocked && s != "en") {
					script = s
					scriptLocked = true
				}
				for (line in sliceLines) {
					// Skip partial lines clipped against an internal slice seam; the adjacent
					// overlapping slice (320px overlap) captures the same line completely intact.
					if (!isFirstSlice && line.top <= 4) continue
					if (!isLastSlice && line.bottom >= h - 4) continue

					val shifted = AddonOcrLine(
						left = line.left,
						top = line.top + y,
						right = line.right,
						bottom = line.bottom + y,
						text = line.text,
					)
					val dupIdx = allLines.indexOfFirst { prev ->
						val interL = max(prev.left, shifted.left)
						val interT = max(prev.top, shifted.top)
						val interR = min(prev.right, shifted.right)
						val interB = min(prev.bottom, shifted.bottom)
						if (interR <= interL || interB <= interT) return@indexOfFirst false
						val interArea = (interR - interL).toFloat() * (interB - interT).toFloat()
						val minArea = min(
							(prev.right - prev.left).toFloat() * (prev.bottom - prev.top).toFloat(),
							(shifted.right - shifted.left).toFloat() * (shifted.bottom - shifted.top).toFloat(),
						).coerceAtLeast(1f)
						interArea / minArea > 0.45f
					}
					if (dupIdx < 0) {
						allLines.add(shifted)
					} else if (shifted.text.length > allLines[dupIdx].text.length) {
						allLines[dupIdx] = shifted
					}
				}
			} finally {
				slice.recycle()
			}
			if (isLastSlice) break
			y += (sliceHeight - overlap)
		}

		// Cluster all collected lines ONCE across the full strip so bubbles straddling a
		// slice boundary never split in half or drop middle lines.
		val bubbles = ocrEngine.clusterLines(allLines, fullBitmap.width, fullBitmap.height, script, fullBitmap)
		Log.i(TAG, "TallStrip OCR ($script): ${allLines.size} raw lines -> ${bubbles.size} bubbles")
		return script to bubbles
	}

	private data class BubbleMeta(
		val expLeft: Float,
		val expTop: Float,
		val expRight: Float,
		val expBottom: Float,
		val bgColor: Int,
		val fgColor: Int,
		val isSolid: Boolean,
		val needsOutline: Boolean,
		val isOval: Boolean,
	)

	private fun analyzeBubblesWithRust(bitmap: Bitmap, bubbles: List<OcrBubble>): List<BubbleMeta> {
		val argbBitmap = if (bitmap.config == Bitmap.Config.ARGB_8888) {
			bitmap
		} else {
			bitmap.copy(Bitmap.Config.ARGB_8888, false)
		}
		try {
			val byteCount = argbBitmap.width * argbBitmap.height * 4
			val buf = ByteBuffer.allocate(byteCount)
			argbBitmap.copyPixelsToBuffer(buf)
			val rects = IntArray(bubbles.size * 4)
			bubbles.forEachIndexed { idx, b ->
				rects[idx * 4] = b.rawRect.left.toInt()
				rects[idx * 4 + 1] = b.rawRect.top.toInt()
				rects[idx * 4 + 2] = b.rawRect.right.toInt()
				rects[idx * 4 + 3] = b.rawRect.bottom.toInt()
			}
			val rustOut = KurohaRustBridge.analyzeBubbles(buf.array(), argbBitmap.width, argbBitmap.height, rects)
			if (rustOut != null && rustOut.size == bubbles.size * 9) {
				return List(bubbles.size) { i ->
					val base = i * 9
					BubbleMeta(
						expLeft = rustOut[base].toFloat(),
						expTop = rustOut[base + 1].toFloat(),
						expRight = rustOut[base + 2].toFloat(),
						expBottom = rustOut[base + 3].toFloat(),
						bgColor = rustOut[base + 4],
						fgColor = rustOut[base + 5],
						isSolid = rustOut[base + 6] != 0,
						needsOutline = rustOut[base + 7] != 0,
						isOval = rustOut[base + 8] != 0,
					)
				}
			}
		} catch (e: Throwable) {
			Log.w(TAG, "Rust bubble analysis fallback", e)
		} finally {
			if (argbBitmap !== bitmap) argbBitmap.recycle()
		}
		// Pure-Kotlin fallback if native bridge is unavailable
		return bubbles.map { b ->
			BubbleMeta(
				expLeft = b.rawRect.left,
				expTop = b.rawRect.top,
				expRight = b.rawRect.right,
				expBottom = b.rawRect.bottom,
				bgColor = 0xFFFFFFFF.toInt(),
				fgColor = 0xFF141416.toInt(),
				isSolid = true,
				needsOutline = false,
				isOval = true,
			)
		}
	}

	private data class DecodedPage(
		val bitmap: Bitmap,
		val sourceWidth: Int,
		val sourceHeight: Int,
		val scaleX: Float,
		val scaleY: Float,
	)

	private fun decodeForOcr(uri: Uri, region: Rect?): DecodedPage? {
		return runCatching {
			if (region != null) {
				val decoder = if (uri.isFileUri()) {
					if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
						BitmapRegionDecoder.newInstance(uri.toFile().absolutePath)
					} else {
						@Suppress("DEPRECATION")
						BitmapRegionDecoder.newInstance(uri.toFile().absolutePath, false)
					}
				} else {
					context.contentResolver.openInputStream(uri)?.use { stream ->
						if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
							BitmapRegionDecoder.newInstance(stream)
						} else {
							@Suppress("DEPRECATION")
							BitmapRegionDecoder.newInstance(stream, false)
						}
					}
				} ?: return null
				try {
					val srcW = region.width().coerceAtLeast(1)
					val srcH = region.height().coerceAtLeast(1)
					val sample = computeSampleSize(srcW, srcH)
					val opts = BitmapFactory.Options().apply {
						inSampleSize = sample
						inPreferredConfig = Bitmap.Config.ARGB_8888
					}
					val bmp = decoder.decodeRegion(region, opts) ?: return null
					DecodedPage(
						bitmap = bmp,
						sourceWidth = srcW,
						sourceHeight = srcH,
						scaleX = srcW.toFloat() / bmp.width.toFloat(),
						scaleY = srcH.toFloat() / bmp.height.toFloat(),
					)
				} finally {
					decoder.recycle()
				}
			} else {
				val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
				openStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
				val srcW = boundsOpts.outWidth
				val srcH = boundsOpts.outHeight
				if (srcW <= 0 || srcH <= 0) return null
				val sample = computeSampleSize(srcW, srcH)
				val decodeOpts = BitmapFactory.Options().apply {
					inSampleSize = sample
					inPreferredConfig = Bitmap.Config.ARGB_8888
				}
				val bmp = openStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
					?: return null
				DecodedPage(
					bitmap = bmp,
					sourceWidth = srcW,
					sourceHeight = srcH,
					scaleX = srcW.toFloat() / bmp.width.toFloat(),
					scaleY = srcH.toFloat() / bmp.height.toFloat(),
				)
			}
		}.onFailure {
			Log.w(TAG, "decodeForOcr failed for $uri", it)
		}.getOrNull()
	}

	private fun openStream(uri: Uri) = if (uri.isFileUri()) {
		uri.toFile().inputStream()
	} else {
		context.contentResolver.openInputStream(uri)
	}

	private fun computeSampleSize(width: Int, height: Int): Int {
		// Keep width <= 1600px (webtoon strips can stay tall because recognizeTallStrip slices them)
		var sample = 1
		while (width / sample > 1600) {
			sample *= 2
		}
		return sample
	}

	private fun cacheKey(
		pageId: Long,
		sourceLang: TranslationSourceLang,
		targetLang: TranslationTargetLang,
		engine: TranslationEngine,
	): String = "${pageId}_${sourceLang.name}_${targetLang.name}_${engine.name}"

	companion object {
		private const val TAG = "KurohaTranslate"
		private const val STRIP_SLICE_THRESHOLD = 2600

		fun from(context: Context): PageTranslationManager {
			return EntryPointAccessors.fromApplication(
				context.applicationContext,
				Accessor::class.java,
			).pageTranslationManager()
		}
	}
}
