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

    /** The line to minimize them all has a part of its own above a row, of the room it takes from the map; beside a column it needs none. */
    @Test fun theLineForAllHasItsOwnRoom() {
        for ((w, h) in screens) for (gap in listOf(0f, 12f)) for (row in listOf(false, true)) for (small in listOf(emptySet(), setOf("weather"), ids.toSet())) {
            val plan = floatingPlan(ids.take(3), w, h, bar, gap, row, small, forAll = true)
            if (plan.cards.isEmpty()) continue
            val top = plan.cards.minOf { it.second.top }
            if (plan.room.right > 0.dp) assertEquals(gap, top, 0.01f)
            else assertEquals(plan.room.bottom.value, h - top + gap + if (plan.forAll) FOR_ALL else 0f, 0.01f)
            assertTrue("$w x $h", launchedMapFits(w.dp - plan.room.right, h.dp - plan.room.bottom))
        }
        assertTrue(floatingPlan(ids.take(3), 901f, 934f, 96f, 0f, row = true, forAll = true).forAll)
        assertEquals("no cards are given up for it", floatingPlan(ids, 768f, 1360f, bar, gap, true).cards.size, floatingPlan(ids, 768f, 1360f, bar, gap, true, forAll = true).cards.size)
    }

    /** All minimized, then back: those open before are open again, or all if none was. */
    @Test fun whatWasOpenComesBack() {
        val three = ids.take(3)
        val small = setOf("calendar", "media", "clock")
        assertEquals(small, broughtBack(three, small + three, before = small))
        assertEquals(setOf("clock"), broughtBack(three, small + three, before = small + three))
        assertEquals(emptySet<String>(), broughtBack(three, three.toSet(), before = emptySet()))
    }

    /** A swipe along cards that all fit: the next one opens as the first folds, up to the last one. */
    @Test fun aSwipePassesOnWhichIsOpen() {
        val three = ids.take(3)
        val weather = setOf("calendar", "media")
        val calendar = setOf("weather", "media")
        val media = setOf("weather", "calendar")
        assertEquals(calendar, passedOn(three, weather, back = false))
        assertEquals(media, passedOn(three, calendar, back = false))
        assertEquals(null, passedOn(three, media, back = false))
        assertEquals(calendar, passedOn(three, media, back = true))
        assertEquals(null, passedOn(three, weather, back = true))
        assertEquals("two stay open", setOf("weather"), passedOn(three, setOf("media"), back = false))
        for (small in listOf(emptySet(), three.toSet())) for (back in listOf(false, true)) assertEquals(null, passedOn(three, small, back))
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

    private fun around(w: Float, h: Float, small: Set<String> = emptySet(), count: Int = 3) =
        planAround(ids.take(count), w, h, 96f, 0f, 28f, small, 76f, PictureCard("map", 1.2f, 10f))

    /** On the F-150 Lightning a film stays as wide as the screen: all that goes under it is what it leaves. */
    @Test fun aFilmOnTheLightningKeepsItsSize() {
        val plan = around(901f, 934f)
        assertEquals(0.dp, plan.room.right)
        assertTrue("${plan.room}", 934f - plan.room.bottom.value - 28f >= 901f * 9 / 16 - 0.01f)
        val map = plan.cards.first()
        assertEquals("map", map.first)
        assertTrue("$map", map.second.width >= 300f && map.second.height >= 300f)
    }

    /** Under a film there are two lines of cards: all of them in sight, apart, none a sliver, whichever are minimized. */
    @Test fun theCardsUnderAFilmAreAllInSight() {
        for (gap in listOf(0f, 12f)) for (small in listOf(emptySet(), ids.take(3).toSet()) + ids.take(3).map { setOf(it) } + ids.take(3).map { ids.take(3).toSet() - it }) {
            val bar = 96f + 2 * gap
            val plan = planAround(ids.take(3), 901f, 934f, bar, gap, if (gap == 0f) 28f else 0f, small, 76f, PictureCard("map", 1.2f, 0f))
            assertTrue("$gap $small", plan.block && !plan.scrolls)
            assertEquals((listOf("map") + ids.take(3)).toSet(), plan.cards.map { it.first }.toSet())
            val rects = plan.cards.map { it.second }
            for ((id, rect) in plan.cards) {
                assertTrue("$gap $small $id $rect", rect.left >= gap && rect.right <= 901f - gap + 0.01f && rect.bottom <= 934f - bar + 0.01f && rect.top >= 934f - plan.room.bottom.value)
                assertTrue("$gap $small $id $rect", rect.width >= 240f && rect.height >= if (id in small) 76f else 140f)
            }
            rects.forEachIndexed { i, a -> rects.drop(i + 1).forEach { b -> assertTrue("$gap $small $a $b", a.right <= b.left + 0.01f || b.right <= a.left + 0.01f || a.bottom <= b.top + 0.01f || b.bottom <= a.top + 0.01f) } }
            assertEquals("no part is left over", 934f - bar, rects.drop(1).maxOf { it.bottom }, 0.01f)
        }
    }

    /** On a wide screen the cards are beside it: a row would take more of its height than they take of its width. */
    @Test fun aWideScreenHasTheCardsBesideAnApp() {
        for ((w, h) in listOf(1280f to 720f, 1024f to 600f, 800f to 480f)) assertTrue("$w x $h", around(w, h).room.right > 0.dp)
    }

    /** The one with a picture is first, keeps its shape whatever is minimized, and the others are there after it. */
    @Test fun aPictureKeepsItsShape() {
        val film = PictureCard("app", 16f / 9, 10f)
        for ((w, h) in screens) for (row in listOf(false, true)) for (small in minimized) for (count in 0..ids.size) {
            val plan = floatingPlan(ids.take(count), w, h, 96f, 0f, row, small, picture = film)
            if (plan.cards.isEmpty()) continue
            assertEquals(listOf("app") + ids.take(count), plan.cards.map { it.first })
            val rect = plan.cards.first().second
            assertEquals("$w x $h row=$row $small $count", 16f / 9, (rect.width - 20f) / (rect.height - 20f), 0.01f)
            assertTrue("$w x $h row=$row", launchedMapFits(w.dp - plan.room.right, h.dp - plan.room.bottom))
        }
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
