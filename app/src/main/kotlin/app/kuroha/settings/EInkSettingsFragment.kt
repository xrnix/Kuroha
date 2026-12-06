package app.kuroha.settings

import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.Preference
import app.kuroha.R
import app.kuroha.core.prefs.AppSettings
import app.kuroha.core.prefs.EInkFlashColor
import app.kuroha.core.ui.BasePreferenceFragment
import app.kuroha.core.util.ext.getQuantityStringSafe
import app.kuroha.core.util.ext.setDefaultValueCompat
import org.koitharu.kotatsu.parsers.util.names
import app.kuroha.settings.utils.SliderPreference

class EInkSettingsFragment : BasePreferenceFragment(R.string.e_ink) {

	override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
		addPreferencesFromResource(R.xml.pref_reader_eink)
		findPreference<SliderPreference>(AppSettings.KEY_EINK_FLASH_DURATION)?.summaryProvider =
			FlashDurationSummaryProvider
		findPreference<SliderPreference>(AppSettings.KEY_EINK_FLASH_EVERY)?.summaryProvider =
			FlashEverySummaryProvider
		findPreference<ListPreference>(AppSettings.KEY_EINK_FLASH_COLOR)?.run {
			entries = arrayOf(
				getString(R.string.color_white),
				getString(R.string.color_black),
			)
			entryValues = EInkFlashColor.entries.names()
			setDefaultValueCompat(EInkFlashColor.WHITE.name)
		}
	}

	private object FlashDurationSummaryProvider : Preference.SummaryProvider<SliderPreference> {

		override fun provideSummary(preference: SliderPreference): CharSequence {
			return preference.context.getString(R.string.milliseconds_pattern, preference.value)
		}
	}

	private object FlashEverySummaryProvider : Preference.SummaryProvider<SliderPreference> {

		override fun provideSummary(preference: SliderPreference): CharSequence {
			val value = preference.value
			return preference.context.resources.getQuantityStringSafe(R.plurals.pages, value, value)
		}
	}
}
