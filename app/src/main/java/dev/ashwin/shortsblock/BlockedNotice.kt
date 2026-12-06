package dev.ashwin.shortsblock

import android.accessibilityservice.AccessibilityService
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.PathInterpolator
import android.widget.TextView

/**
 * A small pill at the top of the screen ("Shorts blocked") that slides in, holds, and fades out.
 * Not touchable, not focusable: it can never intercept input. Replaces the system Toast, which
 * looks foreign and on Android 12+ is stamped with the app icon.
 */
class BlockedNotice(private val service: AccessibilityService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val ease = PathInterpolator(0.2f, 0f, 0f, 1f)
    private var view: TextView? = null
    private val hideRunnable = Runnable { animateOut() }

    fun show(text: String) {
        view?.let { existing ->
            existing.text = text
            existing.animate().cancel()
            existing.alpha = 1f
            existing.translationY = 0f
            handler.removeCallbacks(hideRunnable)
            handler.postDelayed(hideRunnable, HOLD_MS)
            return
        }

        val night = (service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bg = if (night) 0xFFF1EFEA.toInt() else 0xFF151514.toInt()
        val fg = if (night) 0xFF151514.toInt() else 0xFFF4F2ED.toInt()
        val accent = if (night) 0xFFFF5B3D.toInt() else 0xFFE8472B.toInt()

        val dot = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(accent)
            setSize(dp(7), dp(7))
        }
        val pill = TextView(service).apply {
            this.text = text
            setTextColor(fg)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = GradientDrawable().apply {
                cornerRadius = dp(999).toFloat()
                setColor(bg)
            }
            setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null)
            compoundDrawablePadding = dp(9)
            setPadding(dp(16), dp(10), dp(18), dp(10))
            alpha = 0f
            translationY = -dp(10).toFloat()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = statusBarHeight() + dp(10)
            title = "ShortsBlock notice"
            if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
        }

        try {
            wm.addView(pill, params)
        } catch (_: RuntimeException) {
            return
        }
        view = pill
        pill.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(ease).start()
        handler.postDelayed(hideRunnable, HOLD_MS)
    }

    private fun animateOut() {
        val v = view ?: return
        v.animate().alpha(0f).translationY(-dp(6).toFloat()).setDuration(180).setInterpolator(ease)
            .withEndAction { if (view === v) hide() }
            .start()
    }

    fun hide() {
        handler.removeCallbacks(hideRunnable)
        val v = view ?: return
        view = null
        v.animate().cancel()
        try {
            wm.removeViewImmediate(v)
        } catch (_: RuntimeException) {
        }
    }

    private fun statusBarHeight(): Int {
        @Suppress("DiscouragedApi", "InternalInsetResource")
        val id = service.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) service.resources.getDimensionPixelSize(id) else dp(28)
    }

    private fun dp(v: Int): Int = (v * service.resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val HOLD_MS = 1500L
    }
}
