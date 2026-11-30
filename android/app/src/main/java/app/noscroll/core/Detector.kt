package app.noscroll.core

/**
 * Reconnaît l'écran affiché. Les identifiants appartiennent aux applications tierces et changent
 * au fil de leurs mises à jour : c'est le premier endroit à corriger si un blocage ne marche plus.
 */
object Detector {
    private val instagramViewer = setOf("clips_viewer_view_pager", "clips_video_container", "clips_media_component")
    private val instagramThread = setOf("thread_fragment_container", "message_list", "row_thread_composer_edittext")
    private val youtubeViewer = setOf("reel_watch_fragment_root", "reel_player_page_container", "reel_recycler")
    private val navBars = setOf("tab_bar", "pivot_bar", "bottom_navigation")

    fun detect(app: TargetApp, root: UiNode): Screen = when (app) {
        TargetApp.INSTAGRAM -> byIds(root, instagramViewer, instagramThread)
        TargetApp.YOUTUBE -> byIds(root, youtubeViewer, emptySet())
        TargetApp.TIKTOK -> tiktok(root)
    }

    private fun byIds(root: UiNode, viewer: Set<String>, thread: Set<String>): Screen {
        val nodes = root.walk().toList()
        // La taille écarte les aperçus intégrés au fil ou aux conversations.
        nodes.firstOrNull { it.id in viewer && isLarge(it.box, root.box) }
            ?.let { return Screen.Viewer(aboveNavBar(it.box, nodes)) }
        return if (nodes.any { it.id in thread }) Screen.Conversation else Screen.Other
    }

    /**
     * Les identifiants de TikTok sont obfusqués, on se fie à la structure : un défilant plein écran
     * dont une seule page occupe toute la hauteur, sans autre liste à l'intérieur.
     */
    private fun tiktok(root: UiNode): Screen {
        val nodes = root.walk().toList()
        nodes.firstOrNull { isFullPagePager(it, root.box) }
            ?.let { return Screen.Viewer(aboveNavBar(it.box, nodes)) }
        val bottomQuarter = root.box.top + root.box.height * 3 / 4
        // Clavier ouvert, le champ remonte : une liste défilante au-dessus suffit alors.
        val composer = nodes.firstOrNull { it.editable }
        val list = nodes.any { it.scrollable && composer != null && it.box.bottom <= composer.box.bottom && it.box.top < composer.box.top }
        return if (composer != null && (composer.box.top >= bottomQuarter || list)) Screen.Conversation else Screen.Other
    }

    private fun isFullPagePager(n: UiNode, screen: Box): Boolean {
        if (!n.scrollable || !isLarge(n.box, screen)) return false
        if ("Pager" !in n.cls && "RecyclerView" !in n.cls) return false
        val page = n.children.firstOrNull { it.visible && it.box.height >= n.box.height * 0.9 } ?: return false
        return page.walk().none { it.scrollable && it.box.height >= n.box.height * 0.5 }
    }

    fun isLarge(b: Box, screen: Box) =
        b.width >= screen.width * 0.9 && b.height >= screen.height * 0.6

    /** Laisse la barre d'onglets accessible pour pouvoir rejoindre les messages. */
    private fun aboveNavBar(b: Box, nodes: List<UiNode>): Box {
        val top = nodes.filter { it.id in navBars && it.box.height > 0 && it.box.top > b.top + b.height / 2 }
            .minOfOrNull { it.box.top } ?: return b
        return b.copy(bottom = minOf(b.bottom, top))
    }
}
