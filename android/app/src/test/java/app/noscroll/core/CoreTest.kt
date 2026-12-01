package app.noscroll.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val full = Box(0, 0, 1080, 2400)
    private val viewer = Screen.Viewer(full)
    private val veil = Action.Veil(full)
    private val shield = Action.Shield(full)
    private val off = Rules(false)
    private val strict = Rules(true)
    private val received = Rules(true, allowReceived = true)
    private val first = Rules(true, allowFirst = true)
    private fun detect(app: TargetApp, root: UiNode, deep: Boolean = false) = Detector.detect(app, object : ScreenView {
        override val box = root.box
        override val tree = root
        override val deep = deep
        override fun byId(id: String) = root.walk().filter { it.id == id }.toList()
    })
    private fun tree(vararg c: UiNode) = UiNode(box = full, children = c.toList())
    private fun row(y: Int) = UiNode(box = Box(0, y, 1080, y + 200))

    // --- Détection ---
    @Test fun `reels instagram, barre d'onglets laissée libre`() = assertEquals(
        Screen.Viewer(Box(0, 0, 1080, 2250)),
        detect(TargetApp.INSTAGRAM, tree(UiNode("clips_viewer_view_pager", box = full), UiNode("tab_bar", box = Box(0, 2250, 1080, 2400)))),
    )

    @Test fun `apercu de reel ou lecteur cache ignores`() {
        assertEquals(Screen.Other, detect(TargetApp.INSTAGRAM, tree(UiNode("clips_media_component", box = Box(0, 300, 1080, 1200)))))
        assertEquals(Screen.Other, detect(TargetApp.INSTAGRAM, tree(UiNode("clips_viewer_view_pager", box = full, visible = false))))
    }

    @Test fun `conversation instagram et shorts youtube`() {
        assertEquals(Screen.Conversation, detect(TargetApp.INSTAGRAM, tree(UiNode("message_list", box = full))))
        assertTrue(detect(TargetApp.YOUTUBE, tree(UiNode("reel_recycler", box = full))) is Screen.Viewer)
        assertEquals(Screen.Other, detect(TargetApp.YOUTUBE, tree(UiNode("watch_player", box = full))))
    }

    /** Colonne like, commentaires, partage. */
    private fun column() = listOf(1200, 1400, 1600).map { UiNode(box = Box(940, it, 1060, it + 120), clickable = true) }
    private fun page(h: Int = 2400, extra: List<UiNode> = column()) = UiNode(box = Box(0, 0, 1080, minOf(h, 2400)), fullHeight = h, children = extra)
    private fun pager(box: Box, child: UiNode) = UiNode(cls = "androidx.viewpager.widget.ViewPager", box = box, scrollable = true, children = listOf(child))

    @Test fun `fil tiktok par identifiant, onglets laisses libres`() = assertEquals(
        Screen.Viewer(Box(0, 0, 1080, 2268), home = true),
        detect(TargetApp.TIKTOK, tree(UiNode("view_pager_layout_wrapper", box = full))),
    )

    @Test fun `video tiktok sans identifiant`() = assertEquals(viewer, detect(TargetApp.TIKTOK, tree(pager(full, page()))))

    @Test fun `connexion tiktok ignoree`() {
        // Relevé sur TikTok 48 : onglets téléphone / e-mail.
        val box = Box(0, 667, 1080, 2337)
        assertEquals(Screen.Other, detect(TargetApp.TIKTOK, tree(pager(box, UiNode(box = box, children = listOf(UiNode(box = Box(60, 800, 1020, 900), editable = true, clickable = true)))))))
    }

    @Test fun `accueil plein ecran sans colonne de boutons ignore`() {
        for (app in listOf(TargetApp.TIKTOK, TargetApp.FACEBOOK)) {
            assertEquals(Screen.Other, detect(app, tree(pager(full, page(extra = emptyList())))))
            assertEquals(Screen.Other, detect(app, tree(pager(full, page(extra = column() + UiNode(box = Box(60, 800, 1020, 900), editable = true))))))
        }
    }

    @Test fun `messages tiktok`() {
        val list = UiNode(cls = "androidx.recyclerview.widget.RecyclerView", box = Box(0, 100, 1080, 2200), scrollable = true, children = listOf(row(100), row(300)))
        assertEquals(Screen.Other, detect(TargetApp.TIKTOK, tree(list)))
        assertEquals(Screen.Conversation, detect(TargetApp.TIKTOK, tree(list, UiNode(box = Box(0, 2200, 1080, 2400), editable = true))))
    }

    @Test fun `recherche tiktok n'est pas une conversation`() {
        val list = UiNode(cls = "RecyclerView", box = Box(0, 200, 1080, 2400), scrollable = true, children = listOf(row(200)))
        assertEquals(Screen.Other, detect(TargetApp.TIKTOK, tree(UiNode(box = Box(0, 50, 1080, 200), editable = true), list)))
    }

    // --- Décision ---
    @Test fun `flux toujours bloque`() {
        for (m in listOf(strict, received)) assertEquals(veil, Session().onScreen(m, viewer, 0))
        assertEquals(Action.Nothing, Session().onScreen(off, viewer, 0))
    }

    @Test fun `video recue visible puis bloquee au defilement`() {
        val s = Session()
        s.onScreen(received, Screen.Conversation, 0)
        s.onScreen(received, Screen.Other, 60_000)
        assertEquals(shield, s.onScreen(received, viewer, 60_500))
        assertEquals(shield, s.onViewerScroll(received, 0, 0, 0, 60_600))
        assertEquals(veil, s.onViewerScroll(received, 1, 1, 0, 65_000))
        assertEquals(veil, s.onScreen(received, viewer, 65_100))
        s.onScreen(received, Screen.Conversation, 70_000)
        assertEquals(shield, s.onScreen(received, viewer, 71_000))
    }

    @Test fun `defilement sans index`() {
        val s = Session()
        s.onScreen(received, Screen.Conversation, 0)
        s.onScreen(received, viewer, 100)
        assertEquals(shield, s.onViewerScroll(received, -1, -1, 100, 3000))
        assertEquals(veil, s.onViewerScroll(received, -1, -1, 250, 3100))
    }

    @Test fun `video recue bloquee si demande`() {
        val s = Session()
        s.onScreen(strict, Screen.Conversation, 0)
        assertEquals(veil, s.onScreen(strict, viewer, 100))
    }

    @Test fun `passer par les messages ne debloque pas le flux`() {
        val s = Session()
        s.onScreen(received, Screen.Conversation, 0)
        s.onScreen(received, Screen.Other, 1000)
        assertEquals(veil, s.onScreen(received, viewer, 9000))
    }

    @Test fun `arret entre deux videos bloque, petit glissement tolere`() {
        val s = Session()
        s.onScreen(received, Screen.Conversation, 0)
        s.onScreen(received, viewer, 100)
        assertEquals(shield, s.onViewerScroll(received, 0, 1, 0, 5000))
        assertEquals(shield, s.onViewerScroll(received, 0, 0, 0, 5300))
        assertEquals(shield, s.onScreen(received, viewer, 9000))
        assertEquals(shield, s.onViewerScroll(received, 0, 1, 0, 10_000))
        assertEquals(veil, s.onScreen(received, viewer, 10_600))
    }

    @Test fun `retour vers la video precedente bloque`() {
        val s = Session()
        s.onScreen(received, Screen.Conversation, 0)
        s.onScreen(received, viewer, 100)
        assertEquals(shield, s.onViewerScroll(received, 3, 3, 0, 200))
        assertEquals(veil, s.onViewerScroll(received, 2, 2, 0, 5000))
    }

    @Test fun `premiere video sous bouclier, voile si elle defile quand meme`() {
        val s = Session()
        assertEquals(shield, s.onScreen(first, viewer, 10_000))
        assertEquals(shield, s.onViewerScroll(first, 4, 4, 0, 15_000))
        assertEquals(veil, s.onViewerScroll(first, 5, 5, 0, 20_000))
        s.onScreen(first, Screen.Other, 21_000)
        assertEquals(shield, s.onScreen(first, viewer, 30_000))
    }

    @Test fun `bouclier retire quand les commentaires sont ouverts`() {
        val s = Session()
        assertEquals(Action.Nothing, s.onScreen(first, Screen.Viewer(full, sheet = true), 0))
        assertEquals(veil, Session().onScreen(strict, Screen.Viewer(full, sheet = true), 0))
        val root = tree(UiNode("clips_viewer_view_pager", box = full), UiNode("layout_container_bottom_sheet", box = full))
        assertEquals(Screen.Viewer(full, sheet = true), detect(TargetApp.INSTAGRAM, root))
    }

    @Test fun `premiere video autorisee mais messages bloques`() {
        val s = Session()
        s.onScreen(first, Screen.Conversation, 0)
        assertEquals(veil, s.onScreen(first, viewer, 100))
    }

    @Test fun `reels facebook, mais pas une longue publication`() {
        assertEquals(viewer, detect(TargetApp.FACEBOOK, tree(pager(full, page()))))
        assertEquals(Screen.Other, detect(TargetApp.FACEBOOK, tree(pager(full, page(h = 3900)))))
    }

    @Test fun `defilement des commentaires ignore`() {
        assertTrue(Detector.isViewerScroll(TargetApp.INSTAGRAM, "clips_viewer_view_pager", null, full, full))
        assertTrue(!Detector.isViewerScroll(TargetApp.INSTAGRAM, "comments", null, full, full))
        assertTrue(!Detector.isViewerScroll(TargetApp.TIKTOK, null, null, Box(0, 800, 1080, 2400), full))
    }

    @Test fun `verrou insensible au changement d'heure, survit au redemarrage`() {
        val day = 86_400_000L
        val c = Countdown.start(day, Now(wall = 1_000_000, elapsed = 5_000, boot = 1))
        assertEquals(day - 10_000, c.remaining(Now(wall = 1_000_000 + 10 * day, elapsed = 15_000, boot = 1)))
        val after = Now(wall = 1_000_000 + day / 2, elapsed = 100, boot = 2)
        assertEquals(day / 2, c.remaining(after))
        assertEquals(day / 2 - 50, c.anchored(after).remaining(Now(wall = 0, elapsed = 150, boot = 2)))
        assertEquals(0L, c.remaining(Now(wall = 0, elapsed = 5_000 + day, boot = 1)))
        assertEquals(day, c.remaining(Now(wall = 0, elapsed = 0, boot = 3)))
    }

    @Test fun `glissement avant la pose du bouclier tolere, pas apres`() {
        val s = Session()
        s.onScreen(first, viewer, 0)
        assertEquals(shield, s.onViewerScroll(first, 2, 2, 0, 200))
        assertEquals(shield, s.onViewerScroll(first, 3, 3, 0, 700))
        assertEquals(shield, s.onViewerScroll(first, 3, 3, 0, 5000))
        assertEquals(veil, s.onViewerScroll(first, 4, 4, 0, 6000))
    }

    @Test fun `glissement sans index avant la pose du bouclier tolere`() {
        val s = Session()
        s.onScreen(first, viewer, 0)
        assertEquals(shield, s.onViewerScroll(first, -1, -1, 900, 300))
        assertEquals(shield, s.onScreen(first, viewer, 3000))
        assertEquals(veil, s.onViewerScroll(first, -1, -1, 400, 4000))
    }

    @Test fun `pager horizontal de tiktok ignore`() {
        assertTrue(!Detector.isViewerScroll(TargetApp.TIKTOK, "viewpager", "isg", full, full))
        assertTrue(Detector.isViewerScroll(TargetApp.TIKTOK, "viewpager", "view_pager_layout_wrapper", full, full))
    }

    @Test fun `commentaires tiktok`() {
        val feed = UiNode("view_pager_layout_wrapper", box = full, children = listOf(UiNode(cls = "VerticalViewPager", box = full, scrollable = true)))
        val sheet = UiNode(cls = "RecyclerView", box = Box(0, 880, 1080, 2170), scrollable = true)
        val feedBox = Box(0, 0, 1080, 2268)
        assertEquals(Screen.Viewer(feedBox, sheet = true, home = true), detect(TargetApp.TIKTOK, tree(feed, sheet), deep = true))
        assertEquals(Screen.Viewer(feedBox, sheet = false, home = true), detect(TargetApp.TIKTOK, tree(feed), deep = true))
    }
}
