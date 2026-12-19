package org.koitharu.kotatsu.reader.ui.config

import android.os.Build
import android.view.View
import org.koitharu.kotatsu.reader.domain.ReaderUpsamplingMode
import org.koitharu.kotatsu.reader.upscale.UpscaleAddonManager

/**
 * Delegates real-time GPU upscaling shaders (Anime4K AGSL / CAS) and tile bitmap filtering
 * strictly to the dynamically loaded Kuroha Upscaling add-on (`kuroha-upscale-addon.apk`).
 * When the Upscaling add-on is not installed or disabled, this is a clean no-op.
 */
object ReaderUpscaleEffect {

	private val bitmapPaintField by lazy {
		runCatching {
			com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView::class.java
				.getDeclaredField("bitmapPaint")
				.apply { isAccessible = true }
		}.getOrNull()
	}

	fun apply(
		view: View,
		upsamplingMode: ReaderUpsamplingMode,
		isGpuSharpenEnabled: Boolean,
		is32BitColor: Boolean = true,
	) {
		// Toggle hardware bilinear filtering & dithering on SSIV's tile Paint even without the AI Upscaling add-on.
		// Disable dithering on 32-bit ARGB_8888 surfaces to avoid GPU dither noise on 8-bit channels;
		// keep dithering enabled on 16-bit RGB_565 to prevent contour banding.
		if (view is com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView) {
			runCatching {
				val field = bitmapPaintField ?: return@runCatching
				val filter = upsamplingMode != ReaderUpsamplingMode.NEAREST
				val dither = !is32BitColor
				var paint = field.get(view) as? android.graphics.Paint
				if (paint == null) {
					paint = android.graphics.Paint().apply {
						isAntiAlias = true
						isFilterBitmap = filter
						isDither = dither
					}
					field.set(view, paint)
					view.invalidate()
				} else if (paint.isFilterBitmap != filter || paint.isDither != dither) {
					paint.isFilterBitmap = filter
					paint.isDither = dither
					view.invalidate()
				}
			}
		}
		val addonManager = runCatching { UpscaleAddonManager.from(view.context) }.getOrNull()
		if (addonManager == null || !addonManager.isEnabled) {
			clear(view)
			return
		}

		addonManager.applyRealtimeEffect(view, upsamplingMode, isGpuSharpenEnabled)
	}

	fun clear(view: View) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			view.setRenderEffect(null)
		}
	}
}
