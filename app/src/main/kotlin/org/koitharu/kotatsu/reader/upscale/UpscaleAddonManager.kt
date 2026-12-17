package org.koitharu.kotatsu.reader.upscale

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.edit
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.koitharu.kotatsu.BuildConfig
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
 * Manages the optional Kuroha Upscaling & Resampling companion APK (`kuroha.xrnix.upscale`),
 * fetched from the unified Kuroha-Addons repository. Gates all AI Upscaling (Anime4K GPU),
 * Upsampling, Downsampling, Linear-light downsampling, and Stretch Small Images features.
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
	private val _status = MutableStateFlow<UpscaleAddonStatus>(UpscaleAddonStatus.NotInstalled)
	val status: StateFlow<UpscaleAddonStatus> = _status.asStateFlow()

	init {
		refreshState()
	}

	val isEnabled: Boolean
		get() = prefs.getBoolean(KEY_ENABLED, true) && isPackageInstalled()

	fun isPackageInstalled(): Boolean = runCatching {
		context.packageManager.getPackageInfo(ADDON_PACKAGE, 0)
		true
	}.getOrDefault(false)

	fun refreshState() {
		val pkgInfo = runCatching {
			context.packageManager.getPackageInfo(ADDON_PACKAGE, 0)
		}.getOrNull()
		if (pkgInfo == null) {
			_status.value = UpscaleAddonStatus.NotInstalled
			return
		}
		val enabled = prefs.getBoolean(KEY_ENABLED, true)
		val loaded = if (enabled) verifyBridge() else false
		_status.value = UpscaleAddonStatus.Installed(
			version = pkgInfo.versionName ?: "1.0.0",
			enabled = enabled,
			loaded = loaded,
		)
	}

	fun setEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_ENABLED, enabled) }
		refreshState()
	}

	private fun verifyBridge(): Boolean = runCatching {
		val addonCtx = context.createPackageContext(
			ADDON_PACKAGE,
			Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY,
		)
		val cls = addonCtx.classLoader.loadClass(ENTRY_CLASS)
		val method = cls.getMethod("getApiVersion")
		val ver = method.invoke(null) as? Int ?: 0
		ver >= 1
	}.onFailure { err ->
		Log.e(TAG, "Failed to verify Upscale Add-on bridge", err)
	}.getOrDefault(false)

	suspend fun downloadAndPromptInstall(activityContext: Context): Result<Unit> = withContext(Dispatchers.IO) {
		runCatching {
			_status.value = UpscaleAddonStatus.Downloading(0.05f)
			val apkUrl = fetchLatestAddonApkUrl()
				?: throw IOException("No Upscaling Add-on APK found in Kuroha-Addons release")

			val outDir = File(context.cacheDir, "addon_downloads").apply { mkdirs() }
			val apkFile = File(outDir, ASSET_APK_NAME)
			if (apkFile.exists()) apkFile.delete()

			val req = Request.Builder().url(apkUrl).build()
			httpClient.newCall(req).execute().use { resp ->
				if (!resp.isSuccessful) throw IOException("Download failed: HTTP ${resp.code}")
				val body = resp.body ?: throw IOException("Empty response")
				val total = body.contentLength()
				var read = 0L
				body.byteStream().use { input ->
					apkFile.outputStream().use { output ->
						val buf = ByteArray(16 * 1024)
						while (true) {
							val n = input.read(buf)
							if (n <= 0) break
							output.write(buf, 0, n)
							read += n
							if (total > 0) {
								_status.value = UpscaleAddonStatus.Downloading(0.1f + (read.toFloat() / total) * 0.85f)
							}
						}
					}
				}
			}

			val contentUri = FileProvider.getUriForFile(
				context,
				"${BuildConfig.APPLICATION_ID}.files",
				apkFile,
			)
			val intent = Intent(Intent.ACTION_VIEW).apply {
				setDataAndType(contentUri, "application/vnd.android.package-archive")
				addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
			}
			withContext(Dispatchers.Main) {
				activityContext.startActivity(intent)
			}
			refreshState()
		}.onFailure { err ->
			Log.e(TAG, "Upscale add-on download failed", err)
			_status.value = UpscaleAddonStatus.Error(err.message ?: "Download failed")
		}
	}

	fun promptUninstall(activityContext: Context) {
		val intent = Intent(Intent.ACTION_DELETE).apply {
			data = Uri.parse("package:$ADDON_PACKAGE")
			addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
		}
		runCatching { activityContext.startActivity(intent) }
	}

	private fun fetchLatestAddonApkUrl(): String? {
		val req = Request.Builder()
			.url(GITHUB_RELEASES_API)
			.header("Accept", "application/vnd.github+json")
			.build()
		httpClient.newCall(req).execute().use { resp ->
			if (!resp.isSuccessful) return null
			val json = JSONObject(resp.body?.string().orEmpty())
			val assets = json.optJSONArray("assets") ?: return null
			for (i in 0 until assets.length()) {
				val a = assets.getJSONObject(i)
				val name = a.optString("name")
				if (name.equals(ASSET_APK_NAME, ignoreCase = true) ||
					(name.contains("upscale-addon", ignoreCase = true) && name.endsWith(".apk"))
				) {
					return a.optString("browser_download_url").takeIf { it.isNotBlank() }
				}
			}
		}
		return null
	}

	companion object {
		private const val TAG = "UpscaleAddonManager"
		private const val PREFS_NAME = "kuroha_upscale_addon"
		private const val KEY_ENABLED = "enabled"
		const val ADDON_PACKAGE = "kuroha.xrnix.upscale"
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
