package dev.ashwin.shortsblock

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Core of the app.
 *
 * 1. Hide tab:   finds the Shorts/Reels bottom-nav tab and covers it with [TabCover].
 * 2. Block:      if the full-screen Shorts/Reels player is visible, presses Back.
 * 3. Allow one:  lets the player open (e.g. a Reel from DMs) but presses Back as soon as
 *                you swipe to the next item.
 *
 * Nothing here touches the network (the app has no INTERNET permission) and nothing
 * from the screen is stored; node trees are inspected in memory and discarded.
 */
class BlockerService : AccessibilityService() {

    private class Viewer(val pkg: String, val enteredAt: Long) {
        var baselineIndex = -1
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var cover: TabCover

    private var viewer: Viewer? = null
    private var evaluatePending = false
    private var lastEjectAt = 0L
    private var lastCountedAt = 0L
    private val recentEjects = ArrayDeque<Long>()
    private val rect = Rect()

    private val evaluateRunnable = Runnable {
        evaluatePending = false
        evaluate()
    }
    private val watchdogRunnable = Runnable { scheduleEvaluate(0L) }

    override fun onServiceConnected() {
        prefs = Prefs.of(this)
        cover = TabCover(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !::prefs.isInitialized) return
        val target = Targets.forPackage(event.packageName) ?: return
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) onScrolled(event, target)
        val delay = if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) FAST_EVAL_MS else EVAL_DELAY_MS
        scheduleEvaluate(delay)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown()
        super.onDestroy()
    }

    private fun shutdown() {
        handler.removeCallbacksAndMessages(null)
        evaluatePending = false
        viewer = null
        if (::cover.isInitialized) cover.hide()
    }

    /** Coalesces bursts of content-changed events into one evaluation. */
    private fun scheduleEvaluate(delayMs: Long) {
        if (evaluatePending) return
        evaluatePending = true
        handler.postDelayed(evaluateRunnable, delayMs)
    }

    private fun evaluate() {
        handler.removeCallbacks(watchdogRunnable)

        val root = rootInActiveWindow
        val target = Targets.forPackage(root?.packageName)
        if (root == null || target == null || Prefs.isPaused(prefs)) {
            cover.hide()
            viewer = null
            return
        }

        val w = resources.displayMetrics.widthPixels
        val h = resources.displayMetrics.heightPixels

        // 1) Hide the bottom-nav tab.
        val tab = if (Prefs.flag(prefs, target.keyHideTab)) findTab(root, target, w, h) else null
        if (tab != null) cover.show(tab, coverColor(target)) else cover.hide()

        // 2) Kick out of the full-screen player.
        val allowOne = Prefs.flag(prefs, target.keyAllowOne)
        if (Prefs.flag(prefs, target.keyBlock) && isViewerOpen(root, target, w, h)) {
            val v = viewer
            if (v == null || v.pkg != target.pkg) viewer = Viewer(target.pkg, SystemClock.uptimeMillis())
            if (!allowOne) eject(target)
        } else {
            viewer = null
        }

        // Keep re-checking while something is on screen: hides the cover when you leave the app
        // (events from other apps never reach us) and retries Back if the first one didn't exit.
        if (cover.isShowing || (viewer != null && !allowOne)) {
            handler.postDelayed(watchdogRunnable, WATCHDOG_MS)
        }
    }

    /** "Allow one" mode: the first item may play; moving to another item ejects. */
    private fun onScrolled(event: AccessibilityEvent, target: Target) {
        val v = viewer ?: return
        if (v.pkg != target.pkg || Prefs.isPaused(prefs)) return
        if (!Prefs.flag(prefs, target.keyBlock) || !Prefs.flag(prefs, target.keyAllowOne)) return

        val source = event.source ?: return
        source.getBoundsInScreen(rect)
        // Ignore smaller scrollers inside the player (comments sheet, captions, carousels).
        if (rect.height() < resources.displayMetrics.heightPixels * FULLSCREEN_RATIO) return

        val index = event.fromIndex
        if (index >= 0) {
            if (v.baselineIndex < 0) v.baselineIndex = index
            else if (index != v.baselineIndex) eject(target)
        } else if (SystemClock.uptimeMillis() - v.enteredAt > ALLOW_ONE_GRACE_MS) {
            eject(target)
        }
    }

    private fun eject(target: Target) {
        val now = SystemClock.uptimeMillis()
        if (now - lastEjectAt < EJECT_COOLDOWN_MS) return
        lastEjectAt = now

        while (recentEjects.isNotEmpty() && now - recentEjects.first() > LOOP_WINDOW_MS) recentEjects.removeFirst()
        recentEjects.addLast(now)

        if (recentEjects.size >= LOOP_MAX_BACKS) {
            // Back isn't getting us out (unusual navigation stack). Go Home instead of looping.
            recentEjects.clear()
            performGlobalAction(GLOBAL_ACTION_HOME)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }

        if (now - lastCountedAt > COUNT_DEBOUNCE_MS) {
            lastCountedAt = now
            Prefs.incrementBlocked(prefs)
            Toast.makeText(this, getString(R.string.toast_blocked, target.label), Toast.LENGTH_SHORT).show()
        }
    }

    private fun isViewerOpen(root: AccessibilityNodeInfo, target: Target, w: Int, h: Int): Boolean {
        for (id in target.viewerIds) {
            for (node in root.findAccessibilityNodeInfosByViewId(id)) {
                if (!node.isVisibleToUser) continue
                node.getBoundsInScreen(rect)
                // Must be (near) full screen: protects against a hidden/cached player or an inline preview.
                if (rect.height() >= h * FULLSCREEN_RATIO && rect.width() >= w * FULLSCREEN_RATIO) return true
            }
        }
        return false
    }

    private fun findTab(root: AccessibilityNodeInfo, target: Target, w: Int, h: Int): Rect? {
        val candidates = ArrayList<AccessibilityNodeInfo>()
        for (id in target.tabIds) candidates += root.findAccessibilityNodeInfosByViewId(id)
        if (candidates.isEmpty()) {
            for (label in target.tabLabels) {
                // Matches text and content description by substring; keep exact matches only
                // so a video titled "...Shorts..." never qualifies.
                root.findAccessibilityNodeInfosByText(label).filterTo(candidates) {
                    it.contentDescription?.toString().equals(label, ignoreCase = true) ||
                        it.text?.toString().equals(label, ignoreCase = true)
                }
            }
        }
        for (node in candidates) {
            val tab = narrowClickableAncestor(node, w) ?: node
            if (!tab.isVisibleToUser) continue
            tab.getBoundsInScreen(rect)
            if (rect.isEmpty) continue
            if (rect.top < h * BOTTOM_NAV_RATIO) continue // must sit in the bottom nav bar
            if (rect.width() > w / 2) continue
            return Rect(rect)
        }
        return null
    }

    /** The tab's tappable container (the label itself is often a non-clickable child). */
    private fun narrowClickableAncestor(node: AccessibilityNodeInfo, w: Int): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        repeat(4) {
            val cur = n ?: return null
            if (cur.isClickable) {
                cur.getBoundsInScreen(rect)
                return if (rect.width() <= w / 2) cur else null
            }
            n = cur.parent
        }
        return null
    }

    private fun coverColor(t: Target): Int {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return if (night) t.navColorDark else t.navColorLight
    }

    private companion object {
        const val EVAL_DELAY_MS = 120L
        const val FAST_EVAL_MS = 40L
        const val WATCHDOG_MS = 400L
        const val FULLSCREEN_RATIO = 0.6f
        const val BOTTOM_NAV_RATIO = 0.7f
        const val EJECT_COOLDOWN_MS = 700L
        const val LOOP_WINDOW_MS = 4000L
        const val LOOP_MAX_BACKS = 5
        const val COUNT_DEBOUNCE_MS = 3000L
        const val ALLOW_ONE_GRACE_MS = 1500L
    }
}
