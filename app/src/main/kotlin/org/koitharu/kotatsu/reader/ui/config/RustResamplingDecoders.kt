package org.koitharu.kotatsu.reader.ui.config

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Log
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.decoder.DecoderFactory
import com.davemorrissey.labs.subscaleview.decoder.ImageDecoder
import com.davemorrissey.labs.subscaleview.decoder.ImageRegionDecoder
import org.koitharu.kotatsu.core.parser.rust.KurohaRustBridge
import org.koitharu.kotatsu.reader.domain.ReaderDownsamplingKernel
import org.koitharu.kotatsu.reader.domain.ReaderUpsamplingMode
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.locks.ReentrantReadWriteLock
import java.util.zip.ZipFile
import kotlin.concurrent.read
import kotlin.concurrent.write

private const val TAG = "KurohaScaling"

/**
 * Wraps SSIV's region decoder to perform high-quality ARM NEON SIMD resampling via Rust
 * (`fast_image_resize`):
 * - Downsampling (`downsamplingKernel != DEFAULT`): handles both `sampleSize > 1` tiles AND
 *   unzoomed `sampleSize == 1` tiles whose source width exceeds the screen width (e.g. 1200–2159px
 *   manga pages on a 1080p display), with optional 16-bit linear-light sRGB conversion.
 * - Upsampling (`upsamplingMode != BILINEAR` or `stretchSmallImages`): upsamples small/low-res
 *   pages to screen width using Lanczos3 / Mitchell / Nearest / Bilinear.
 */
class RustResamplingRegionDecoder(
	private val delegate: ImageRegionDecoder,
	private val targetConfig: Bitmap.Config,
	private val downsamplingKernel: ReaderDownsamplingKernel,
	private val upsamplingMode: ReaderUpsamplingMode,
	private val linearLight: Boolean,
	private val stretchSmallImages: Boolean,
) : ImageRegionDecoder {

	private val jpegLock = ReentrantReadWriteLock()
	@Volatile
	private var jpegHandle: Long = 0L

	@Volatile
	private var delegateInitialized: Boolean = false

	@Volatile
	private var sourceWidth: Int = 0

	@Volatile
	private var displayWidth: Int = 0

	private fun tryOpenRustJpeg(context: Context, uri: Uri): Point? {
		if (!KurohaRustBridge.isLoaded || targetConfig != Bitmap.Config.ARGB_8888) {
			return null
		}
		val bytes = readBoundedJpegBytes(context, uri) ?: return null
		val handle = KurohaRustBridge.jpegOpen(bytes)
		if (handle == 0L) return null
		val dims = KurohaRustBridge.jpegDimensions(handle)
		if (dims == null || dims.size < 2 || dims[0] <= 0 || dims[1] <= 0) {
			KurohaRustBridge.jpegClose(handle)
			return null
		}
		jpegLock.write {
			val prev = jpegHandle
			jpegHandle = handle
			if (prev != 0L) {
				KurohaRustBridge.jpegClose(prev)
			}
		}
		sourceWidth = dims[0]
		Log.d(TAG, "rust-jpeg opened ${dims[0]}x${dims[1]} (${bytes.size / 1024} KB)")
		return Point(dims[0], dims[1])
	}

	override fun init(context: Context, uri: Uri): Point {
		displayWidth = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
		tryOpenRustJpeg(context, uri)?.let { return it }
		delegateInitialized = true
		return delegate.init(context, uri).also { sourceWidth = it.x }
	}

	override fun init(context: Context, source: ImageSource): Point {
		displayWidth = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
		(source as? ImageSource.Uri)?.uri?.let { uri ->
			tryOpenRustJpeg(context, uri)?.let { return it }
		}
		delegateInitialized = true
		return delegate.init(context, source).also { sourceWidth = it.x }
	}

	override val isReady: Boolean
		get() = jpegHandle != 0L || (delegateInitialized && delegate.isReady)

	override fun recycle() {
		jpegLock.write {
			val h = jpegHandle
			jpegHandle = 0L
			if (h != 0L) {
				KurohaRustBridge.jpegClose(h)
			}
		}
		if (delegateInitialized) {
			delegate.recycle()
		}
	}

	protected fun finalize() {
		val h = jpegHandle
		if (h != 0L) {
			jpegHandle = 0L
			KurohaRustBridge.jpegClose(h)
		}
	}

	private fun decodeRegionFromRustJpeg(sRect: Rect, sampleSize: Int): Bitmap? {
		val sw = sourceWidth
		val dw = displayWidth
		val (dstW, dstH, kernelId, useLinear) = computeTargetGeometry(sRect, sampleSize, sw, dw)
		val rgba = jpegLock.read {
			val h = jpegHandle
			if (h == 0L) return null
			KurohaRustBridge.jpegCropResize(
				handle = h,
				left = sRect.left,
				top = sRect.top,
				width = sRect.width(),
				height = sRect.height(),
				dstWidth = dstW,
				dstHeight = dstH,
				kernelId = kernelId,
				linearLight = useLinear,
			)
		} ?: return null

		val out = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888, false, ColorSpace.get(ColorSpace.Named.SRGB))
		} else {
			Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
		}
		out.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
		return out
	}

	private data class TargetGeom(
		val dstW: Int,
		val dstH: Int,
		val kernelId: Int,
		val useLinear: Boolean,
	)

	private fun computeTargetGeometry(sRect: Rect, sampleSize: Int, sw: Int, dw: Int): TargetGeom {
		val rw = sRect.width().coerceAtLeast(1)
		val rh = sRect.height().coerceAtLeast(1)

		// 1A. Downsampling for sampleSize > 1
		if (sampleSize > 1) {
			val dstW = (rw / sampleSize).coerceAtLeast(1)
			val dstH = (rh / sampleSize).coerceAtLeast(1)
			val kernel = if (downsamplingKernel != ReaderDownsamplingKernel.DEFAULT) {
				downsamplingKernel.nativeKernelId
			} else {
				ReaderDownsamplingKernel.LANCZOS2.nativeKernelId
			}
			val useLinear = downsamplingKernel != ReaderDownsamplingKernel.DEFAULT && linearLight
			return TargetGeom(dstW, dstH, kernel, useLinear)
		}

		// 1B. Downsampling oversized unzoomed tiles to display width
		if (
			downsamplingKernel != ReaderDownsamplingKernel.DEFAULT &&
			sw > dw &&
			rw >= (sw * 0.85f).toInt()
		) {
			val scale = dw.toFloat() / sw.toFloat()
			if (scale in 0.25f..0.95f) {
				val dstW = (rw * scale).toInt().coerceAtLeast(1)
				val dstH = (rh * scale).toInt().coerceAtLeast(1)
				if (dstW < rw && dstH < rh) {
					return TargetGeom(dstW, dstH, downsamplingKernel.nativeKernelId, linearLight)
				}
			}
		}

		// 2. Upsampling small/low-res pages or explicit non-bilinear upsampling modes
		val shouldUpsampleSmall = sw in 64 until dw &&
			(upsamplingMode != ReaderUpsamplingMode.BILINEAR || stretchSmallImages)
		val shouldUpsampleMode = upsamplingMode != ReaderUpsamplingMode.BILINEAR && sw >= dw
		if (shouldUpsampleSmall || shouldUpsampleMode) {
			val desiredFactor = when {
				shouldUpsampleSmall -> (dw.toFloat() / sw.toFloat()).coerceIn(1.1f, 2.5f)
				upsamplingMode == ReaderUpsamplingMode.NEAREST -> 2.0f
				else -> 1.5f
			}
			val srcPixels = rw.toLong() * rh.toLong()
			val maxFactor = if (srcPixels > 0L) {
				kotlin.math.sqrt(MAX_UPSAMPLE_PIXELS.toDouble() / srcPixels.toDouble()).toFloat()
			} else {
				1.0f
			}
			val factor = desiredFactor.coerceAtMost(maxFactor)
			val dstW = (rw * factor).toInt().coerceAtLeast(1)
			val dstH = (rh * factor).toInt().coerceAtLeast(1)
			if (factor >= 1.1f && dstW > rw && dstH > rh) {
				return TargetGeom(dstW, dstH, upsamplingMode.nativeKernelId, false)
			}
		}

		// 3. Exact 1:1 crop (no resampling)
		return TargetGeom(rw, rh, ReaderUpsamplingMode.BILINEAR.nativeKernelId, false)
	}

	override fun decodeRegion(sRect: Rect, sampleSize: Int): Bitmap {
		if (jpegHandle != 0L) {
			decodeRegionFromRustJpeg(sRect, sampleSize)?.let { return it }
		}
		if (!KurohaRustBridge.isLoaded) {
			return delegate.decodeRegion(sRect, sampleSize)
		}

		// 1A. High-quality Rust SIMD downsampling for sampleSize > 1 tiles
		if (sampleSize > 1 && downsamplingKernel != ReaderDownsamplingKernel.DEFAULT) {
			val dstW = (sRect.width() / sampleSize).coerceAtLeast(1)
			val dstH = (sRect.height() / sampleSize).coerceAtLeast(1)
			val rawSample = if (sampleSize >= 8) (sampleSize / 4).coerceAtLeast(1) else 1
			val rawEstPixels = (sRect.width() / rawSample).toLong() * (sRect.height() / rawSample).toLong()
			if (rawEstPixels in 1L..MAX_SOURCE_PIXELS) {
				val resampled = runCatching {
					val raw = delegate.decodeRegion(sRect, rawSample)
					try {
						if (raw.width <= dstW && raw.height <= dstH) {
							raw
						} else {
							resampleBitmap(
								src = raw,
								dstW = dstW,
								dstH = dstH,
								kernelId = downsamplingKernel.nativeKernelId,
								linearLight = linearLight,
								targetConfig = targetConfig,
								label = "downsample(ss=$sampleSize,kernel=$downsamplingKernel,linear=$linearLight)",
							)?.also { raw.recycle() } ?: raw
						}
					} catch (t: Throwable) {
						raw.recycle()
						throw t
					}
				}.getOrNull()
				if (resampled != null) {
					return resampled
				}
			}
		}

		// 1B. High-quality Rust SIMD downsampling for unzoomed 1200–2159px pages (where SSIV uses sampleSize=1)
		val sw = sourceWidth
		val dw = displayWidth
		if (
			sampleSize == 1 &&
			downsamplingKernel != ReaderDownsamplingKernel.DEFAULT &&
			sw > dw &&
			sRect.width() >= (sw * 0.85f).toInt()
		) {
			val scale = dw.toFloat() / sw.toFloat()
			if (scale in 0.25f..0.95f) {
				val dstW = (sRect.width() * scale).toInt().coerceAtLeast(1)
				val dstH = (sRect.height() * scale).toInt().coerceAtLeast(1)
				val srcPixels = sRect.width().toLong() * sRect.height().toLong()
				if (srcPixels in 1L..MAX_SOURCE_PIXELS && dstW < sRect.width() && dstH < sRect.height()) {
					val resampled = runCatching {
						val raw = delegate.decodeRegion(sRect, 1)
						try {
							resampleBitmap(
								src = raw,
								dstW = dstW,
								dstH = dstH,
								kernelId = downsamplingKernel.nativeKernelId,
								linearLight = linearLight,
								targetConfig = targetConfig,
								label = "downsample-fit(kernel=$downsamplingKernel,linear=$linearLight)",
							)?.also { raw.recycle() } ?: raw
						} catch (t: Throwable) {
							raw.recycle()
							throw t
						}
					}.getOrNull()
					if (resampled != null) {
						return resampled
					}
				}
			}
		}

		// 2. High-quality Rust SIMD upsampling for small/low-res pages and non-default upsampling modes
		val shouldUpsampleSmall = sampleSize == 1 &&
			sw in 64 until dw &&
			(upsamplingMode != ReaderUpsamplingMode.BILINEAR || stretchSmallImages)
		val shouldUpsampleMode = sampleSize == 1 &&
			upsamplingMode != ReaderUpsamplingMode.BILINEAR &&
			sw >= dw

		if (shouldUpsampleSmall || shouldUpsampleMode) {
			val desiredFactor = when {
				shouldUpsampleSmall -> (dw.toFloat() / sw.toFloat()).coerceIn(1.1f, 2.5f)
				upsamplingMode == ReaderUpsamplingMode.NEAREST -> 2.0f
				else -> 1.5f
			}
			val srcPixels = sRect.width().toLong() * sRect.height().toLong()
			val maxFactor = if (srcPixels > 0L) {
				kotlin.math.sqrt(MAX_UPSAMPLE_PIXELS.toDouble() / srcPixels.toDouble()).toFloat()
			} else {
				1.0f
			}
			val factor = desiredFactor.coerceAtMost(maxFactor)
			val dstW = (sRect.width() * factor).toInt().coerceAtLeast(1)
			val dstH = (sRect.height() * factor).toInt().coerceAtLeast(1)
			if (factor >= 1.1f && dstW > sRect.width() && dstH > sRect.height()) {
				val upsampled = runCatching {
					val raw = delegate.decodeRegion(sRect, 1)
					try {
						resampleBitmap(
							src = raw,
							dstW = dstW,
							dstH = dstH,
							kernelId = upsamplingMode.nativeKernelId,
							linearLight = false,
							targetConfig = targetConfig,
							label = "upsample(mode=$upsamplingMode,stretch=$stretchSmallImages)",
						)?.also { raw.recycle() } ?: raw
					} catch (t: Throwable) {
						raw.recycle()
						throw t
					}
				}.getOrNull()
				if (upsampled != null) {
					return upsampled
				}
			}
		}

		return delegate.decodeRegion(sRect, sampleSize)
	}

	data class Factory(
		val delegate: DecoderFactory<out ImageRegionDecoder>,
		override val bitmapConfig: Bitmap.Config,
		val downsamplingKernel: ReaderDownsamplingKernel,
		val upsamplingMode: ReaderUpsamplingMode,
		val linearLight: Boolean,
		val stretchSmallImages: Boolean,
	) : DecoderFactory<ImageRegionDecoder> {

		override fun make(): ImageRegionDecoder = RustResamplingRegionDecoder(
			delegate = delegate.make(),
			targetConfig = bitmapConfig,
			downsamplingKernel = downsamplingKernel,
			upsamplingMode = upsamplingMode,
			linearLight = linearLight,
			stretchSmallImages = stretchSmallImages,
		)
	}

	companion object {
		internal const val MAX_SOURCE_PIXELS = 12_000_000L
		internal const val MAX_UPSAMPLE_PIXELS = 12_000_000L
		private const val MAX_RUST_JPEG_FILE_BYTES = 24 * 1024 * 1024

		private fun isJpegHeader(bytes: ByteArray): Boolean =
			bytes.size >= 4 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()

		private fun readBoundedJpegBytes(context: Context, uri: Uri): ByteArray? = runCatching {
			when (uri.scheme?.lowercase()) {
				"file" -> {
					val path = uri.path ?: uri.schemeSpecificPart ?: return@runCatching null
					if (path.startsWith("/android_asset/", ignoreCase = true)) return@runCatching null
					val file = File(path)
					if (!file.isFile || file.length() !in 4L..MAX_RUST_JPEG_FILE_BYTES) return@runCatching null
					val bytes = file.readBytes()
					if (isJpegHeader(bytes)) bytes else null
				}

				"zip", "cbz" -> {
					val zipPath = uri.schemeSpecificPart ?: return@runCatching null
					val entryName = uri.fragment ?: return@runCatching null
					ZipFile(zipPath).use { zip ->
						val entry = zip.getEntry(entryName) ?: return@runCatching null
						if (entry.size > MAX_RUST_JPEG_FILE_BYTES) return@runCatching null
						zip.getInputStream(entry).use { input ->
							val bytes = input.readBytes()
							if (bytes.size <= MAX_RUST_JPEG_FILE_BYTES && isJpegHeader(bytes)) bytes else null
						}
					}
				}

				"content" -> {
					context.contentResolver.openInputStream(uri)?.use { input ->
						val header = ByteArray(4)
						if (input.read(header) < 4 || !isJpegHeader(header)) return@runCatching null
						val rest = input.readBytes()
						if (rest.size + 4 > MAX_RUST_JPEG_FILE_BYTES) return@runCatching null
						ByteArray(rest.size + 4).also { out ->
							System.arraycopy(header, 0, out, 0, 4)
							System.arraycopy(rest, 0, out, 4, rest.size)
						}
					}
				}

				else -> null
			}
		}.getOrNull()

		fun resampleBitmap(
			src: Bitmap,
			dstW: Int,
			dstH: Int,
			kernelId: Int,
			linearLight: Boolean,
			targetConfig: Bitmap.Config,
			label: String,
		): Bitmap? {
			if (dstW <= 0 || dstH <= 0) return null
			val t0 = System.nanoTime()
			val rgbaSrc = if (src.config == Bitmap.Config.ARGB_8888) {
				src
			} else {
				src.copy(Bitmap.Config.ARGB_8888, false) ?: return null
			}
			val ownsRgbaSrc = rgbaSrc !== src
			try {
				val srcBytes = ByteArray(rgbaSrc.width * rgbaSrc.height * 4)
				rgbaSrc.copyPixelsToBuffer(ByteBuffer.wrap(srcBytes))
				val dstBytes = KurohaRustBridge.resizeRgba(
					srcRgba = srcBytes,
					srcWidth = rgbaSrc.width,
					srcHeight = rgbaSrc.height,
					dstWidth = dstW,
					dstHeight = dstH,
					kernelId = kernelId,
					linearLight = linearLight,
				) ?: return null

				val argbOut = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
					val cs = rgbaSrc.colorSpace ?: android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB)
					Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888, rgbaSrc.hasAlpha(), cs)
				} else {
					Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
				}
				argbOut.copyPixelsFromBuffer(ByteBuffer.wrap(dstBytes))
				val elapsedMs = (System.nanoTime() - t0) / 1_000_000.0
				Log.d(TAG, "$label ${rgbaSrc.width}x${rgbaSrc.height} -> ${dstW}x${dstH} in %.1f ms".format(elapsedMs))
				return if (targetConfig == Bitmap.Config.RGB_565) {
					// Dithered down-conversion prevents contour banding when 32-bit color is off
					val rgb565 = runCatching {
						Bitmap.createBitmap(dstW, dstH, Bitmap.Config.RGB_565).also { out ->
							val canvas = android.graphics.Canvas(out)
							val paint = android.graphics.Paint(android.graphics.Paint.DITHER_FLAG)
							canvas.drawBitmap(argbOut, 0f, 0f, paint)
						}
					}.getOrNull()
					if (rgb565 != null) {
						argbOut.recycle()
						rgb565
					} else {
						argbOut
					}
				} else {
					argbOut
				}
			} finally {
				if (ownsRgbaSrc) {
					rgbaSrc.recycle()
				}
			}
		}
	}
}

/**
 * Wraps SSIV's full-image decoder (used for non-tiled / small pages) so upsampling and downsampling
 * apply consistently even when SSIV does not tile the image.
 */
class RustResamplingImageDecoder(
	private val delegate: ImageDecoder,
	private val targetConfig: Bitmap.Config,
	private val downsamplingKernel: ReaderDownsamplingKernel,
	private val upsamplingMode: ReaderUpsamplingMode,
	private val linearLight: Boolean,
	private val stretchSmallImages: Boolean,
) : ImageDecoder {

	override fun decode(context: Context, source: ImageSource, sampleSize: Int): Bitmap {
		val effectiveSample = if (downsamplingKernel != ReaderDownsamplingKernel.DEFAULT && KurohaRustBridge.isLoaded) 1 else sampleSize
		val raw = delegate.decode(context, source, effectiveSample)
		return processBitmap(context, raw)
	}

	override fun decode(context: Context, uri: Uri, sampleSize: Int): Bitmap {
		val effectiveSample = if (downsamplingKernel != ReaderDownsamplingKernel.DEFAULT && KurohaRustBridge.isLoaded) 1 else sampleSize
		val raw = delegate.decode(context, uri, effectiveSample)
		return processBitmap(context, raw)
	}

	private fun processBitmap(context: Context, raw: Bitmap): Bitmap {
		if (!KurohaRustBridge.isLoaded) return raw
		val dw = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
		val sw = raw.width
		val sh = raw.height
		if (sw <= 0 || sh <= 0) return raw

		// Downsample oversized full-image bitmap
		if (downsamplingKernel != ReaderDownsamplingKernel.DEFAULT && sw > dw) {
			val scale = dw.toFloat() / sw.toFloat()
			if (scale in 0.2f..0.95f && sw.toLong() * sh.toLong() <= RustResamplingRegionDecoder.MAX_SOURCE_PIXELS) {
				val dstW = (sw * scale).toInt().coerceAtLeast(1)
				val dstH = (sh * scale).toInt().coerceAtLeast(1)
				val out = runCatching {
					RustResamplingRegionDecoder.resampleBitmap(
						src = raw,
						dstW = dstW,
						dstH = dstH,
						kernelId = downsamplingKernel.nativeKernelId,
						linearLight = linearLight,
						targetConfig = targetConfig,
						label = "full-downsample(kernel=$downsamplingKernel,linear=$linearLight)",
					)
				}.getOrNull()
				if (out != null) {
					raw.recycle()
					return out
				}
			}
		}

		// Upsample small full-image bitmap or non-default upsampling mode
		val shouldUpsampleSmall = sw in 64 until dw && (upsamplingMode != ReaderUpsamplingMode.BILINEAR || stretchSmallImages)
		val shouldUpsampleMode = upsamplingMode != ReaderUpsamplingMode.BILINEAR && sw >= dw
		if (shouldUpsampleSmall || shouldUpsampleMode) {
			val factor = when {
				shouldUpsampleSmall -> (dw.toFloat() / sw.toFloat()).coerceIn(1.1f, 2.5f)
				upsamplingMode == ReaderUpsamplingMode.NEAREST -> 2.0f
				else -> 1.5f
			}
			val dstW = (sw * factor).toInt().coerceAtLeast(1)
			val dstH = (sh * factor).toInt().coerceAtLeast(1)
			if (dstW.toLong() * dstH.toLong() <= RustResamplingRegionDecoder.MAX_UPSAMPLE_PIXELS) {
				val out = runCatching {
					RustResamplingRegionDecoder.resampleBitmap(
						src = raw,
						dstW = dstW,
						dstH = dstH,
						kernelId = upsamplingMode.nativeKernelId,
						linearLight = false,
						targetConfig = targetConfig,
						label = "full-upsample(mode=$upsamplingMode,stretch=$stretchSmallImages)",
					)
				}.getOrNull()
				if (out != null) {
					raw.recycle()
					return out
				}
			}
		}

		return raw
	}

	data class Factory(
		val delegate: DecoderFactory<out ImageDecoder>,
		override val bitmapConfig: Bitmap.Config,
		val downsamplingKernel: ReaderDownsamplingKernel,
		val upsamplingMode: ReaderUpsamplingMode,
		val linearLight: Boolean,
		val stretchSmallImages: Boolean,
	) : DecoderFactory<ImageDecoder> {

		override fun make(): ImageDecoder = RustResamplingImageDecoder(
			delegate = delegate.make(),
			targetConfig = bitmapConfig,
			downsamplingKernel = downsamplingKernel,
			upsamplingMode = upsamplingMode,
			linearLight = linearLight,
			stretchSmallImages = stretchSmallImages,
		)
	}
}
