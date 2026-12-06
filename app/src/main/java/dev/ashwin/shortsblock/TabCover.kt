package dev.ashwin.shortsblock

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * One opaque, touch-eating box over the Shorts/Reels tab so it is neither visible nor tappable.
 * TYPE_ACCESSIBILITY_OVERLAY needs no extra permission (no "draw over other apps").
 * It never covers anything but the tab's own bounds.
 */
class TabCover(private val service: AccessibilityService) {

    private val wm = service.getSystemService(WindowManager::class.java)
    private var view: View? = null
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.OPAQUE,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        title = "ShortsBlock tab cover"
        if (Build.VERSION.SDK_INT >= 30) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    val isShowing: Boolean get() = view != null

    /** [r] is in screen coordinates (AccessibilityNodeInfo.getBoundsInScreen). */
    fun show(r: Rect, color: Int) {
        val moved = params.x != r.left || params.y != r.top ||
            params.width != r.width() || params.height != r.height()
        params.x = r.left
        params.y = r.top
        params.width = r.width()
        params.height = r.height()

        val existing = view
        if (existing == null) {
            val v = View(service).apply {
                setBackgroundColor(color)
                isClickable = true // swallow taps so the tab can't be opened
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            try {
                wm.addView(v, params)
                view = v
            } catch (_: RuntimeException) {
                view = null
            }
        } else {
            existing.setBackgroundColor(color)
            if (moved) {
                try {
                    wm.updateViewLayout(existing, params)
                } catch (_: RuntimeException) {
                    hide()
                }
            }
        }
    }

    fun hide() {
        val v = view ?: return
        view = null
        try {
            wm.removeViewImmediate(v)
        } catch (_: RuntimeException) {
        }
    }
}
