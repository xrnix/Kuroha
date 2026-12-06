package app.kuroha.settings.search

import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.XmlRes
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.preference.get
import dagger.Reusable
import app.kuroha.R
import app.kuroha.backups.ui.periodical.PeriodicalBackupSettingsFragment
import app.kuroha.core.LocalizedAppContext
import app.kuroha.settings.AccountsSettingsFragment
import app.kuroha.settings.AppearanceSettingsFragment
import app.kuroha.settings.DownloadsSettingsFragment
import app.kuroha.settings.EInkSettingsFragment
import app.kuroha.settings.NetworkSettingsFragment
import app.kuroha.settings.NotificationsSettingsFragment
import app.kuroha.settings.PrivacySettingsFragment
import app.kuroha.settings.ProxySettingsFragment
import app.kuroha.settings.ReaderSettingsFragment
import app.kuroha.settings.SuggestionsSettingsFragment
import app.kuroha.settings.about.AboutSettingsFragment
import app.kuroha.settings.discord.DiscordSettingsFragment
import app.kuroha.settings.sources.SourcesSettingsFragment
import app.kuroha.settings.tracker.TrackerSettingsFragment
import app.kuroha.settings.userdata.BackupsSettingsFragment
import app.kuroha.settings.userdata.storage.DataCleanupSettingsFragment
import app.kuroha.sourcescore.ui.CommunitySettingsFragment
import javax.inject.Inject

@Reusable
@SuppressLint("RestrictedApi")
class SettingsSearchHelper @Inject constructor(
    @LocalizedAppContext private val context: Context,
) {

    fun inflatePreferences(): List<SettingsItem> {
        val preferenceManager = PreferenceManager(context)
        val result = ArrayList<SettingsItem>()
        val reader = listOf(context.getString(R.string.reader_settings))
        val downloads = listOf(context.getString(R.string.downloads_and_storage))
        val backups = listOf(context.getString(R.string.backup_restore))
        val accounts = listOf(context.getString(R.string.accounts_and_sync))
        val network = listOf(context.getString(R.string.network))
        preferenceManager.inflateTo(result, R.xml.pref_reader, emptyList(), ReaderSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_reader_eink, reader, EInkSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_appearance, emptyList(), AppearanceSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_sources, emptyList(), SourcesSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_suggestions, emptyList(), SuggestionsSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_tracker, emptyList(), TrackerSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_downloads, emptyList(), DownloadsSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_data_cleanup, downloads, DataCleanupSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_backups, emptyList(), BackupsSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_backup_periodic, backups, PeriodicalBackupSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_accounts, emptyList(), AccountsSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_community, accounts, CommunitySettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_discord, accounts, DiscordSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_notifications, emptyList(), NotificationsSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_privacy, emptyList(), PrivacySettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_network, emptyList(), NetworkSettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_proxy, network, ProxySettingsFragment::class.java)
        preferenceManager.inflateTo(result, R.xml.pref_about, emptyList(), AboutSettingsFragment::class.java)
        return result
    }

    private fun PreferenceManager.inflateTo(
        result: MutableList<SettingsItem>,
        @XmlRes resId: Int,
        breadcrumbs: List<String>,
        fragmentClass: Class<out Fragment>
    ) {
        val screen = inflateFromResource(context, resId, null)
        val screenTitle = screen.title?.toString()
        screen.inflateTo(
            result = result,
            breadcrumbs = if (screenTitle.isNullOrEmpty()) breadcrumbs else breadcrumbs + screenTitle,
            fragmentClass = fragmentClass,
        )
    }

    private fun PreferenceGroup.inflateTo(
        result: MutableList<SettingsItem>,
        breadcrumbs: List<String>,
        fragmentClass: Class<out Fragment>
    ): Unit = repeat(preferenceCount) { i ->
        val pref = this[i]
        if (pref is PreferenceCategory) {
            // A heading says nothing a setting needs, and the settings under it are as findable as any
            pref.inflateTo(result, breadcrumbs, fragmentClass)
        } else if (pref is PreferenceScreen && pref.preferenceCount > 0) {
            val screenTitle = pref.title?.toString()
            pref.inflateTo(
                result = result,
                breadcrumbs = if (screenTitle.isNullOrEmpty()) breadcrumbs else breadcrumbs + screenTitle,
                fragmentClass = fragmentClass,
            )
        } else if (pref.isVisible) {
            // Anything hidden from the start only shows up in some cases, and searching should not lead nowhere
            result.add(
                SettingsItem(
                    key = pref.key ?: return@repeat,
                    title = pref.title ?: return@repeat,
                    breadcrumbs = breadcrumbs,
                    fragmentClass = fragmentClass,
                ),
            )
        }
    }
}
