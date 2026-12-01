package app.noscroll.core

import kotlin.math.abs

/**
 * Reconnaît l'écran affiché. Les identifiants appartiennent aux applications tierces et changent
 * au fil de leurs mises à jour : c'est le premier endroit à corriger si un blocage ne marche plus.
 */
object Detector {
    private val instagramViewer = listOf("clips_viewer_view_pager", "clips_video_container", "clips_media_component")
    private val instagramThread = listOf("message_list", "thread_fragment_container", "row_thread_composer_edittext")
    private val youtubeViewer = listOf("reel_recycler", "reel_watch_fragment_root", "reel_player_page_container")
    private val tiktokViewer = listOf("view_pager_layout_wrapper", "viewpager_container")
    private val sheets = listOf("layout_container_bottom_sheet", "engagement_panel_wrapper")
    private val navBars = listOf("tab_bar", "pivot_bar", "bottom_navigation")

    /** Analyse légère (par identifiants), utilisable à cadence rapide. */
    fun isFast(app: TargetApp) = app == TargetApp.INSTAGRAM || app == TargetApp.YOUTUBE

    fun detect(app: TargetApp, view: ScreenView): Screen = when (app) {
        TargetApp.INSTAGRAM -> byIds(view, instagramViewer, instagramThread)
        TargetApp.YOUTUBE -> byIds(view, youtubeViewer, emptyList())
        TargetApp.TIKTOK -> tiktok(view)
        TargetApp.FACEBOOK -> byStructure(view.tree, conversations = false)
    }

    /** Le défilement vient-il du lecteur, et pas des commentaires ou d'un carrousel ? */
    fun isViewerScroll(app: TargetApp, sourceId: String?, parentId: String?, source: Box, viewer: Box): Boolean = when (app) {
        TargetApp.INSTAGRAM -> sourceId in instagramViewer
        TargetApp.YOUTUBE -> sourceId in youtubeViewer
        // « viewpager » nomme aussi les pagers horizontaux : seul celui du fil a ce parent.
        TargetApp.TIKTOK ->
            if (sourceId == "viewpager") parentId in tiktokViewer else sameBox(source, viewer)
        TargetApp.FACEBOOK -> sameBox(source, viewer)
    }

    private fun sameBox(a: Box, b: Box) =
        listOf(a.left - b.left, a.right - b.right, a.top - b.top, a.bottom - b.bottom).all { abs(it) <= b.height * 0.08 }

    private fun byIds(view: ScreenView, viewer: List<String>, thread: List<String>): Screen {
        for (id in viewer) {
            // La taille écarte les aperçus intégrés au fil ou aux conversations.
            val node = view.byId(id).firstOrNull { it.visible && isLarge(it.box, view.box) } ?: continue
            val sheet = sheets.any { s -> view.byId(s).any { it.visible && it.box.height > view.box.height * 0.2 } } ||
                (view.deep && sheetOver(view.tree, viewer))
            return Screen.Viewer(aboveNavBar(node.box, view), sheet)
        }
        val inThread = thread.any { id -> view.byId(id).any { it.visible } }
        return if (inThread) Screen.Conversation else Screen.Other
    }

    /** Le fil principal a des identifiants lisibles ; les vidéos ouvertes ailleurs n'en ont pas forcément. */
    private fun tiktok(view: ScreenView): Screen {
        for (id in tiktokViewer) {
            val node = view.byId(id).firstOrNull { it.visible && isLarge(it.box, view.box) } ?: continue
            // Les onglets sont dessinés par-dessus le bas du fil, sous un nom illisible.
            val tabs = view.box.bottom - (view.box.height * TIKTOK_TABS).toInt()
            return Screen.Viewer(node.box.copy(bottom = minOf(node.box.bottom, tabs)), view.deep && sheetOver(view.tree, tiktokViewer), home = true)
        }
        return byStructure(view.tree, conversations = true)
    }

    /** Une zone défilante commençant plus bas que le haut de l'écran, hors du lecteur. */
    private fun sheetOver(root: UiNode, viewerIds: List<String>): Boolean {
        fun search(n: UiNode): Boolean {
            if (!n.visible || n.id in viewerIds) return false
            val low = n.box.top - root.box.top >= root.box.height * 0.15
            if (n.scrollable && low && n.box.height >= root.box.height * 0.25) return true
            return n.children.any(::search)
        }
        return search(root)
    }

    /**
     * Pour les applications aux identifiants masqués : un défilant plein écran dont une seule page
     * occupe exactement toute la hauteur, sans autre liste à l'intérieur, et portant la colonne
     * de boutons à droite (like, commentaires, partage). Un formulaire ou un accueil n'a pas tout ça.
     */
    private fun byStructure(root: UiNode, conversations: Boolean): Screen {
        val nodes = root.walk().toList()
        nodes.firstOrNull { isFullPagePager(it, root.box) }?.let { pager ->
            val inside = pager.walk().toSet()
            val sheet = nodes.any { it.scrollable && it !in inside && pager !in it.walk() && it.box.height >= root.box.height * 0.3 && it.box.top > pager.box.top }
            return Screen.Viewer(pager.box, sheet)
        }
        if (!conversations) return Screen.Other
        val composer = nodes.firstOrNull { it.editable } ?: return Screen.Other
        // Clavier ouvert, le champ remonte : une liste défilante au-dessus suffit alors.
        val listAbove = nodes.any { it.scrollable && it.box.bottom <= composer.box.bottom && it.box.top < composer.box.top }
        val atBottom = composer.box.top >= root.box.top + root.box.height * 3 / 4
        return if (atBottom || listAbove) Screen.Conversation else Screen.Other
    }

    private fun isFullPagePager(n: UiNode, screen: Box): Boolean {
        if (!n.scrollable || !isLarge(n.box, screen)) return false
        if ("Pager" !in n.cls && "RecyclerView" !in n.cls) return false
        // Hauteur réelle égale à celle du défilant : une longue publication, elle, dépasse.
        if (n.box.top - screen.top > screen.height * 0.15 || n.box.height < screen.height * 0.75) return false
        val page = n.children.firstOrNull {
            it.visible && it.box.height >= n.box.height * 0.9 && abs(it.fullHeight - n.box.height) <= n.box.height * 0.04
        } ?: return false
        val inside = page.walk().toList()
        if (inside.any { it.editable || (it.scrollable && it.box.height >= n.box.height * 0.5) }) return false
        return hasActionColumn(inside, n.box)
    }

    /** Au moins trois boutons empilés contre le bord droit (gauche en arabe). */
    private fun hasActionColumn(nodes: List<UiNode>, pager: Box): Boolean {
        val buttons = nodes.filter {
            it.clickable && it.box.width in 1..(pager.width / 4) &&
                it.box.top >= pager.top + pager.height * 0.25 && it.box.height in 1..(pager.height / 5)
        }
        fun stacked(side: List<UiNode>) = side.map { it.box.top / (pager.height / 40 + 1) }.distinct().size >= 3
        return stacked(buttons.filter { it.box.left >= pager.left + pager.width * 0.75 }) ||
            stacked(buttons.filter { it.box.right <= pager.left + pager.width * 0.25 })
    }

    private const val TIKTOK_TABS = 0.055

    private fun isLarge(b: Box, screen: Box) =
        b.width >= screen.width * 0.9 && b.height >= screen.height * 0.6

    /** Laisse la barre d'onglets accessible pour pouvoir rejoindre les messages. */
    private fun aboveNavBar(b: Box, view: ScreenView): Box {
        val top = navBars.flatMap(view::byId)
            .filter { it.visible && it.box.height > 0 && it.box.top > b.top + b.height / 2 }
            .minOfOrNull { it.box.top } ?: return b
        return b.copy(bottom = minOf(b.bottom, top))
    }
}
