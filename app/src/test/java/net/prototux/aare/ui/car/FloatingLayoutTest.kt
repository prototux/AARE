package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingLayoutTest {
    private val ids = listOf("weather", "calendar", "media", "clock", "notification", "car", "trip", "face:mine")
    private val bar = 120f
    private val gap = 12f

    /** Car screens in dp: the F-150 Lightning's 15.5", usual wide ones, a tall one, a small one. */
    private val screens = listOf(901f to 934f, 1280f to 720f, 1024f to 600f, 800f to 480f, 768f to 1360f, 533f to 320f)

    private fun DashRect.overlaps(o: DashRect) = left < o.right && o.left < right && top < o.bottom && o.top < bottom

    /** Nothing minimized, each card alone, all but each, everything. */
    private val minimized = ids.toSet().let { all -> listOf(emptySet(), all) + all.map { setOf(it) } + all.map { all - it } }

    /** As they are before any scrolling; those there is no room for go on past the end of it, one way only. */
    @Test fun cardsStayOnTheScreenAboveTheBarAndApart() {
        for ((w, h) in screens) for (row in listOf(false, true)) for (small in minimized) for (count in 1..ids.size) {
            val plan = floatingPlan(ids.take(count), w, h, bar, gap, row, small)
            val cards = plan.cards.map { it.second }
            val isRow = plan.room.right == 0.dp
            cards.forEachIndexed { i, card ->
                assertTrue("$w x $h $card", card.left >= gap - 0.01f && card.top >= gap - 0.01f)
                if (!plan.scrolls || !isRow) assertTrue("$w x $h $card", card.right <= w - gap + 0.01f)
                if (!plan.scrolls || isRow) assertTrue("$w x $h $card", card.bottom <= h - bar + 0.01f)
                cards.drop(i + 1).forEach { assertTrue("$card and $it", !card.overlaps(it)) }
            }
        }
    }

    /** Where there are cards at all, none is left out; they scroll only when they have to. */
    @Test fun everyCardIsThere() {
        for ((w, h) in screens) for (row in listOf(false, true)) for (small in minimized) for (count in 1..ids.size) {
            val plan = floatingPlan(ids.take(count), w, h, bar, gap, row, small)
            if (plan.cards.isEmpty()) continue
            assertEquals(ids.take(count), plan.cards.map { it.first })
            val end = plan.cards.last().second
            val past = if (plan.room.right == 0.dp) end.right > w - gap + 0.01f else end.bottom > h - bar + 0.01f
            assertEquals("$w x $h row=$row $small", past, plan.scrolls)
        }
    }

    /** When there is more to scroll to, a card cut off by the end of the room shows it. */
    @Test fun theNextCardPeeksOut() {
        for (row in listOf(false, true)) for (small in minimized) {
            val plan = floatingPlan(ids, 901f, 934f, bar, gap, row, small)
            if (small.isEmpty()) assertTrue("row=$row", plan.scrolls)
            if (!plan.scrolls) continue
            val end = if (row) 901f - gap else 934f - bar
            val shown = plan.cards.map { it.second }.mapNotNull { card ->
                val (from, to) = if (row) card.left to card.right else card.top to card.bottom
                ((end - from) / (to - from)).takeIf { from < end && to > end }
            }
            assertTrue("row=$row $small $shown", shown.singleOrNull()?.let { it in 0.2f..0.75f } == true)
        }
    }

    /** Whatever the cards take, the map keeps a part free that a phone app's screen fits. */
    @Test fun theMapKeepsRoom() {
        for ((w, h) in screens) for (row in listOf(false, true)) for (small in minimized) {
            val plan = floatingPlan(ids, w, h, bar, gap, row, small)
            if (plan.cards.isEmpty()) continue
            assertTrue("$w x $h row=$row", launchedMapFits(w.dp - plan.room.right, h.dp - plan.room.bottom))
        }
    }

    @Test fun theLightningHasThreeCardsEitherWay() {
        val side = floatingPlan(ids.take(3), 901f, 934f, bar, gap, row = false)
        assertEquals(ids.take(3), side.cards.map { it.first })
        assertTrue(side.room.right > 0.dp)
        assertEquals(bar.dp, side.room.bottom)
        val row = floatingPlan(ids.take(3), 901f, 934f, bar, gap, row = true)
        assertEquals(ids.take(3), row.cards.map { it.first })
        assertEquals(0.dp, row.room.right)
        assertTrue(row.room.bottom > bar.dp)
    }

    /** A minimized card is as low as a button, or in a row narrow, and the others take what it left. */
    @Test fun theOthersGrowWhenOneIsMinimized() {
        for (row in listOf(false, true)) {
            fun plan(small: Set<String>) = floatingPlan(ids.take(3), 901f, 934f, bar, gap, row, small)
            fun FloatingPlan.size(id: String) = cards.first { it.first == id }.second.let { if (row) it.width else it.height }
            val open = plan(emptySet())
            val folded = plan(setOf("weather"))
            assertEquals(ids.take(3), folded.cards.map { it.first })
            assertEquals(if (row) 96f else 76f, folded.size("weather"), 0.01f)
            for (id in listOf("calendar", "media")) assertTrue("$id row=$row", folded.size(id) > open.size(id) + 30f)
            assertEquals("the map stays as it was", open.room, folded.room)
            // Nothing is left over between them and the edges.
            val end = folded.cards.last().second
            assertEquals(if (row) 901f - gap else 934f - bar, if (row) end.right else end.bottom, 0.01f)
        }
    }

    /** On one pane (no gap) each card begins where the one before ends, and together they fill it, edge to edge. */
    @Test fun onOnePaneNothingIsBetweenTheCards() {
        for ((w, h) in screens) for (row in listOf(false, true)) for (small in minimized) for (count in 1..ids.size) {
            val plan = floatingPlan(ids.take(count), w, h, 96f, 0f, row, small)
            if (plan.cards.isEmpty()) continue
            val isRow = plan.room.right == 0.dp
            val cards = plan.cards.map { it.second }
            cards.zipWithNext { a, b -> assertEquals(if (isRow) a.right else a.bottom, if (isRow) b.left else b.top, 0.01f) }
            assertEquals(0f, if (isRow) cards.first().left else cards.first().top, 0.01f)
            for (card in cards) if (isRow) assertEquals(h - 96f, card.bottom, 0.01f) else assertEquals(w, card.right, 0.01f)
            // All in a narrow column stay no higher than they need to be.
            if (!plan.scrolls) assertEquals("$w x $h row=$row $small $count", if (isRow) w else h - 96f, if (isRow) cards.last().right else cards.last().bottom, 0.01f)
        }
    }

    /** With every card minimized it's the map that grows, and each card still fits a finger. */
    @Test fun theMapGrowsWhenAllAreMinimized() {
        for (row in listOf(false, true)) {
            val open = floatingPlan(ids.take(3), 901f, 934f, bar, gap, row)
            val folded = floatingPlan(ids.take(3), 901f, 934f, bar, gap, row, ids.toSet())
            assertEquals(3, folded.cards.size)
            assertTrue(if (row) folded.room.bottom < open.room.bottom - 80.dp else folded.room.right < open.room.right - 150.dp)
            folded.cards.forEach { (id, rect) -> assertTrue(id, rect.width >= 76f && rect.height >= 76f) }
        }
    }

    /** A phone app laid out upright doesn't move for a column beside it. */
    @Test fun aTallScreenGetsTheRow() {
        val plan = floatingPlan(ids, 768f, 1360f, bar, gap, row = false)
        assertEquals(0.dp, plan.room.right)
        assertEquals(floatingPlan(ids, 768f, 1360f, bar, gap, row = true), plan)
    }

    @Test fun aSmallScreenIsLeftToTheMap() {
        assertEquals(emptyList<Pair<String, DashRect>>(), floatingPlan(ids, 533f, 320f, bar, gap, row = false).cards)
    }

    /** The map is behind the cards, never one of them. */
    @Test fun theCardsAreTheDashboardsButTheMap() {
        assertEquals(listOf(DashCard.CLOCK, DashCard.MEDIA), floatingCards(listOf(DashCard.CLOCK, DashCard.MAP, DashCard.MEDIA)))
        assertEquals(listOf(DashCard.WEATHER, DashCard.CALENDAR, DashCard.MEDIA), floatingCards(DashCard.defaultFor("aare", CarLayout.FLOATING)))
    }

    /** The styles there were before keep the cards they had. */
    @Test fun onlyDetailedStylesStartWithTheWeather() {
        for (style in CarStyles.all) assertEquals(style.themeId, style.themeId.startsWith("clear_") || style.themeId == "color_flow", DashCard.WEATHER in DashCard.defaultFor(style.themeId, style.layout))
        assertTrue(DashCard.WEATHER in DashCard.defaultFor("clear_frost", CarLayout.TASKBAR))
    }
}
