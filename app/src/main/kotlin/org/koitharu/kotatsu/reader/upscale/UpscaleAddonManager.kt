package org.koitharu.kotatsu.reader.upscale

import android.content.Context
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
import org.json.JSONObject
import org.koitharu.kotatsu.core.network.MangaHttpClient
import java.io.File
import java.io.IOException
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

	private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
	private val addonsDir = File(context.filesDir, "addons")
	private val addonApkFile = File(addonsDir, ASSET_APK_NAME)

	private val _status = MutableStateFlow<UpscaleAddonStatus>(UpscaleAddonStatus.NotInstalled)
	val status: StateFlow<UpscaleAddonStatus> = _status.asStateFlow()

	@Volatile
	private var activeClassLoader: PathClassLoader? = null

	init {
		refreshState()
	}

	val isEnabled: Boolean
		get() = prefs.getBoolean(KEY_ENABLED, false) && addonApkFile.exists()

	fun isInstalled(): Boolean = addonApkFile.exists()

	fun refreshState() {
		if (!addonApkFile.exists()) {
			synchronized(this) { activeClassLoader = null }
			_status.value = UpscaleAddonStatus.NotInstalled
			return
		}
		val enabled = prefs.getBoolean(KEY_ENABLED, true)
		val version = prefs.getString(KEY_VERSION, "1.0.0") ?: "1.0.0"
		val loaded = if (enabled) verifyBridge() else false
		_status.value = UpscaleAddonStatus.Installed(
			version = version,
			enabled = enabled,
			loaded = loaded,
		)
	}

	fun setEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_ENABLED, enabled) }
		if (!enabled) {
			synchronized(this) { activeClassLoader = null }
		}
		refreshState()
	}

	fun uninstall() {
		synchronized(this) {
			activeClassLoader = null
			if (addonApkFile.exists()) {
				addonApkFile.setWritable(true)
				addonApkFile.delete()
			}
			prefs.edit {
				putBoolean(KEY_ENABLED, false)
				remove(KEY_VERSION)
			}
		}
		refreshState()
	}

	private fun verifyBridge(): Boolean = synchronized(this) {
		if (!addonApkFile.exists()) return@synchronized false
		runCatching {
			addonApkFile.setReadOnly()
			val cl = activeClassLoader ?: PathClassLoader(
				addonApkFile.absolutePath,
				context.classLoader.parent,
			).also { activeClassLoader = it }
			val cls = cl.loadClass(ENTRY_CLASS)
			val method = cls.getMethod("getApiVersion")
			val ver = method.invoke(null) as? Int ?: 0
			ver >= 1
		}.onFailure { err ->
			Log.e(TAG, "Failed to load in-app Upscale add-on", err)
			activeClassLoader = null
		}.getOrDefault(false)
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
				activeClassLoader = null
				if (addonApkFile.exists()) {
					addonApkFile.setWritable(true)
					addonApkFile.delete()
				}
				if (!tempFile.renameTo(addonApkFile)) {
					tempFile.copyTo(addonApkFile, overwrite = true)
					tempFile.delete()
				}
				addonApkFile.setReadOnly()
				prefs.edit {
					putBoolean(KEY_ENABLED, true)
					putString(KEY_VERSION, tagName)
				}
				if (!verifyBridge()) {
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
