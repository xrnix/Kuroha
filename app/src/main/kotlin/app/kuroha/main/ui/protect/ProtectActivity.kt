package app.kuroha.main.ui.protect

import android.os.Bundle
import android.view.WindowManager
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationRequest.Biometric
import androidx.biometric.AuthenticationResult
import androidx.biometric.AuthenticationResultCallback
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
import androidx.biometric.registerForAuthenticationResult
import dagger.hilt.android.AndroidEntryPoint
import app.kuroha.R
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.ui.BaseComposeActivity
import javax.inject.Inject

@AndroidEntryPoint
class ProtectActivity :
	BaseComposeActivity(),
	AuthenticationResultCallback {

	@Inject
	lateinit var protectHelper: AppProtectHelper

	@Inject
	lateinit var settings: AppSettings

	private val biometricPrompt = registerForAuthenticationResult(resultCallback = this)
	private var isAutoPromptPending = true
	private var isPromptShowing = false
	private val isPinMode get() = !settings.appPassword.isNullOrEmpty()

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
		setComposeContent {
			ProtectScreen(
				isPinMode = isPinMode,
				onVerifyPin = { pin ->
					(pin == settings.appPassword).also { if (it) unlockAndFinish() }
				},
				onBiometric = { startUnlockFlow() },
				onCancel = { finishAffinity() },
			)
		}
	}

	override fun onStart() {
		super.onStart()
		if (!isPinMode && isAutoPromptPending) {
			isAutoPromptPending = false
			window.decorView.post { startUnlockFlow() }
		}
	}

	override fun onStop() {
		super.onStop()
		if (!isPromptShowing) {
			isAutoPromptPending = true
		}
	}

	override fun onAuthResult(result: AuthenticationResult) {
		isPromptShowing = false
		when (result) {
			is AuthenticationResult.Success -> unlockAndFinish()
			is AuthenticationResult.Error -> Unit
		}
	}

	private fun startUnlockFlow() {
		if (isPromptShowing) return
		val bm = BiometricManager.from(this)
		val authenticators = if (isPinMode) {
			BIOMETRIC_WEAK
		} else {
			BIOMETRIC_WEAK or DEVICE_CREDENTIAL
		}
		if (bm.canAuthenticate(authenticators) != BIOMETRIC_SUCCESS) {
			if (!isPinMode) unlockAndFinish()
			return
		}
		isPromptShowing = true
		val request = if (isPinMode) {
			AuthenticationRequest.biometricRequest(
				title = getString(R.string.app_name),
				authFallback = Biometric.Fallback.NegativeButton(getString(android.R.string.cancel)),
			) {
				setSubtitle(getString(R.string.use_fingerprint))
			}
		} else {
			AuthenticationRequest.biometricRequest(
				title = getString(R.string.app_name),
				authFallback = Biometric.Fallback.DeviceCredential,
			) {
				setSubtitle(getString(R.string.use_fingerprint))
			}
		}
		biometricPrompt.launch(request)
	}

	private fun unlockAndFinish() {
		protectHelper.unlock()
		val sourceIntent = intent.getParcelableExtra<android.content.Intent>(EXTRA_INTENT)
		if (sourceIntent != null) {
			startActivity(sourceIntent)
		}
		finish()
	}

	companion object {

		private const val EXTRA_INTENT = "source_intent"

		fun newIntent(context: android.content.Context, sourceIntent: android.content.Intent?): android.content.Intent {
			return android.content.Intent(context, ProtectActivity::class.java)
				.putExtra(EXTRA_INTENT, sourceIntent)
		}
	}
}
