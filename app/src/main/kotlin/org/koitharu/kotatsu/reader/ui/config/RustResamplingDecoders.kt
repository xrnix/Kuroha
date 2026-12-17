package org.koitharu.kotatsu.reader.ui.config

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.decoder.DecoderFactory
import com.davemorrissey.labs.subscaleview.decoder.ImageRegionDecoder
import org.koitharu.kotatsu.core.parser.rust.KurohaRustBridge
import org.koitharu.kotatsu.reader.domain.ReaderDownsamplingKernel
import org.koitharu.kotatsu.reader.domain.ReaderUpsamplingMode
import java.nio.ByteBuffer

/**
 * Wraps SSIV's region decoder to perform high-quality ARM NEON SIMD resampling via Rust
 * (`fast_image_resize`):
 * - Downsampling (`sampleSize > 1`): decodes at higher resolution and resamples with
 *   Lanczos3 / Lanczos2 / Mitchell + optional 16-bit linear-light sRGB conversion to
 *   eliminate halftone/screentone moiré.
 * - Upsampling (`sampleSize == 1` on small/low-res pages when `stretchSmallImages` is on):
 *   upsamples tiles cleanly using Lanczos3 / Mitchell / Nearest so SSIV renders crisp native pixels.
 */
class RustResamplingRegionDecoder(
	private val delegate: ImageRegionDecoder,
	private val targetConfig: Bitmap.Config,
	private val downsamplingKernel: ReaderDownsamplingKernel,
	private val upsamplingMode: ReaderUpsamplingMode,
	private val linearLight: Boolean,
	private val stretchSmallImages: Boolean,
) : ImageRegionDecoder {

	@Volatile
	private var sourceWidth: Int = 0

	@Volatile
	private var displayWidth: Int = 0

	override fun init(context: Context, uri: Uri): Point {
		displayWidth = context.resources.displayMetrics.widthPixels
		return delegate.init(context, uri).also { sourceWidth = it.x }
	}

	override fun init(context: Context, source: ImageSource): Point {
		displayWidth = context.resources.displayMetrics.widthPixels
		return delegate.init(context, source).also { sourceWidth = it.x }
	}

	override val isReady: Boolean
		get() = delegate.isReady

	override fun recycle() = delegate.recycle()

	override fun decodeRegion(sRect: Rect, sampleSize: Int): Bitmap {
		if (!KurohaRustBridge.isLoaded) {
			return delegate.decodeRegion(sRect, sampleSize)
		}

		// 1. High-quality Rust SIMD downsampling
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

		// 2. High-quality Rust SIMD upsampling for small/low-res pages
		if (sampleSize == 1 && stretchSmallImages && upsamplingMode != ReaderUpsamplingMode.BILINEAR) {
			val sw = sourceWidth
			val dw = displayWidth
			if (sw in 64 until dw) {
				val factor = (dw.toFloat() / sw.toFloat()).coerceAtMost(2.0f)
				if (factor >= 1.2f) {
					val dstW = (sRect.width() * factor).toInt().coerceAtLeast(1)
					val dstH = (sRect.height() * factor).toInt().coerceAtLeast(1)
					if (dstW.toLong() * dstH.toLong() <= MAX_UPSAMPLE_PIXELS) {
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
		private const val MAX_SOURCE_PIXELS = 12_000_000L
		private const val MAX_UPSAMPLE_PIXELS = 6_000_000L

		fun resampleBitmap(
			src: Bitmap,
			dstW: Int,
			dstH: Int,
			kernelId: Int,
			linearLight: Boolean,
			targetConfig: Bitmap.Config,
		): Bitmap? {
			if (dstW <= 0 || dstH <= 0) return null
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

				val argbOut = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
				argbOut.copyPixelsFromBuffer(ByteBuffer.wrap(dstBytes))
				return if (targetConfig == Bitmap.Config.RGB_565) {
					val rgb565 = argbOut.copy(Bitmap.Config.RGB_565, false)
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
