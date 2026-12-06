package dev.ashwin.shortsblock

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

/**
 * All persistent state. App-private storage, excluded from backup and device transfer.
 * Nothing read from the screen is ever written here: only your choices and block counts.
 */
object Prefs {
    const val YT_BLOCK = "yt_block"
    const val YT_HIDE_TAB = "yt_hide_tab"
    const val YT_ALLOW_ONE = "yt_allow_one"
    const val IG_BLOCK = "ig_block"
    const val IG_HIDE_TAB = "ig_hide_tab"
    const val IG_ALLOW_ONE = "ig_allow_one"
    const val NOTICE = "fb_notice"
    const val HAPTIC = "fb_haptic"

    private const val PAUSE_MINUTES = "pause_minutes"
    private const val PAUSE_UNTIL = "pause_until"
    private const val COUNT_TOTAL = "count_total"
    private const val COUNT_DAY = "count_day"
    private const val COUNT_TODAY = "count_today"

    /** Statistics keys: changing them never affects what the service listens to. */
    val STAT_KEYS = setOf(COUNT_TOTAL, COUNT_DAY, COUNT_TODAY, PAUSE_MINUTES)

    fun of(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Everything defaults ON except the two "allow one" escape hatches. */
    fun flag(p: SharedPreferences, key: String): Boolean =
        p.getBoolean(key, key != YT_ALLOW_ONE && key != IG_ALLOW_ONE)

    fun setFlag(p: SharedPreferences, key: String, value: Boolean) =
        p.edit().putBoolean(key, value).apply()

    // Pause

    fun pauseUntil(p: SharedPreferences): Long = p.getLong(PAUSE_UNTIL, 0L)
    fun isPaused(p: SharedPreferences): Boolean = System.currentTimeMillis() < pauseUntil(p)
    fun hasExpiredPause(p: SharedPreferences): Boolean = pauseUntil(p) != 0L && !isPaused(p)

    fun pause(p: SharedPreferences, minutes: Int) =
        p.edit().putLong(PAUSE_UNTIL, System.currentTimeMillis() + minutes * 60_000L).apply()

    fun resume(p: SharedPreferences) = p.edit().remove(PAUSE_UNTIL).apply()

    fun pauseMinutes(p: SharedPreferences): Int = p.getInt(PAUSE_MINUTES, 15)
    fun setPauseMinutes(p: SharedPreferences, minutes: Int) = p.edit().putInt(PAUSE_MINUTES, minutes).apply()

    // Counts

    fun recordBlock(p: SharedPreferences) {
        val today = LocalDate.now().toEpochDay()
        val sameDay = p.getLong(COUNT_DAY, -1L) == today
        p.edit()
            .putLong(COUNT_DAY, today)
            .putInt(COUNT_TODAY, if (sameDay) p.getInt(COUNT_TODAY, 0) + 1 else 1)
            .putInt(COUNT_TOTAL, p.getInt(COUNT_TOTAL, 0) + 1)
            .apply()
    }

    fun blockedToday(p: SharedPreferences): Int =
        if (p.getLong(COUNT_DAY, -1L) == LocalDate.now().toEpochDay()) p.getInt(COUNT_TODAY, 0) else 0

    fun blockedTotal(p: SharedPreferences): Int = p.getInt(COUNT_TOTAL, 0)
}
