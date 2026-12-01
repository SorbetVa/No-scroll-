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

    /** Depuis quand une autre vidéo est partiellement visible. */
    private var straddlingSince: Long? = null

    /** Après une tentative de défilement, rouvrir le flux ne redonne pas une « première » vidéo. */
    private var feedBlockedUntil = Long.MIN_VALUE

    /** Zone du lecteur affiché, s'il y en a un. */
    var viewer: Box? = null
        private set

    /** Zone à couvrir, ou null s'il ne faut rien bloquer. */
    fun onScreen(rules: Rules, screen: Screen, now: Long): Box? {
        if (!rules.blocked) {
            clear()
            return null
        }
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
                // Un court écran de chargement avant la vidéo est toléré.
                val gap = otherSince
                if (gap != null && now - gap > MAX_GAP_MS) clear()
                otherSince = null
                if (viewerSince == null) viewerSince = now
                viewer = screen.box
                straddlingSince?.let { if (now - it >= STRADDLE_MS) scrolledAway = true }
                return decide(rules, now)
            }
        }
    }

    /** Le lecteur a défilé. [first] et [last] sont les pages visibles, -1 si l'application ne les donne pas. */
    fun onViewerScroll(rules: Rules, first: Int, last: Int, deltaY: Int, now: Long): Box? {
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
            if (abs(travelled) > MAX_TRAVEL_PX) scrolledAway = true
        }
        return decide(rules, now)
    }

    private fun decide(rules: Rules, now: Long): Box? {
        if (!rules.blocked) return null
        val allowed = if (fromConversation) {
            rules.allowReceived && !scrolledAway
        } else {
            if (scrolledAway) feedBlockedUntil = now + FEED_COOLDOWN_MS
            rules.allowFirst && now >= feedBlockedUntil
        }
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
        const val STRADDLE_MS = 250L
        const val MAX_TRAVEL_PX = 300
        const val FEED_COOLDOWN_MS = 5 * 60_000L
    }
}
