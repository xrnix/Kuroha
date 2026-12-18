package org.koitharu.kotatsu.reader.upscale

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.util.Log
import android.view.View
import androidx.core.content.edit
import androidx.core.net.toFile
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dalvik.system.PathClassLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.koitharu.kotatsu.core.network.MangaHttpClient
import org.koitharu.kotatsu.core.util.ext.isFileUri
import org.koitharu.kotatsu.reader.domain.ReaderUpsamplingMode
import java.io.File
import java.io.IOException
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

sealed interface UpscaleAddonStatus {
	data object NotInstalled : UpscaleAddonStatus
	data class Downloading(val progress: Float) : UpscaleAddonStatus
	data class Installed(
		val version: String,
		val enabled: Boolean,
		val loaded: Boolean,
	) : UpscaleAddonStatus
	data class Error(val message: String) : UpscaleAddonStatus
}

/**
 * Manages the optional Kuroha Upscaling & Resampling add-on loaded dynamically in-process
 * via PathClassLoader (no external APK installation). Fetched from xrnix/Kuroha-Addons.
 *
 * Extracts native ONNX Runtime libraries from `kuroha-upscale-addon.apk` into internal storage
 * and bridges both:
 * 1. Real-time GPU AGSL Anime4K / CAS shaders (`applyRealtimeEffect`)
 * 2. On-device Neural 2x Super-Resolution (`upscalePageFile` / `upscaleBitmap`)
 */
@Singleton
class UpscaleAddonManager @Inject constructor(
	@ApplicationContext private val context: Context,
	@MangaHttpClient private val httpClient: OkHttpClient,
) {

	@EntryPoint
	@InstallIn(SingletonComponent::class)
	interface Accessor {
		fun upscaleAddonManager(): UpscaleAddonManager
	}

	private class AddonPluginContext(
		hostAppContext: Context,
		private val addonResources: Resources,
		private val addonClassLoader: ClassLoader,
	) : ContextWrapper(hostAppContext) {
		override fun getResources(): Resources = addonResources
		override fun getAssets(): AssetManager = addonResources.assets
		override fun getClassLoader(): ClassLoader = addonClassLoader
		override fun getApplicationContext(): Context = this
	}

	private data class LoadedBridge(
		val apiVersion: Int,
		val pluginContext: Context,
		val classLoader: PathClassLoader,
		val applyRealtimeMethod: Method?,
		val upscaleBitmapMethod: Method?,
		val getEngineInfoMethod: Method?,
	)

	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
	private val addonsDir = File(context.filesDir, "addons")
	private val addonApkFile = File(addonsDir, ASSET_APK_NAME)
	private val nativeLibDir = File(addonsDir, "upscale_native_libs")
	private val upscaleCacheDir = File(context.cacheDir, "neural_upscale")

	private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
	private val inFlightUpscales = ConcurrentHashMap<Long, Deferred<File?>>()

	private val _status = MutableStateFlow<UpscaleAddonStatus>(UpscaleAddonStatus.NotInstalled)
	val status: StateFlow<UpscaleAddonStatus> = _status.asStateFlow()

	@Volatile
	private var bridge: LoadedBridge? = null

	init {
		refreshState()
	}

	val isEnabled: Boolean
		get() = prefs.getBoolean(KEY_ENABLED, false) && addonApkFile.exists()

	fun isInstalled(): Boolean = addonApkFile.exists()

	fun refreshState() {
		if (!addonApkFile.exists()) {
			synchronized(this) { bridge = null }
			_status.value = UpscaleAddonStatus.NotInstalled
			return
		}
		val enabled = prefs.getBoolean(KEY_ENABLED, true)
		val version = prefs.getString(KEY_VERSION, "1.0.0") ?: "1.0.0"
		val loaded = if (enabled) ensureBridge() != null else false
		_status.value = UpscaleAddonStatus.Installed(
			version = version,
			enabled = enabled,
			loaded = loaded,
		)
	}

	fun setEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_ENABLED, enabled) }
		if (!enabled) {
			synchronized(this) { bridge = null }
		}
		refreshState()
	}

	fun uninstall() {
		synchronized(this) {
			bridge = null
			if (addonApkFile.exists()) {
				addonApkFile.setWritable(true)
				addonApkFile.delete()
			}
			nativeLibDir.deleteRecursively()
			upscaleCacheDir.deleteRecursively()
			prefs.edit {
				putBoolean(KEY_ENABLED, false)
				remove(KEY_VERSION)
			}
		}
		refreshState()
	}

	private fun ensureBridge(): LoadedBridge? {
		bridge?.let { return it }
		if (!addonApkFile.exists()) return null
		return synchronized(this) {
			bridge?.let { return@synchronized it }
			runCatching {
				if (!nativeLibDir.exists() || nativeLibDir.listFiles().isNullOrEmpty()) {
					extractNativeLibs(addonApkFile, nativeLibDir)
				}
				addonApkFile.setReadOnly()

				val classLoader = PathClassLoader(
					addonApkFile.absolutePath,
					nativeLibDir.absolutePath,
					context.classLoader.parent,
				)

				val pm = context.packageManager
				val pkgInfo = pm.getPackageArchiveInfo(addonApkFile.absolutePath, 0)
					?: throw IllegalStateException("Invalid Upscale add-on archive")
				val appInfo = pkgInfo.applicationInfo
					?: throw IllegalStateException("Missing ApplicationInfo in Upscale add-on")
				appInfo.sourceDir = addonApkFile.absolutePath
				appInfo.publicSourceDir = addonApkFile.absolutePath
				val addonRes = pm.getResourcesForApplication(appInfo)

				val pluginCtx = AddonPluginContext(
					hostAppContext = context.applicationContext,
					addonResources = addonRes,
					addonClassLoader = classLoader,
				)

				val cls = classLoader.loadClass(ENTRY_CLASS)
				val ver = (cls.getMethod("getApiVersion").invoke(null) as? Int) ?: 0
				if (ver < 1) throw IllegalStateException("Unsupported Upscale add-on API version: $ver")

				val applyRealtime = runCatching {
					cls.getMethod("applyRealtimeEffect", View::class.java, String::class.java, Boolean::class.javaPrimitiveType)
				}.getOrNull()
				val upscaleBmp = runCatching {
					cls.getMethod("upscaleBitmap", Context::class.java, Bitmap::class.java)
				}.getOrNull()
				val engineInfo = runCatching {
					cls.getMethod("getEngineInfo")
				}.getOrNull()

				val infoStr = runCatching { engineInfo?.invoke(null) as? String }.getOrNull()
				Log.i(TAG, "Loaded Upscale add-on API v$ver (${infoStr ?: "basic"})")

				LoadedBridge(
					apiVersion = ver,
					pluginContext = pluginCtx,
					classLoader = classLoader,
					applyRealtimeMethod = applyRealtime,
					upscaleBitmapMethod = upscaleBmp,
					getEngineInfoMethod = engineInfo,
				).also { bridge = it }
			}.onFailure { err ->
				Log.e(TAG, "Failed to load in-app Upscale add-on", err)
				bridge = null
			}.getOrNull()
		}
	}

	private fun extractNativeLibs(apkFile: File, targetDir: File) {
		targetDir.deleteRecursively()
		targetDir.mkdirs()
		ZipFile(apkFile).use { zip ->
			val availableAbis = zip.entries().asSequence()
				.map { it.name }
				.filter { it.startsWith("lib/") && it.endsWith(".so") }
				.mapNotNull { it.split('/').getOrNull(1) }
				.toSet()

			val chosenAbi = Build.SUPPORTED_ABIS.firstOrNull { it in availableAbis }
				?: availableAbis.firstOrNull()
				?: return

			val prefix = "lib/$chosenAbi/"
			val entries = zip.entries()
			var count = 0
			while (entries.hasMoreElements()) {
				val entry = entries.nextElement()
				if (!entry.isDirectory && entry.name.startsWith(prefix) && entry.name.endsWith(".so")) {
					val libName = entry.name.substringAfterLast('/')
					val outFile = File(targetDir, libName)
					zip.getInputStream(entry).use { input ->
						outFile.outputStream().use { output ->
							input.copyTo(output)
						}
					}
					outFile.setReadable(true, false)
					outFile.setExecutable(true, false)
					count++
				}
			}
			Log.i(TAG, "Extracted $count native libs for ABI=$chosenAbi to ${targetDir.absolutePath}")
		}
	}

	fun applyRealtimeEffect(view: View, mode: ReaderUpsamplingMode, aiEnabled: Boolean) {
		if (!isEnabled) return
		val b = ensureBridge() ?: return
		val method = b.applyRealtimeMethod ?: return
		runCatching {
			method.invoke(null, view, mode.name, aiEnabled)
		}.onFailure { err ->
			Log.w(TAG, "Addon applyRealtimeEffect failed", err)
		}
	}

	fun getEngineInfo(): String? {
		if (!isEnabled) return null
		val b = ensureBridge() ?: return null
		return runCatching { b.getEngineInfoMethod?.invoke(null) as? String }.getOrNull()
	}

	suspend fun upscaleBitmap(source: Bitmap): Bitmap? = withContext(Dispatchers.Default) {
		if (!isEnabled) return@withContext null
		val b = ensureBridge() ?: return@withContext null
		val method = b.upscaleBitmapMethod ?: return@withContext null
		runCatching {
			method.invoke(null, b.pluginContext, source) as? Bitmap
		}.onFailure { err ->
			Log.w(TAG, "Addon neural upscaleBitmap failed", err)
		}.getOrNull()
	}

	/**
	 * Runs on-device 2x neural super-resolution on a reader page image and caches the resulting
	 * lossless/high-quality WebP file on disk for instant reuse on scroll-back.
	 * Skips already-huge images (>1280px wide or >2800px tall) to keep memory bounded.
	 */
	suspend fun upscalePageFile(pageId: Long, sourceUri: Uri): File? {
		if (!isEnabled) return null
		val cached = File(upscaleCacheDir, "page_${pageId}.webp")
		if (cached.exists() && cached.length() > 0L) {
			return cached
		}

		val existing = inFlightUpscales[pageId]
		if (existing != null && existing.isActive) {
			return existing.await()
		}

		val deferred = managerScope.async {
			try {
				runNeuralUpscaleToFile(pageId, sourceUri, cached)
			} finally {
				inFlightUpscales.remove(pageId)
			}
		}
		val prev = inFlightUpscales.putIfAbsent(pageId, deferred)
		if (prev != null && prev.isActive) {
			deferred.cancel()
			return prev.await()
		}
		return deferred.await()
	}

	private suspend fun runNeuralUpscaleToFile(pageId: Long, sourceUri: Uri, outFile: File): File? =
		withContext(Dispatchers.IO) {
			val b = ensureBridge() ?: return@withContext null
			val method = b.upscaleBitmapMethod ?: return@withContext null

			val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
			openStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
			val w = bounds.outWidth
			val h = bounds.outHeight
			if (w <= 0 || h <= 0) return@withContext null
			if (w > MAX_NEURAL_INPUT_WIDTH || h > MAX_NEURAL_INPUT_HEIGHT) {
				Log.d(TAG, "Skipping neural 2x for already-large page $pageId (${w}x${h})")
				return@withContext null
			}

			val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
			val srcBmp = openStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, opts) }
				?: return@withContext null
			val upscaled = try {
				withContext(Dispatchers.Default) {
					runCatching { method.invoke(null, b.pluginContext, srcBmp) as? Bitmap }
						.onFailure { Log.w(TAG, "Neural upscale invocation failed for page $pageId", it) }
						.getOrNull()
				}
			} finally {
				srcBmp.recycle()
			} ?: return@withContext null

			try {
				upscaleCacheDir.mkdirs()
				trimCacheIfNeeded()
				val tmp = File(upscaleCacheDir, "page_${pageId}.webp.tmp")
				tmp.outputStream().use { os ->
					val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
						Bitmap.CompressFormat.WEBP_LOSSY
					} else {
						@Suppress("DEPRECATION")
						Bitmap.CompressFormat.WEBP
					}
					upscaled.compress(fmt, 92, os)
				}
				if (outFile.exists()) outFile.delete()
				if (!tmp.renameTo(outFile)) {
					tmp.copyTo(outFile, overwrite = true)
					tmp.delete()
				}
				Log.i(TAG, "Cached neural 2x page $pageId (${w}x${h} -> ${upscaled.width}x${upscaled.height}, ${outFile.length() / 1024}KB)")
				outFile
			} finally {
				upscaled.recycle()
			}
		}

	private fun openStream(uri: Uri) = if (uri.isFileUri()) {
		uri.toFile().inputStream()
	} else {
		context.contentResolver.openInputStream(uri)
	}

	private fun trimCacheIfNeeded() {
		val files = upscaleCacheDir.listFiles()?.filter { it.isFile && it.name.endsWith(".webp") } ?: return
		if (files.size <= MAX_CACHED_PAGES) return
		files.sortedBy { it.lastModified() }
			.take(files.size - MAX_CACHED_PAGES)
			.forEach { it.delete() }
	}

	/**
	 * Downloads `kuroha-upscale-addon.apk` from xrnix/Kuroha-Addons directly into internal storage
	 * and loads it in-process — no external APK install prompt required.
	 */
	suspend fun downloadAndInstall(): Result<String> = withContext(Dispatchers.IO) {
		runCatching {
			_status.value = UpscaleAddonStatus.Downloading(0.05f)
			val (tagName, apkUrl) = fetchLatestReleaseAsset()
				?: throw IOException("No Upscaling add-on package found in Kuroha-Addons releases")

			addonsDir.mkdirs()
			val tempFile = File(addonsDir, "$ASSET_APK_NAME.tmp")
			if (tempFile.exists()) tempFile.delete()

			val req = Request.Builder().url(apkUrl).build()
			httpClient.newCall(req).execute().use { resp ->
				if (!resp.isSuccessful) throw IOException("Download failed: HTTP ${resp.code}")
				val body = resp.body ?: throw IOException("Empty response")
				val total = body.contentLength()
				var read = 0L
				body.byteStream().use { input ->
					tempFile.outputStream().use { output ->
						val buf = ByteArray(16 * 1024)
						while (true) {
							val n = input.read(buf)
							if (n <= 0) break
							output.write(buf, 0, n)
							read += n
							if (total > 0) {
								_status.value = UpscaleAddonStatus.Downloading(0.1f + (read.toFloat() / total) * 0.78f)
							}
						}
					}
				}
			}

			_status.value = UpscaleAddonStatus.Downloading(0.92f)
			synchronized(this@UpscaleAddonManager) {
				bridge = null
				nativeLibDir.deleteRecursively()
				if (addonApkFile.exists()) {
					addonApkFile.setWritable(true)
					addonApkFile.delete()
				}
				if (!tempFile.renameTo(addonApkFile)) {
					tempFile.copyTo(addonApkFile, overwrite = true)
					tempFile.delete()
				}
				extractNativeLibs(addonApkFile, nativeLibDir)
				addonApkFile.setReadOnly()
				prefs.edit {
					putBoolean(KEY_ENABLED, true)
					putString(KEY_VERSION, tagName)
				}
				if (ensureBridge() == null) {
					throw IllegalStateException("Failed to initialize Upscaling add-on")
				}
			}
			refreshState()
			tagName
		}.onFailure { err ->
			Log.e(TAG, "Upscale add-on install failed", err)
			_status.value = UpscaleAddonStatus.Error(err.message ?: "Download failed")
		}
	}

	private fun fetchLatestReleaseAsset(): Pair<String, String>? {
		val req = Request.Builder()
			.url(GITHUB_RELEASES_API)
			.header("Accept", "application/vnd.github+json")
			.build()
		httpClient.newCall(req).execute().use { resp ->
			if (!resp.isSuccessful) return null
			val json = JSONObject(resp.body?.string().orEmpty())
			val tagName = json.optString("tag_name", "1.0.0").ifBlank { "1.0.0" }
			val assets = json.optJSONArray("assets") ?: return null
			for (i in 0 until assets.length()) {
				val a = assets.getJSONObject(i)
				val name = a.optString("name")
				if (name.equals(ASSET_APK_NAME, ignoreCase = true) ||
					(name.contains("upscale-addon", ignoreCase = true) && name.endsWith(".apk"))
				) {
					val url = a.optString("browser_download_url")
					if (url.isNotBlank()) return tagName to url
				}
			}
		}
		return null
	}

	companion object {
		private const val TAG = "UpscaleAddonManager"
		private const val PREFS_NAME = "kuroha_upscale_addon"
		private const val KEY_ENABLED = "enabled"
		private const val KEY_VERSION = "version"
		private const val MAX_NEURAL_INPUT_WIDTH = 1280
		private const val MAX_NEURAL_INPUT_HEIGHT = 2800
		private const val MAX_CACHED_PAGES = 24
		const val ENTRY_CLASS = "kuroha.xrnix.upscale.UpscaleAddonEntry"
		const val ASSET_APK_NAME = "kuroha-upscale-addon.apk"
		const val GITHUB_RELEASES_API = "https://api.github.com/repos/xrnix/Kuroha-Addons/releases/latest"

		fun from(context: Context): UpscaleAddonManager {
			return EntryPointAccessors.fromApplication(
				context.applicationContext,
				Accessor::class.java,
			).upscaleAddonManager()
		}
	}
}
