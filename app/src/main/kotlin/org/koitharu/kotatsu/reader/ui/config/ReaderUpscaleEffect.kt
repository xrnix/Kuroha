package org.koitharu.kotatsu.reader.ui.config

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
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

	fun apply(view: View, upsamplingMode: ReaderUpsamplingMode, isGpuSharpenEnabled: Boolean) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
			return
		}
		val sharpness = when {
			isGpuSharpenEnabled -> 0.70f
			upsamplingMode == ReaderUpsamplingMode.LANCZOS3 -> 0.50f
			upsamplingMode == ReaderUpsamplingMode.MITCHELL -> 0.30f
			else -> 0f
		}
		if (sharpness <= 0f) {
			view.setRenderEffect(null)
			return
		}
		runCatching {
			val shader = RuntimeShader(CAS_AGSL)
			shader.setFloatUniform("sharpness", sharpness)
			view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
		}.onFailure {
			view.setRenderEffect(null)
		}
	}

	fun clear(view: View) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			view.setRenderEffect(null)
		}
	}
}
