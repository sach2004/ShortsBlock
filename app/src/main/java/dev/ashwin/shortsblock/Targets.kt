package dev.ashwin.shortsblock

import android.graphics.Color

/**
 * Everything app-specific lives here. When YouTube or Instagram changes its layout and
 * blocking stops working, this is the file to update (see README → "When it stops working").
 * Package names must also be listed in res/xml/accessibility_service_config.xml.
 */
data class Target(
    val pkg: String,
    /** Shown in the "blocked" toast. */
    val label: String,
    /** View ids of the full-screen vertical Shorts/Reels player. Any visible, full-screen match counts. */
    val viewerIds: List<String>,
    /** View ids of the bottom-nav tab (tried first)... */
    val tabIds: List<String>,
    /** ...then exact text / content-description match, restricted to the bottom of the screen. */
    val tabLabels: List<String>,
    val keyBlock: String,
    val keyHideTab: String,
    val keyAllowOne: String,
    /** Colour of the box drawn over the hidden tab, matched to the app's nav bar. */
    val navColorLight: Int,
    val navColorDark: Int,
)

object Targets {
    private const val YT = "com.google.android.youtube"
    private const val IG = "com.instagram.android"

    val YOUTUBE = Target(
        pkg = YT,
        label = "Shorts",
        viewerIds = listOf(
            "$YT:id/reel_recycler",
            "$YT:id/reel_player_page_container",
            "$YT:id/reel_watch_player",
        ),
        tabIds = emptyList(),
        tabLabels = listOf("Shorts"),
        keyBlock = Prefs.YT_BLOCK,
        keyHideTab = Prefs.YT_HIDE_TAB,
        keyAllowOne = Prefs.YT_ALLOW_ONE,
        navColorLight = Color.WHITE,
        navColorDark = Color.rgb(0x0F, 0x0F, 0x0F),
    )

    val INSTAGRAM = Target(
        pkg = IG,
        label = "Reels",
        viewerIds = listOf(
            "$IG:id/clips_viewer_view_pager",
            "$IG:id/clips_viewer_container",
        ),
        tabIds = listOf("$IG:id/clips_tab"),
        tabLabels = listOf("Reels"),
        keyBlock = Prefs.IG_BLOCK,
        keyHideTab = Prefs.IG_HIDE_TAB,
        keyAllowOne = Prefs.IG_ALLOW_ONE,
        navColorLight = Color.WHITE,
        navColorDark = Color.BLACK,
    )

    private val byPkg = listOf(YOUTUBE, INSTAGRAM).associateBy { it.pkg }

    fun forPackage(pkg: CharSequence?): Target? = pkg?.let { byPkg[it.toString()] }
}
