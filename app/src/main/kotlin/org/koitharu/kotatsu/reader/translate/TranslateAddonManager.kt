package org.koitharu.kotatsu.reader.translate

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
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
import org.json.JSONArray
import org.json.JSONObject
import org.koitharu.kotatsu.BuildConfig
import org.koitharu.kotatsu.core.network.MangaHttpClient
import java.io.File
import java.io.IOException
import java.lang.reflect.Method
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
 * Manages the optional Kuroha Translate & Upscale companion APK (`kuroha.xrnix.translate`),
 * keeping the base Kuroha APK under 30 MB while delivering full on-device multi-script OCR
 * (Japanese, Korean, Chinese, Latin) and offline translation on both GMS and de-Googled devices.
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
	private val _status = MutableStateFlow<TranslateAddonStatus>(TranslateAddonStatus.NotInstalled)
	val status: StateFlow<TranslateAddonStatus> = _status.asStateFlow()

	private class LoadedBridge(
		val addonContext: Context,
		val recognizeMethod: Method,
		val translateMethod: Method,
	)

	@Volatile
	private var bridge: LoadedBridge? = null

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
			bridge = null
			_status.value = TranslateAddonStatus.NotInstalled
			return
		}
		val enabled = prefs.getBoolean(KEY_ENABLED, true)
		val loaded = if (enabled) ensureBridge() != null else false
		_status.value = TranslateAddonStatus.Installed(
			version = pkgInfo.versionName ?: "1.0.0",
			enabled = enabled,
			loaded = loaded,
		)
	}

	fun setEnabled(enabled: Boolean) {
		prefs.edit { putBoolean(KEY_ENABLED, enabled) }
		if (!enabled) {
			bridge = null
		}
		refreshState()
	}

	private fun ensureBridge(): LoadedBridge? {
		bridge?.let { return it }
		if (!isPackageInstalled()) return null
		return synchronized(this) {
			bridge?.let { return@synchronized it }
			runCatching {
				val addonCtx = context.createPackageContext(
					ADDON_PACKAGE,
					Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY,
				)
				val cls = addonCtx.classLoader.loadClass(ENTRY_CLASS)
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
				LoadedBridge(addonCtx, recognize, translate).also { bridge = it }
			}.onFailure { err ->
				Log.e(TAG, "Failed to bind Translate Add-on bridge", err)
			}.getOrNull()
		}
	}

	suspend fun recognizeLines(bitmap: Bitmap, script: String): List<AddonOcrLine>? =
		withContext(Dispatchers.Default) {
			val b = ensureBridge() ?: return@withContext null
			val raw = runCatching {
				b.recognizeMethod.invoke(null, context.applicationContext, b.addonContext, bitmap, script) as? String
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
			b.translateMethod.invoke(null, context.applicationContext, b.addonContext, input.toString(), srcLangCode, dstLangCode) as? String
		}.onFailure { err ->
			Log.w(TAG, "Addon offline translate failed ($srcLangCode->$dstLangCode)", err)
		}.getOrNull() ?: return@withContext null

		val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return@withContext null
		List(texts.size) { i ->
			arr.optString(i, texts[i]).ifBlank { texts[i] }
		}
	}

	/**
	 * Downloads `kuroha-translate-addon.apk` from GitHub Releases and launches Android's
	 * package installer so the user can install it in one tap.
	 */
	suspend fun downloadAndPromptInstall(activityContext: Context): Result<Unit> = withContext(Dispatchers.IO) {
		runCatching {
			_status.value = TranslateAddonStatus.Downloading(0.05f)
			val apkUrl = fetchLatestAddonApkUrl()
				?: throw IOException("No Translate Add-on APK found in latest GitHub release")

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
								_status.value = TranslateAddonStatus.Downloading(0.1f + (read.toFloat() / total) * 0.85f)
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
			Log.e(TAG, "Translate add-on download failed", err)
			_status.value = TranslateAddonStatus.Error(err.message ?: "Download failed")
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
					(name.contains("translate-addon", ignoreCase = true) && name.endsWith(".apk"))
				) {
					return a.optString("browser_download_url").takeIf { it.isNotBlank() }
				}
			}
		}
		return null
	}

	companion object {
		private const val TAG = "TranslateAddonManager"
		private const val PREFS_NAME = "kuroha_translate_addon"
		private const val KEY_ENABLED = "enabled"
		const val ADDON_PACKAGE = "kuroha.xrnix.translate"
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
