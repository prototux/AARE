package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.withOnePane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        // A theme without lines gives the room to the map, and a swipe still minimizes them all.
        val bare = floatingPlan(ids.take(3), 901f, 934f, bar, gap, row = true, forAll = true, line = 0f)
        assertTrue(bare.forAll)
        assertEquals(floatingPlan(ids.take(3), 901f, 934f, bar, gap, row = true).room, bare.room)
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

    /** A swipe along cards that all fit: the next one opens beside the only open one, then the pair moves on, up to the last one. */
    @Test fun aSwipePassesOnWhichAreOpen() {
        val three = ids.take(3)
        val (weather, calendar, media) = three
        fun on(small: Set<String>, back: Boolean = false) = passedOn(three, small, back, two = true)
        assertEquals(setOf(media), on(setOf(calendar, media)))
        assertEquals(setOf(weather), on(setOf(media)))
        assertEquals(null, on(setOf(weather)))
        assertEquals(setOf(media), on(setOf(weather), back = true))
        assertEquals(null, on(setOf(media), back = true))
        assertEquals(setOf(weather), on(setOf(weather, calendar), back = true))
        for (small in listOf(emptySet(), three.toSet())) for (back in listOf(false, true)) assertEquals(null, on(small, back))
    }

    /** With no room for two it is one that moves on. */
    @Test fun aSwipePassesOnTheOnlyOpenOne() {
        val three = ids.take(3)
        val (weather, calendar, media) = three
        assertEquals(setOf(weather, media), passedOn(three, setOf(calendar, media), back = false, two = false))
        assertEquals(setOf(weather, calendar), passedOn(three, setOf(weather, media), back = false, two = false))
        assertEquals(null, passedOn(three, setOf(weather, calendar), back = false, two = false))
        assertEquals(setOf(weather, media), passedOn(three, setOf(weather, calendar), back = true, two = false))
    }

    /** On the F-150 Lightning two are open side by side, and wherever two are said to fit, the plan for them doesn't scroll. */
    @Test fun whereTwoFit() {
        for ((w, h, count) in listOf(Triple(901f, 934f, 3), Triple(768f, 1360f, 3), Triple(768f, 1360f, 4), Triple(600f, 1000f, 3))) {
            val some = ids.take(count)
            val one = some.drop(1).toSet()
            val plan = floatingPlan(some, w, h, bar, 0f, row = true, small = one)
            val two = floatingPlan(some, w, h, bar, 0f, row = true, small = one - some[1])
            assertEquals("$w $count", !two.scrolls, plan.fitsTwo(true, one))
        }
        assertTrue(floatingPlan(ids.take(3), 901f, 934f, bar, 0f, row = true, small = setOf(ids[1], ids[2])).fitsTwo(true, setOf(ids[1], ids[2])))
        assertFalse(floatingPlan(ids.take(3), 600f, 1000f, bar, 0f, row = true, small = setOf(ids[1], ids[2])).fitsTwo(true, setOf(ids[1], ids[2])))
    }

    /** Only the clear glass has lines between its cards; in another theme each has the usual arrow, whether they are apart there or not. */
    @Test fun linesAreForTheClearGlass() {
        for (theme in CarThemes.all) for (onePane in listOf(null, true, false)) {
            val own = theme.id in setOf("clear_frost", "clear_gradient", "color_flow")
            val spec = theme.withOnePane(onePane)
            assertEquals(theme.id, if (own) MinimizeButton.HANDLE else MinimizeButton.CORNER, MinimizeButton.HANDLE.on(spec))
            for (button in listOf(MinimizeButton.CORNER, MinimizeButton.TITLE)) assertEquals(theme.id, button, button.on(spec))
        }
    }

    /** A press moves the line between two cards to the open one, which gives the room for the one it leaves behind. */
    @Test fun aLineGoesToTheOpenCard() {
        val three = ids.take(3)
        val (weather, calendar, media) = three
        fun lines(vararg small: String) = (0..1).map { opensTo(three, it, small.toSet()) }
        assertEquals(listOf(1, 1), lines(weather, calendar))
        assertEquals(listOf(-1, -1), lines(calendar, media))
        assertEquals(listOf(1, -1), lines(weather, media))
        assertEquals(listOf(1, 0), lines(weather))
        assertEquals(listOf(-1, 1), lines(calendar))
        assertEquals(listOf(0, 0), lines())
        assertEquals(listOf(0, 0), lines(weather, calendar, media))
        assertEquals("to the nearer one", listOf(-1, -1, 1, 1), (0..3).map { opensTo(listOf("a", "b", "c", "d", "e"), it, setOf("b", "c", "d")) })
    }

    /** Pushed, it opens the card it leaves behind, or folds the one it goes to; an app's picture keeps its size. */
    @Test fun aLinePushed() {
        val three = ids.take(3)
        val (weather, calendar, media) = three
        assertEquals(Fold(calendar, small = false), pushed(three, 1, setOf(weather, calendar), on = true))
        assertEquals(null, pushed(three, 1, setOf(weather, calendar), on = false))
        assertEquals(Fold(media, small = true), pushed(three, 1, setOf(weather), on = true))
        assertEquals(Fold(calendar, small = true), pushed(three, 1, setOf(weather), on = false))
        val beside = listOf(APP_CARD, weather)
        assertEquals(null, pushed(beside, 0, emptySet(), on = false))
        assertEquals(Fold(weather, small = true), pushed(beside, 0, emptySet(), on = true))
        assertEquals(Fold(weather, small = false), pushed(beside, 0, setOf(weather), on = false))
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
