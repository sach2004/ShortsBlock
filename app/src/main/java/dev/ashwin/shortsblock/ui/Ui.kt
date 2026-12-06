package dev.ashwin.shortsblock.ui

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.PathInterpolator

/** One easing curve everywhere: quick start, long soft landing. */
internal val EASE = PathInterpolator(0.2f, 0f, 0f, 1f)

internal fun Context.dp(v: Float): Float = v * resources.displayMetrics.density
internal fun Context.dpi(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

internal enum class Haptic { TICK, ON, OFF, CONFIRM }

/** System haptics: no permission needed, and they follow the user's touch-feedback setting. */
internal fun View.haptic(kind: Haptic) {
    val constant = when (kind) {
        Haptic.TICK -> HapticFeedbackConstants.CLOCK_TICK
        Haptic.ON -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.CLOCK_TICK
        Haptic.OFF -> if (Build.VERSION.SDK_INT >= 34) HapticFeedbackConstants.TOGGLE_OFF else HapticFeedbackConstants.CLOCK_TICK
        Haptic.CONFIRM -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(constant)
}

/** Subtle press-down scale on buttons. Returns false so the click still fires normally. */
@Suppress("ClickableViewAccessibility")
internal fun View.pressFeedback() {
    setOnTouchListener { v, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN ->
                v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90).setInterpolator(EASE).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                v.animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(EASE).start()
        }
        false
    }
}
