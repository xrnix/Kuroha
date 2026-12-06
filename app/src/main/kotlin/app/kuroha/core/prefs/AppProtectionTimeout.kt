package app.kuroha.core.prefs

import androidx.annotation.StringRes
import app.kuroha.R

enum class AppProtectionTimeout(
	@StringRes val titleResId: Int,
	val timeoutMillis: Long,
) {
	INSTANT(R.string.lock_timeout_instant, 0L),
	SECONDS_10(R.string.lock_timeout_10_seconds, 10_000L),
	MINUTE_1(R.string.lock_timeout_1_minute, 60_000L),
	MINUTES_5(R.string.lock_timeout_5_minutes, 300_000L),
}

