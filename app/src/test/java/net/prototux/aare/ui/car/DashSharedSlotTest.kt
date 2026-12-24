package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.CarThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Several cards in one slot of a saved layout, and the layout's spacing sliders. */
class DashSharedSlotTest {
    // ---------------------------------------------------------------- several cards in a slot

    private val shared = DashNode.Split(
        SplitAxis.HORIZONTAL,
        listOf(DashNode.Leaf("map", "map"), DashNode.Leaf("a", "weather", hideWhenEmpty = true).withCards(listOf("weather", "calendar", "clock"), 10)),
        listOf(0.6f, 0.4f),
    )

    @Test
    fun aSlotsCardsAreKeptValid() {
        val leaf = DashNode.Leaf("a", "weather")
        assertEquals(listOf("weather", "clock"), leaf.withCards(listOf("weather", "", "clock", "weather")).cards)
        // Another first; the map never shares a slot, and alone there's nothing to change to.
        assertEquals(listOf("clock", "weather"), leaf.withCards(listOf("clock", "map", "weather")).cards)
        assertEquals(DashNode.Leaf("a", "map"), leaf.withCards(listOf("map", "weather"), 10))
        assertEquals(leaf, leaf.withCards(listOf("weather"), 10))
        assertEquals(leaf, leaf.withCards(emptyList()))
        assertEquals(MAX_ROTATE_SECONDS, leaf.withCards(listOf("weather", "clock"), 99_999).rotateSeconds)
    }

    @Test
    fun aSharedSlotIsSavedAndReadByOlderVersionsAsItsFirstCard() {
        val car = HeadUnitKey("Car", 1024, 600)
        val json = DashLayoutStore().saveLayout(car, NamedDashLayout("a", "A", shared), activate = true).toJson()
        assertEquals(shared, DashLayoutStore.fromJson(json).forHeadUnit(car).layouts.single().root)
        assertTrue(json.contains("\"c\":\"weather\""))
        // A slot of one card is written as before.
        val one = setLeafCards(shared, "a", listOf("weather"), 10)
        val plain = DashLayoutStore().saveLayout(car, NamedDashLayout("a", "A", one), activate = true).toJson()
        assertFalse(plain.contains("more") || plain.contains("rot"))
        // Garbage in it doesn't lose the layout.
        val bad = json.replace("[\"calendar\",\"clock\"]", "[3,\"map\",\"clock\",\"weather\",null]")
        assertEquals(listOf("weather", "clock"), DashLayoutStore.fromJson(bad).forHeadUnit(car).layouts.single().root.findLeaf("a")!!.cards)
    }

    @Test
    fun aSharedSlotIsEmptyOnlyWhenAllItsCardsAre() {
        val some = resolveEmptyCards(shared, { it == "map" || it == "clock" }, EmptyCardPolicy.PER_CARD)
        assertEquals(shared, some)
        assertEquals(DashNode.Leaf("map", "map"), resolveEmptyCards(shared, { it == "map" }, EmptyCardPolicy.PER_CARD))
    }

    @Test
    fun aSharedSlotLosesOnlyItsUnknownCards() {
        val car = HeadUnitKey("Car", 1024, 600)
        val store = DashLayoutStore().saveLayout(car, NamedDashLayout("a", "A", shared), activate = true)
        fun cards(known: (String) -> Boolean) = store.resolveLayout(car, 1000f, 560f, isKnownCard = known).root.leaves().map { it.cards }
        assertEquals(listOf(listOf("map"), listOf("calendar", "clock")), cards { it != "weather" })
        assertEquals(listOf(listOf("map")), cards { it == "map" })
    }

    @Test
    fun editsKeepASharedSlotsCards() {
        val swapped = swapLeaves(shared, "map", "a")
        assertEquals(listOf("weather", "calendar", "clock"), swapped.findLeaf("a")!!.cards)
        // Changing it changes the first; one that was already in the slot just comes first.
        assertEquals(listOf("media", "calendar", "clock"), changeCard(shared, "a", "media").findLeaf("a")!!.cards)
        assertEquals(listOf("clock", "calendar"), changeCard(shared, "a", "clock").findLeaf("a")!!.cards)
        assertEquals(DashNode.Leaf("a", "map", hideWhenEmpty = true), changeCard(shared, "a", "map").findLeaf("a"))
    }

    // ---------------------------------------------------------------- the spacing sliders

    @Test
    fun theSpacingSliderReachesZeroAndSticksToTheTheme() {
        assertEquals(0, snapToTheme(0f))
        assertEquals(2, snapToTheme(1.6f))
        assertEquals(10, snapToTheme(10.4f))
        for (near in listOf(10.6f, 12f, 13.4f)) assertNull(snapToTheme(near))
        assertEquals(14, snapToTheme(13.6f))
        assertEquals(DASH_GAP_MAX, snapToTheme(DASH_GAP_MAX.toFloat()))
        // A screen reader moves it by a twentieth at a time: it has to get from one end to the other.
        val step = DASH_GAP_MAX / 20f
        var at = 0f
        repeat(20) { at = snapToTheme(at + step)?.toFloat() ?: DEFAULT_GUTTER_DP }
        assertEquals(DASH_GAP_MAX, snapToTheme(at))
    }

    @Test
    fun theCornerSliderSticksToEachThemesOwn() {
        for (theme in CarThemes.all.map { it.dimens.cardRadius.value }) {
            assertEquals(0, snapToTheme(0f, theme, DASH_CORNER_MAX))
            assertNull(snapToTheme(theme, theme, DASH_CORNER_MAX))
            assertEquals(DASH_CORNER_MAX, snapToTheme(DASH_CORNER_MAX.toFloat(), theme, DASH_CORNER_MAX))
            var at = 0f
            repeat(20) { at = snapToTheme(at + DASH_CORNER_MAX / 20f, theme, DASH_CORNER_MAX)?.toFloat() ?: theme }
            assertEquals(DASH_CORNER_MAX, snapToTheme(at, theme, DASH_CORNER_MAX))
        }
    }
}
