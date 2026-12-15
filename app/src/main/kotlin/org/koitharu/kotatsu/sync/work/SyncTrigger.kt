package org.koitharu.kotatsu.sync.work

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.core.db.MangaDatabase
import org.koitharu.kotatsu.core.util.ext.connectivityManager
import org.koitharu.kotatsu.core.util.ext.processLifecycleScope
import org.koitharu.kotatsu.sync.data.SyncSettings
import org.koitharu.kotatsu.sync.data.db.SyncTriggers
import org.koitharu.kotatsu.sync.domain.GoogleDriveSyncRepository
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/**
 * Cross-platform sync cadence matching Kuroha Desktop:
 * - Startup foreground sync (~6s after app open)
 * - Configurable foreground periodic poll (default 5 min; skipped for Manual / On change)
 * - 20-second debounced on-change trigger while in foreground for local favourites, categories,
 *   history/reading progress, bookmarks, and tracking changes
 * - Immediate sync on reader exit (after final chapter/page/scroll persist) and on app
 *   backgrounding (`onStop` -> `syncSoon()`), skipping redundant uploads when unchanged
 */
@Singleton
class SyncTrigger @Inject constructor(
	@ApplicationContext private val context: Context,
	// Resolved lazily inside background coroutines so OkHttp/Room are never initialized on main thread.
	private val repositoryProvider: Provider<GoogleDriveSyncRepository>,
	private val databaseProvider: Provider<MangaDatabase>,
	private val syncSettings: SyncSettings,
	private val scheduler: SyncWorker.Scheduler,
) : DefaultLifecycleObserver {

	private var foregroundLoop: Job? = null
	private var changeObserverJob: Job? = null
	private var debounceSyncJob: Job? = null

	private val initialized = AtomicBoolean(false)
	private val isForeground = AtomicBoolean(false)

	/** Must be called on the main thread. */
	fun init() {
		if (!initialized.compareAndSet(false, true)) return
		Handler(Looper.getMainLooper()).post {
			ProcessLifecycleOwner.get().lifecycle.addObserver(this)
		}
	}

	override fun onStart(owner: LifecycleOwner) {
		isForeground.set(true)
		startForegroundLoop(includeStartupSync = true)
		startChangeObserver()
	}

	override fun onStop(owner: LifecycleOwner) {
		isForeground.set(false)
		foregroundLoop?.cancel()
		foregroundLoop = null
		changeObserverJob?.cancel()
		changeObserverJob = null
		debounceSyncJob?.cancel()
		debounceSyncJob = null
		if (syncSettings.isSignedIn && syncSettings.intervalMinutes > 0) {
			scheduler.syncSoon()
		}
	}

	/** Called when the user changes sync frequency in settings so foreground polling updates immediately. */
	fun notifyIntervalChanged() {
		if (!isForeground.get()) return
		startForegroundLoop(includeStartupSync = false)
		if (syncSettings.intervalMinutes <= 0) {
			debounceSyncJob?.cancel()
			debounceSyncJob = null
		}
	}

	/**
	 * Immediately flushes a sync after reader exit (once the final chapter, page, and pixel scroll
	 * offset have been persisted). Cancels any pending 20s debounce timer to avoid duplicate syncs.
	 */
	fun syncOnReaderExit() {
		debounceSyncJob?.cancel()
		debounceSyncJob = null
		if (!syncSettings.isSignedIn || syncSettings.intervalMinutes <= 0) return
		if (isNetworkAllowed()) {
			processLifecycleScope.launch(Dispatchers.Default) {
				if (syncSettings.isSignedIn && isNetworkAllowed()) {
					repositoryProvider.get().sync(force = false, forceFullMerge = false)
				}
			}
		} else {
			scheduler.syncSoon()
		}
	}

	private fun startForegroundLoop(includeStartupSync: Boolean) {
		foregroundLoop?.cancel()
		foregroundLoop = processLifecycleScope.launch(Dispatchers.Default) {
			if (includeStartupSync) {
				// Defer initial foreground sync slightly so cold start and Explore rendering stay snappy.
				delay(INITIAL_FOREGROUND_DELAY_MS)
				if (syncSettings.isSignedIn && syncSettings.intervalMinutes > 0 && isNetworkAllowed()) {
					triggerBackgroundSync()
				}
			}
			while (true) {
				val intervalMins = syncSettings.intervalMinutes
				if (intervalMins < MIN_POLL_INTERVAL_MINUTES) {
					// Manual (0) or On change (1): no periodic foreground polling needed.
					break
				}
				delay(intervalMins.toLong() * 60_000L)
				if (syncSettings.isSignedIn && syncSettings.intervalMinutes >= MIN_POLL_INTERVAL_MINUTES && isNetworkAllowed()) {
					triggerBackgroundSync()
				}
			}
		}
	}

	private fun startChangeObserver() {
		changeObserverJob?.cancel()
		changeObserverJob = processLifecycleScope.launch(Dispatchers.Default) {
			val db = databaseProvider.get()
			db.invalidationTracker.createFlow(
				SyncTriggers.FAVOURITES,
				SyncTriggers.CATEGORIES,
				SyncTriggers.HISTORY,
				SyncTriggers.BOOKMARKS,
				SyncTriggers.SCROBBLINGS,
				emitInitialState = false,
			).collect {
				if (!syncSettings.isSignedIn || syncSettings.intervalMinutes <= 0) return@collect
				val repo = repositoryProvider.get()
				// Ignore table writes triggered by our own incoming sync merge.
				if (repo.isSyncing.value) return@collect
				scheduleDebouncedSync()
			}
		}
	}

	private fun scheduleDebouncedSync() {
		debounceSyncJob?.cancel()
		debounceSyncJob = processLifecycleScope.launch(Dispatchers.Default) {
			delay(ON_CHANGE_DEBOUNCE_MS)
			if (!syncSettings.isSignedIn || syncSettings.intervalMinutes <= 0 || !isNetworkAllowed()) return@launch
			val fingerprint = databaseProvider.get().getSyncDao().fingerprint()
			if (fingerprint != syncSettings.lastBuildFingerprint) {
				triggerBackgroundSync()
			}
		}
	}

	private fun triggerBackgroundSync() {
		// Launched on processLifecycleScope so leaving the app never cancels an in-flight sync mid-way.
		processLifecycleScope.launch(Dispatchers.Default) {
			if (syncSettings.isSignedIn && isNetworkAllowed()) {
				repositoryProvider.get().sync(force = false, forceFullMerge = false)
			}
		}
	}

	private fun isNetworkAllowed(): Boolean {
		val cm = context.connectivityManager
		return cm.activeNetwork != null && (!syncSettings.isWifiOnly || !cm.isActiveNetworkMetered)
	}

	private companion object {

		const val INITIAL_FOREGROUND_DELAY_MS = 6_000L
		const val ON_CHANGE_DEBOUNCE_MS = 20_000L
		const val MIN_POLL_INTERVAL_MINUTES = 5
	}
}
