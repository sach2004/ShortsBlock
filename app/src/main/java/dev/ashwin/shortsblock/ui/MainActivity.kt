package dev.ashwin.shortsblock.ui

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import dev.ashwin.shortsblock.BlockerService
import dev.ashwin.shortsblock.Prefs
import dev.ashwin.shortsblock.R
import kotlin.math.min

class MainActivity : Activity() {

    private enum class State { OFF, ON, PAUSED }

    private lateinit var prefs: SharedPreferences
    private val handler = Handler(Looper.getMainLooper())
    private var lastState: State? = null
    private var shownToday = 0
    private var shownTotal = 0

    private val toggles = listOf(
        R.id.row_yt_block to Prefs.YT_BLOCK,
        R.id.row_yt_tab to Prefs.YT_HIDE_TAB,
        R.id.row_yt_one to Prefs.YT_ALLOW_ONE,
        R.id.row_ig_block to Prefs.IG_BLOCK,
        R.id.row_ig_tab to Prefs.IG_HIDE_TAB,
        R.id.row_ig_one to Prefs.IG_ALLOW_ONE,
        R.id.row_notice to Prefs.NOTICE,
        R.id.row_haptic to Prefs.HAPTIC,
    )

    /** "Allow one" only means something while its player block is on. */
    private val dependents = mapOf(
        R.id.row_yt_one to Prefs.YT_BLOCK,
        R.id.row_ig_one to Prefs.IG_BLOCK,
    )

    private val chips by lazy {
        mapOf(5 to view<TextView>(R.id.chip_5), 15 to view<TextView>(R.id.chip_15), 30 to view<TextView>(R.id.chip_30))
    }

    private val ticker = object : Runnable {
        override fun run() {
            renderStatus()
            if (Prefs.isPaused(prefs)) handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs.of(this)

        // Round the ripples of rows to the card corners.
        listOf(R.id.hero, R.id.stats_card, R.id.pause_card, R.id.yt_card, R.id.ig_card, R.id.feedback_card, R.id.privacy_card)
            .forEach { view<View>(it).clipToOutline = true }

        bindToggles()
        bindSetup()
        bindPause()
        renderPrivacy()
        view<TextView>(R.id.footer).text = getString(R.string.footer, versionName())

        shownToday = Prefs.blockedToday(prefs)
        shownTotal = Prefs.blockedTotal(prefs)
        view<TextView>(R.id.stat_today).text = shownToday.toString()
        view<TextView>(R.id.stat_total).text = shownTotal.toString()

        if (savedInstanceState == null) playEntrance()
    }

    override fun onResume() {
        super.onResume()
        if (Prefs.hasExpiredPause(prefs)) Prefs.resume(prefs)
        renderStatus()
        renderStats()
        renderDependents()
        handler.removeCallbacks(ticker)
        if (Prefs.isPaused(prefs)) handler.postDelayed(ticker, 1000L)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    // Binding

    private fun bindToggles() {
        for ((id, key) in toggles) {
            val row = view<SettingRow>(id)
            row.setChecked(Prefs.flag(prefs, key))
            row.onChange = { checked ->
                Prefs.setFlag(prefs, key, checked)
                renderDependents()
                renderStatus()
            }
        }
    }

    private fun bindSetup() {
        view<View>(R.id.btn_a11y).apply {
            pressFeedback()
            setOnClickListener { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        view<View>(R.id.btn_app_info).apply {
            pressFeedback()
            setOnClickListener {
                open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
        }
        view<View>(R.id.hero_resume).apply {
            pressFeedback()
            setOnClickListener {
                haptic(Haptic.CONFIRM)
                Prefs.resume(prefs)
                handler.removeCallbacks(ticker)
                renderStatus()
            }
        }
    }

    private fun bindPause() {
        for ((minutes, chip) in chips) {
            chip.setOnClickListener {
                if (Prefs.pauseMinutes(prefs) != minutes) {
                    it.haptic(Haptic.TICK)
                    Prefs.setPauseMinutes(prefs, minutes)
                    renderPause()
                }
            }
        }
        view<HoldButton>(R.id.hold_pause).onConfirm = {
            Prefs.pause(prefs, Prefs.pauseMinutes(prefs))
            renderStatus()
            handler.removeCallbacks(ticker)
            handler.postDelayed(ticker, 1000L)
        }
        renderPause()
    }

    // Rendering

    private fun renderStatus() {
        val state = when {
            !isServiceEnabled() -> State.OFF
            Prefs.isPaused(prefs) -> State.PAUSED
            else -> State.ON
        }
        if (lastState != null && lastState != state) {
            TransitionManager.beginDelayedTransition(
                view<ViewGroup>(R.id.content),
                AutoTransition().setDuration(260).setInterpolator(EASE),
            )
        }
        lastState = state

        val dotColor = when (state) {
            State.ON -> R.color.positive
            State.PAUSED -> R.color.warn
            State.OFF -> R.color.ink_3
        }
        view<View>(R.id.hero_dot).backgroundTintList = ColorStateList.valueOf(getColor(dotColor))

        view<TextView>(R.id.hero_title).setText(
            when (state) {
                State.ON -> R.string.status_on_title
                State.PAUSED -> R.string.status_paused_title
                State.OFF -> R.string.status_off_title
            },
        )
        view<TextView>(R.id.hero_body).text = when (state) {
            State.ON -> getString(onSummary())
            State.PAUSED -> getString(R.string.status_paused_body, remaining())
            State.OFF -> getString(R.string.status_off_body)
        }

        view<View>(R.id.hero_setup).visibility = if (state == State.OFF) View.VISIBLE else View.GONE
        view<View>(R.id.hero_resume).visibility = if (state == State.PAUSED) View.VISIBLE else View.GONE
        view<View>(R.id.pause_group).visibility = if (state == State.ON) View.VISIBLE else View.GONE
    }

    private fun onSummary(): Int {
        val yt = Prefs.flag(prefs, Prefs.YT_BLOCK)
        val ig = Prefs.flag(prefs, Prefs.IG_BLOCK)
        val tabs = Prefs.flag(prefs, Prefs.YT_HIDE_TAB) || Prefs.flag(prefs, Prefs.IG_HIDE_TAB)
        return when {
            yt && ig -> R.string.status_on_both
            yt -> R.string.status_on_yt
            ig -> R.string.status_on_ig
            tabs -> R.string.status_on_tabs
            else -> R.string.status_on_none
        }
    }

    private fun remaining(): String {
        val secs = ((Prefs.pauseUntil(prefs) - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
        return "%d:%02d".format(secs / 60, secs % 60)
    }

    private fun renderDependents() {
        for ((id, blockKey) in dependents) view<SettingRow>(id).isEnabled = Prefs.flag(prefs, blockKey)
    }

    private fun renderPause() {
        val selected = Prefs.pauseMinutes(prefs)
        for ((minutes, chip) in chips) {
            val on = minutes == selected
            chip.background = if (on) getDrawable(R.drawable.bg_segment_selected) else null
            chip.setTextColor(getColor(if (on) R.color.ink else R.color.ink_2))
            chip.isSelected = on
        }
        view<HoldButton>(R.id.hold_pause).label = getString(R.string.pause_hold, selected)
    }

    private fun renderStats() {
        countTo(view(R.id.stat_today), shownToday, Prefs.blockedToday(prefs))
        countTo(view(R.id.stat_total), shownTotal, Prefs.blockedTotal(prefs))
        shownToday = Prefs.blockedToday(prefs)
        shownTotal = Prefs.blockedTotal(prefs)
    }

    private fun countTo(tv: TextView, from: Int, to: Int) {
        if (from == to) {
            tv.text = to.toString()
            return
        }
        ValueAnimator.ofInt(from, to).apply {
            duration = 600
            interpolator = EASE
            addUpdateListener { tv.text = (it.animatedValue as Int).toString() }
            start()
        }
    }

    /** Facts read from the installed package at runtime, not hard-coded claims. */
    @Suppress("DEPRECATION")
    private fun renderPrivacy() {
        val requested = try {
            val info = packageManager.getPackageInfo(packageName, PackageManager.GET_PERMISSIONS)
            info.requestedPermissions?.toList().orEmpty()
        } catch (_: PackageManager.NameNotFoundException) {
            emptyList()
        }
        val hasNetwork = Manifest.permission.INTERNET in requested ||
            checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED

        view<TextView>(R.id.fact_network_value).apply {
            setText(if (hasNetwork) R.string.fact_network_present else R.string.fact_network_none)
            setTextColor(getColor(if (hasNetwork) R.color.accent else R.color.ink))
        }
        view<View>(R.id.fact_network_tag).visibility = if (hasNetwork) View.GONE else View.VISIBLE

        view<TextView>(R.id.fact_permissions_value).text =
            if (requested.isEmpty()) getString(R.string.fact_permissions_none)
            else requested.joinToString(", ") { prettyPermission(it) }
    }

    private fun prettyPermission(p: String): String =
        p.substringAfterLast('.').lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

    private fun playEntrance() {
        val content = view<ViewGroup>(R.id.content)
        val rise = dp(14f)
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            child.alpha = 0f
            child.translationY = rise
            child.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(min(i * 28L, 280L))
                .setDuration(380)
                .setInterpolator(EASE)
                .start()
        }
    }

    // Helpers

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val me = ComponentName(this, BlockerService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    @Suppress("DEPRECATION")
    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: ""
    } catch (_: PackageManager.NameNotFoundException) {
        ""
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: RuntimeException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun <T : View> view(id: Int): T = findViewById(id)
}
