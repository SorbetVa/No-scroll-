package app.noscroll.core

import kotlin.math.abs

/** Décide quoi bloquer dans une application, en se souvenant d'où vient la vidéo affichée. */
class Session {
    private var fromConversation = false
    private var otherSince: Long? = null
    private var viewerSince: Long? = null
    private var baseline: Int? = null
    private var travelled = 0
    private var scrolledAway = false
    private var sheet = false
    private var home = false

    /** Depuis quand une autre vidéo est partiellement visible. */
    private var straddlingSince: Long? = null

    /** Zone du lecteur affiché, s'il y en a un. */
    var viewer: Box? = null
        private set

    fun onScreen(rules: Rules, screen: Screen, now: Long): Action {
        if (!rules.blocked) {
            clear()
            return Action.Nothing
        }
        when (screen) {
            Screen.Conversation -> {
                clear()
                fromConversation = true
                return Action.Nothing
            }
            Screen.Other -> {
                viewer = null
                if (otherSince == null) otherSince = now
                return Action.Nothing
            }
            is Screen.Viewer -> {
                // Un court écran de chargement avant la vidéo est toléré.
                val gap = otherSince
                if (gap != null && now - gap > MAX_GAP_MS) clear()
                otherSince = null
                if (viewerSince == null) viewerSince = now
                viewer = screen.box
                sheet = screen.sheet
                home = screen.home
                straddlingSince?.let { if (now - it >= STRADDLE_MS) scrolledAway = true }
                return decide(rules)
            }
        }
    }

    /** Le lecteur a défilé. [first] et [last] sont les pages visibles, -1 si l'application ne les donne pas. */
    fun onViewerScroll(rules: Rules, first: Int, last: Int, deltaY: Int, now: Long): Action {
        val since = viewerSince
        if (viewer == null || since == null) return Action.Nothing
        val start = baseline
        // Le premier signal donne la page de départ : le bouclier empêche l'utilisateur de défiler avant.
        if (now - since < SETTLE_MS) {
            if (first >= 0) baseline = first
        } else if (first >= 0 && start == null) {
            baseline = first
        } else if (first >= 0 && start != null) {
            if (first > start || (last in 0 until start)) scrolledAway = true
            val straddling = first < start || last > start
            straddlingSince = if (straddling) straddlingSince ?: now else null
        } else {
            travelled += deltaY
            if (abs(travelled) > MAX_TRAVEL_PX) scrolledAway = true
        }
        return decide(rules)
    }

    private fun decide(rules: Rules): Action {
        val box = viewer ?: return Action.Nothing
        val allowed = !rules.blocked || (if (fromConversation) rules.allowReceived else rules.allowFirst)
        return when {
            !allowed || scrolledAway -> Action.Veil(box, home)
            sheet -> Action.Nothing
            else -> Action.Shield(box)
        }
    }

    private fun clear() {
        fromConversation = false
        otherSince = null
        viewerSince = null
        baseline = null
        travelled = 0
        scrolledAway = false
        straddlingSince = null
        viewer = null
        sheet = false
        home = false
    }

    companion object {
        const val MAX_GAP_MS = 1500L
        /** Un glissement parti avant la pose du bouclier : la vidéo obtenue devient la première. */
        const val SETTLE_MS = 2000L
        const val STRADDLE_MS = 250L
        const val MAX_TRAVEL_PX = 300
    }
}
