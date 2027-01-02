package net.prototux.aare.ui.car

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.ui.theme.BarLook
import net.prototux.aare.ui.theme.BarPlace
import net.prototux.aare.ui.theme.CarSkin
import net.prototux.aare.ui.theme.LayoutScreen
import net.prototux.aare.ui.theme.MapLook
import net.prototux.aare.ui.theme.MessageLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MapStageRulesTest {
    private val map = DashNode.Leaf("map", "map")
    private val media = DashNode.Leaf("media", "media")
    private val calendar = DashNode.Leaf("calendar", "calendar")
    private val edges = CarSkin(map = MapLook.EDGES)

    private fun row(vararg parts: Pair<DashNode, Float>) = DashNode.Split(SplitAxis.HORIZONTAL, parts.map { it.first }, parts.map { it.second })
    private fun column(vararg parts: Pair<DashNode, Float>) = DashNode.Split(SplitAxis.VERTICAL, parts.map { it.first }, parts.map { it.second })
    private fun automatic(w: Float, h: Float) = defaultDashLayout(w, h)

    private fun state(vararg kinds: CarAppKind) = CarUiState().apply {
        kinds.forEach { apps += CarAppEntry(it.name, "pkg", it.name, null, it) }
        activeNavAppId = CarAppKind.NAVIGATION.name
    }

    @Test
    fun withoutAThemeThatAsksNothingFillsTheScreen() {
        val s = state(CarAppKind.NAVIGATION)
        assertNull(s.mapAtEdges(CarSkin().map))
        assertEquals(CarScreen.Dashboard, s.screenKey(CarSkin().map, CarScreen.Dashboard))
    }

    @Test
    fun theMapIsTheSameOnTheDashboardAndWithItsAppOpen() {
        val s = state(CarAppKind.NAVIGATION, CarAppKind.MEDIA)
        assertEquals("NAVIGATION", s.mapAtEdges(MapLook.EDGES)?.id)
        assertEquals(s.screenKey(MapLook.EDGES, CarScreen.Dashboard), s.screenKey(MapLook.EDGES, CarScreen.App("NAVIGATION")))
        // Other apps keep their place beside the bar, and so does the list.
        assertNull(s.mapAtEdges(MapLook.EDGES, CarScreen.App("MEDIA")))
        assertNull(s.mapAtEdges(MapLook.EDGES, CarScreen.Launcher))
        // Two apps side by side, the layout editor and the other shells: as ever.
        s.secondaryAppId = "MEDIA"
        assertNull(s.mapAtEdges(MapLook.EDGES, CarScreen.App("NAVIGATION")))
        s.secondaryAppId = null
        s.editingLayout = true
        assertNull(s.mapAtEdges(MapLook.EDGES))
        s.editingLayout = false
        s.layout = CarLayout.DOCK
        assertNull(s.mapAtEdges(MapLook.EDGES))
    }

    @Test
    fun withoutAMapOfOursTheBackgroundFillsTheScreen() {
        assertNull(CarUiState().mapAtEdges(MapLook.EDGES))
        // A phone's app has a display of its own.
        assertNull(state(CarAppKind.STANDALONE).apply { activeNavAppId = "STANDALONE" }.mapAtEdges(MapLook.EDGES))
        // A dashboard the user has no map on.
        assertNull(state(CarAppKind.NAVIGATION).apply { dashboardCards = listOf(DashCard.MEDIA) }.mapAtEdges(MapLook.EDGES))
    }

    @Test
    fun theUsersPlaceForTheBarComesBeforeTheThemes() {
        val bottom = CarSkin(bar = BarLook(place = BarPlace.BOTTOM))
        assertFalse(barAlongBottom(BarPrefs.RAIL_AUTO, CarSkin(), 1280, 720))
        assertFalse(barAlongBottom(BarPrefs.RAIL_AUTO, CarSkin(), 800, 480))
        assertTrue(barAlongBottom(BarPrefs.RAIL_AUTO, bottom, 1280, 720))
        assertFalse(barAlongBottom(BarPrefs.RAIL_LEFT, bottom, 1280, 720))
        assertFalse(barAlongBottom(BarPrefs.RAIL_RIGHT, bottom, 1280, 720))
        assertTrue(barAlongBottom(BarPrefs.RAIL_BOTTOM, CarSkin(), 1280, 720))
        // Beside a map edge to edge it takes too much of a small screen.
        assertTrue(barAlongBottom(BarPrefs.RAIL_AUTO, edges, 800, 480))
        assertFalse(barAlongBottom(BarPrefs.RAIL_AUTO, edges, 1280, 720))
        assertFalse(barAlongBottom(BarPrefs.RAIL_AUTO, edges, 0, 0))
    }

    @Test
    fun theAutomaticLayoutStaysWhereItLeavesTheMapEnough() {
        val usual = automatic(1160f, 696f)
        assertSame(usual, edgesTree(usual, 1160f, LayoutScreen.ANY))
    }

    @Test
    fun theMapKeepsItsShareOnEveryScreen() {
        val order = listOf("map", "media", "calendar", "notification")
        for ((w, h) in listOf(776f to 360f, 680f to 456f, 1160f to 696f, 1800f to 696f, 2440f to 696f, 696f to 1160f, 456f to 680f, 500f to 300f, 1000f to 900f)) {
            val screen = LayoutScreen.of(w + 120, h + 24)
            for (cards in listOf(order, order.reversed(), listOf("map"), listOf("media", "map"))) {
                val tree = edgesTree(defaultDashLayout(w, h, cardOrder = cards), w, screen)
                assertTrue("$w x $h $cards: ${mapShare(tree)}", mapShare(tree) >= EDGES_MAP_SHARE - 0.001f)
            }
        }
    }

    @Test
    fun aSmallScreenHasOneCardBesideTheMap() {
        val tree = edgesTree(automatic(776f, 360f), 776f, LayoutScreen.SMALL)
        assertEquals(listOf("media", "map"), tree.leaves().map { it.cardId })
    }

    @Test
    fun aLayoutOfTheUsersStaysAsMadeButTheOpenAppGetsItsRoom() {
        val mostlyMusic = row(media to 0.7f, map to 0.3f)
        val auto = automatic(1160f, 696f)
        assertSame(mostlyMusic, stageTree(mostlyMusic, auto, own = true, appOpen = false, LayoutScreen.SMALL))
        assertEquals(listOf("map"), stageTree(mostlyMusic, auto, own = true, appOpen = true, LayoutScreen.ANY).leaves().map { it.cardId })
        // A theme's gives way on a small screen only.
        assertSame(auto, stageTree(mostlyMusic, auto, own = false, appOpen = false, LayoutScreen.SMALL))
        assertSame(mostlyMusic, stageTree(mostlyMusic, auto, own = false, appOpen = false, LayoutScreen.ANY))
        // One without a map: the app alone, once open.
        assertEquals(listOf("map"), stageTree(media, auto, own = true, appOpen = true, LayoutScreen.ANY).leaves().map { it.cardId })
    }

    @Test
    fun theCardsTakeBetweenAQuarterAndNotQuiteHalf() {
        val tree = row(map to 0.7f, column(media to 1f, calendar to 1f) to 0.3f)
        assertEquals(0.3f, cardShare(tree)!!, 0.001f)
        assertEquals(0.4f, cardShare(withCardShare(tree, 0.4f))!!, 0.001f)
        assertEquals(CARD_SHARE_MIN, cardShare(withCardShare(tree, 0f))!!, 0.001f)
        assertEquals(CARD_SHARE_MAX, cardShare(withCardShare(tree, 1f))!!, 0.001f)
        // Two columns keep their widths to each other.
        val two = withCardShare(row(map to 0.7f, media to 0.2f, calendar to 0.1f), 0.45f) as DashNode.Split
        assertEquals(0.3f, two.weights[1], 0.001f)
        assertEquals(0.15f, two.weights[2], 0.001f)
        // No edge to move with the map between two cards, above one, or alone.
        for (none in listOf(row(media to 1f, map to 2f, calendar to 1f), column(map to 1f, media to 1f), map)) {
            assertNull(cardShare(none))
            assertSame(none, withCardShare(none, 0.4f))
            assertNull(cardsEdge(none, 1000f, 12f))
        }
    }

    @Test
    fun theEdgeMovesTheSameWayAsTheFinger() {
        val right = cardsEdge(row(map to 0.7f, media to 0.3f), 1012f, 12f)!!
        assertEquals(706f, right.x, 0.5f)
        assertEquals(0.4f, right.movedBy(-101.2f, 1012f), 0.001f)
        assertEquals(0.25f, right.movedBy(500f, 1012f), 0.001f)
        val left = cardsEdge(row(media to 0.3f, map to 0.7f), 1012f, 12f)!!
        assertEquals(306f, left.x, 0.5f)
        assertEquals(0.4f, left.movedBy(101.2f, 1012f), 0.001f)
    }

    @Test
    fun aMessageTakesTheTopThirdOfTheColumnBesideTheMap() {
        val g = geometryWithMessage(row(map to 0.7f, column(media to 1f, calendar to 1f) to 0.3f), 1000f, 696f, 12f)
        val message = g.rectOf(MESSAGE_SLOT)!!
        assertEquals(g.rectOf("media")!!.left, message.left, 0.5f)
        assertEquals(0f, message.top, 0.5f)
        assertEquals(224f, message.height, 1f)
        assertTrue(g.rectOf("media")!!.top > message.bottom)
        assertTrue(g.rectOf("calendar")!!.top > g.rectOf("media")!!.bottom)
        // The map doesn't move: its app would be told a new size.
        assertEquals(988f * 0.7f, g.rectOf("map")!!.width, 0.1f)
        assertEquals(696f, g.rectOf("map")!!.height, 0.1f)
    }

    @Test
    fun aMessageAlwaysHasAPlace() {
        // Too low for both: the column is the message's for a while.
        val low = geometryWithMessage(column(map to 3f, media to 1f), 500f, 480f, 12f)
        assertEquals(listOf("map", MESSAGE_SLOT), low.leaves.map { it.leaf.cardId })
        // The map in a stack beside a column: the column, not the stack.
        val beside = geometryWithMessage(row(column(map to 1f, media to 1f) to 2f, calendar to 1f), 1000f, 696f, 12f)
        assertEquals(beside.rectOf("calendar")!!.left, beside.rectOf(MESSAGE_SLOT)!!.left, 0.5f)
        // Nothing beside the map: over its top end, inside the screen.
        val alone = geometryWithMessage(map, 1000f, 696f, 12f)
        assertEquals(1000f, alone.rectOf(MESSAGE_SLOT)!!.right, 0.5f)
        assertEquals(1000f, alone.rectOf("map")!!.width, 0.5f)
        val tiny = geometryWithMessage(map, 200f, 100f, 12f).rectOf(MESSAGE_SLOT)!!
        assertTrue(tiny.left >= 0f && tiny.bottom <= 100f)
    }

    @Test
    fun onlyAMessageOnTheDashboardIsAmongTheCards() {
        val cards = CarSkin(messages = MessageLook.CARD)
        fun notice(message: Boolean) = CarNotice("k", "t", "x", null, message = message)
        val s = state(CarAppKind.NAVIGATION, CarAppKind.MEDIA)
        assertFalse(s.messageAmongCards(cards))
        s.notices += notice(message = true)
        assertTrue(s.messageAmongCards(cards))
        assertFalse(s.messageAmongCards(CarSkin()))
        s.screen = CarScreen.App("MEDIA")
        assertFalse(s.messageAmongCards(cards))
        // With the navigation app open only where its map has the cards over it.
        s.screen = CarScreen.App("NAVIGATION")
        assertFalse(s.messageAmongCards(cards))
        assertTrue(s.messageAmongCards(cards.copy(map = MapLook.EDGES)))
        s.notices[0] = notice(message = false)
        s.screen = CarScreen.Dashboard
        assertFalse(s.messageAmongCards(cards))
    }

    @Test
    fun whatIsSeenOfTheMapReachesTheEdgesNoCardIsAt() {
        // 1280 x 720 with a bar of 96: the dashboard's area is 1184 x 720, its cards 12 from the edges.
        val g = layoutGeometry(row(map to 0.7f, media to 0.3f), 1160f, 696f, 12f)
        val free = g.rectOf("map")!!
        val placed = DashRect(free.left + 12, free.top + 12, free.width, free.height)
        val seen = seenPlace(free, 1160f, 696f, placed, 1184f, 720f)
        assertEquals(0f, seen.left, 0f); assertEquals(0f, seen.top, 0f); assertEquals(720f, seen.bottom, 0f)
        assertEquals(placed.right, seen.right, 0.01f)
    }

    @Test
    fun placesAreMeasuredFromTheWholeScreensCorner() {
        val bar = StageInsets.of(IntSize(1280, 720), 1184, 720, barAtEnd = false)
        assertEquals(StageInsets(start = 96), bar)
        assertEquals(StageInsets(end = 96), StageInsets.of(IntSize(1280, 720), 1184, 720, barAtEnd = true))
        assertEquals(StageInsets(bottom = 96), StageInsets.of(IntSize(800, 480), 800, 384, barAtEnd = false))
        val place = DashRect(12f, 12f, 700f, 696f)
        assertEquals(Rect(108f, 12f, 808f, 708f), onWhole(place, bar, 1f, 1280, rtl = false))
        // Right to left the bar and the cards change sides.
        assertEquals(Rect(472f, 12f, 1172f, 708f), onWhole(place, bar, 1f, 1280, rtl = true))
    }

    @Test
    fun theWidthOfTheCardsIsKeptForTheScreenItWasSetOn() {
        val car = HeadUnitKey("Car", 1280, 720)
        val store = DashLayoutStore().setCardsPercent(car, 40)
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(40, back.forHeadUnit(car).cardsPercent)
        assertEquals(0, back.forHeadUnit(HeadUnitKey("Car", 800, 480)).cardsPercent)
        assertSame(store, store.setCardsPercent(car, 40))
        // It gives the car no dashboard of its own, and saving a layout keeps it.
        assertFalse(back.hasOwn("Car"))
        assertEquals(40, store.saveLayout(car, NamedDashLayout("l1", "Mine", map)).forHeadUnit(car).cardsPercent)
    }
}
