package org.koitharu.kotatsu.reader.ui.config

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.util.Log
import android.view.View
import org.koitharu.kotatsu.reader.domain.ReaderUpsamplingMode

/**
 * Android 13+ GPU-accelerated real-time upscaling shaders applied directly to
 * SubsamplingScaleImageView with zero extra bitmap copies:
 * - When "AI upscaling" is enabled: chains a 3-pass Anime4K-inspired AGSL pipeline
 *   (1. Luma-guided line darkening -> 2. Edge-aware deblur & line thinning -> 3. CAS polish).
 * - Otherwise: applies a lightweight single-pass CAS shader for Lanczos3 / Mitchell modes,
 *   and disables hardware bilinear filtering for Nearest Neighbour pixel-crisp scaling.
 */
object ReaderUpscaleEffect {

	private const val ANIME4K_DARKEN_AGSL = """
		uniform shader content;
		uniform float strength;

		half luma(half3 c) {
			return dot(c, half3(0.299, 0.587, 0.114));
		}

		half4 main(float2 coord) {
			half4 c = content.eval(coord);
			half yC = luma(c.rgb);

			half yTL = luma(content.eval(coord + float2(-1.0, -1.0)).rgb);
			half yT  = luma(content.eval(coord + float2( 0.0, -1.0)).rgb);
			half yTR = luma(content.eval(coord + float2( 1.0, -1.0)).rgb);
			half yL  = luma(content.eval(coord + float2(-1.0,  0.0)).rgb);
			half yR  = luma(content.eval(coord + float2( 1.0,  0.0)).rgb);
			half yBL = luma(content.eval(coord + float2(-1.0,  1.0)).rgb);
			half yB  = luma(content.eval(coord + float2( 0.0,  1.0)).rgb);
			half yBR = luma(content.eval(coord + float2( 1.0,  1.0)).rgb);

			half avg = (yTL + yT + yTR + yL + yR + yBL + yB + yBR) * 0.125;
			// Positive only when center pixel is darker than its surroundings (ink stroke)
			half diff = max(avg - yC, 0.0);
			// Attenuate on near-black and near-white flat regions to avoid crushing shadows/screentones
			half mask = smoothstep(0.03, 0.22, diff) * smoothstep(0.05, 0.35, yC);
			half3 darkened = c.rgb - half3(diff * strength * mask);
			return half4(clamp(darkened, 0.0, 1.0), c.a);
		}
	"""

	private const val ANIME4K_DEBLUR_AGSL = """
		uniform shader content;
		uniform float strength;

		half luma(half3 c) {
			return dot(c, half3(0.299, 0.587, 0.114));
		}

		half4 main(float2 coord) {
			half4 c = content.eval(coord);
			half3 tl = content.eval(coord + float2(-1.0, -1.0)).rgb;
			half3 t  = content.eval(coord + float2( 0.0, -1.0)).rgb;
			half3 tr = content.eval(coord + float2( 1.0, -1.0)).rgb;
			half3 l  = content.eval(coord + float2(-1.0,  0.0)).rgb;
			half3 r  = content.eval(coord + float2( 1.0,  0.0)).rgb;
			half3 bl = content.eval(coord + float2(-1.0,  1.0)).rgb;
			half3 b  = content.eval(coord + float2( 0.0,  1.0)).rgb;
			half3 br = content.eval(coord + float2( 1.0,  1.0)).rgb;

			half yTL = luma(tl); half yT = luma(t); half yTR = luma(tr);
			half yL  = luma(l);  half yC = luma(c.rgb); half yR = luma(r);
			half yBL = luma(bl); half yB = luma(b); half yBR = luma(br);

			// Sobel gradient magnitude identifies blurry ink boundaries
			half gx = -yTL - 2.0 * yL - yBL + yTR + 2.0 * yR + yBR;
			half gy = -yTL - 2.0 * yT - yTR + yBL + 2.0 * yB + yBR;
			half grad = clamp(sqrt(gx * gx + gy * gy) * 0.5, 0.0, 1.0);

			half3 mn = min(c.rgb, min(min(min(t, b), min(l, r)), min(min(tl, tr), min(bl, br))));
			half3 mx = max(c.rgb, max(max(max(t, b), max(l, r)), max(max(tl, tr), max(bl, br))));

			// Push intermediate fringe pixels toward the nearer local extremum (thinning/deblur)
			half3 mid = (mn + mx) * 0.5;
			half3 target = mix(mn, mx, step(mid, c.rgb));
			half w = grad * strength;
			half3 res = mix(c.rgb, target, w);
			return half4(clamp(res, 0.0, 1.0), c.a);
		}
	"""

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
			return
		}
		if (isGpuSharpenEnabled) {
			runCatching {
				val darkenShader = RuntimeShader(ANIME4K_DARKEN_AGSL).apply {
					setFloatUniform("strength", 0.55f)
				}
				val deblurShader = RuntimeShader(ANIME4K_DEBLUR_AGSL).apply {
					setFloatUniform("strength", 0.42f)
				}
				val casShader = RuntimeShader(CAS_AGSL).apply {
					setFloatUniform("sharpness", 0.72f)
				}
				val pass1 = RenderEffect.createRuntimeShaderEffect(darkenShader, "content")
				val pass2 = RenderEffect.createRuntimeShaderEffect(deblurShader, "content")
				val pass3 = RenderEffect.createRuntimeShaderEffect(casShader, "content")
				val chained = RenderEffect.createChainEffect(
					pass3,
					RenderEffect.createChainEffect(pass2, pass1),
				)
				view.setRenderEffect(chained)
				Log.i(TAG, "AGSL Anime4K 3-pass chain applied (mode=$upsamplingMode)")
			}.onFailure {
				Log.w(TAG, "AGSL Anime4K chain failed, falling back to CAS", it)
				applySingleCas(view, 0.85f)
			}
			return
		}

		val sharpness = when (upsamplingMode) {
			ReaderUpsamplingMode.LANCZOS3 -> 0.45f
			ReaderUpsamplingMode.MITCHELL -> 0.25f
			else -> 0f
		}
		if (sharpness <= 0f) {
			view.setRenderEffect(null)
			return
		}
		applySingleCas(view, sharpness)
	}

	private fun applySingleCas(view: View, sharpness: Float) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
		runCatching {
			val shader = RuntimeShader(CAS_AGSL)
			shader.setFloatUniform("sharpness", sharpness)
			view.setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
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
