package org.koitharu.kotatsu.sync.ui

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.network.BaseHttpClient
import org.koitharu.kotatsu.core.prefs.AppSettings
import org.koitharu.kotatsu.core.ui.BaseViewModel
import org.koitharu.kotatsu.core.util.ext.MutableEventFlow
import org.koitharu.kotatsu.core.util.ext.call
import org.koitharu.kotatsu.extensions.install.ShizukuExtensionInstaller
import org.koitharu.kotatsu.mihon.MihonExtensionLoader
import org.koitharu.kotatsu.mihon.MihonExtensionManager
import org.koitharu.kotatsu.parsers.util.await
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionInstallMode
import org.koitharu.kotatsu.settings.sources.catalog.ExtensionStoreManager
import org.koitharu.kotatsu.settings.sources.catalog.ExternalExtensionRepoRepository
import org.koitharu.kotatsu.sync.data.SyncSettings
import org.koitharu.kotatsu.sync.data.model.RInstalledExtension
import org.koitharu.kotatsu.sync.data.model.SyncContent
import org.koitharu.kotatsu.sync.domain.GoogleDriveSyncRepository
import org.koitharu.kotatsu.sync.domain.SyncResult
import org.koitharu.kotatsu.sync.domain.SyncYomiRepository
import org.koitharu.kotatsu.sync.domain.SyncedDevice
import org.koitharu.kotatsu.sync.work.SyncTrigger
import org.koitharu.kotatsu.sync.work.SyncWorker
import java.io.File
import javax.inject.Inject

data class SyncUiState(
	val isSignedIn: Boolean = false,
	val accountEmail: String? = null,
	val accountName: String? = null,
	val accountPhotoUrl: String? = null,
	val isEmailHidden: Boolean = false,
	val intervalMinutes: Int = 0,
	val isWifiOnly: Boolean = false,
	val isDeviceLocalLayout: Boolean = false,
	val enabledContent: Set<String> = SyncContent.DEFAULT,
	val lastSyncTimestamp: Long = 0L,
	val lastError: String? = null,
	val isLegacyDeviceActive: Boolean = false,
	val connectedDevices: List<SyncedDevice> = emptyList(),
	val isLoadingDevices: Boolean = false,
	val missingExtensions: List<RInstalledExtension> = emptyList(),
	val installingPackages: Set<String> = emptySet(),
	val isInstallingAll: Boolean = false,
	val isSandboxedExtensions: Boolean = false,
	val isSyncYomiConfigured: Boolean = false,
	val syncYomiServerUrl: String = "",
	val syncYomiApiKey: String = "",
	val syncYomiLastSync: Long = 0L,
	val syncYomiLastError: String? = null,
)

sealed interface SyncEvent {
	data class LaunchSignIn(val consent: PendingIntent) : SyncEvent
	data class Message(val resId: Int) : SyncEvent
	data class TextMessage(val text: String) : SyncEvent
	data class Error(val message: String?) : SyncEvent
	data object OpenSourcesCatalog : SyncEvent
}

@HiltViewModel
class SyncSettingsViewModel @Inject constructor(
	@ApplicationContext private val context: Context,
	private val appSettings: AppSettings,
	private val syncSettings: SyncSettings,
	private val repository: GoogleDriveSyncRepository,
	private val syncYomiRepository: SyncYomiRepository,
	private val scheduler: SyncWorker.Scheduler,
	private val syncTrigger: SyncTrigger,
	private val extensionLoader: MihonExtensionLoader,
	private val extensionManager: MihonExtensionManager,
	private val storeManager: ExtensionStoreManager,
	private val repoRepository: ExternalExtensionRepoRepository,
	private val shizukuInstaller: ShizukuExtensionInstaller,
	@BaseHttpClient private val httpClient: OkHttpClient,
) : BaseViewModel() {

	val uiState = MutableStateFlow(readState())

	val isSyncing = combine(repository.isSyncing, syncYomiRepository.isSyncing) { drive, yomi -> drive || yomi }
	val events = MutableEventFlow<SyncEvent>()

	init {
		// Refresh the displayed "last synced" / error info whenever a background sync finishes.
		viewModelScope.launch {
			isSyncing.drop(1).collect { running ->
				if (!running) refresh()
			}
		}
		refreshMissingExtensions()
	}

	fun signIn() {
		launchLoadingJob(Dispatchers.Default) {
			val consent = runCatchingCancellable { repository.beginSignIn() }.getOrElse { e ->
				events.call(SyncEvent.Error(e.message ?: e.javaClass.simpleName))
				return@launchLoadingJob
			}
			if (consent != null) events.call(SyncEvent.LaunchSignIn(consent)) else onSignedIn()
		}
	}

	fun onSignInResult(data: Intent?) {
		launchLoadingJob(Dispatchers.Default) {
			runCatchingCancellable { repository.finishSignIn(data) }.onFailure { e ->
				events.call(SyncEvent.Error(e.message ?: e.javaClass.simpleName))
				return@launchLoadingJob
			}
			onSignedIn()
		}
	}

	private suspend fun onSignedIn() {
		refresh()
		scheduler.schedule()
		launchJob(Dispatchers.Default) { runSync() } // pull existing data right away, surfacing any error
	}

	/** Runs a sync in the foreground and reports the outcome to the user. */
	private suspend fun runSync(forceFullMerge: Boolean = false) {
		when (val result = repository.sync(force = true, forceFullMerge = forceFullMerge)) {
			is SyncResult.Success -> events.call(SyncEvent.Message(R.string.sync_completed))
			is SyncResult.SignInRequired -> if (syncSettings.isSignedIn) reauthorize(forceFullMerge)
			is SyncResult.Error -> events.call(SyncEvent.Error(result.message))
		}
		refresh()
	}

	private suspend fun reauthorize(forceFullMerge: Boolean = false) {
		val consent = runCatchingCancellable { repository.beginSignIn() }.getOrElse { e ->
			events.call(SyncEvent.Error(e.message ?: e.javaClass.simpleName))
			return
		}
		if (consent != null) {
			events.call(SyncEvent.LaunchSignIn(consent))
			return
		}
		refresh()
		when (val retry = repository.sync(force = true, forceFullMerge = forceFullMerge)) {
			is SyncResult.Success -> events.call(SyncEvent.Message(R.string.sync_completed))
			is SyncResult.SignInRequired -> events.call(SyncEvent.Error(syncSettings.lastSyncError))
			is SyncResult.Error -> events.call(SyncEvent.Error(retry.message))
		}
	}

	fun signOut() {
		launchLoadingJob(Dispatchers.Default) {
			withContext(NonCancellable) {
				repository.signOut()
				scheduler.unschedule()
			}
			refresh()
		}
	}

	fun syncNow() {
		if (!syncSettings.isSignedIn) return
		launchJob(Dispatchers.Default) { runSync(forceFullMerge = true) }
	}

	fun setInterval(minutes: Int) {
		syncSettings.intervalMinutes = minutes
		syncTrigger.notifyIntervalChanged()
		launchJob(Dispatchers.Default) { scheduler.schedule() }
		refresh()
	}

	fun setWifiOnly(value: Boolean) {
		syncSettings.isWifiOnly = value
		launchJob(Dispatchers.Default) { scheduler.schedule() }
		refresh()
	}

	fun setDeviceLocalLayout(value: Boolean) {
		syncSettings.isDeviceLocalLayout = value
		refresh()
	}

	fun setEmailHidden(value: Boolean) {
		syncSettings.isEmailHidden = value
		refresh()
	}

	fun setEnabledContent(content: Set<String>) {
		syncSettings.enabledContent = content
		refresh()
	}

	fun loadConnectedDevices() {
		if (!syncSettings.isSignedIn) return
		uiState.update { it.copy(isLoadingDevices = true) }
		launchJob(Dispatchers.IO) {
			val devices = runCatchingCancellable { repository.listConnectedDevices() }
				.onFailure { e -> events.call(SyncEvent.Error(e.message ?: e.javaClass.simpleName)) }
				.getOrDefault(emptyList())
			uiState.update { it.copy(connectedDevices = devices, isLoadingDevices = false) }
		}
	}

	fun removeRemoteDevice(fileId: String) {
		launchJob(Dispatchers.IO) {
			when (val result = repository.removeRemoteDevice(fileId)) {
				is SyncResult.Success -> {
					events.call(SyncEvent.Message(R.string.sync_device_removed))
					loadConnectedDevices()
				}
				is SyncResult.SignInRequired -> if (syncSettings.isSignedIn) reauthorize()
				is SyncResult.Error -> events.call(SyncEvent.Error(result.message))
			}
		}
	}

	fun installMissingExtension(ext: RInstalledExtension) {
		if (!appSettings.isPrivateInstallEnabled && !appSettings.isShizukuInstallerEnabled) {
			events.call(SyncEvent.Message(R.string.sync_open_catalog_for_system))
			events.call(SyncEvent.OpenSourcesCatalog)
			return
		}
		if (ext.pkgName in uiState.value.installingPackages) return
		uiState.update { it.copy(installingPackages = it.installingPackages + ext.pkgName) }
		launchJob(Dispatchers.IO) {
			try {
				val ok = installSingleExtension(ext)
				if (ok) {
					extensionManager.loadExtensions()
					events.call(SyncEvent.TextMessage(context.getString(R.string.sync_extensions_installed, 1)))
				} else {
					val label = ext.name.ifBlank { ext.pkgName }
					events.call(SyncEvent.TextMessage(context.getString(R.string.sync_extensions_install_failed, label)))
				}
			} finally {
				uiState.update { it.copy(installingPackages = it.installingPackages - ext.pkgName) }
				refreshMissingExtensions()
			}
		}
	}

	fun installAllMissingExtensions() {
		if (!appSettings.isPrivateInstallEnabled && !appSettings.isShizukuInstallerEnabled) {
			events.call(SyncEvent.Message(R.string.sync_open_catalog_for_system))
			events.call(SyncEvent.OpenSourcesCatalog)
			return
		}
		val targets = uiState.value.missingExtensions
		if (targets.isEmpty() || uiState.value.isInstallingAll) return
		uiState.update {
			it.copy(
				isInstallingAll = true,
				installingPackages = it.installingPackages + targets.map { e -> e.pkgName },
			)
		}
		launchJob(Dispatchers.IO) {
			var installedCount = 0
			try {
				for (ext in targets) {
					val ok = runCatchingCancellable { installSingleExtension(ext) }.getOrDefault(false)
					if (ok) installedCount++
					uiState.update { it.copy(installingPackages = it.installingPackages - ext.pkgName) }
				}
				if (installedCount > 0) {
					extensionManager.loadExtensions()
					events.call(
						SyncEvent.TextMessage(
							context.getString(R.string.sync_extensions_installed, installedCount),
						),
					)
				} else {
					events.call(SyncEvent.Error(context.getString(R.string.sync_extensions_install_failed, targets.first().name.ifBlank { targets.first().pkgName })))
				}
			} finally {
				uiState.update { it.copy(isInstallingAll = false, installingPackages = emptySet()) }
				refreshMissingExtensions()
			}
		}
	}

	private suspend fun installSingleExtension(ext: RInstalledExtension): Boolean {
		val repoUrl = ext.repoUrl?.trim().orEmpty()
		if (repoUrl.isNotEmpty() && storeManager.states.value.none { it.store.indexUrl == repoUrl }) {
			runCatchingCancellable { storeManager.validateAndAdd(repoUrl) }
		}
		storeManager.initialize()
		val states = storeManager.states.value
		val match = states.firstNotNullOfOrNull { state ->
			val entry = state.catalog.firstOrNull { it.packageName == ext.pkgName }
			if (entry != null) state.store to entry else null
		} ?: return false

		val (store, entry) = match
		val apkUrl = repoRepository.resolveApkUrl(store.indexUrl, entry.apkName)
		val tempFile = File(context.cacheDir, "sync_ext_${ext.pkgName.hashCode()}_${System.currentTimeMillis()}.apk")
		return try {
			val request = Request.Builder().url(apkUrl).build()
			httpClient.newCall(request).await().use { response ->
				if (!response.isSuccessful) return false
				val body = response.body ?: return false
				tempFile.outputStream().use { out -> body.byteStream().copyTo(out) }
			}
			val isPrivate = appSettings.isPrivateInstallEnabled
			val installed = if (isPrivate) {
				MihonExtensionLoader.installPrivateExtensionFile(
					context = context,
					file = tempFile,
					replaceExistingProvider = false,
					expectedPackageName = ext.pkgName,
				)
			} else if (appSettings.isShizukuInstallerEnabled) {
				shizukuInstaller.install(tempFile, ext.pkgName) is ShizukuExtensionInstaller.InstallResult.Success
			} else {
				false
			}
			if (installed) {
				val mode = if (isPrivate) ExtensionInstallMode.SANDBOX else ExtensionInstallMode.SYSTEM
				storeManager.setOwner(mode, ext.pkgName, store.id)
			}
			installed
		} finally {
			tempFile.delete()
		}
	}

	private fun refreshMissingExtensions() {
		launchJob(Dispatchers.IO) {
			val synced = repository.getSyncedExtensions()
			if (synced.isEmpty()) {
				uiState.update { it.copy(missingExtensions = emptyList()) }
				return@launchJob
			}
			val installedPkgs = runCatchingCancellable {
				val priv = extensionLoader.getInstalledExtensions(context, true).map { it.pkgName }
				val sys = extensionLoader.getInstalledExtensions(context, false).map { it.pkgName }
				(priv + sys).toSet()
			}.getOrDefault(emptySet())
			val missing = synced
				.filter { it.pkgName.isNotBlank() && it.pkgName !in installedPkgs }
				.sortedBy { it.name.lowercase() }
			uiState.update { it.copy(missingExtensions = missing) }
		}
	}

	fun deleteAllData() {
		launchLoadingJob(Dispatchers.Default) {
			when (val result = repository.deleteRemoteData()) {
				is SyncResult.Success -> events.call(SyncEvent.Message(R.string.sync_data_deleted))
				is SyncResult.SignInRequired -> if (syncSettings.isSignedIn) reauthorize()
				is SyncResult.Error -> events.call(SyncEvent.Error(result.message))
			}
			refresh()
		}
	}

	fun configureSyncYomi(serverUrl: String, apiKey: String) {
		syncSettings.syncYomiServerUrl = serverUrl
		syncSettings.syncYomiApiKey = apiKey
		syncSettings.syncYomiCursor = 0L
		syncSettings.syncYomiLastError = null
		refresh()
		if (syncSettings.isSyncYomiConfigured) {
			launchJob(Dispatchers.Default) {
				scheduler.schedule()
				runSyncYomi(forceFull = true)
			}
		}
	}

	fun syncYomiNow() {
		if (!syncSettings.isSyncYomiConfigured) return
		launchJob(Dispatchers.Default) { runSyncYomi(forceFull = false) }
	}

	fun disconnectSyncYomi() {
		syncSettings.clearSyncYomi()
		launchJob(Dispatchers.Default) { scheduler.schedule() }
		refresh()
	}

	private suspend fun runSyncYomi(forceFull: Boolean) {
		when (val result = syncYomiRepository.sync(forceFull = forceFull)) {
			is SyncResult.Success -> events.call(SyncEvent.Message(R.string.sync_completed))
			is SyncResult.SignInRequired -> Unit
			is SyncResult.Error -> events.call(SyncEvent.Error(result.message))
		}
		refresh()
	}

	private fun refresh() {
		uiState.update { current ->
			readState().copy(
				connectedDevices = current.connectedDevices,
				isLoadingDevices = current.isLoadingDevices,
				missingExtensions = current.missingExtensions,
				installingPackages = current.installingPackages,
				isInstallingAll = current.isInstallingAll,
			)
		}
		refreshMissingExtensions()
	}

	private fun readState() = SyncUiState(
		isSignedIn = syncSettings.isSignedIn,
		accountEmail = syncSettings.accountEmail,
		accountName = syncSettings.accountName,
		accountPhotoUrl = syncSettings.accountPhotoUrl,
		isEmailHidden = syncSettings.isEmailHidden,
		intervalMinutes = syncSettings.intervalMinutes,
		isWifiOnly = syncSettings.isWifiOnly,
		isDeviceLocalLayout = syncSettings.isDeviceLocalLayout,
		enabledContent = syncSettings.enabledContent,
		lastSyncTimestamp = syncSettings.lastSyncTimestamp,
		lastError = syncSettings.lastSyncError,
		isLegacyDeviceActive = System.currentTimeMillis() - syncSettings.legacyWriterSeenAt < LEGACY_NOTICE_MS,
		isSandboxedExtensions = appSettings.isPrivateInstallEnabled,
		isSyncYomiConfigured = syncSettings.isSyncYomiConfigured,
		syncYomiServerUrl = syncSettings.syncYomiServerUrl,
		syncYomiApiKey = syncSettings.syncYomiApiKey,
		syncYomiLastSync = syncSettings.syncYomiLastSync,
		syncYomiLastError = syncSettings.syncYomiLastError,
	)

	private companion object {

		const val LEGACY_NOTICE_MS = 14L * 24 * 60 * 60 * 1000
	}
}
