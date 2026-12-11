package net.prototux.aare.ui.car

import net.prototux.aare.ui.car.DashCard.CALENDAR
import net.prototux.aare.ui.car.DashCard.MAP
import net.prototux.aare.ui.car.DashCard.MEDIA
import net.prototux.aare.ui.car.DashCard.NOTIFICATION
import net.prototux.aare.ui.car.DashCard.WEATHER
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardCardsTest {
    @Test
    fun parseDropsUnknownAndRepeatedIds() {
        assertEquals(listOf(MEDIA, MAP), DashCard.parse(listOf("media", "gone", "map", "media")))
    }

    @Test
    fun slotsFollowTheOrderAndSkipCardsWithNothingToShow() {
        // No calendar event: the latest notification takes its slot, as before.
        assertEquals(listOf(MAP, MEDIA, NOTIFICATION), dashboardSlots(DashCard.DEFAULT, 3) { it != CALENDAR })
        assertEquals(listOf(MAP, MEDIA, CALENDAR), dashboardSlots(DashCard.DEFAULT, 3) { true })
    }

    @Test
    fun slotsStopAtTheScreensRoom() {
        assertEquals(listOf(MEDIA, MAP), dashboardSlots(listOf(MEDIA, MAP, WEATHER), 2) { true })
    }

    @Test
    fun theMapStandsInWhenNothingIsLeft() {
        assertEquals(listOf(MAP), dashboardSlots(listOf(CALENDAR), 3) { false })
    }

    @Test
    fun showingAddsAtTheEndAndHidingRemoves() {
        assertEquals(listOf(MAP, MEDIA, WEATHER), listOf(MAP, MEDIA).withCard(WEATHER, true))
        assertEquals(listOf(MAP, MEDIA), listOf(MAP, MEDIA).withCard(MEDIA, true))
        assertEquals(listOf(MEDIA), listOf(MAP, MEDIA).withCard(MAP, false))
    }

    @Test
    fun theLastCardCantBeHidden() {
        assertEquals(listOf(MAP), listOf(MAP).withCard(MAP, false))
    }

    @Test
    fun movingSwapsAndClamps() {
        assertEquals(listOf(MEDIA, MAP, CALENDAR), listOf(MAP, MEDIA, CALENDAR).movedBy(1, -1))
        assertEquals(listOf(MAP, MEDIA, CALENDAR), listOf(MAP, MEDIA, CALENDAR).movedBy(0, -1))
        assertEquals(listOf(MEDIA, CALENDAR, MAP), listOf(MAP, MEDIA, CALENDAR).movedBy(0, 5))
    }

    @Test
    fun switchOffIsTodaysSlotsWithTheFirstBig() {
        val l = dashboardLayout(listOf(MEDIA, MAP, CALENDAR), 3, mapBig = false) { true }
        assertEquals(DashSlots(listOf(MEDIA, MAP, CALENDAR), 0, bigFirst = true), l)
        assertEquals(listOf(0, 1, 2), (0..2).map(l::rank))
    }

    @Test
    fun theMapIsBigAndFirstWhereverItIs() {
        val l = dashboardLayout(listOf(MEDIA, MAP, CALENDAR), 3, mapBig = true) { true }
        assertEquals(DashSlots(listOf(MAP, MEDIA, CALENDAR), 0, bigFirst = true), l)
        assertEquals(listOf(0, 1, 2), (0..2).map(l::rank))
    }

    @Test
    fun theMapFirstIsUnchangedWithTheSwitchOn() {
        assertEquals(DashSlots(listOf(MAP, MEDIA, CALENDAR), 0, bigFirst = true), dashboardLayout(DashCard.DEFAULT, 3, mapBig = true) { true })
    }

    @Test
    fun theMapAfterTheSlotLimitStillShows() {
        val l = dashboardLayout(listOf(MEDIA, CALENDAR, NOTIFICATION, MAP), 3, mapBig = true) { true }
        assertEquals(DashSlots(listOf(MAP, MEDIA, CALENDAR), 0, bigFirst = true), l)
        // Cards with nothing to show are skipped before the limit, as without the switch.
        assertEquals(
            DashSlots(listOf(MAP, MEDIA, NOTIFICATION), 0, bigFirst = true),
            dashboardLayout(listOf(MEDIA, CALENDAR, NOTIFICATION, WEATHER, MAP), 3, mapBig = true) { it != CALENDAR },
        )
    }

    @Test
    fun aHiddenMapMakesTheSwitchDoNothing() {
        val order = listOf(MEDIA, CALENDAR, WEATHER)
        assertEquals(dashboardLayout(order, 3, mapBig = false) { true }, dashboardLayout(order, 3, mapBig = true) { true })
    }

    @Test
    fun theMapAloneIsBig() {
        assertEquals(DashSlots(listOf(MAP), 0, bigFirst = true), dashboardLayout(listOf(CALENDAR, MAP), 3, mapBig = true) { it != CALENDAR })
    }

    @Test
    fun twoSlotsKeepTheMapAndTheFirstOther() {
        assertEquals(DashSlots(listOf(MAP, MEDIA), 0, bigFirst = true), dashboardLayout(listOf(MEDIA, WEATHER, MAP), 2, mapBig = true) { true })
    }

    @Test
    fun theMapStaysOnTheLeftWhenACardBeforeItComesAndGoes() {
        val order = listOf(CALENDAR, MAP, MEDIA)
        assertEquals(DashSlots(listOf(MAP, CALENDAR, MEDIA), 0, bigFirst = true), dashboardLayout(order, 3, mapBig = true) { true })
        assertEquals(DashSlots(listOf(MAP, MEDIA), 0, bigFirst = true), dashboardLayout(order, 3, mapBig = true) { it != CALENDAR })
    }

    @Test
    fun theUsersOwnCardsAreKeptInTheOrder() {
        val order = DashCard.parse(listOf("map", "face:ab12", "clock", "face:ab12", "face:"))
        assertEquals(listOf(MAP, FaceCard("ab12"), DashCard.CLOCK), order)
        assertEquals(listOf("map", "face:ab12", "clock"), order.map(DashItem::id))
    }

    @Test
    fun aCardNotListedKeepsItsPlaceWhenTheOthersMove() {
        // A card of the user's whose file is gone stays in the saved order; the list moves the others around it.
        val gone = FaceCard("gone")
        val order = listOf(MEDIA, gone, WEATHER)
        assertEquals(listOf(WEATHER, gone, MEDIA), order.movedAmong(order - gone, 1, -1))
    }

    /** [order] by id, the automatic dashboard drawing [leaves] (also by id): who takes turns in its last place. */
    private fun turns(order: String, leaves: String, visible: (String) -> Boolean = { true }) =
        dashboardTurns(order.split(" "), leaves.split(" "), visible).joinToString(" ")

    @Test
    fun theCardsWithoutRoomTakeTurnsInTheLastPlace() {
        assertEquals("weather clock face:a", turns("map media weather clock face:a", "map media weather"))
        assertEquals("weather face:a", turns("map media weather clock face:a", "map media weather") { it != "clock" })
        // Everything fits: nothing takes turns.
        assertEquals("", turns("map media weather", "map media weather"))
        assertEquals("", turns("map", "map"))
    }

    @Test
    fun theMapNeverTakesTurns() {
        // The map drawn last: the card before it holds the place.
        assertEquals("weather clock", turns("media weather map clock", "media weather map"))
        assertEquals("", turns("map media", "map"))
    }

    @Test
    fun theCardsTakeTurnsRoundAndRound() {
        val turning = listOf(WEATHER, MEDIA, DashCard.CLOCK)
        assertEquals(MEDIA, nextInTurn(turning, WEATHER))
        assertEquals(WEATHER, nextInTurn(turning, DashCard.CLOCK))
        assertEquals(null, nextInTurn(listOf(DashCard.CLOCK), DashCard.CLOCK))
        assertEquals(null, nextInTurn(listOf(WEATHER, DashCard.CLOCK), MEDIA))
    }

    @Test
    fun swipesGoRoundBothWays() {
        val cards = listOf(WEATHER, MEDIA, DashCard.CLOCK)
        assertEquals(WEATHER, stackNeighbour(cards, DashCard.CLOCK, 1))
        assertEquals(DashCard.CLOCK, stackNeighbour(cards, WEATHER, -1))
        assertEquals(DashCard.CLOCK, stackNeighbour(cards, DashCard.CLOCK, 0))
        // The one shown is gone: from the first.
        assertEquals(MEDIA, stackNeighbour(cards, CALENDAR, 1))
    }

    @Test
    fun aSwipeGoesAllTheWayOrBack() {
        fun step(dragged: Float, furthest: Float = dragged) = swipeStep(dragged, furthest, enough = 24f)
        assertEquals(1, step(-100f))
        assertEquals(-1, step(100f))
        assertEquals(1, step(-25f)) // short, but a swipe
        assertEquals(0, step(-20f)) // not one
        assertEquals(0, step(-60f, furthest = -150f)) // drawn back
        assertEquals(1, step(-120f, furthest = -150f)) // a finger that slips a little as it lifts
        assertEquals(0, step(0f))
    }

    @Test
    fun theListIsPartedIntoTheBigTheFixedAndTheTurningCards() {
        fun zones(vararg order: DashItem, mapBig: Boolean = false) = dashboardZones(order.toList(), mapBig).values.joinToString("") { it.name.take(1) }
        val clock = DashCard.CLOCK
        assertEquals("BFTT", zones(MAP, MEDIA, WEATHER, clock))
        assertEquals("FBTT", zones(MEDIA, MAP, WEATHER, clock, mapBig = true))
        // Everything fits: nothing takes turns.
        assertEquals("BFF", zones(MEDIA, WEATHER, clock))
        assertEquals("B", zones(MAP))
        // The map can't take turns: the card before it holds the place.
        assertEquals("BTFT", zones(MEDIA, WEATHER, MAP, clock))
    }

    @Test
    fun withTheMapAlwaysBigTheOthersMoveAroundItsPlace() {
        // The settings list the map first and move only the others, around the map's slot.
        val order = listOf(MEDIA, MAP, WEATHER)
        assertEquals(listOf(WEATHER, MAP, MEDIA), order.movedAmong(order - MAP, 1, -1))
        assertEquals(listOf(WEATHER, MAP, MEDIA), order.movedAmong(order - MAP, 0, 1))
    }
}
