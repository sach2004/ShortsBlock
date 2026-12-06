package dev.ashwin.shortsblock

import android.content.Context
import android.content.SharedPreferences

/** Local-only settings. Lives in the app's private storage; backup is disabled in the manifest. */
object Prefs {
    const val YT_BLOCK = "yt_block"
    const val YT_HIDE_TAB = "yt_hide_tab"
    const val YT_ALLOW_ONE = "yt_allow_one"
    const val IG_BLOCK = "ig_block"
    const val IG_HIDE_TAB = "ig_hide_tab"
    const val IG_ALLOW_ONE = "ig_allow_one"

    private const val PAUSE_UNTIL = "pause_until"
    private const val BLOCKED_COUNT = "blocked_count"

    fun of(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Block and hide-tab default ON; allow-one defaults OFF. */
    fun flag(p: SharedPreferences, key: String): Boolean =
        p.getBoolean(key, !key.endsWith("_allow_one"))

    fun pauseUntil(p: SharedPreferences): Long = p.getLong(PAUSE_UNTIL, 0L)
    fun isPaused(p: SharedPreferences): Boolean = System.currentTimeMillis() < pauseUntil(p)
    fun pause(p: SharedPreferences, minutes: Int) =
        p.edit().putLong(PAUSE_UNTIL, System.currentTimeMillis() + minutes * 60_000L).apply()
    fun resume(p: SharedPreferences) = p.edit().remove(PAUSE_UNTIL).apply()

    fun blockedCount(p: SharedPreferences): Int = p.getInt(BLOCKED_COUNT, 0)
    fun incrementBlocked(p: SharedPreferences) =
        p.edit().putInt(BLOCKED_COUNT, blockedCount(p) + 1).apply()
}
