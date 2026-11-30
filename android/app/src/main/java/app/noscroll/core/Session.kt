package app.noscroll.core

/** Décide quoi bloquer dans une application, en se souvenant d'où vient la vidéo affichée. */
class Session {
    private var fromConversation = false
    private var otherSince: Long? = null
    private var viewerSince: Long? = null
    private var baseline: Int? = null
    private var travelled = 0
    private var scrolledAway = false

    /** Depuis quand une autre vidéo est partiellement visible. */
    private var straddlingSince: Long? = null
    private var viewer: Box? = null

    /** Zone à couvrir, ou null s'il ne faut rien bloquer. */
    fun onScreen(mode: Mode, screen: Screen, now: Long): Box? {
        if (mode == Mode.OFF) return null
        when (screen) {
            Screen.Conversation -> {
                clear()
                fromConversation = true
                return null
            }
            Screen.Other -> {
                viewer = null
                if (otherSince == null) otherSince = now
                return null
            }
            is Screen.Viewer -> {
                // Un court écran de chargement entre la conversation et la vidéo est toléré.
                val gap = otherSince
                if (gap != null && now - gap > MAX_GAP_MS) clear()
                otherSince = null
                if (viewerSince == null) viewerSince = now
                viewer = screen.box
                straddlingSince?.let { if (now - it >= STRADDLE_MS) scrolledAway = true }
                return decide(mode)
            }
        }
    }

    /** Le lecteur a défilé. [first] et [last] sont les pages visibles, -1 si l'application ne les donne pas. */
    fun onViewerScroll(mode: Mode, first: Int, last: Int, deltaY: Int, now: Long): Box? {
        val since = viewerSince
        if (viewer == null || since == null) return null
        if (now - since < SETTLE_MS) {
            if (first >= 0) baseline = first
        } else if (first >= 0) {
            val start = baseline ?: 0
            if (first > start || (last in 0 until start)) scrolledAway = true
            val straddling = first < start || last > start
            straddlingSince = if (straddling) straddlingSince ?: now else null
        } else {
            travelled += deltaY
            if (kotlin.math.abs(travelled) > MAX_TRAVEL_PX) scrolledAway = true
        }
        return decide(mode)
    }

    private fun decide(mode: Mode): Box? {
        val allowed = mode == Mode.OFF || (mode == Mode.SCROLL && fromConversation && !scrolledAway)
        return if (allowed) null else viewer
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
    }

    companion object {
        const val MAX_GAP_MS = 1500L
        const val SETTLE_MS = 800L
        const val STRADDLE_MS = 500L
        const val MAX_TRAVEL_PX = 300
    }
}
