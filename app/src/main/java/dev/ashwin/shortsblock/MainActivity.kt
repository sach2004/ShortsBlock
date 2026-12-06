package dev.ashwin.shortsblock

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import java.util.Date

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences

    private val toggles = listOf(
        R.id.yt_block to Prefs.YT_BLOCK,
        R.id.yt_hide_tab to Prefs.YT_HIDE_TAB,
        R.id.yt_allow_one to Prefs.YT_ALLOW_ONE,
        R.id.ig_block to Prefs.IG_BLOCK,
        R.id.ig_hide_tab to Prefs.IG_HIDE_TAB,
        R.id.ig_allow_one to Prefs.IG_ALLOW_ONE,
    )

    /** "Allow one" only makes sense while the player block is on. */
    private val allowOneDependsOn = mapOf(
        R.id.yt_allow_one to Prefs.YT_BLOCK,
        R.id.ig_allow_one to Prefs.IG_BLOCK,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs.of(this)

        for ((id, key) in toggles) {
            val sw = findViewById<Switch>(id)
            sw.isChecked = Prefs.flag(prefs, key)
            sw.setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean(key, checked).apply()
                refresh()
            }
        }

        findViewById<Button>(R.id.open_a11y).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        findViewById<Button>(R.id.open_app_info).setOnClickListener {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
            )
        }
        findViewById<Button>(R.id.pause).setOnClickListener {
            if (Prefs.isPaused(prefs)) Prefs.resume(prefs) else Prefs.pause(prefs, PAUSE_MINUTES)
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val enabled = isServiceEnabled()
        findViewById<TextView>(R.id.status).setText(if (enabled) R.string.status_on else R.string.status_off)
        findViewById<Button>(R.id.open_a11y).setText(if (enabled) R.string.btn_a11y_manage else R.string.btn_a11y_enable)

        for ((id, blockKey) in allowOneDependsOn) {
            findViewById<Switch>(id).isEnabled = Prefs.flag(prefs, blockKey)
        }

        val paused = Prefs.isPaused(prefs)
        findViewById<Button>(R.id.pause).setText(if (paused) R.string.btn_resume else R.string.btn_pause)
        findViewById<TextView>(R.id.pause_status).apply {
            visibility = if (paused) View.VISIBLE else View.GONE
            if (paused) {
                val time = DateFormat.getTimeFormat(this@MainActivity).format(Date(Prefs.pauseUntil(prefs)))
                text = getString(R.string.paused_until, time)
            }
        }
        findViewById<TextView>(R.id.blocked_count).text =
            getString(R.string.blocked_count, Prefs.blockedCount(prefs))
    }

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val me = ComponentName(this, BlockerService::class.java)
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    private companion object {
        const val PAUSE_MINUTES = 10
    }
}
