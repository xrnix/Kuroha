package org.koitharu.kotatsu.reader.translate

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Resources
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dalvik.system.PathClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.core.network.MangaHttpClient
import java.io.File
import java.io.IOException
import java.lang.reflect.Method
import java.util.zip.ZipFile
import javax.inject.Inject
import javax.inject.Singleton

sealed interface TranslateAddonStatus {
	data object NotInstalled : TranslateAddonStatus
	data class Downloading(val progress: Float) : TranslateAddonStatus
	data class Installed(
		val version: String,
		val enabled: Boolean,
		val loaded: Boolean,
	) : TranslateAddonStatus
	data class Error(val message: String) : TranslateAddonStatus
}

data class AddonOcrLine(
	val left: Int,
	val top: Int,
	val right: Int,
	val bottom: Int,
	val text: String,
)

/**
 * In-app dynamic Context that wraps the host application Context for writable storage,
 * package identity, and manifest service discovery, while serving bundled ML Kit OCR
 * models from the downloaded add-on APK's AssetManager and classes from its PathClassLoader.
 */
private class AddonPluginContext(
	hostAppContext: Context,
	private val addonResources: Resources,
	private val addonClassLoader: ClassLoader,
) : ContextWrapper(hostAppContext) {

	override fun getApplicationContext(): Context = this

	override fun getResources(): Resources = addonResources

	override fun getAssets(): AssetManager = addonResources.assets

	override fun getClassLoader(): ClassLoader = addonClassLoader
}

/**
 * Manages the optional Kuroha Translate & OCR add-on loaded dynamically in-process
 * via PathClassLoader (no external APK installation). Fetched from xrnix/Kuroha-Addons.
 */
@Singleton
class TranslateAddonManager @Inject constructor(
	@ApplicationContext private val context: Context,
	@MangaHttpClient private val httpClient: OkHttpClient,
) {

	@EntryPoint
	@InstallIn(SingletonComponent::class)
	interface Accessor {
		fun translateAddonManager(): TranslateAddonManager
	}

	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
	private val addonsDir = File(context.filesDir, "addons")
	private val addonApkFile = File(addonsDir, ASSET_APK_NAME)
	private val nativeLibDir = File(addonsDir, "translate_libs")

	private val _status = MutableStateFlow<TranslateAddonStatus>(TranslateAddonStatus.NotInstalled)
	val status: StateFlow<TranslateAddonStatus> = _status.asStateFlow()

	private class LoadedBridge(
		val pluginContext: Context,
		val classLoader: PathClassLoader,
		val recognizeMethod: Method,
		val translateMethod: Method,
	)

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
			_status.value = TranslateAddonStatus.NotInstalled
			return
		}
		val enabled = prefs.getBoolean(KEY_ENABLED, true)
		val version = prefs.getString(KEY_VERSION, "1.0.0") ?: "1.0.0"
		val loaded = if (enabled) ensureBridge() != null else false
		_status.value = TranslateAddonStatus.Installed(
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
				// Ensure native libraries are extracted for this device's ABI
				if (!nativeLibDir.exists() || nativeLibDir.listFiles().isNullOrEmpty()) {
					extractNativeLibs(addonApkFile, nativeLibDir)
				}
				// Android 14+ (API 34) requires dynamically loaded DEX/APK files to be read-only
				addonApkFile.setReadOnly()

				// Use BootClassLoader (context.classLoader.parent) so the add-on's R8-obfuscated
				// GMS/ML Kit classes never collide with the host app's own GMS classes.
				// Only Android framework / JDK types (Context, Bitmap, String) cross the boundary.
				val classLoader = PathClassLoader(
					addonApkFile.absolutePath,
					nativeLibDir.absolutePath,
					context.classLoader.parent,
				)

				val pm = context.packageManager
				val pkgInfo = pm.getPackageArchiveInfo(addonApkFile.absolutePath, 0)
					?: throw IllegalStateException("Invalid Translate add-on archive")
				val appInfo = pkgInfo.applicationInfo
					?: throw IllegalStateException("Missing ApplicationInfo in Translate add-on")
				appInfo.sourceDir = addonApkFile.absolutePath
				appInfo.publicSourceDir = addonApkFile.absolutePath
				val addonRes = pm.getResourcesForApplication(appInfo)

				val pluginCtx = AddonPluginContext(
					hostAppContext = context.applicationContext,
					addonResources = addonRes,
					addonClassLoader = classLoader,
				)

				val cls = classLoader.loadClass(ENTRY_CLASS)
				val recognize = cls.getMethod(
					"recognizeLinesJson",
					Context::class.java,
					Context::class.java,
					Bitmap::class.java,
					String::class.java,
				)
				val translate = cls.getMethod(
					"translateOfflineJson",
					Context::class.java,
					Context::class.java,
					String::class.java,
					String::class.java,
					String::class.java,
				)
				LoadedBridge(pluginCtx, classLoader, recognize, translate).also { bridge = it }
			}.onFailure { err ->
				Log.e(TAG, "Failed to load in-app Translate add-on", err)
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
				}
			}
			Log.i(TAG, "Extracted native libs for ABI=$chosenAbi to ${targetDir.absolutePath}")
		}
	}

	suspend fun recognizeLines(bitmap: Bitmap, script: String): List<AddonOcrLine>? =
		withContext(Dispatchers.Default) {
			val b = ensureBridge() ?: return@withContext null
			val raw = runCatching {
				b.recognizeMethod.invoke(null, context.applicationContext, b.pluginContext, bitmap, script) as? String
			}.onFailure { err ->
				Log.w(TAG, "Addon OCR failed for script=$script", err)
			}.getOrNull() ?: return@withContext null

			val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@withContext emptyList()
			val out = ArrayList<AddonOcrLine>(arr.length())
			for (i in 0 until arr.length()) {
				val obj = arr.optJSONObject(i) ?: continue
				val text = obj.optString("text", "").trim()
				if (text.isEmpty()) continue
				out.add(
					AddonOcrLine(
						left = obj.optInt("l"),
						top = obj.optInt("t"),
						right = obj.optInt("r"),
						bottom = obj.optInt("b"),
						text = text,
					),
				)
			}
			out
		}

	suspend fun translateOffline(
		texts: List<String>,
		srcLangCode: String,
		dstLangCode: String,
	): List<String>? = withContext(Dispatchers.IO) {
		val b = ensureBridge() ?: return@withContext null
		val input = JSONArray()
		texts.forEach { input.put(it) }
		val raw = runCatching {
			b.translateMethod.invoke(null, context.applicationContext, b.pluginContext, input.toString(), srcLangCode, dstLangCode) as? String
		}.onFailure { err ->
			Log.w(TAG, "Addon offline translate failed ($srcLangCode->$dstLangCode)", err)
		}.getOrNull() ?: return@withContext null

		val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@withContext null
		List(texts.size) { i ->
			arr.optString(i, texts[i]).ifBlank { texts[i] }
		}
	}

	/**
	 * Downloads `kuroha-translate-addon.apk` from xrnix/Kuroha-Addons directly into internal storage
	 * and loads it in-process — no external APK install prompt required.
	 */
	suspend fun downloadAndInstall(): Result<String> = withContext(Dispatchers.IO) {
		runCatching {
			_status.value = TranslateAddonStatus.Downloading(0.05f)
			val (tagName, apkUrl) = fetchLatestReleaseAsset()
				?: throw IOException("No Translate add-on package found in Kuroha-Addons releases")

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
								_status.value = TranslateAddonStatus.Downloading(0.1f + (read.toFloat() / total) * 0.78f)
							}
						}
					}
				}
			}

			_status.value = TranslateAddonStatus.Downloading(0.92f)
			synchronized(this@TranslateAddonManager) {
				bridge = null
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
				ensureBridge() ?: throw IllegalStateException("Failed to initialize Translate add-on")
			}
			refreshState()
			tagName
		}.onFailure { err ->
			Log.e(TAG, "Translate add-on install failed", err)
			_status.value = TranslateAddonStatus.Error(err.message ?: "Download failed")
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
					(name.contains("translate-addon", ignoreCase = true) && name.endsWith(".apk"))
				) {
					val url = a.optString("browser_download_url")
					if (url.isNotBlank()) return tagName to url
				}
			}
		}
		return null
	}

	companion object {
		private const val TAG = "TranslateAddonManager"
		private const val PREFS_NAME = "kuroha_translate_addon"
		private const val KEY_ENABLED = "enabled"
		private const val KEY_VERSION = "version"
		const val ENTRY_CLASS = "kuroha.xrnix.translate.TranslateAddonEntry"
		const val ASSET_APK_NAME = "kuroha-translate-addon.apk"
		const val GITHUB_RELEASES_API = "https://api.github.com/repos/xrnix/Kuroha-Addons/releases/latest"

		fun from(context: Context): TranslateAddonManager {
			return EntryPointAccessors.fromApplication(
				context.applicationContext,
				Accessor::class.java,
			).translateAddonManager()
		}
	}
}
