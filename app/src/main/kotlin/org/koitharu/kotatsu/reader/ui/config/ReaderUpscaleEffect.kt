package org.koitharu.kotatsu.reader.ui.config

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import android.view.View
import org.koitharu.kotatsu.reader.domain.ReaderUpsamplingMode

/**
 * Android 13+ GPU-accelerated Contrast-Adaptive Sharpening (CAS) AGSL shader applied directly
 * to SubsamplingScaleImageView for razor-sharp live pinch-to-zoom without extra bitmap copies
 * or halftone ringing artifacts.
 */
object ReaderUpscaleEffect {

	private const val CAS_AGSL = """
		uniform shader content;
		uniform float sharpness;

		half4 main(float2 coord) {
			half4 c = content.eval(coord);
			half3 n = content.eval(coord + float2(0.0, -1.0)).rgb;
			half3 s = content.eval(coord + float2(0.0,  1.0)).rgb;
			half3 e = content.eval(coord + float2( 1.0, 0.0)).rgb;
			half3 w = content.eval(coord + float2(-1.0, 0.0)).rgb;

			half3 mn = min(c.rgb, min(min(n, s), min(e, w)));
			half3 mx = max(c.rgb, max(max(n, s), max(e, w)));

			half3 amp = clamp(min(mn, 1.0 - mx) / max(mx, half3(0.001)), 0.0, 1.0);
			amp = sqrt(amp);
			half3 weight = -amp * (sharpness * 0.25);
			half3 res = (c.rgb + (n + s + e + w) * weight) / (1.0 + 4.0 * weight);
			return half4(clamp(res, 0.0, 1.0), c.a);
		}
	"""

	private const val TAG = "KurohaScaling"

	private val bitmapPaintField by lazy {
		runCatching {
			com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView::class.java
				.getDeclaredField("bitmapPaint")
				.apply { isAccessible = true }
		}.getOrNull()
	}

	fun apply(view: View, upsamplingMode: ReaderUpsamplingMode, isGpuSharpenEnabled: Boolean) {
		// Toggle hardware bilinear filtering on SSIV's tile Paint so Nearest Neighbour stays razor-blocky at any zoom
		if (view is com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView) {
			runCatching {
				val field = bitmapPaintField ?: return@runCatching
				val filter = upsamplingMode != ReaderUpsamplingMode.NEAREST
				var paint = field.get(view) as? android.graphics.Paint
				if (paint == null) {
					paint = android.graphics.Paint().apply {
						isAntiAlias = true
						isFilterBitmap = filter
						isDither = true
					}
					field.set(view, paint)
					view.invalidate()
				} else if (paint.isFilterBitmap != filter) {
					paint.isFilterBitmap = filter
					view.invalidate()
				}
			}
		}
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
			Log.d(TAG, "AGSL CAS skipped: SDK ${Build.VERSION.SDK_INT} < 33")
			return
		}
		val sharpness = when {
			isGpuSharpenEnabled -> 0.85f
			upsamplingMode == ReaderUpsamplingMode.LANCZOS3 -> 0.45f
			upsamplingMode == ReaderUpsamplingMode.MITCHELL -> 0.25f
			else -> 0f
		}
		if (sharpness <= 0f) {
			view.setRenderEffect(null)
			Log.d(TAG, "AGSL CAS cleared (mode=$upsamplingMode, ai=$isGpuSharpenEnabled)")
			return
		}
		runCatching {
			val shader = RuntimeShader(CAS_AGSL)
			shader.setFloatUniform("sharpness", sharpness)
			view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
			Log.d(TAG, "AGSL CAS applied (sharpness=$sharpness, mode=$upsamplingMode, ai=$isGpuSharpenEnabled)")
		}.onFailure {
			Log.w(TAG, "AGSL CAS failed", it)
			view.setRenderEffect(null)
		}
	}

	fun clear(view: View) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			view.setRenderEffect(null)
		}
	}
}
