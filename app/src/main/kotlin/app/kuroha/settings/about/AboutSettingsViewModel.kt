package app.kuroha.settings.about

import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import app.kuroha.core.github.AppUpdateRepository
import app.kuroha.core.github.AppVersion
import app.kuroha.core.logs.AppLogger
import app.kuroha.core.parser.bundle.ActiveParsers
import app.kuroha.core.parser.bundle.ParsersUpdater
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.ui.BaseViewModel
import app.kuroha.core.util.ext.MutableEventFlow
import app.kuroha.core.util.ext.call
import org.koitharu.kotatsu.parsers.util.runCatchingCancellable
import javax.inject.Inject

@HiltViewModel
class AboutSettingsViewModel @Inject constructor(
	private val appUpdateRepository: AppUpdateRepository,
	private val parsersUpdater: ParsersUpdater,
	private val settings: AppSettings,
	private val appLogger: AppLogger,
) : BaseViewModel() {

	/** Whether this build, on this phone, takes newer parsers than its own, and the user has not turned that off. */
	val isParsersUpdateSupported: Boolean
		get() = parsersUpdater.isOn

	/** The parsers in use, and again whenever newer ones are. */
	val parsers = ActiveParsers.observe().map {
		val bundle = ActiveParsers.bundle
		ParsersInfo(
			revision = bundle.revision,
			timestamp = bundle.version * 1000L,
			isBuiltIn = ActiveParsers.isBuiltIn,
		)
	}.stateIn(viewModelScope, SharingStarted.Eagerly, null)

	/** Whether newer parsers were found and put in use, or what kept from finding out. */
	val onParsersChecked = MutableEventFlow<Result<Boolean>>()

	val isUpdateSupported = flow {
		emit(appUpdateRepository.isUpdateSupported())
	}.stateIn(viewModelScope, SharingStarted.Eagerly, false)

	val onUpdateAvailable = MutableEventFlow<AppVersion?>()
	val onExportLog = MutableEventFlow<String>()

	private val _isVerboseLogging = MutableStateFlow(settings.isVerboseLoggingEnabled)
	val isVerboseLogging: StateFlow<Boolean> = _isVerboseLogging

	private val hasLogs = MutableStateFlow(appLogger.hasRecordedLogs())
	val canExportLog: StateFlow<Boolean> = combine(_isVerboseLogging, hasLogs) { recording, saved -> recording || saved }
		.stateIn(viewModelScope, SharingStarted.Eagerly, _isVerboseLogging.value || hasLogs.value)

	fun checkForUpdates() {
		launchLoadingJob {
			val update = appUpdateRepository.fetchUpdate()
			onUpdateAvailable.call(update)
		}
	}

	fun checkParsers() {
		launchLoadingJob {
			onParsersChecked.call(runCatchingCancellable { parsersUpdater.checkNow() })
		}
	}

	fun setVerboseLogging(enabled: Boolean) {
		settings.isVerboseLoggingEnabled = enabled
		_isVerboseLogging.value = enabled
		launchJob(Dispatchers.Default) {
			if (enabled) {
				appLogger.startNewRecording()
			} else {
				val content = appLogger.stopAndExport()
				if (content.isNotBlank()) {
					onExportLog.call(content)
				}
			}
			hasLogs.value = appLogger.hasRecordedLogs()
		}
	}

	fun exportLog() {
		launchJob(Dispatchers.Default) {
			val content = appLogger.export()
			if (content.isNotBlank()) {
				onExportLog.call(content)
			}
		}
	}

	fun onLogSaved() {
		launchJob(Dispatchers.Default) {
			if (!_isVerboseLogging.value) {
				appLogger.clear()
			}
			hasLogs.value = appLogger.hasRecordedLogs()
		}
	}

	data class ParsersInfo(
		val revision: String,
		/** When their code was last changed, in milliseconds since the epoch, or 0 if not known. */
		val timestamp: Long,
		val isBuiltIn: Boolean,
	)
}
