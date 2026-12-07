package app.kuroha.settings

import android.os.Bundle
import androidx.preference.Preference
import leakcanary.LeakCanary
import app.kuroha.R
import app.kuroha.core.ui.BasePreferenceFragment
import androidx.preference.SwitchPreferenceCompat

class DebugSettingsFragment : BasePreferenceFragment(R.string.debug), Preference.OnPreferenceClickListener {

	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		addPreferencesFromResource(R.xml.pref_debug)
		findPreference<SwitchPreferenceCompat>(KEY_LEAK_CANARY)?.let { pref ->
		}
	}

	override fun onPreferenceClick(preference: Preference): Boolean = when (preference.key) {
		KEY_LEAK_CANARY -> {
			startActivity(LeakCanary.newLeakDisplayActivityIntent())
			true
		}

		else -> super.onPreferenceTreeClick(preference)
	}

	private companion object {

		const val KEY_LEAK_CANARY = "debug.leak_canary"
	}
}
