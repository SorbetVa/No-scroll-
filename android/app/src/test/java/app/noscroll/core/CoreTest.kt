package app.noscroll.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreTest {
    private val full = Box(0, 0, 1080, 2400)
    private val viewer = Screen.Viewer(full)
    private fun tree(vararg c: UiNode) = UiNode(box = full, children = c.toList())
    private fun row(y: Int) = UiNode(box = Box(0, y, 1080, y + 200))

    // --- Détection ---
    @Test fun `reels instagram, barre d'onglets laissée libre`() = assertEquals(
        Screen.Viewer(Box(0, 0, 1080, 2250)),
        Detector.detect(TargetApp.INSTAGRAM, tree(UiNode("clips_viewer_view_pager", box = full), UiNode("tab_bar", box = Box(0, 2250, 1080, 2400)))),
    )

    @Test fun `apercu de reel ou lecteur cache ignores`() {
        assertEquals(Screen.Other, Detector.detect(TargetApp.INSTAGRAM, tree(UiNode("clips_media_component", box = Box(0, 300, 1080, 1200)))))
        assertEquals(Screen.Other, Detector.detect(TargetApp.INSTAGRAM, tree(UiNode("clips_viewer_view_pager", box = full, visible = false))))
    }

    @Test fun `conversation instagram et shorts youtube`() {
        assertEquals(Screen.Conversation, Detector.detect(TargetApp.INSTAGRAM, tree(UiNode("message_list", box = full))))
        assertTrue(Detector.detect(TargetApp.YOUTUBE, tree(UiNode("reel_recycler", box = full))) is Screen.Viewer)
        assertEquals(Screen.Other, Detector.detect(TargetApp.YOUTUBE, tree(UiNode("watch_player", box = full))))
    }

    @Test fun `flux tiktok dans un pager horizontal`() {
        val feed = UiNode(cls = "androidx.viewpager.widget.ViewPager", box = Box(0, 0, 1080, 2250), scrollable = true, children = listOf(UiNode(box = Box(0, 0, 1080, 2250))))
        val tabs = UiNode(cls = "androidx.viewpager.widget.ViewPager", box = full, scrollable = true, children = listOf(UiNode(box = full, children = listOf(feed))))
        assertEquals(Screen.Viewer(feed.box), Detector.detect(TargetApp.TIKTOK, tree(tabs)))
    }

    @Test fun `messages tiktok`() {
        val list = UiNode(cls = "androidx.recyclerview.widget.RecyclerView", box = Box(0, 100, 1080, 2200), scrollable = true, children = listOf(row(100), row(300)))
        assertEquals(Screen.Other, Detector.detect(TargetApp.TIKTOK, tree(list)))
        assertEquals(Screen.Conversation, Detector.detect(TargetApp.TIKTOK, tree(list, UiNode(box = Box(0, 2200, 1080, 2400), editable = true))))
    }

    @Test fun `recherche tiktok n'est pas une conversation`() {
        val list = UiNode(cls = "RecyclerView", box = Box(0, 200, 1080, 2400), scrollable = true, children = listOf(row(200)))
        assertEquals(Screen.Other, Detector.detect(TargetApp.TIKTOK, tree(UiNode(box = Box(0, 50, 1080, 200), editable = true), list)))
    }

    // --- Décision ---
    @Test fun `flux toujours bloque`() {
        for (m in listOf(Mode.SCROLL, Mode.SCROLL_AND_MESSAGES)) assertEquals(full, Session().onScreen(m, viewer, 0))
        assertNull(Session().onScreen(Mode.OFF, viewer, 0))
    }

    @Test fun `video recue visible puis bloquee au defilement`() {
        val s = Session()
        s.onScreen(Mode.SCROLL, Screen.Conversation, 0)
        s.onScreen(Mode.SCROLL, Screen.Other, 60_000)
        assertNull(s.onScreen(Mode.SCROLL, viewer, 60_500))
        assertNull(s.onViewerScroll(Mode.SCROLL, 0, 0, 0, 60_600))
        assertEquals(full, s.onViewerScroll(Mode.SCROLL, 1, 1, 0, 65_000))
        assertEquals(full, s.onScreen(Mode.SCROLL, viewer, 65_100))
        s.onScreen(Mode.SCROLL, Screen.Conversation, 70_000)
        assertNull(s.onScreen(Mode.SCROLL, viewer, 71_000))
    }

    @Test fun `defilement sans index`() {
        val s = Session()
        s.onScreen(Mode.SCROLL, Screen.Conversation, 0)
        s.onScreen(Mode.SCROLL, viewer, 100)
        assertNull(s.onViewerScroll(Mode.SCROLL, -1, -1, 100, 2000))
        assertNotNull(s.onViewerScroll(Mode.SCROLL, -1, -1, 250, 2100))
    }

    @Test fun `video recue bloquee si demande`() {
        val s = Session()
        s.onScreen(Mode.SCROLL_AND_MESSAGES, Screen.Conversation, 0)
        assertEquals(full, s.onScreen(Mode.SCROLL_AND_MESSAGES, viewer, 100))
    }

    @Test fun `passer par les messages ne debloque pas le flux`() {
        val s = Session()
        s.onScreen(Mode.SCROLL, Screen.Conversation, 0)
        s.onScreen(Mode.SCROLL, Screen.Other, 1000)
        assertEquals(full, s.onScreen(Mode.SCROLL, viewer, 9000))
    }

    @Test fun `arret entre deux videos bloque, petit glissement tolere`() {
        val s = Session()
        s.onScreen(Mode.SCROLL, Screen.Conversation, 0)
        s.onScreen(Mode.SCROLL, viewer, 100)
        assertNull(s.onViewerScroll(Mode.SCROLL, 0, 1, 0, 5000))
        assertNull(s.onViewerScroll(Mode.SCROLL, 0, 0, 0, 5300))
        assertNull(s.onScreen(Mode.SCROLL, viewer, 9000))
        assertNull(s.onViewerScroll(Mode.SCROLL, 0, 1, 0, 10_000))
        assertEquals(full, s.onScreen(Mode.SCROLL, viewer, 10_600))
    }

    @Test fun `retour vers la video precedente bloque`() {
        val s = Session()
        s.onScreen(Mode.SCROLL, Screen.Conversation, 0)
        s.onScreen(Mode.SCROLL, viewer, 100)
        assertNull(s.onViewerScroll(Mode.SCROLL, 3, 3, 0, 200))
        assertEquals(full, s.onViewerScroll(Mode.SCROLL, 2, 2, 0, 5000))
    }
}
