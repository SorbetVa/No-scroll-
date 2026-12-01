package app.noscroll.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import app.noscroll.BuildConfig
import app.noscroll.MainActivity
import app.noscroll.R
import app.noscroll.Settings
import app.noscroll.core.Action
import app.noscroll.core.Box
import app.noscroll.core.Detector
import app.noscroll.core.Screen
import app.noscroll.core.ScreenView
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
    private var interval = SLOW_SCAN_MS
    private var quit = false
    private var deepUntil = 0L
    private var misses = 0
    private var burstUntil = 0L

    /** Tant que le voile est affiché : le service ne reçoit rien des autres applis, donc on revérifie. */
    private val recheck = Runnable { scan() }
    private val settledScan = Runnable { scan() }
    private val delayedScan = Runnable { scanPending = false; scan() }

    /** Juste après un changement d'écran, on guette l'arrivée du lecteur sans attendre le prochain signal. */
    private val burst = Runnable { scan() }

    override fun onServiceConnected() {
        settings = Settings(this)
        overlay = BlockOverlay(this, onLeave = ::leave, onTap = ::forward)
        if (returnToApp) {
            returnToApp = false
            startActivity(
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (!::overlay.isInitialized || !settings.consent) return
        val app = TargetApp.of(event.packageName) ?: return
        if (!settings.blocked(app)) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> onScroll(app, event)
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                burstUntil = SystemClock.uptimeMillis() + BURST_MS
                return scan()
            }
        }
        requestScan()
    }

    override fun onInterrupt() = hide()

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (::overlay.isInitialized) overlay.hide()
        super.onDestroy()
    }

    private fun requestScan() {
        if (scanPending) return
        val wait = lastScan + interval - SystemClock.uptimeMillis()
        if (wait <= 0) return scan()
        scanPending = true
        handler.postDelayed(delayedScan, wait)
    }

    private fun scan() {
        // Sauf settledScan : sinon un arrêt entre deux vidéos passerait inaperçu.
        listOf(delayedScan, recheck, burst).forEach(handler::removeCallbacks)
        scanPending = false
        lastScan = SystemClock.uptimeMillis()
        if (!settings.consent || shadeOpen()) return hide()
        val root = foregroundRoot()
        if (root == null) {
            // Android ne donne parfois pas la fenêtre un court instant : on garde la protection.
            if (++misses > MAX_MISSES) return hide()
            handler.postDelayed(recheck, FAST_SCAN_MS)
            return
        }
        misses = 0
        val app = TargetApp.of(root.packageName)
        // Application quittée : sa session ne doit pas reprendre comme si de rien n'était.
        for ((other, session) in sessions) if (other != app) session.onScreen(settings.rules(other), Screen.Other, lastScan)
        if (app == null) return hide()
        val rules = settings.rules(app)
        if (!rules.blocked) {
            sessions.getValue(app).onScreen(rules, Screen.Other, lastScan)
            return hide()
        }
        val screen = Detector.detect(app, LiveScreen(root, deep = lastScan < deepUntil))
        if (screen is Screen.Viewer && screen.sheet) deepUntil = lastScan + DEEP_MS
        apply(app, sessions.getValue(app).onScreen(rules, screen, lastScan))
        val now = SystemClock.uptimeMillis()
        trace { "scan $screen ${now - lastScan}ms" }
        // Cadence rapide tant qu'un lecteur peut surgir ; lente quand il est déjà là ou que l'analyse est lourde.
        interval = if (Detector.isFast(app) && screen !is Screen.Viewer) EVENT_SCAN_MS else SLOW_SCAN_MS
        if (screen !is Screen.Viewer && now < burstUntil) handler.postDelayed(burst, if (Detector.isFast(app)) FAST_SCAN_MS else SLOW_SCAN_MS)
    }

    private fun onScroll(app: TargetApp, event: AccessibilityEvent) {
        val session = sessions.getValue(app)
        val viewer = session.viewer ?: return
        val source = event.source ?: return
        val id = source.viewIdResourceName?.substringAfter(":id/")
        val parentId = source.parent?.viewIdResourceName?.substringAfter(":id/")
        if (!Detector.isViewerScroll(app, id, parentId, source.box(), viewer)) return
        trace { "scroll $id from=${event.fromIndex} to=${event.toIndex}" }
        val deltaY = if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaY else 0
        val action = session.onViewerScroll(
            settings.rules(app), event.fromIndex, event.toIndex, deltaY, event.eventTime,
        )
        if (action is Action.Veil) return apply(app, action)
        // Revérifie une fois le doigt relevé, au cas où la liste s'arrête entre deux vidéos.
        handler.removeCallbacks(settledScan)
        handler.postDelayed(settledScan, Session.STRADDLE_MS + 30)
    }

    private fun apply(app: TargetApp, action: Action) {
        when (action) {
            Action.Nothing -> return hide()
            is Action.Veil -> {
                // Sur le fil principal de TikTok, revenir en arrière ne mène nulle part.
                quit = action.home
                overlay.veil(action.box, if (quit) getString(R.string.app_tiktok) else null)
            }
            // Clavier ouvert : l'utilisateur écrit un commentaire.
            is Action.Shield -> if (keyboardOpen()) return hide() else overlay.shield(action.box)
        }
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, RECHECK_MS)
    }

    private fun hide() {
        handler.removeCallbacks(recheck)
        overlay.hide()
    }

    private fun leave() {
        performGlobalAction(if (quit) GLOBAL_ACTION_HOME else GLOBAL_ACTION_BACK)
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, RECHECK_MS)
    }

    /** Fenêtre d'application au premier plan, sans compter notre propre voile. */
    private fun foregroundRoot(): AccessibilityNodeInfo? {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val top = apps.firstOrNull { it.isFocused } ?: apps.maxByOrNull { it.layer } ?: return null
        return top.root
    }

    /** Volet de notifications ouvert : ne rien poser par-dessus. */
    private fun shadeOpen() = windows.any { it.type == AccessibilityWindowInfo.TYPE_SYSTEM && it.isFocused }

    private fun keyboardOpen() = windows.any { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }

    /** Rejoue dans l'application, au même endroit, un toucher que l'utilisateur vient de faire sur le bouclier. */
    private fun forward(x: Int, y: Int, long: Boolean) {
        overlay.letThrough(true)
        // Le temps que le bouclier devienne perméable.
        handler.postDelayed({
            val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
            val stroke = GestureDescription.StrokeDescription(path, 0, if (long) LONG_PRESS_MS else TAP_MS)
            val done = object : GestureResultCallback() {
                override fun onCompleted(description: GestureDescription?) = finish("fait")
                override fun onCancelled(description: GestureDescription?) = finish("annulé")
            }
            if (!dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), done, handler)) finish("refusé")
        }, FRAMES_MS)
    }

    private fun finish(result: String) {
        trace { "toucher $result" }
        overlay.letThrough(false)
        val now = SystemClock.uptimeMillis()
        burstUntil = now + BURST_MS
        // Seul un toucher transmis peut ouvrir un panneau.
        deepUntil = now + DEEP_MS
        requestScan()
    }

    private class LiveScreen(private val root: AccessibilityNodeInfo, override val deep: Boolean) : ScreenView {
        override val box = root.box()

        override fun byId(id: String): List<UiNode> =
            root.findAccessibilityNodeInfosByViewId("${root.packageName}:id/$id").map { it.copy(emptyList()) }

        override val tree by lazy {
            var budget = MAX_NODES
            fun visit(n: AccessibilityNodeInfo, depth: Int): UiNode {
                budget--
                val children = ArrayList<UiNode>()
                if (depth < MAX_DEPTH && n.isVisibleToUser) {
                    for (i in 0 until n.childCount) {
                        if (budget <= 0) break
                        n.getChild(i)?.let { children += visit(it, depth + 1) }
                    }
                }
                return n.copy(children)
            }
            visit(root, 0)
        }
    }

    /** Structure seulement, jamais de texte, et uniquement dans la version de test. */
    private inline fun trace(message: () -> String) {
        if (BuildConfig.DEBUG) Log.d("NoScroll", message())
    }

    companion object {
        /** Posé quand l'utilisateur part activer le service depuis NoScroll. */
        var returnToApp = false

        private const val FAST_SCAN_MS = 50L
        private const val EVENT_SCAN_MS = 100L
        private const val SLOW_SCAN_MS = 200L
        private const val BURST_MS = 1200L
        private const val RECHECK_MS = 250L
        private const val TAP_MS = 60L
        private const val LONG_PRESS_MS = 700L
        private const val FRAMES_MS = 100L
        private const val DEEP_MS = 4000L
        private const val MAX_MISSES = 10
        private const val MAX_NODES = 1500
        private const val MAX_DEPTH = 50

        private fun AccessibilityNodeInfo.box() = Rect().also(::getBoundsInScreen).run { Box(left, top, right, bottom) }

        private fun AccessibilityNodeInfo.copy(children: List<UiNode>): UiNode {
            val box = box()
            @Suppress("DEPRECATION") // Seule mesure non rognée aux bords de l'écran.
            val full = Rect().also(::getBoundsInParent).height()
            return UiNode(
                id = viewIdResourceName?.substringAfter(":id/"),
                cls = className?.toString().orEmpty(),
                box = box,
                fullHeight = if (full > 0) full else box.height,
                visible = isVisibleToUser,
                scrollable = isScrollable,
                editable = isEditable,
                clickable = isClickable,
                children = children,
            )
        }
    }
}
