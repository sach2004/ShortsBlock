package dev.ashwin.shortsblock

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * The blocking engine.
 *
 *  Hide tab   Finds the Shorts/Reels tab in the bottom bar and covers it ([TabCover]).
 *  Block      If the full-screen player is visible, presses Back.
 *  Allow one  Lets the player open (a Reel from DMs, a shared Short) and presses Back only
 *             when you swipe to the next item.
 *
 * Privacy:  the app has no INTERNET permission; node trees are inspected in memory and dropped.
 * Scope:    [applyScope] narrows the system-level package filter to the apps you've enabled,
 *           and to nothing at all while paused or when every switch is off.
 * Battery:  text-only content changes (video timers, view counts) are ignored, evaluations are
 *           coalesced, the cached tab node is re-validated with one small IPC instead of a tree
 *           search, and everything stops while the screen is off.
 */
class BlockerService : AccessibilityService(), SharedPreferences.OnSharedPreferenceChangeListener {

    private class Viewer(val pkg: String, val enteredAt: Long) {
        var baselineIndex = -1
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var cover: TabCover
    private lateinit var notice: BlockedNotice

    private var viewer: Viewer? = null
    private var cachedTab: AccessibilityNodeInfo? = null
    private var evaluatePending = false
    private var pendingDueAt = 0L
    private var lastEjectAt = 0L
    private var lastCountedAt = 0L
    private val recentEjects = ArrayDeque<Long>()
    private val rect = Rect()
    private var screenOn = true
    private var receiverRegistered = false

    private val evaluateRunnable = Runnable {
        evaluatePending = false
        evaluate()
    }
    private val watchdogRunnable = Runnable { watchdog() }
    private val pauseEndRunnable = Runnable { applyScope() }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    idle()
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    // Handler delays don't advance in deep sleep, so a pause may have ended while asleep.
                    applyScope()
                }
            }
        }
    }

    // Lifecycle

    override fun onServiceConnected() {
        prefs = Prefs.of(this)
        cover = TabCover(this)
        notice = BlockedNotice(this)
        prefs.registerOnSharedPreferenceChangeListener(this)

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
        receiverRegistered = true
        applyScope()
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
        cachedTab = null
        if (::cover.isInitialized) cover.hide()
        if (::notice.isInitialized) notice.hide()
        if (::prefs.isInitialized) prefs.unregisterOnSharedPreferenceChangeListener(this)
        if (receiverRegistered) {
            try {
                unregisterReceiver(screenReceiver)
            } catch (_: IllegalArgumentException) {
            }
            receiverRegistered = false
        }
    }

    /** Stop all work and remove anything drawn. Used when the screen is off, paused, or out of scope. */
    private fun idle() {
        handler.removeCallbacks(evaluateRunnable)
        handler.removeCallbacks(watchdogRunnable)
        evaluatePending = false
        viewer = null
        cachedTab = null
        if (::cover.isInitialized) cover.hide()
    }

    // Least-privilege scope

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (key != null && key in Prefs.STAT_KEYS) return
        applyScope()
    }

    /**
     * Narrows what Android delivers to this service to exactly what the current settings need.
     * An empty packageNames list would mean "every app", so the fallback is our own package.
     */
    private fun applyScope() {
        if (!::prefs.isInitialized) return
        handler.removeCallbacks(pauseEndRunnable)
        if (Prefs.hasExpiredPause(prefs)) {
            Prefs.resume(prefs) // triggers this method again via the listener
            return
        }
        val info = serviceInfo ?: return
        val paused = Prefs.isPaused(prefs)
        val active = if (paused) emptyList() else Targets.ALL.filter {
            Prefs.flag(prefs, it.keyBlock) || Prefs.flag(prefs, it.keyHideTab)
        }

        info.packageNames = if (active.isEmpty()) arrayOf(packageName) else active.map { it.pkg }.toTypedArray()

        var types = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (active.isNotEmpty()) types = types or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        if (active.any { Prefs.flag(prefs, it.keyBlock) && Prefs.flag(prefs, it.keyAllowOne) }) {
            types = types or AccessibilityEvent.TYPE_VIEW_SCROLLED
        }
        info.eventTypes = types
        serviceInfo = info

        if (active.isEmpty()) idle()
        if (paused) {
            val wait = (Prefs.pauseUntil(prefs) - System.currentTimeMillis()).coerceAtLeast(0L)
            handler.postDelayed(pauseEndRunnable, wait + 250L)
        }
    }

    // Events

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !::prefs.isInitialized || !screenOn) return
        val target = Targets.forPackage(event.packageName) ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> onScrolled(event, target)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                cachedTab = null
                scheduleEvaluate(FAST_EVAL_MS)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> {
                val types = event.contentChangeTypes
                // Video timers, like counts and captions only change text. They can't open a player
                // or move the tab, so skip them: this is the bulk of all events during playback.
                if (types != 0 && (types and STRUCTURAL_CHANGES) == 0) return
                scheduleEvaluate(EVAL_DELAY_MS)
            }
        }
    }

    /** Coalesces bursts into one evaluation; a sooner request (window change) pulls it forward. */
    private fun scheduleEvaluate(delayMs: Long) {
        val due = SystemClock.uptimeMillis() + delayMs
        if (evaluatePending && due >= pendingDueAt) return
        handler.removeCallbacks(evaluateRunnable)
        evaluatePending = true
        pendingDueAt = due
        handler.postAtTime(evaluateRunnable, due)
    }

    private fun evaluate() {
        if (!screenOn) return
        handler.removeCallbacks(watchdogRunnable)

        val root = rootInActiveWindow
        val target = Targets.forPackage(root?.packageName)
        if (root == null || target == null || Prefs.isPaused(prefs)) {
            leaveTarget()
            return
        }

        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val h = dm.heightPixels
        val now = SystemClock.uptimeMillis()

        // 1) Tab cover
        if (Prefs.flag(prefs, target.keyHideTab)) {
            val r = locateTab(root, target, w, h)
            if (r != null) cover.show(r, coverColor(target)) else cover.hide()
        } else {
            cover.hide()
            cachedTab = null
        }

        // 2) Player
        val blockOn = Prefs.flag(prefs, target.keyBlock)
        val allowOne = blockOn && Prefs.flag(prefs, target.keyAllowOne)
        if (blockOn && isViewerOpen(root, target, w, h)) {
            val v = viewer
            if (v == null || v.pkg != target.pkg) viewer = Viewer(target.pkg, now)
            if (!allowOne) eject(target)
        } else {
            viewer = null
        }

        // Re-check while something is on screen: removes the cover the moment you leave the app
        // (events from other apps never reach us) and retries Back if the first press didn't exit.
        if (cover.isShowing || (viewer != null && !allowOne)) {
            handler.postDelayed(watchdogRunnable, WATCHDOG_MS)
        }
    }

    /** Cheap periodic check: one root lookup plus, at most, one node refresh. No tree searches. */
    private fun watchdog() {
        if (!screenOn) return
        val target = Targets.forPackage(rootInActiveWindow?.packageName)
        if (target == null || Prefs.isPaused(prefs)) {
            leaveTarget()
            return
        }
        val v = viewer
        if (v != null && !Prefs.flag(prefs, target.keyAllowOne)) {
            scheduleEvaluate(0L) // still in the player: evaluate (and press Back) again
            return
        }
        if (cover.isShowing) {
            val node = cachedTab
            if (node == null || !node.refresh() || !node.isVisibleToUser) {
                cover.hide()
                cachedTab = null
                scheduleEvaluate(0L)
                return
            }
            handler.postDelayed(watchdogRunnable, WATCHDOG_MS)
        }
    }

    private fun leaveTarget() {
        handler.removeCallbacks(watchdogRunnable)
        viewer = null
        cachedTab = null
        cover.hide()
    }

    // Allow-one

    private fun onScrolled(event: AccessibilityEvent, target: Target) {
        val v = viewer ?: return
        if (v.pkg != target.pkg || Prefs.isPaused(prefs)) return
        if (!Prefs.flag(prefs, target.keyBlock) || !Prefs.flag(prefs, target.keyAllowOne)) return

        val source = event.source ?: return
        source.getBoundsInScreen(rect)
        // Ignore smaller scrollers inside the player: comments sheet, captions, carousels.
        if (rect.height() < resources.displayMetrics.heightPixels * FULLSCREEN_RATIO) return

        val index = event.fromIndex
        if (index >= 0) {
            if (v.baselineIndex < 0) v.baselineIndex = index
            else if (index != v.baselineIndex) eject(target)
        } else if (SystemClock.uptimeMillis() - v.enteredAt > ALLOW_ONE_GRACE_MS) {
            eject(target)
        }
    }

    // Actions

    private fun eject(target: Target) {
        val now = SystemClock.uptimeMillis()
        if (now - lastEjectAt < EJECT_COOLDOWN_MS) return
        lastEjectAt = now

        while (recentEjects.isNotEmpty() && now - recentEjects.first() > LOOP_WINDOW_MS) recentEjects.removeFirst()
        recentEjects.addLast(now)

        if (recentEjects.size >= LOOP_MAX_BACKS) {
            // Back isn't getting us out (unusual navigation stack). Go Home rather than loop.
            recentEjects.clear()
            performGlobalAction(GLOBAL_ACTION_HOME)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }

        if (now - lastCountedAt > COUNT_DEBOUNCE_MS) {
            lastCountedAt = now
            Prefs.recordBlock(prefs)
            if (Prefs.flag(prefs, Prefs.NOTICE)) notice.show(getString(R.string.notice_blocked, target.label))
            if (Prefs.flag(prefs, Prefs.HAPTIC)) tick()
        }
    }

    @Suppress("DEPRECATION")
    private fun tick() {
        val vibrator = getSystemService(Vibrator::class.java) ?: return
        if (!vibrator.hasVibrator()) return
        val effect = if (Build.VERSION.SDK_INT >= 29) {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        } else {
            VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE)
        }
        // USAGE_TOUCH respects the system "touch feedback" setting.
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            vibrator.vibrate(effect)
        }
    }

    // Detection

    private fun isViewerOpen(root: AccessibilityNodeInfo, target: Target, w: Int, h: Int): Boolean {
        for (id in target.viewerIds) {
            for (node in root.findAccessibilityNodeInfosByViewId(id)) {
                if (!node.isVisibleToUser) continue
                node.getBoundsInScreen(rect)
                // Must be (near) full screen: rules out a cached/hidden player or an inline preview.
                if (rect.height() >= h * FULLSCREEN_RATIO && rect.width() >= w * FULLSCREEN_RATIO) return true
            }
        }
        return false
    }

    private fun locateTab(root: AccessibilityNodeInfo, target: Target, w: Int, h: Int): Rect? {
        // Fast path: re-validate last time's node (one small IPC instead of a whole-tree search).
        cachedTab?.let { node ->
            if (node.refresh() && node.isVisibleToUser) {
                node.getBoundsInScreen(rect)
                if (isPlausibleTab(rect, w, h)) return Rect(rect)
            }
            cachedTab = null
        }

        val candidates = ArrayList<AccessibilityNodeInfo>()
        for (id in target.tabIds) candidates += root.findAccessibilityNodeInfosByViewId(id)
        if (candidates.isEmpty()) {
            for (label in target.tabLabels) {
                // Substring match on text + content description; keep exact matches only,
                // so a video titled "…Shorts…" can never qualify.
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
            if (!isPlausibleTab(rect, w, h)) continue
            cachedTab = tab
            return Rect(rect)
        }
        return null
    }

    /** Bottom-nav sized and positioned. Anything else is never covered. */
    private fun isPlausibleTab(r: Rect, w: Int, h: Int): Boolean =
        !r.isEmpty && r.top >= h * BOTTOM_NAV_RATIO && r.width() <= w / 2 && r.height() <= h / 6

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
        const val EVAL_DELAY_MS = 150L
        const val FAST_EVAL_MS = 40L
        const val WATCHDOG_MS = 500L
        const val FULLSCREEN_RATIO = 0.6f
        const val BOTTOM_NAV_RATIO = 0.7f
        const val EJECT_COOLDOWN_MS = 700L
        const val LOOP_WINDOW_MS = 4000L
        const val LOOP_MAX_BACKS = 5
        const val COUNT_DEBOUNCE_MS = 3000L
        const val ALLOW_ONE_GRACE_MS = 1500L

        /** Content changes that can actually open a player or move the tab. */
        const val STRUCTURAL_CHANGES = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE or
            AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_TITLE or
            AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_APPEARED or
            AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED
    }
}
