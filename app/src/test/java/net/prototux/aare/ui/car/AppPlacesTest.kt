package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.AppsForm
import net.prototux.aare.ui.theme.CardPlace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The open app's place: beside a theme's cards in the classic layout, and behind the app list as a drawer. */
class AppPlacesTest {
    private val half = cutIntoCards(mapOf(
        "map" to CardPlace(0f, 0f, 56f, 100f), "media" to CardPlace(56f, 0f, 44f, 50f), "notification" to CardPlace(56f, 50f, 44f, 50f),
    )).root

    private fun places(w: Float, h: Float, layout: DashNode? = half) = appPlaces(layout, w, h, 12f) { DashCard.byId(it) != null }

    @Test
    fun theAppReachesTheEdgesAndTheCardsKeepTheirSpace() {
        val p = places(1280f, 560f)
        assertEquals(0f, p.app.left, 0f); assertEquals(0f, p.app.top, 0f); assertEquals(560f, p.app.height, 0.5f)
        assertEquals(0.56f * 1268f, p.app.width, 1f)
        val (media, messages) = p.cards.map { it.rect }
        assertEquals(p.app.right + 12f, media.left, 0.5f)
        assertEquals(12f, media.top, 0.5f)
        assertEquals(1268f, media.right, 0.5f)
        assertEquals(media.bottom + 12f, messages.top, 0.5f)
        assertEquals(548f, messages.bottom, 0.5f)
    }

    @Test
    fun withoutRoomOrWithoutALayoutTheAppHasTheWholeWidth() {
        for (p in listOf(places(600f, 340f), places(1280f, 560f, null), places(1280f, 560f, DashNode.Leaf("media", "media")))) {
            assertTrue(p.cards.isEmpty())
            assertEquals(0f, p.app.left, 0f)
        }
        assertEquals(600f, places(600f, 340f).app.width, 0f)
        assertEquals(2, places(800f, 352f).cards.size)
    }

    @Test
    fun aCardThatIsGoneLeavesTheOthersWhereTheyAre() {
        val gone = DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("map", "map"), DashNode.Leaf("x", "face:gone")), listOf(0.6f, 0.4f))
        assertTrue(places(1280f, 560f, gone).cards.isEmpty())
    }

    @Test
    fun theDrawerTakesTwoThirdsOnTheBarsSide() {
        val left = drawerPlace(1184f, 720f, 12f, atEnd = false)
        assertEquals(12f, left.left, 0f); assertEquals(12f, left.top, 0f)
        assertEquals(1160f * 2 / 3, left.width, 0.5f); assertEquals(696f, left.height, 0.5f)
        assertEquals(1172f, drawerPlace(1184f, 720f, 12f, atEnd = true).right, 0.5f)
        val tall = drawerPlace(720f, 1184f, 12f, atEnd = false)
        assertEquals(696f, tall.width, 0.5f)
        assertEquals(1172f, tall.bottom, 0.5f)
        assertEquals(1160f * 2 / 3, tall.height, 0.5f)
    }

    @Test
    fun whatWasOnTheScreenStaysBehindTheDrawer() {
        val s = CarUiState().apply {
            apps += CarAppEntry("nav", "pkg", "Nav", null, CarAppKind.NAVIGATION)
            apps += CarAppEntry("music", "pkg", "Music", null, CarAppKind.MEDIA)
            screen = CarScreen.Launcher
        }
        val music = CarScreen.App("music")
        assertEquals(music, s.behindDrawer(AppsForm.DRAWER, music))
        // As ever with the other forms, in the other shells and on a very small screen.
        assertNull(s.behindDrawer(AppsForm.FULL, music))
        assertNull(s.behindDrawer(AppsForm.PAGES, music))
        assertNull(s.apply { layout = CarLayout.CLASSIC }.behindDrawer(AppsForm.DRAWER, music))
        s.layout = CarLayout.TASKBAR
        assertNull(s.apply { screenWidthDp = 480; screenHeightDp = 272 }.behindDrawer(AppsForm.DRAWER, music))
        s.screenWidthDp = 800; s.screenHeightDp = 480
        // Nothing behind: no app, one that is gone, a dashboard without a map.
        assertNull(s.behindDrawer(AppsForm.DRAWER, null))
        assertNull(s.behindDrawer(AppsForm.DRAWER, CarScreen.App("gone")))
        assertNull(s.behindDrawer(AppsForm.DRAWER, CarScreen.Dashboard))
        s.activeNavAppId = "nav"
        assertEquals(CarScreen.Dashboard, s.behindDrawer(AppsForm.DRAWER, CarScreen.Dashboard))
        // Closed again once an app is picked.
        s.screen = CarScreen.App("nav")
        assertNull(s.behindDrawer(AppsForm.DRAWER, music))
    }
}
