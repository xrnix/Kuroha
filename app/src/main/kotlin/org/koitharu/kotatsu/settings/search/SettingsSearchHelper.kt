package org.koitharu.kotatsu.settings.search

import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.XmlRes
import androidx.fragment.app.Fragment
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.preference.get
import dagger.Reusable
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.backups.ui.periodical.PeriodicalBackupSettingsFragment
import org.koitharu.kotatsu.core.LocalizedAppContext
import org.koitharu.kotatsu.settings.AccountsSettingsFragment
import org.koitharu.kotatsu.settings.AppearanceSettingsFragment
import org.koitharu.kotatsu.settings.DownloadsSettingsFragment
import org.koitharu.kotatsu.settings.EInkSettingsFragment
import org.koitharu.kotatsu.settings.NetworkSettingsFragment
import org.koitharu.kotatsu.settings.NotificationsSettingsFragment
import org.koitharu.kotatsu.settings.PrivacySettingsFragment
import org.koitharu.kotatsu.settings.ProxySettingsFragment
import org.koitharu.kotatsu.settings.ReaderSettingsFragment
import org.koitharu.kotatsu.settings.SuggestionsSettingsFragment
import org.koitharu.kotatsu.settings.about.AboutSettingsFragment
import org.koitharu.kotatsu.settings.discord.DiscordSettingsFragment
import org.koitharu.kotatsu.settings.sources.SourcesSettingsFragment
import org.koitharu.kotatsu.settings.tracker.TrackerSettingsFragment
import org.koitharu.kotatsu.settings.userdata.BackupsSettingsFragment
import org.koitharu.kotatsu.settings.userdata.storage.DataCleanupSettingsFragment
import org.koitharu.kotatsu.sourcescore.ui.CommunitySettingsFragment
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
		fragmentClass: Class<out Fragment>,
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
		fragmentClass: Class<out Fragment>,
	): Unit = repeat(preferenceCount) { i ->
		val pref = this[i]
		if (pref is PreferenceCategory) {
			pref.inflateTo(result, breadcrumbs, fragmentClass)
		} else if (pref is PreferenceScreen && pref.preferenceCount > 0) {
			val screenTitle = pref.title?.toString()
			pref.inflateTo(
				result = result,
				breadcrumbs = if (screenTitle.isNullOrEmpty()) breadcrumbs else breadcrumbs + screenTitle,
				fragmentClass = fragmentClass,
			)
		} else if (pref.isVisible) {
			val key = pref.key ?: return@repeat
			val title = pref.title ?: return@repeat
			val rawSummary = pref.summary?.toString()?.trim()
			val cleanSummary = rawSummary?.takeIf {
				it.isNotEmpty() && !it.contains("%s") && !it.contains("%d") && !it.contains("%1$")
			}
			result.add(
				SettingsItem(
					key = key,
					title = title,
					breadcrumbs = breadcrumbs,
					fragmentClass = fragmentClass,
					summary = cleanSummary,
					keywords = buildKeywords(key, fragmentClass),
				),
			)
		}
	}

	private fun buildKeywords(key: String, fragmentClass: Class<out Fragment>): String {
		val k = key.lowercase()
		val parts = ArrayList<String>(4)
		parts += k.replace('_', ' ').replace('-', ' ')
		KEY_SYNONYMS.forEach { (needle, synonyms) ->
			if (k.contains(needle)) {
				parts += synonyms
			}
		}
		FRAGMENT_SYNONYMS[fragmentClass]?.let { parts += it }
		return parts.joinToString(" ")
	}

	private companion object {
		val KEY_SYNONYMS = listOf(
			"theme" to "dark light black amoled oled night mode appearance style",
			"amoled" to "black dark oled pure true night theme",
			"color" to "accent palette dynamic material you wallpaper scheme tint",
			"blur" to "glass translucent frosted bar background",
			"nav" to "navigation bottom bar tabs pinned floating",
			"grid" to "columns covers cards layout list size",
			"list_mode" to "grid cards compact detailed layout view",
			"reader" to "manga reading page viewer webtoon vertical rtl ltr",
			"webtoon" to "vertical scroll long strip manhwa",
			"double" to "two page spread landscape dual",
			"volume" to "keys buttons hardware turn page",
			"tap" to "touch zones gestures click",
			"zoom" to "scale crop margins borders fit",
			"brightness" to "dim screen light glare",
			"screen" to "awake timeout display cutout notch fullscreen",
			"eink" to "e-ink kindle boox monochrome refresh",
			"download" to "offline save storage folder sd card queue parallel",
			"cache" to "clear clean storage space memory temp thumbnails",
			"storage" to "space folder path directory sd card cleanup",
			"backup" to "restore export import json zip file save",
			"sync" to "cloud account server merge library",
			"tracker" to "update check new chapters interval background",
			"notif" to "alerts push sound vibrate badge channel",
			"incognito" to "private history anonymous secret",
			"password" to "lock pin passcode security fingerprint biometric protect",
			"secure" to "screenshot screen capture privacy hide recents",
			"nsfw" to "18+ adult mature explicit filter hide",
			"proxy" to "vpn socks http host port bypass",
			"doh" to "dns cloudflare quad9 adguard network bypass",
			"ssl" to "certificate https bypass security",
			"source" to "extension catalog repo site mirror",
			"webview" to "browser web open link external",
			"browser" to "webview web open link external",
			"discord" to "rpc rich presence status activity",
			"update" to "version release apk check latest",
			"locale" to "language translation region",
			"lang" to "language locale translation",
			"icon" to "launcher logo badge app",
		)

		val FRAGMENT_SYNONYMS: Map<Class<out Fragment>, String> = mapOf(
			AppearanceSettingsFragment::class.java to "ui theme look style display dark light black amoled color",
			ReaderSettingsFragment::class.java to "reading manga pages viewer webtoon controls",
			EInkSettingsFragment::class.java to "e-ink reader monochrome",
			SourcesSettingsFragment::class.java to "extensions repos sites catalog",
			SuggestionsSettingsFragment::class.java to "recommendations similar discover",
			TrackerSettingsFragment::class.java to "updates chapters check",
			DownloadsSettingsFragment::class.java to "offline storage save folder",
			DataCleanupSettingsFragment::class.java to "cache clear clean delete storage",
			BackupsSettingsFragment::class.java to "backup restore export import",
			PeriodicalBackupSettingsFragment::class.java to "auto scheduled backup",
			AccountsSettingsFragment::class.java to "sync mal anilist kitsu shikimori scrobble tracking",
			CommunitySettingsFragment::class.java to "community ratings scores reviews",
			DiscordSettingsFragment::class.java to "discord rpc rich presence",
			NotificationsSettingsFragment::class.java to "alerts push sound channel",
			PrivacySettingsFragment::class.java to "security lock pin incognito private",
			NetworkSettingsFragment::class.java to "internet dns doh cloudflare wifi",
			ProxySettingsFragment::class.java to "proxy vpn socks http",
			AboutSettingsFragment::class.java to "version license github updates info",
		)
	}
}
