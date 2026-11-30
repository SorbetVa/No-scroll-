package app.noscroll.service

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.noscroll.BuildConfig
import app.noscroll.Settings
import app.noscroll.core.Box
import app.noscroll.core.Detector
import app.noscroll.core.Mode
import app.noscroll.core.Session
import app.noscroll.core.TargetApp
import app.noscroll.core.UiNode

class BlockerService : AccessibilityService() {
    private lateinit var settings: Settings
    private lateinit var overlay: BlockOverlay
    private val handler = Handler(Looper.getMainLooper())
    private val sessions = TargetApp.entries.associateWith { Session() }
    private var lastScan = 0L
    private var scanPending = false

    /** Tant que le voile est affiché : le service ne reçoit rien des autres applis, donc on revérifie. */
    private val recheck = Runnable { scan() }
    private val settledScan = Runnable { scan() }
    private val delayedScan = Runnable { scanPending = false; scan() }

    override fun onServiceConnected() {
        settings = Settings(this)
        overlay = BlockOverlay(this, onLeave = ::leave)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!::overlay.isInitialized || !settings.consent) return
        val app = TargetApp.of(event.packageName) ?: return
        if (settings.mode(app) == Mode.OFF) return
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED) onScroll(app, event)
        requestScan(urgent = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
    }

    override fun onInterrupt() = hide()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::overlay.isInitialized) overlay.hide()
        super.onDestroy()
    }

    private fun requestScan(urgent: Boolean) {
        if (urgent) return scan()
        if (scanPending) return
        scanPending = true
        val wait = (lastScan + SCAN_INTERVAL_MS - SystemClock.uptimeMillis()).coerceAtLeast(0)
        handler.postDelayed(delayedScan, wait)
    }

    private fun scan() {
        handler.removeCallbacks(delayedScan)
        handler.removeCallbacks(recheck)
        scanPending = false
        lastScan = SystemClock.uptimeMillis()
        val root = foregroundRoot()
        val app = TargetApp.of(root?.packageName)
        if (root == null || app == null || !settings.consent) return hide()
        val mode = settings.mode(app)
        if (mode == Mode.OFF) return hide()
        val screen = Detector.detect(app, snapshot(root))
        trace { "scan $screen" }
        apply(sessions.getValue(app).onScreen(mode, screen, lastScan))
    }

    private fun onScroll(app: TargetApp, event: AccessibilityEvent) {
        val source = event.source
        trace { "scroll src=${source?.viewIdResourceName} cls=${event.className} from=${event.fromIndex} to=${event.toIndex} y=${event.scrollY}" }
        if (source == null) return
        val root = foregroundRoot() ?: return
        val screen = Rect().also(root::getBoundsInScreen).toBox()
        // Ne compte que le lecteur : ni les commentaires ni les carrousels.
        if (!Detector.isLarge(Rect().also(source::getBoundsInScreen).toBox(), screen)) return
        val deltaY = if (android.os.Build.VERSION.SDK_INT >= 28) event.scrollDeltaY else 0
        val mode = settings.mode(app)
        val box = sessions.getValue(app).onViewerScroll(mode, event.fromIndex, event.toIndex, deltaY, SystemClock.uptimeMillis())
        if (box != null) return apply(box)
        // Revérifie une fois le doigt relevé, au cas où la liste s'arrête entre deux vidéos.
        handler.removeCallbacks(settledScan)
        handler.postDelayed(settledScan, Session.STRADDLE_MS + 100)
    }

    private fun apply(box: Box?) {
        if (box == null || box.width <= 0 || box.height <= 0) return hide()
        overlay.show(box)
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, RECHECK_MS)
    }

    private fun hide() {
        handler.removeCallbacks(recheck)
        overlay.hide()
    }

    private fun leave() {
        performGlobalAction(GLOBAL_ACTION_BACK)
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, RECHECK_MS)
    }

    /** Fenêtre d'application au premier plan, sans compter notre propre voile. */
    private fun foregroundRoot(): AccessibilityNodeInfo? {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val top = apps.firstOrNull { it.isFocused } ?: apps.maxByOrNull { it.layer } ?: return null
        return top.root
    }

    private fun snapshot(root: AccessibilityNodeInfo): UiNode {
        var budget = MAX_NODES
        fun copy(n: AccessibilityNodeInfo, depth: Int): UiNode {
            budget--
            val children = ArrayList<UiNode>()
            if (depth < MAX_DEPTH && n.isVisibleToUser) {
                for (i in 0 until n.childCount) {
                    if (budget <= 0) break
                    n.getChild(i)?.let { children += copy(it, depth + 1) }
                }
            }
            return UiNode(
                id = n.viewIdResourceName?.substringAfter(":id/"),
                cls = n.className?.toString().orEmpty(),
                box = Rect().also(n::getBoundsInScreen).toBox(),
                visible = n.isVisibleToUser,
                scrollable = n.isScrollable,
                editable = n.isEditable,
                children = children,
            )
        }
        return copy(root, 0)
    }

    /** Structure seulement, jamais de texte, et uniquement dans la version de test. */
    private inline fun trace(message: () -> String) {
        if (BuildConfig.DEBUG) Log.d("NoScroll", message())
    }

    private fun Rect.toBox() = Box(left, top, right, bottom)

    private companion object {
        const val SCAN_INTERVAL_MS = 200L
        const val RECHECK_MS = 400L
        const val MAX_NODES = 1500
        const val MAX_DEPTH = 50
    }
}
