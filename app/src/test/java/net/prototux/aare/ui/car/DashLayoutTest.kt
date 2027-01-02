package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Test

class DashLayoutTest {
    private val mapLeaf = DashNode.Leaf("map", "map")
    private val mediaLeaf = DashNode.Leaf("media", "media")
    private val calLeaf = DashNode.Leaf("calendar", "calendar")
    private val weatherLeaf = DashNode.Leaf("weather", "weather")

    // ---------------------------------------------------------------- geometry

    @Test
    fun singleLeafFillsContainerWithNoDividers() {
        val geom = layoutGeometry(mapLeaf, widthDp = 1000f, heightDp = 600f, gutterDp = 12f)
        assertEquals(1, geom.leaves.size)
        assertTrue(geom.dividers.isEmpty())
        assertEquals(DashRect(0f, 0f, 1000f, 600f), geom.rectOf("map"))
    }

    @Test
    fun horizontalSplitPlacesVerticalDividerWithNoGapsOrOverlap() {
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf), listOf(0.6f, 0.4f))
        val geom = layoutGeometry(tree, widthDp = 1012f, heightDp = 500f, gutterDp = 12f)

        val mapRect = geom.rectOf("map")!!
        val mediaRect = geom.rectOf("media")!!
        assertEquals(DashRect(0f, 0f, 600f, 500f), mapRect)
        assertEquals(DashRect(612f, 0f, 400f, 500f), mediaRect)

        assertEquals(1, geom.dividers.size)
        val div = geom.dividers[0]
        assertEquals(DividerId(emptyList(), 0), div.id)
        assertEquals(SplitAxis.HORIZONTAL, div.splitAxis)
        assertEquals(DividerOrientation.VERTICAL, div.orientation)
        assertEquals(DashRect(600f, 0f, 12f, 500f), div.rect)
        assertExactPartition(geom, 1012f, 500f)
    }

    @Test
    fun nestedSplitCoversContainerExactlyWithNoOverlap() {
        val tree = DashNode.Split(
            SplitAxis.HORIZONTAL,
            listOf(
                mapLeaf,
                DashNode.Split(SplitAxis.VERTICAL, listOf(mediaLeaf, calLeaf), listOf(0.6f, 0.4f)),
            ),
            listOf(0.65f, 0.35f),
        )
        val geom = layoutGeometry(tree, widthDp = 1200f, heightDp = 700f, gutterDp = 12f)
        assertEquals(3, geom.leaves.size)
        assertEquals(2, geom.dividers.size)
        assertEquals(DividerOrientation.VERTICAL, geom.divider(DividerId(emptyList(), 0))!!.orientation)
        assertEquals(DividerOrientation.HORIZONTAL, geom.divider(DividerId(listOf(1), 0))!!.orientation)
        assertExactPartition(geom, 1200f, 700f)
    }

    @Test
    fun tinyContainerNeverProducesNegativeOrOverflowingRects() {
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf, weatherLeaf), listOf(1f, 1f, 1f))
        val geom = layoutGeometry(tree, widthDp = 10f, heightDp = 10f, gutterDp = 12f)
        assertExactPartition(geom, 10f, 10f)
        for (l in geom.leaves) {
            assertTrue(l.rect.width >= 0f && l.rect.height >= 0f)
            assertTrue(l.rect.right <= 10.01f && l.rect.bottom <= 10.01f)
        }
    }

    // ---------------------------------------------------------------- minimum sizes & fit

    @Test
    fun fitsChecksEveryLeafAgainstMinSizeTableAndFallback() {
        val mins = DashMinSizes(
            byCardId = mapOf("map" to CardMinSize(300f, 200f)),
            fallback = CardMinSize(150f, 100f),
        )
        val tree = DashNode.Split(
            SplitAxis.HORIZONTAL,
            listOf(mapLeaf, DashNode.Leaf("future", "next_turn")),
            listOf(0.6f, 0.4f),
        )
        // Usable width 500: map = 300, future = 200 (>= 150 fallback) -> fits.
        assertTrue(fits(tree, widthDp = 512f, heightDp = 200f, gutterDp = 12f, minSizes = mins))
        // Shrink height below map's 200 dp minimum -> fails.
        assertFalse(fits(tree, widthDp = 512f, heightDp = 190f, gutterDp = 12f, minSizes = mins))
        // Extreme weights starve map even though container is wide -> fails.
        val starved = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, weatherLeaf), listOf(0.1f, 0.9f))
        assertFalse(fits(starved, widthDp = 1012f, heightDp = 500f, gutterDp = 12f, minSizes = mins))
        // Every card has its own minimum; an unknown id (a card from a newer version) uses the fallback.
        assertEquals(DashCard.entries.map { it.id }.toSet(), DEFAULT_MIN_SIZES.byCardId.keys)
        assertEquals(DEFAULT_CARD_MIN_SIZE, DEFAULT_MIN_SIZES.of("future-card"))
    }

    // ---------------------------------------------------------------- divider drag, clamp, snap

    @Test
    fun moveDividerWithoutSnapClampsToMinimumSizes() {
        val mins = DashMinSizes(
            byCardId = mapOf(
                "map" to CardMinSize(250f, 180f),
                "media" to CardMinSize(200f, 100f),
            ),
        )
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf), listOf(0.5f, 0.5f))
        val div = DividerId(emptyList(), 0)

        // Drag far left: map stops at 250 dp.
        val left = moveDivider(tree, div, deltaDp = -400f, widthDp = 1012f, heightDp = 500f, gutterDp = 12f, minSizes = mins, snap = false)
        assertEquals(250f, layoutGeometry(left, 1012f, 500f, 12f).rectOf("map")!!.width, 0.1f)
        assertEquals(750f, layoutGeometry(left, 1012f, 500f, 12f).rectOf("media")!!.width, 0.1f)

        // Drag far right: media stops at 200 dp.
        val right = moveDivider(tree, div, deltaDp = 450f, widthDp = 1012f, heightDp = 500f, gutterDp = 12f, minSizes = mins, snap = false)
        assertEquals(800f, layoutGeometry(right, 1012f, 500f, 12f).rectOf("map")!!.width, 0.1f)
        assertEquals(200f, layoutGeometry(right, 1012f, 500f, 12f).rectOf("media")!!.width, 0.1f)

        // Moderate drag moves freely when snap = false.
        val mid = moveDivider(tree, div, deltaDp = 17f, widthDp = 1012f, heightDp = 500f, gutterDp = 12f, minSizes = mins, snap = false)
        assertEquals(517f, layoutGeometry(mid, 1012f, 500f, 12f).rectOf("map")!!.width, 0.1f)
    }

    @Test
    fun moveDividerSnapsToHalfThirdTwoThirdsAndEqual() {
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf), listOf(0.6f, 0.4f))
        val div = DividerId(emptyList(), 0)

        // Near 1/2 (600 - 90 = 510, within 30 dp of 500) -> snaps to 500.
        val toHalf = moveDivider(tree, div, deltaDp = -90f, widthDp = 1012f, heightDp = 500f, gutterDp = 12f, snap = true)
        assertEquals(500f, layoutGeometry(toHalf, 1012f, 500f, 12f).rectOf("map")!!.width, 0.2f)

        // Near 2/3 (600 + 55 = 655, within 30 dp of 666.7) -> snaps to 666.7.
        val toTwoThirds = moveDivider(tree, div, deltaDp = 55f, widthDp = 1012f, heightDp = 500f, gutterDp = 12f, snap = true)
        assertEquals(1000f * 2f / 3f, layoutGeometry(toTwoThirds, 1012f, 500f, 12f).rectOf("map")!!.width, 0.5f)

        // Near 1/3 (600 - 255 = 345, within 30 dp of 333.3) -> snaps to 333.3.
        val toThird = moveDivider(tree, div, deltaDp = -255f, widthDp = 1012f, heightDp = 500f, gutterDp = 12f, snap = true)
        assertEquals(1000f / 3f, layoutGeometry(toThird, 1012f, 500f, 12f).rectOf("map")!!.width, 0.5f)

        // Outside snap threshold (600 - 45 = 555) -> stays at 555.
        val free = moveDivider(tree, div, deltaDp = -45f, widthDp = 1012f, heightDp = 500f, gutterDp = 12f, snap = true)
        assertEquals(555f, layoutGeometry(free, 1012f, 500f, 12f).rectOf("map")!!.width, 0.2f)
    }

    @Test
    fun moveDividerInThreeWaySplitOnlyMovesAdjacentChildrenAndSnapsPairEqual() {
        // Usable = 1200 dp; weights [0.5, 0.2, 0.3] -> [600, 240, 360].
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf, weatherLeaf), listOf(0.5f, 0.2f, 0.3f))
        val div0 = DividerId(emptyList(), 0)
        // Pair (map, media) has 840 dp; pair-equal is 420 dp (delta = -180). Drag -170 snaps to -180.
        val moved = moveDivider(tree, div0, deltaDp = -170f, widthDp = 1224f, heightDp = 500f, gutterDp = 12f, snap = true)
        val geom = layoutGeometry(moved, 1224f, 500f, 12f)
        assertEquals(420f, geom.rectOf("map")!!.width, 0.5f)
        assertEquals(420f, geom.rectOf("media")!!.width, 0.5f)
        // Third child untouched!
        assertEquals(360f, geom.rectOf("weather")!!.width, 0.2f)
    }

    @Test
    fun outerDividerRespectsNestedSubtreeMinimums() {
        // Left: map (minW=220). Right: Vertical split of [Horizontal split [media(200), weather(200)] (weights 0.25/0.75), cal(180)].
        // For media (0.25 share of right width - 12) to stay >= 200, right needs >= 200/0.25 + 12 = 812 dp.
        val mins = DashMinSizes(
            byCardId = mapOf(
                "map" to CardMinSize(220f, 180f),
                "media" to CardMinSize(200f, 100f),
                "weather" to CardMinSize(200f, 100f),
                "calendar" to CardMinSize(180f, 100f),
            ),
        )
        val rightPane = DashNode.Split(
            SplitAxis.VERTICAL,
            listOf(
                DashNode.Split(SplitAxis.HORIZONTAL, listOf(mediaLeaf, weatherLeaf), listOf(0.25f, 0.75f)),
                calLeaf,
            ),
            listOf(0.5f, 0.5f),
        )
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, rightPane), listOf(0.3f, 0.7f))
        // Container 1512 dp wide (usable 1500 dp): drag outer divider far right.
        val moved = moveDivider(tree, DividerId(emptyList(), 0), deltaDp = 900f, widthDp = 1512f, heightDp = 600f, gutterDp = 12f, minSizes = mins, snap = false)
        assertTrue(fits(moved, widthDp = 1512f, heightDp = 600f, gutterDp = 12f, minSizes = mins))
        val mediaWidth = layoutGeometry(moved, 1512f, 600f, 12f).rectOf("media")!!.width
        assertEquals(200f, mediaWidth, 0.5f)
    }

    @Test
    fun dividerBoundsClampsLiveDragAndHandlesInvalidOrTightInputs() {
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf), listOf(0.5f, 0.5f))
        val bounds = dividerBounds(tree, DividerId(emptyList(), 0), 1012f, 500f, 12f)!!
        assertEquals(bounds.minDeltaDp, bounds.clampDelta(-999f), 0.01f)
        assertEquals(bounds.maxDeltaDp, bounds.clampDelta(999f), 0.01f)
        assertTrue(bounds.snapDeltasDp.all { it in bounds.minDeltaDp..bounds.maxDeltaDp })

        // Invalid divider id returns null / unchanged tree.
        assertNull(dividerBounds(tree, DividerId(listOf(0), 0), 1012f, 500f, 12f))
        assertEquals(tree, moveDivider(tree, DividerId(emptyList(), 5), 50f, 1012f, 500f, 12f))
        assertEquals(tree, moveDivider(tree, DividerId(emptyList(), 0), Float.NaN, 1012f, 500f, 12f))

        // Over-constrained container locks divider safely at 0 delta.
        val tightBounds = dividerBounds(tree, DividerId(emptyList(), 0), 200f, 500f, 12f)!!
        assertEquals(0f, tightBounds.minDeltaDp, 0.01f)
        assertEquals(0f, tightBounds.maxDeltaDp, 0.01f)
    }

    @Test
    fun snapSplitFractionSnapsWithinThresholdOnly() {
        assertEquals(0.5f, snapSplitFraction(0.52f), 0.0001f)
        assertEquals(1f / 3f, snapSplitFraction(0.35f), 0.0001f)
        assertEquals(2f / 3f, snapSplitFraction(0.65f), 0.0001f)
        assertEquals(0.42f, snapSplitFraction(0.42f), 0.0001f)
    }

    // ---------------------------------------------------------------- tree edits

    @Test
    fun swapLeavesMovesWholeLeavesKeepingStableIds() {
        val tree = defaultDashLayout(widthDp = 1160f, heightDp = 696f)
        val swapped = swapLeaves(tree, "map", "calendar")
        val geomBefore = layoutGeometry(tree, 1160f, 696f)
        val geomAfter = layoutGeometry(swapped, 1160f, 696f)

        // "map" leaf (id + cardId) moved into calendar's exact rect and vice versa.
        assertEquals(geomBefore.rectOf("calendar"), geomAfter.rectOf("map"))
        assertEquals(geomBefore.rectOf("map"), geomAfter.rectOf("calendar"))
        assertEquals(geomBefore.rectOf("media"), geomAfter.rectOf("media"))
        assertEquals("map", swapped.findLeaf("map")!!.cardId)
        assertEquals("calendar", swapped.findLeaf("calendar")!!.cardId)

        // Self-swap or unknown id is a no-op.
        assertEquals(tree, swapLeaves(tree, "map", "map"))
        assertEquals(tree, swapLeaves(tree, "map", "missing"))
    }

    @Test
    fun addCardPicksAxisFromLeafShapeFlattensSameAxisAndGeneratesUniqueIds() {
        // Wide single leaf -> splits horizontally.
        val wide = addCard(mapLeaf, "map", "media", widthDp = 1000f, heightDp = 500f)
        assertTrue(wide is DashNode.Split && wide.axis == SplitAxis.HORIZONTAL)
        assertEquals(listOf("map", "media"), wide.leaves().map { it.id })

        // Tall single leaf -> splits vertically.
        val tall = addCard(mapLeaf, "map", "media", widthDp = 400f, heightDp = 800f)
        assertTrue(tall is DashNode.Split && tall.axis == SplitAxis.VERTICAL)

        // Splitting media horizontally inside a horizontal split flattens into 3 siblings.
        val three = addCard(wide, "media", "weather", axis = SplitAxis.HORIZONTAL) as DashNode.Split
        assertEquals(SplitAxis.HORIZONTAL, three.axis)
        assertEquals(3, three.children.size)
        assertEquals(0.5f, three.weights[0], 0.001f)
        assertEquals(0.25f, three.weights[1], 0.001f)
        assertEquals(0.25f, three.weights[2], 0.001f)

        // Adding a second media card gets a unique deterministic leaf id.
        val twoMedia = addCard(three, "media", "media", axis = SplitAxis.VERTICAL)
        assertEquals(listOf("map", "media", "media-2", "weather"), twoMedia.leaves().map { it.id })
        assertEquals(listOf("map", "media", "media", "weather"), twoMedia.leaves().map { it.cardId })

        // canAddCard reflects minimum-size room.
        assertTrue(canAddCard(mapLeaf, "map", "weather", widthDp = 600f, heightDp = 400f))
        assertFalse(canAddCard(mapLeaf, "map", "weather", widthDp = 250f, heightDp = 200f, axis = SplitAxis.HORIZONTAL))
    }

    @Test
    fun duplicateCardTypesWorkAcrossAllEditsAndSerialization() {
        // Two media cards side by side, plus a calendar card.
        var tree: DashNode = mediaLeaf
        tree = addCard(tree, "media", "media", axis = SplitAxis.HORIZONTAL)
        tree = addCard(tree, "media-2", "calendar", axis = SplitAxis.VERTICAL)
        assertEquals(listOf("media", "media-2", "calendar"), tree.leaves().map { it.id })
        assertEquals(listOf("media", "media", "calendar"), tree.leaves().map { it.cardId })

        // Swap the two media leaves: each keeps its own id and switches rects.
        val beforeSwap = layoutGeometry(tree, 1000f, 600f)
        val swapped = swapLeaves(tree, "media", "media-2")
        val afterSwap = layoutGeometry(swapped, 1000f, 600f)
        assertEquals(beforeSwap.rectOf("media-2"), afterSwap.rectOf("media"))
        assertEquals(beforeSwap.rectOf("media"), afterSwap.rectOf("media-2"))

        // Change only "media-2" to weather; "media" stays media.
        val changed = changeCard(swapped, "media-2", "weather")
        assertEquals("media", changed.findLeaf("media")!!.cardId)
        assertEquals("weather", changed.findLeaf("media-2")!!.cardId)

        // Remove only "media-2" from the original duplicate-media tree; "media" stays.
        val removed = removeLeaf(tree, "media-2")
        assertEquals(listOf("media", "calendar"), removed.leaves().map { it.id })

        // Round-trip duplicate card types through JSON.
        val hu = HeadUnitKey("Mazda Connect", 1700, 640)
        val store = DashLayoutStore().saveLayout(hu, NamedDashLayout("dual", "Dual Media", tree))
        val restored = DashLayoutStore.fromJson(store.toJson()).forHeadUnit(hu).activeLayout!!.root
        assertEquals(listOf("media", "media-2", "calendar"), restored.leaves().map { it.id })
        assertEquals(listOf("media", "media", "calendar"), restored.leaves().map { it.cardId })
    }

    @Test
    fun removeLeafAllowsRemovingMapCollapsesSplitsAndProtectsLastCard() {
        // Music-centred dashboard: remove the map card from the default 3-card layout.
        val tree = defaultDashLayout(widthDp = 1160f, heightDp = 696f)
        val noMap = removeLeaf(tree, "map")
        assertTrue(noMap is DashNode.Split && noMap.axis == SplitAxis.VERTICAL)
        assertEquals(listOf("media", "calendar"), noMap.leaves().map { it.cardId })

        // Remove calendar -> collapses to single media leaf.
        val onlyMedia = removeLeaf(noMap, "calendar")
        assertEquals(mediaLeaf, onlyMedia)

        // Last card cannot be removed.
        assertFalse(canRemoveLeaf(onlyMedia, "media"))
        assertEquals(onlyMedia, removeLeaf(onlyMedia, "media"))
    }

    @Test
    fun changeCardUpdatesTypeIncludingOpenFutureCardIds() {
        val tree = defaultDashLayout(widthDp = 1160f, heightDp = 696f)
        val updated = changeCard(tree, "calendar", "next_turn")
        assertEquals("next_turn", updated.findLeaf("calendar")!!.cardId)
        // Geometry and stable leaf id unchanged.
        assertEquals(
            layoutGeometry(tree, 1160f, 696f).rectOf("calendar"),
            layoutGeometry(updated, 1160f, 696f).rectOf("calendar"),
        )
    }

    // ---------------------------------------------------------------- default layout parity

    @Test
    fun defaultLayoutMatchesPortraitRules() {
        val tree = defaultDashLayout(widthDp = 720f, heightDp = 1280f, gutterDp = 12f)
        val split = tree as DashNode.Split
        assertEquals(SplitAxis.VERTICAL, split.axis)
        assertEquals(listOf("map", "media", "calendar"), tree.leaves().map { it.cardId })

        val geom = layoutGeometry(tree, 720f, 1280f, 12f)
        assertEquals(180f, geom.rectOf("calendar")!!.height, 0.2f)
        val mapH = geom.rectOf("map")!!.height
        val mediaH = geom.rectOf("media")!!.height
        assertEquals(1.6f, mapH / mediaH, 0.01f)
        assertTrue(fits(tree, 720f, 1280f, 12f))
    }

    @Test
    fun defaultLayoutMatchesNarrowRules() {
        val tree = defaultDashLayout(widthDp = 500f, heightDp = 360f, gutterDp = 12f)
        val split = tree as DashNode.Split
        assertEquals(SplitAxis.VERTICAL, split.axis)
        assertEquals(listOf("map", "media"), tree.leaves().map { it.cardId })

        val geom = layoutGeometry(tree, 500f, 360f, 12f)
        assertEquals(112f, geom.rectOf("media")!!.height, 0.2f)
        assertEquals(236f, geom.rectOf("map")!!.height, 0.2f)
        assertTrue(fits(tree, 500f, 360f, 12f))
    }

    @Test
    fun defaultLayoutMatchesVeryWideRules() {
        // Mazda-like 1700 x 640 dp (> 2.1x aspect).
        val tree = defaultDashLayout(widthDp = 1700f, heightDp = 640f, gutterDp = 12f)
        val split = tree as DashNode.Split
        assertEquals(SplitAxis.HORIZONTAL, split.axis)
        assertEquals(listOf("map", "media", "calendar"), tree.leaves().map { it.cardId })

        val geom = layoutGeometry(tree, 1700f, 640f, 12f)
        val w0 = geom.rectOf("map")!!.width
        val w1 = geom.rectOf("media")!!.width
        val w2 = geom.rectOf("calendar")!!.width
        assertEquals(1.6f, w0 / w1, 0.01f)
        assertEquals(0.9f, w2 / w1, 0.01f)
        assertTrue(fits(tree, 1700f, 640f, 12f))
    }

    @Test
    fun defaultLayoutMatchesBigAndStackedRulesAndVisibilityFallback() {
        // No calendar event -> notification fills the 3rd slot, just like dashboardSlots().
        val tree = defaultDashLayout(
            widthDp = 1160f,
            heightDp = 696f,
            gutterDp = 12f,
            isVisible = { it != DashCard.CALENDAR.id },
        )
        val split = tree as DashNode.Split
        assertEquals(SplitAxis.HORIZONTAL, split.axis)
        assertEquals(listOf("map", "media", "notification"), tree.leaves().map { it.cardId })

        val geom = layoutGeometry(tree, 1160f, 696f, 12f)
        assertEquals(1.65f, geom.rectOf("map")!!.width / geom.rectOf("media")!!.width, 0.01f)
        assertEquals(1.3f, geom.rectOf("media")!!.height / geom.rectOf("notification")!!.height, 0.01f)
        assertTrue(fits(tree, 1160f, 696f, 12f))

        // Everything hidden -> falls back to a single map card.
        val fallback = defaultDashLayout(1160f, 696f, isVisible = { false })
        assertEquals(DashNode.Leaf("map", "map"), fallback)
    }

    // ---------------------------------------------------------------- empty cards

    @Test
    fun resolveEmptyCardsCollapsesByDefaultAndKeepsAtLeastOne() {
        val tree = defaultDashLayout(1160f, 696f)
        // Calendar has nothing to show -> media takes the whole right column, map untouched.
        val collapsed = resolveEmptyCards(tree, hasContent = { it != "calendar" })
        assertEquals(listOf("map", "media"), collapsed.leaves().map { it.cardId })
        val geomBefore = layoutGeometry(tree, 1160f, 696f)
        val geomAfter = layoutGeometry(collapsed, 1160f, 696f)
        assertEquals(geomBefore.rectOf("map"), geomAfter.rectOf("map"))
        assertEquals(696f, geomAfter.rectOf("media")!!.height, 0.1f)

        // KEEP policy leaves tree unchanged (edit mode).
        assertEquals(tree, resolveEmptyCards(tree, hasContent = { false }, policy = EmptyCardPolicy.KEEP))

        // All empty under COLLAPSE -> keeps first leaf so screen is never blank.
        assertEquals(mapLeaf, resolveEmptyCards(tree, hasContent = { false }))
    }

    @Test
    fun aMinimizedCardShrinksToAStripAndItsNeighboursTakeTheSpace() {
        // A column: clock, phone, speed, equal thirds of 600 dp; the phone shrinks to one line.
        val col = DashNode.Split(SplitAxis.VERTICAL,
            listOf(DashNode.Leaf("clock", "clock"), DashNode.Leaf("phone", "phone"), DashNode.Leaf("speed", "speed")), listOf(1f, 1f, 1f))
        val min = minimizeLeaves(col, setOf("phone"), 300f, 600f, gutterDp = 0f)
        val geom = layoutGeometry(min, 300f, 600f, 0f)
        assertEquals(MINIMIZED_ROW_DP, geom.rectOf("phone")!!.height, 0.5f)
        assertEquals((600f - MINIMIZED_ROW_DP) / 2, geom.rectOf("clock")!!.height, 0.5f)
        assertEquals((600f - MINIMIZED_ROW_DP) / 2, geom.rectOf("speed")!!.height, 0.5f)
        // In a row of cards it becomes a narrow column instead.
        val row = col.copy(axis = SplitAxis.HORIZONTAL)
        assertEquals(MINIMIZED_COLUMN_DP, layoutGeometry(minimizeLeaves(row, setOf("phone"), 900f, 300f, 0f), 900f, 300f, 0f).rectOf("phone")!!.width, 0.5f)
        // Nested: the strip is measured in its own split.
        val nested = DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("map", "map"), col), listOf(0.5f, 0.5f))
        assertEquals(MINIMIZED_ROW_DP, layoutGeometry(minimizeLeaves(nested, setOf("phone"), 600f, 600f, 0f), 600f, 600f, 0f).rectOf("phone")!!.height, 0.5f)
        // Already smaller, or the only card: unchanged.
        val tiny = col.copy(weights = listOf(1f, 0.05f, 1f))
        val tinyPhone = layoutGeometry(tiny, 300f, 600f, 0f).rectOf("phone")!!.height
        assertEquals(tinyPhone, layoutGeometry(minimizeLeaves(tiny, setOf("phone"), 300f, 600f, 0f), 300f, 600f, 0f).rectOf("phone")!!.height, 0.5f)
        val alone = DashNode.Leaf("phone", "phone")
        assertEquals(alone, minimizeLeaves(alone, setOf("phone"), 300f, 600f))
    }

    // ---------------------------------------------------------------- store & serialization

    @Test
    fun aStoreKnowsWhetherAnyCarHasAChosenLayout() {
        // For settings from before the Automatic / Custom switch (see withOwnDashboards).
        val car = HeadUnitKey("Mazda", 1700, 640)
        val layout = NamedDashLayout("l", "L", DashNode.Leaf("map", "map"))
        assertFalse(DashLayoutStore().hasActiveLayout())
        assertFalse(DashLayoutStore().saveLayout(car, layout, activate = false).hasActiveLayout())
        assertTrue(DashLayoutStore().saveLayout(car, layout, activate = true).hasActiveLayout())
    }


    @Test
    fun aMalformedOrHandEditedStoreFallsBackToAutomaticAndNeverThrows() {
        // dashboard_layouts comes in through the settings file too, which isn't trusted.
        val car = HeadUnitKey("Mazda", 1700, 640)
        fun store(root: String) = """{"v":1,"hus":[{"hu":"Mazda","w":1700,"h":640,"layouts":[{"id":"x","name":"x","root":$root}],"active":"x"}]}"""
        val leaf = """{"t":"l","id":"a","c":"map"}"""
        val inputs = listOf(
            null, "", "   ", "not json", "[]", "{}", "{\"v\":2}", "{\"v\":1,\"hus\":5}", "{\"v\":1,\"hus\":[5,null,\"x\"]}",
            """{"v":1,"hus":[{"hu":"","w":-1,"h":"x","layouts":[]}]}""",
            store("null"), store("5"), store("{}"), store("""{"t":"q"}"""),
            store("""{"t":"h","w":[3e38,3e38],"c":[$leaf,$leaf]}"""),
            store("""{"t":"h","w":[1,"x"],"c":[$leaf,$leaf]}"""),
            store("""{"t":"h","w":[1],"c":[$leaf,$leaf]}"""),
            store("""{"t":"h","w":[0,-1],"c":[$leaf,$leaf]}"""),
            store("""{"t":"h","w":[],"c":[]}"""),
            store("""{"t":"l","id":"a","c":"no-such-card"}"""),
            store("""{"t":"l","id":"a","c":"map","hide":"yes"}"""),
            store((1..200).fold(leaf) { acc, _ -> """{"t":"v","w":[1,1],"c":[$acc,$leaf]}""" }),
            store("""{"t":"h","w":[${(1..500).joinToString(",") { "1" }}],"c":[${(1..500).joinToString(",") { leaf }}]}"""),
        )
        val known = DashCard.entries.map { it.id }.toSet()
        for (raw in inputs) {
            val resolved = DashLayoutStore.fromJson(raw).resolveLayout(car, 1580f, 616f, minSizes = DISPLAY_MIN_SIZES, isKnownCard = { it in known })
            val geom = layoutGeometry(resolved.root, 1580f, 616f, DEFAULT_GUTTER_DP)
            assertTrue("leaves for $raw", geom.leaves.isNotEmpty())
            for ((_, r) in geom.leaves) {
                assertTrue("finite rect for $raw", r.width.isFinite() && r.height.isFinite() && r.width >= 0f && r.height >= 0f)
            }
        }
    }


    @Test
    fun swappedCardBelowItsEditorMinimumStillShowsTheSavedLayout() {
        // The user's car-test case: the trip card (min 120 wide) swapped into a narrow slot meant for the speed.
        val car = HeadUnitKey("Mazda", 1700, 640)
        val tree = DashNode.Split(SplitAxis.HORIZONTAL,
            listOf(DashNode.Leaf("a", DashCard.SPEED.id), DashNode.Leaf("b", DashCard.TRIP.id), DashNode.Leaf("c", DashCard.MEDIA.id)),
            listOf(0.44f, 0.06f, 0.5f))
        val store = DashLayoutStore().saveLayout(car, NamedDashLayout("l", "Swapped", tree))
        assertFalse(fits(tree, 1580f, 616f, DEFAULT_GUTTER_DP, DEFAULT_MIN_SIZES))
        assertEquals(DashLayoutSource.CUSTOM, store.resolveLayout(car, 1580f, 616f, minSizes = DISPLAY_MIN_SIZES).source)
    }


    @Test
    fun storeManagesMultipleNamedLayoutsPerHeadUnitAndResolutionFallback() {
        val mazdaWide = HeadUnitKey("Mazda Connect", 1700, 640)
        val mazdaSmall = HeadUnitKey("Mazda Connect", 800, 480)
        val unknownCar = HeadUnitKey("Rental", 1280, 720)

        val musicTree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mediaLeaf, weatherLeaf, calLeaf), listOf(0.5f, 0.25f, 0.25f))
        val navTree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf), listOf(0.7f, 0.3f))

        var store = DashLayoutStore()
            .rememberHeadUnit(mazdaWide)
            .saveLayout(mazdaWide, NamedDashLayout("music", "Music & Weather", musicTree), activate = true)
            .saveLayout(mazdaWide, NamedDashLayout("nav", "Road Trip", navTree), activate = false)

        assertEquals("music", store.forHeadUnit(mazdaWide).activeLayoutId)
        assertEquals(2, store.forHeadUnit(mazdaWide).layouts.size)

        // Active custom layout resolves on Mazda wide.
        val resolvedMusic = store.resolveLayout(mazdaWide, 1580f, 616f)
        assertEquals(DashLayoutSource.CUSTOM, resolvedMusic.source)
        assertEquals("music", resolvedMusic.layoutId)

        // Same HU negotiating a different screen size has no entry -> automatic.
        val diffSize = store.resolveLayout(mazdaSmall, 680f, 456f)
        assertEquals(DashLayoutSource.AUTOMATIC, diffSize.source)
        assertNull(diffSize.layoutId)

        // Unknown HU -> automatic.
        assertEquals(DashLayoutSource.AUTOMATIC, store.resolveLayout(unknownCar, 1160f, 696f).source)

        // Active custom layout that no longer fits a shrunk container -> falls back to automatic.
        val tooSmall = store.resolveLayout(mazdaWide, 350f, 616f)
        assertEquals(DashLayoutSource.FALLBACK_TOO_SMALL, tooSmall.source)

        // Rename, select, delete.
        store = store.renameLayout(mazdaWide, "nav", "Highway")
        assertEquals("Highway", store.forHeadUnit(mazdaWide).layouts.first { it.id == "nav" }.name)

        store = store.selectLayout(mazdaWide, "nav")
        assertEquals("nav", store.forHeadUnit(mazdaWide).activeLayoutId)

        // Deleting active layout reverts to automatic while keeping the other layout.
        store = store.deleteLayout(mazdaWide, "nav")
        assertNull(store.forHeadUnit(mazdaWide).activeLayoutId)
        assertEquals(1, store.forHeadUnit(mazdaWide).layouts.size)

        // Deleting the last layout still keeps the remembered HU and its screen size for offline phone editing.
        store = store.deleteLayout(mazdaWide, "music")
        assertTrue(mazdaWide in store.knownHeadUnits())
        assertTrue(store.forHeadUnit(mazdaWide).layouts.isEmpty())
        assertEquals(listOf(mazdaWide), store.headUnitsByName("Mazda Connect"))

        // Explicit forgetHeadUnit removes it.
        store = store.forgetHeadUnit(mazdaWide)
        assertTrue(store.knownHeadUnits().isEmpty())
    }

    @Test
    fun nextLayoutCyclesAutomaticAndTheSavedLayoutsInOrder() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val leaf = DashNode.Leaf("map", DashCard.MAP.id)
        var store = DashLayoutStore()
        // Nothing saved: Automatic stays.
        assertNull(store.layoutAfter(car, null))
        store = store.saveLayout(car, NamedDashLayout("a", "A", leaf), activate = false)
            .saveLayout(car, NamedDashLayout("b", "B", leaf), activate = false)
        assertEquals("a", store.layoutAfter(car, null))
        assertEquals("b", store.layoutAfter(car, "a"))
        assertNull(store.layoutAfter(car, "b"))
        // A layout that's gone (deleted on the phone): start over at the first.
        assertEquals("a", store.layoutAfter(car, "gone"))
    }

    @Test
    fun homeOnTheDashboardOpensThePickerOnceALayoutIsSaved() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val state = CarUiState().apply { headUnitName = car.headUnitName; screenWidthDp = car.widthDp; screenHeightDp = car.heightDp }
        assertFalse(state.canPickDashLayout())
        state.dashLayouts = DashLayoutStore().saveLayout(car, NamedDashLayout("a", "A", DashNode.Leaf("map", DashCard.MAP.id)), activate = false)
        assertTrue(state.canPickDashLayout())
        // Automatic until the dashboard is set to Custom with that layout active.
        assertNull(state.activeDashLayoutId())
        state.editingLayout = true
        assertFalse(state.canPickDashLayout())
    }

    @Test
    fun thePickerOffersTheStarredLayoutsOrAllWhileNoneIs() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val state = CarUiState().apply { headUnitName = car.headUnitName; screenWidthDp = car.widthDp; screenHeightDp = car.heightDp }
        val leaf = DashNode.Leaf("map", DashCard.MAP.id)
        var store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", leaf), activate = false)
            .saveLayout(car, NamedDashLayout("b", "B", leaf), activate = false)
        state.dashLayouts = store
        assertEquals(listOf("a", "b"), state.pickableDashLayouts().map { it.id })
        assertEquals(listOf(null, "a", "b"), state.dashLayoutChoices())
        store = store.setFavorite(car, "b", true)
        state.dashLayouts = store
        assertEquals(listOf("b"), state.pickableDashLayouts().map { it.id })
        // Automatic always; the one shown stays, starred or not.
        assertEquals(listOf(null, "b"), state.dashLayoutChoices())
        state.dashboardCustom = true
        state.dashLayouts = store.selectLayout(car, "b")
        assertEquals(listOf(null, "b"), state.dashLayoutChoices())
        state.dashLayouts = store.selectLayout(car, "a")
        assertEquals(listOf(null, "b", "a"), state.dashLayoutChoices())
        // The star is saved with the layouts.
        assertTrue(DashLayoutStore.fromJson(store.toJson()).forHeadUnit(car).layouts.single { it.id == "b" }.favorite)
    }

    @Test
    fun movingALayoutReordersTheListAndTheCarsCycleAndStopsAtTheEnds() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val leaf = DashNode.Leaf("map", DashCard.MAP.id)
        var store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", leaf), activate = false)
            .saveLayout(car, NamedDashLayout("b", "B", leaf), activate = false)
            .saveLayout(car, NamedDashLayout("c", "C", leaf), activate = false)
        store = store.moveLayout(car, "c", -1)
        assertEquals(listOf("a", "c", "b"), store.forHeadUnit(car).layouts.map { it.id })
        // The car's "Next layout" follows the new order.
        assertEquals("b", store.layoutAfter(car, "c"))
        // Already first: unchanged. Unknown layout: unchanged.
        assertSame(store, store.moveLayout(car, "a", -1))
        assertSame(store, store.moveLayout(car, "zz", 1))
        store = store.moveLayout(car, "a", 5)
        assertEquals(listOf("c", "b", "a"), store.forHeadUnit(car).layouts.map { it.id })
        // The order is saved.
        assertEquals(listOf("c", "b", "a"), DashLayoutStore.fromJson(store.toJson()).forHeadUnit(car).layouts.map { it.id })
    }

    @Test
    fun copyingALayoutToAnotherCarKeepsItsLookButNotItsStar() {
        val mazda = HeadUnitKey("Mazda Connect", 1700, 640)
        val dhu = HeadUnitKey("DHU", 1280, 720)
        val leaf = DashNode.Leaf("map", DashCard.MAP.id)
        val original = NamedDashLayout("a", "A", leaf, favorite = true, cornerDp = 12, hideRail = true)
        val store = DashLayoutStore()
            .saveLayout(mazda, original)
            .saveLayout(dhu, NamedDashLayout(nextLayoutId(emptyList()), "Mine", leaf), activate = false)
        val (next, id) = store.copyLayout(original, mazda, dhu, "A copy")!!
        val copy = next.forHeadUnit(dhu).layouts.single { it.id == id }
        assertEquals("A copy", copy.name)
        assertFalse(copy.favorite)
        assertEquals(12, copy.cornerDp)
        assertTrue(copy.hideRail)
        // A new id there, made active there; the original car is untouched.
        assertEquals(2, next.forHeadUnit(dhu).layouts.map { it.id }.distinct().size)
        assertEquals(id, next.forHeadUnit(dhu).activeLayoutId)
        assertEquals(store.forHeadUnit(mazda), next.forHeadUnit(mazda))
        // A car that can't hold layouts: nothing copied.
        assertNull(store.copyLayout(original, mazda, HeadUnitKey("", 0, 0), "x"))
    }

    @Test
    fun copyingALayoutKeepsItsDensityOnlyOnTheSameScreen() {
        val mazda = HeadUnitKey("Mazda Connect", 1700, 640)
        val dhu = HeadUnitKey("Desktop Head Unit", 800, 480)
        val original = NamedDashLayout("l1", "Dense", mapLeaf, densityDpi = 200)
        val store = DashLayoutStore().saveLayout(mazda, original).rememberHeadUnit(dhu)
        fun copiedTo(to: HeadUnitKey) = store.copyLayout(original, mazda, to, "Copy")!!.let { (next, id) ->
            next.forHeadUnit(to).layouts.single { it.id == id }
        }
        assertEquals(200, copiedTo(mazda).densityDpi)
        assertNull(copiedTo(dhu).densityDpi)
    }

    @Test
    fun rememberedHeadUnitWithNoLayoutsYetPersistsScreenSizeAcrossJsonRoundTrip() {
        val mazda = HeadUnitKey("Mazda Connect", 1700, 640)
        val store = DashLayoutStore().rememberHeadUnit(mazda)
        val restored = DashLayoutStore.fromJson(store.toJson())
        assertEquals(listOf(mazda), restored.knownHeadUnits())
        assertNull(restored.forHeadUnit(mazda).activeLayoutId)
        assertTrue(restored.forHeadUnit(mazda).layouts.isEmpty())
    }

    @Test
    fun contentSizeIsRememberedKeptBySavesAndRoundTrips() {
        val mazda = HeadUnitKey("Mazda Connect", 1700, 640)
        var store = DashLayoutStore().rememberContentSize(mazda, 1580, 616)
        assertTrue(store === store.rememberContentSize(mazda, 1580, 616))
        store = store.saveLayout(mazda, NamedDashLayout("l1", "Mine", mapLeaf))
        val entry = DashLayoutStore.fromJson(store.toJson()).forHeadUnit(mazda)
        assertEquals(1580, entry.contentWidthDp)
        assertEquals(616, entry.contentHeightDp)
        assertEquals("l1", entry.activeLayoutId)
    }

    @Test
    fun storeHandlesUnknownCardIdsSafelyOnResolve() {
        val hu = HeadUnitKey("Mazda Connect", 1700, 640)
        val mixed = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, DashNode.Leaf("nt", "next_turn")), listOf(0.7f, 0.3f))
        val onlyUnknown = DashNode.Leaf("nt", "next_turn")

        val known = DashCard.entries.map { it.id }.toSet()
        val s1 = DashLayoutStore().saveLayout(hu, NamedDashLayout("l1", "Future", mixed))
        val r1 = s1.resolveLayout(hu, 1580f, 616f, isKnownCard = { it in known })
        assertEquals(DashLayoutSource.CUSTOM, r1.source)
        assertEquals(listOf("map"), r1.root.leaves().map { it.cardId })

        val s2 = DashLayoutStore().saveLayout(hu, NamedDashLayout("l2", "All Future", onlyUnknown))
        val r2 = s2.resolveLayout(hu, 1580f, 616f, isKnownCard = { it in known })
        assertEquals(DashLayoutSource.FALLBACK_UNKNOWN_CARDS, r2.source)
    }

    @Test
    fun jsonRoundTripPreservesSpecialHeadUnitNamesNestedTreesAndUnknownCardIds() {
        val hu1 = HeadUnitKey("Mazda \"MZD\" @ 2024", 1700, 640)
        val hu2 = HeadUnitKey("VW MIB3", 1280, 720)
        val tree1 = DashNode.Split(
            SplitAxis.HORIZONTAL,
            listOf(
                mapLeaf,
                DashNode.Split(
                    SplitAxis.VERTICAL,
                    listOf(mediaLeaf, DashNode.Leaf("turn", "next_turn")),
                    listOf(0.56522f, 0.43478f),
                ),
            ),
            listOf(0.62264f, 0.37736f),
        )
        val original = DashLayoutStore()
            .saveLayout(hu1, NamedDashLayout("road", "Road Trip", tree1), activate = true)
            .saveLayout(hu1, NamedDashLayout("music", "Music Only", mediaLeaf), activate = false)
            .saveLayout(hu2, NamedDashLayout("auto", "Saved", weatherLeaf), activate = false)

        val json = original.toJson()
        val parsed = DashLayoutStore.fromJson(json)

        assertEquals(setOf(hu1, hu2), parsed.entries.keys)
        assertEquals("road", parsed.forHeadUnit(hu1).activeLayoutId)
        assertNull(parsed.forHeadUnit(hu2).activeLayoutId)

        val loadedTree = parsed.forHeadUnit(hu1).activeLayout!!.root
        assertEquals(listOf("map", "media", "next_turn"), loadedTree.leaves().map { it.cardId })
        assertEquals(listOf("map", "media", "turn"), loadedTree.leaves().map { it.id })

        // Geometry matches within 0.05 dp after weight rounding.
        val gOrig = layoutGeometry(tree1, 1580f, 616f)
        val gLoaded = layoutGeometry(loadedTree, 1580f, 616f)
        for (id in listOf("map", "media", "turn")) {
            val a = gOrig.rectOf(id)!!
            val b = gLoaded.rectOf(id)!!
            assertEquals(a.left, b.left, 0.05f)
            assertEquals(a.top, b.top, 0.05f)
            assertEquals(a.width, b.width, 0.05f)
            assertEquals(a.height, b.height, 0.05f)
        }
    }

    @Test
    fun layoutsFromANewerVersionAreNeverSavedOverOnTheirOwn() {
        // A backup from a newer app: its layouts read as none, and recording the screen size
        // (which saves the store) leaves the setting alone.
        val newer = DashLayoutStore.fromJson("""{"v":2,"hus":[{"hu":"Mazda","w":1700,"h":640,"layouts":[]}]}""")
        assertTrue(newer.fromNewerVersion)
        assertTrue(newer.entries.isEmpty())
        val key = HeadUnitKey("Mazda", 1700, 640)
        assertSame(newer, newer.rememberContentSize(key, 1500, 600))
    }

    @Test
    fun fromJsonHandlesGarbageUnsupportedVersionsCorruptEntriesAndDuplicateLeafIds() {
        assertEquals(DashLayoutStore(), DashLayoutStore.fromJson(null))
        assertEquals(DashLayoutStore(), DashLayoutStore.fromJson(""))
        assertEquals(DashLayoutStore(), DashLayoutStore.fromJson("not json at all {{{"))
        assertEquals(DashLayoutStore(fromNewerVersion = true), DashLayoutStore.fromJson("""{"v":99,"hus":[]}"""))
        assertEquals(DashLayoutStore(), DashLayoutStore.fromJson("""{"hus":[]}"""))

        // Mix of corrupt and valid entries: corrupt ones are skipped, valid ones load,
        // dangling active id is cleared, and duplicate leaf ids are deduplicated.
        val mixed = """
        {
          "v": 1,
          "hus": [
            {"hu": "", "w": 1000, "h": 500, "layouts": []},
            {"hu": "BadSize", "w": -1, "h": 500, "layouts": [{"id":"a","name":"A","root":{"t":"l","id":"m","c":"map"}}]},
            {
              "hu": "GoodCar",
              "w": 1280,
              "h": 720,
              "active": "broken",
              "layouts": [
                {"id": "broken", "name": "Broken", "root": {"t": "h", "w": [-1, 1], "c": [{"t":"l","id":"a","c":"map"},{"t":"l","id":"b","c":"media"}]}},
                {"id": "dup", "name": "DupIds", "root": {"t": "h", "w": [1, 1], "c": [{"t":"l","id":"clock","c":"clock"},{"t":"l","id":"clock","c":"clock"}]}}
              ]
            }
          ]
        }
        """.trimIndent()
        val parsed = DashLayoutStore.fromJson(mixed)
        val key = HeadUnitKey("GoodCar", 1280, 720)
        assertEquals(listOf(key), parsed.knownHeadUnits())
        val hu = parsed.forHeadUnit(key)
        assertNull(hu.activeLayoutId)
        assertEquals(1, hu.layouts.size)
        val leafIds = hu.layouts[0].root.leaves().map { it.id }
        assertEquals(2, leafIds.distinct().size)
        assertEquals(listOf("clock", "clock-2"), leafIds)
    }

    // ---------------------------------------------------------------- hideWhenEmpty

    @Test
    fun hideWhenEmptyPerCardCollapsesFlaggedOnlyKeepsUnflaggedAndNeverEmpties() {
        val notifLeaf = DashNode.Leaf("notification", "notification", hideWhenEmpty = false)
        val hideCalLeaf = DashNode.Leaf("calendar", "calendar", hideWhenEmpty = true)
        val tree = DashNode.Split(
            SplitAxis.HORIZONTAL,
            listOf(
                mapLeaf,
                DashNode.Split(SplitAxis.VERTICAL, listOf(hideCalLeaf, notifLeaf), listOf(0.5f, 0.5f)),
            ),
            listOf(0.6f, 0.4f),
        )

        // Calendar and notification are both empty: calendar (hideWhenEmpty=true) collapses so
        // notification (hideWhenEmpty=false) takes the whole right column; map is untouched.
        val resolved = resolveEmptyCards(tree, hasContent = { it == "map" }, policy = EmptyCardPolicy.PER_CARD)
        assertEquals(listOf("map", "notification"), resolved.leaves().map { it.id })
        val gBefore = layoutGeometry(tree, 1160f, 696f)
        val gAfter = layoutGeometry(resolved, 1160f, 696f)
        assertEquals(gBefore.rectOf("map"), gAfter.rectOf("map"))
        assertEquals(696f, gAfter.rectOf("notification")!!.height, 0.1f)

        // When calendar gets content again, it stays in place.
        val withEvent = resolveEmptyCards(tree, hasContent = { it == "map" || it == "calendar" }, policy = EmptyCardPolicy.PER_CARD)
        assertEquals(listOf("map", "calendar", "notification"), withEvent.leaves().map { it.id })

        // Never empty: if EVERY leaf is flagged hideWhenEmpty and empty, keep the first leaf.
        val allHidden = DashNode.Split(
            SplitAxis.HORIZONTAL,
            listOf(
                DashNode.Leaf("calendar", "calendar", hideWhenEmpty = true),
                DashNode.Leaf("notification", "notification", hideWhenEmpty = true),
            ),
            listOf(0.5f, 0.5f),
        )
        assertEquals(
            DashNode.Leaf("calendar", "calendar", hideWhenEmpty = true),
            resolveEmptyCards(allHidden, hasContent = { false }, policy = EmptyCardPolicy.PER_CARD),
        )

        // resolveLayout respects EmptyCardPolicy.PER_CARD.
        val hu = HeadUnitKey("Mazda Connect", 1700, 640)
        val store = DashLayoutStore().saveLayout(hu, NamedDashLayout("l1", "AutoHide", tree))
        val live = store.resolveLayout(
            hu, 1580f, 616f,
            isVisible = { it == "map" },
            emptyPolicy = EmptyCardPolicy.PER_CARD,
        )
        assertEquals(DashLayoutSource.CUSTOM, live.source)
        assertEquals(listOf("map", "notification"), live.root.leaves().map { it.id })
    }

    @Test
    fun setHideWhenEmptyAndTreeEditsPreserveFlag() {
        var tree: DashNode = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, calLeaf), listOf(0.6f, 0.4f))
        tree = setHideWhenEmpty(tree, "calendar", true)
        assertFalse(tree.findLeaf("map")!!.hideWhenEmpty)
        assertTrue(tree.findLeaf("calendar")!!.hideWhenEmpty)

        // No-op when unchanged or unknown id.
        assertEquals(tree, setHideWhenEmpty(tree, "calendar", true))
        assertEquals(tree, setHideWhenEmpty(tree, "missing", true))

        // Swap moves hideWhenEmpty with the leaf.
        val swapped = swapLeaves(tree, "map", "calendar")
        assertTrue(swapped.findLeaf("calendar")!!.hideWhenEmpty)
        assertFalse(swapped.findLeaf("map")!!.hideWhenEmpty)

        // changeCard preserves hideWhenEmpty.
        val changed = changeCard(swapped, "calendar", "notification")
        assertEquals("notification", changed.findLeaf("calendar")!!.cardId)
        assertTrue(changed.findLeaf("calendar")!!.hideWhenEmpty)

        // addCard creates new leaf with hideWhenEmpty = false and keeps existing leaf's flag.
        val added = addCard(changed, "calendar", "weather", axis = SplitAxis.VERTICAL)
        assertTrue(added.findLeaf("calendar")!!.hideWhenEmpty)
        assertFalse(added.findLeaf("weather")!!.hideWhenEmpty)

        // Toggle back off.
        val off = setHideWhenEmpty(added, "calendar", false)
        assertFalse(off.findLeaf("calendar")!!.hideWhenEmpty)
    }

    @Test
    fun hideWhenEmptyJsonRoundTripOmitsDefaultAndReadsLegacyWithoutKey() {
        val hu = HeadUnitKey("Mazda Connect", 1700, 640)
        val tree = DashNode.Split(
            SplitAxis.HORIZONTAL,
            listOf(
                DashNode.Leaf("map", "map", hideWhenEmpty = false),
                DashNode.Leaf("calendar", "calendar", hideWhenEmpty = true),
            ),
            listOf(0.65f, 0.35f),
        )
        val json = DashLayoutStore().saveLayout(hu, NamedDashLayout("l1", "Main", tree)).toJson()
        // Compact: "hide":1 written only for the flagged leaf, not for false.
        assertTrue(json.contains("\"hide\":1"))
        assertEquals(1, Regex("\"hide\"").findAll(json).count())

        val restored = DashLayoutStore.fromJson(json).forHeadUnit(hu).activeLayout!!.root
        assertFalse(restored.findLeaf("map")!!.hideWhenEmpty)
        assertTrue(restored.findLeaf("calendar")!!.hideWhenEmpty)

        // Old stored JSON without any "hide" key loads cleanly with hideWhenEmpty = false.
        val legacyJson = """{"v":1,"hus":[{"hu":"Mazda Connect","w":1700,"h":640,"active":"l1","layouts":[{"id":"l1","name":"Old","root":{"t":"l","id":"calendar","c":"calendar"}}]}]}"""
        val legacy = DashLayoutStore.fromJson(legacyJson).forHeadUnit(hu).activeLayout!!.root
        assertFalse(legacy.findLeaf("calendar")!!.hideWhenEmpty)
    }

    // ---------------------------------------------------------------- helpers

    private fun assertExactPartition(geom: DashGeometry, width: Float, height: Float) {
        val all = geom.leaves.map { it.rect } + geom.dividers.map { it.rect }
        val areaSum = all.sumOf { (it.width * it.height).toDouble() }.toFloat()
        assertEquals(width * height, areaSum, 0.5f)
        for (i in all.indices) {
            val a = all[i]
            assertTrue("rect $a outside bounds", a.left >= -0.01f && a.top >= -0.01f && a.right <= width + 0.01f && a.bottom <= height + 0.01f)
            for (j in i + 1 until all.size) {
                val b = all[j]
                val overlapX = minOf(a.right, b.right) - maxOf(a.left, b.left)
                val overlapY = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
                assertFalse("rects $a and $b overlap", overlapX > 0.01f && overlapY > 0.01f)
            }
        }
    }

    @Test
    fun aNewColumnOrRowSpansTheWholeDashboard() {
        val map = DashNode.Leaf("map", DashCard.MAP.id)
        val media = DashNode.Leaf("media", DashCard.MEDIA.id)
        val row = DashNode.Split(SplitAxis.HORIZONTAL, listOf(map, media), listOf(0.5f, 0.5f))
        // Already columns: one more, an equal share.
        val cols = addEdgeCard(row, DashCard.CLOCK.id, SplitAxis.HORIZONTAL) as DashNode.Split
        assertEquals(3, cols.children.size)
        assertEquals(1f / 3f, cols.weights.last(), 0.001f)
        assertEquals(1f, cols.weights.sum(), 0.001f)
        // A row under everything: the old layout above, the new card a third below.
        val rows = addEdgeCard(row, DashCard.CLOCK.id, SplitAxis.VERTICAL) as DashNode.Split
        assertEquals(SplitAxis.VERTICAL, rows.axis)
        assertEquals(row, rows.children.first())
        assertEquals(DashCard.CLOCK.id, (rows.children.last() as DashNode.Leaf).cardId)
    }

    @Test
    fun cornersAreSavedPerLayoutAndPerCardAndOldLayoutsKeepTheThemes() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(
            DashNode.Leaf("map", DashCard.MAP.id),
            DashNode.Leaf("speed", DashCard.SPEED.id, cornerDp = DASH_CORNER_ROUND),
            DashNode.Leaf("clock", DashCard.CLOCK.id, cornerDp = 0),
        ), listOf(0.5f, 0.25f, 0.25f))
        val store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", tree, cornerDp = 12), activate = true)
            .saveLayout(car, NamedDashLayout("b", "B", DashNode.Leaf("map", DashCard.MAP.id)), activate = false)
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store, back)
        val a = back.forHeadUnit(car).layouts.first { it.id == "a" }
        assertEquals(12, a.cornerDp)
        assertEquals(DASH_CORNER_ROUND, a.root.findLeaf("speed")?.cornerDp)
        assertEquals(0, a.root.findLeaf("clock")?.cornerDp)
        assertNull(a.root.findLeaf("map")?.cornerDp)
        assertNull(back.forHeadUnit(car).layouts.first { it.id == "b" }.cornerDp)
        // Saved before corners: the theme's everywhere.
        val old = """{"v":1,"hus":[{"hu":"Mazda Connect","w":1700,"h":640,"layouts":[{"id":"a","name":"A","root":{"t":"l","id":"map","c":"map","hide":1}}]}]}"""
        val oldLayout = DashLayoutStore.fromJson(old).forHeadUnit(car).layouts.single()
        assertNull(oldLayout.cornerDp)
        assertNull(oldLayout.root.findLeaf("map")?.cornerDp)
        // Out of range on disk, or set: clamped; a layout can't be Round, a card can.
        val odd = """{"v":1,"hus":[{"hu":"Mazda Connect","w":1700,"h":640,"layouts":[{"id":"a","name":"A","r":500,"root":{"t":"l","id":"map","c":"map","r":-3}}]}]}"""
        val oddLayout = DashLayoutStore.fromJson(odd).forHeadUnit(car).layouts.single()
        assertEquals(DASH_CORNER_MAX, oddLayout.cornerDp)
        assertEquals(0, oddLayout.root.findLeaf("map")?.cornerDp)
        assertEquals(DASH_CORNER_MAX, back.setLayoutCorner(car, "a", DASH_CORNER_ROUND).forHeadUnit(car).layouts.first { it.id == "a" }.cornerDp)
        assertNull(back.setLayoutCorner(car, "a", null).forHeadUnit(car).layouts.first { it.id == "a" }.cornerDp)
        assertEquals(DASH_CORNER_ROUND, setLeafCorner(tree, "map", 5000).findLeaf("map")?.cornerDp)
        assertEquals(DASH_CORNER_MAX, setLeafCorner(tree, "map", 41).findLeaf("map")?.cornerDp)
        assertNull(setLeafCorner(tree, "speed", null).findLeaf("speed")?.cornerDp)
        assertTrue(setLeafCorner(tree, "clock", 0) === tree)
    }

    @Test
    fun aCardsCornersAreItsOwnThenItsLayoutsThenTheThemes() {
        assertEquals(DASH_CORNER_ROUND, resolveCardCorner(leafCornerDp = DASH_CORNER_ROUND, layoutCornerDp = 8))
        assertEquals(0, resolveCardCorner(leafCornerDp = 0, layoutCornerDp = 8))
        assertEquals(8, resolveCardCorner(leafCornerDp = null, layoutCornerDp = 8))
        assertNull(resolveCardCorner(leafCornerDp = null, layoutCornerDp = null))
    }

    @Test
    fun roundCornersPushTheContentInEquallyAndTheThemesCornersLeaveItAlone() {
        // The theme's corners: the cards' own padding, unchanged.
        assertEquals(0f, cardInset(null, 300f, 120f).value, 0f)
        assertEquals(0f, cardInset(0, 300f, 120f).value, 0f)
        // A set corner: 0.4 of its radius, rounded up.
        assertEquals(10f, cardInset(24, 300f, 120f).value, 0f)
        // Round: half the shorter side is the radius (a 300 × 120 pill: 60).
        assertEquals(24f, cardInset(DASH_CORNER_ROUND, 300f, 120f).value, 0f)
        assertEquals(24f, cardInset(DASH_CORNER_ROUND, 120f, 300f).value, 0f)
        // A corner can't be rounder than round.
        assertEquals(cardInset(DASH_CORNER_ROUND, 60f, 60f), cardInset(DASH_CORNER_MAX, 60f, 60f))
    }

    @Test
    fun aRoundCardKeepsItsSmallInsetTopAndBottomUnlessItsTall() {
        // A long pill (a turn card, 296 x 144: radius 72): close top and bottom, further in at the ends.
        assertEquals(CardInsets(40.dp, 9.dp), cardInsets(DASH_CORNER_ROUND, 296f, 144f))
        // A squarer one (a clock, 210 x 144): close top and bottom.
        assertEquals(CardInsets(29.dp, 16.dp), cardInsets(DASH_CORNER_ROUND, 210f, 144f))
        // A little taller than wide (the weather, 131 x 144: radius 65.5): still close top and bottom.
        assertEquals(CardInsets(27.dp, 15.dp), cardInsets(DASH_CORNER_ROUND, 131f, 144f))
        // Clearly tall (a column, 144 x 300): close at the sides.
        assertEquals(CardInsets(9.dp, 40.dp), cardInsets(DASH_CORNER_ROUND, 144f, 300f))
        // The content's corner still clears the curve.
        for ((a, b) in listOf(INSETS, LONG_INSETS)) assertTrue((1 - a) * (1 - a) + (1 - b) * (1 - b) < 1f)
        assertEquals(CardInsets(0.dp, 0.dp), cardInsets(null, 296f, 144f))
    }

    @Test
    fun theCarEditorsCornerButtonStepsThroughAndBack() {
        // A layout: the theme's, Square, bigger steps, back to the theme's.
        assertEquals(0, nextCornerStep(LAYOUT_CORNER_STEPS, null))
        assertEquals(8, nextCornerStep(LAYOUT_CORNER_STEPS, 0))
        assertNull(nextCornerStep(LAYOUT_CORNER_STEPS, DASH_CORNER_MAX))
        // A value set on the phone goes to the next step up.
        assertEquals(16, nextCornerStep(LAYOUT_CORNER_STEPS, 10))
        // A card: up to Round, then back to its layout's.
        assertEquals(DASH_CORNER_ROUND, nextCornerStep(CARD_CORNER_STEPS, DASH_CORNER_MAX))
        assertNull(nextCornerStep(CARD_CORNER_STEPS, DASH_CORNER_ROUND))
    }

    @Test
    fun aLayoutCanHideTheRailAndOldLayoutsKeepIt() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", DashNode.Leaf("map", DashCard.MAP.id)), activate = true)
        assertFalse(store.forHeadUnit(car).layouts.single().hideRail)
        val hidden = store.setLayoutHideRail(car, "a", true)
        assertTrue(hidden.toJson().contains("\"norail\":true"))
        val back = DashLayoutStore.fromJson(hidden.toJson())
        assertEquals(hidden, back)
        assertTrue(back.forHeadUnit(car).layouts.single().hideRail)
        assertFalse(back.setLayoutHideRail(car, "a", false).toJson().contains("norail"))
        assertTrue(store.setLayoutHideRail(car, "a", false) === store)
    }

    @Test
    fun hideRailOnlyAppliesWhenNonTouchOrKnobSeenTurning() {
        // Touch-only screen keeps the rail even when the layout asks to hide it.
        assertFalse(railHiddenForLayout(layoutHidesRail = true, touchscreen = true, rotary = false))
        // Touch screen with a knob that has turned hides it.
        assertTrue(railHiddenForLayout(layoutHidesRail = true, touchscreen = true, rotary = true))
        // Non-touch head unit hides it from the start (before any knob turn).
        assertTrue(railHiddenForLayout(layoutHidesRail = true, touchscreen = false, rotary = false))
        // Layout without hideRail always keeps the rail.
        assertFalse(railHiddenForLayout(layoutHidesRail = false, touchscreen = false, rotary = true))
    }

    @Test
    fun homeOpensLauncherWhenLayoutHidesRailAndKeepsPickerOtherwise() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val hideStore = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", DashNode.Leaf("map", DashCard.MAP.id), hideRail = true), activate = true)
        var homeCalls = 0
        var launcherCalls = 0
        val actions = object : CarActions {
            override fun openApp(app: CarAppEntry) {}
            override fun goHome() { homeCalls++ }
            override fun openLauncher() { launcherCalls++ }
            override fun assistant() {}
            override fun mediaPlayPause() {}
            override fun mediaNext() {}
            override fun mediaPrevious() {}
            override fun dismissNotice(notice: CarNotice) {}
            override fun answerCall() {}
            override fun endCall() {}
            override fun navigateTo(place: String) {}
            override fun openBeside(app: CarAppEntry) {}
            override fun closeSplit() {}
            override fun commitSplitRatio(raw: Float) {}
            override fun focusPane(pane: CarPane) {}
            override fun runHomeAction(id: String) {}
        }
        fun stateWith(store: DashLayoutStore, layout: CarLayout = CarLayout.TASKBAR, screen: CarScreen = CarScreen.Dashboard) =
            CarUiState().apply {
                headUnitName = car.headUnitName
                screenWidthDp = car.widthDp
                screenHeightDp = car.heightDp
                this.layout = layout
                this.screen = screen
                dashboardCustom = true
                dashLayouts = store
            }

        // Knob car on the dashboard with a hide-rail layout: Home opens the launcher so apps stay reachable.
        val knob = stateWith(hideStore)
        knob.homePressed(actions, touchscreen = true, rotary = true)
        assertEquals(1, launcherCalls)
        assertEquals(0, homeCalls)
        assertFalse(knob.layoutPickerOpen)

        // Non-touch car before any knob turn: same.
        val nonTouch = stateWith(hideStore)
        nonTouch.homePressed(actions, touchscreen = false, rotary = false)
        assertEquals(2, launcherCalls)
        assertFalse(nonTouch.layoutPickerOpen)

        // Touch-only car: rail stays visible, so Home still toggles the layout picker.
        val touchOnly = stateWith(hideStore)
        touchOnly.homePressed(actions, touchscreen = true, rotary = false)
        assertEquals(2, launcherCalls)
        assertTrue(touchOnly.layoutPickerOpen)

        // Dock shell never hides the dock: Home still toggles the layout picker.
        val dock = stateWith(hideStore, layout = CarLayout.DOCK)
        dock.homePressed(actions, touchscreen = false, rotary = true)
        assertEquals(2, launcherCalls)
        assertTrue(dock.layoutPickerOpen)

        // From the launcher, Home returns to the dashboard.
        val fromLauncher = stateWith(hideStore, screen = CarScreen.Launcher)
        fromLauncher.homePressed(actions, touchscreen = true, rotary = true)
        assertEquals(1, homeCalls)
        assertEquals(2, launcherCalls)

        // Normal layout (hideRail = false) on a knob car: Home toggles the layout picker.
        val normal = stateWith(hideStore.setLayoutHideRail(car, "a", false))
        normal.homePressed(actions, touchscreen = true, rotary = true)
        assertEquals(2, launcherCalls)
        assertTrue(normal.layoutPickerOpen)

        // "Home / Apps": the open picker closes first, then the app list, and from there the dashboard.
        normal.homeOrApps(actions)
        assertFalse(normal.layoutPickerOpen)
        assertEquals(2, launcherCalls)
        normal.homeOrApps(actions)
        assertEquals(3, launcherCalls)
        fromLauncher.homeOrApps(actions)
        assertEquals(2, homeCalls)
        // Not while the layout is being edited.
        normal.editingLayout = true
        normal.homeOrApps(actions)
        assertEquals(3, launcherCalls)
    }

    @Test
    fun gapAndBorderAreSavedPerLayoutAndMoveTheCards() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val leaf = DashNode.Leaf("map", DashCard.MAP.id)
        val store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", leaf, gapDp = 4, marginDp = 20), activate = true)
            .saveLayout(car, NamedDashLayout("b", "B", leaf), activate = false)
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store, back)
        assertNull(back.forHeadUnit(car).layouts.first { it.id == "b" }.gapDp)
        assertNull(back.forHeadUnit(car).layouts.first { it.id == "b" }.marginDp)
        // Set, unset and clamped.
        val set = back.setLayoutGap(car, "b", 99).setLayoutMargin(car, "b", -5).forHeadUnit(car).layouts.first { it.id == "b" }
        assertEquals(DASH_GAP_MAX, set.gapDp)
        assertEquals(0, set.marginDp)
        assertNull(back.setLayoutGap(car, "a", null).forHeadUnit(car).layouts.first { it.id == "a" }.gapDp)
        assertTrue(back.setLayoutGap(car, "a", 4) === back)
        // Unset: the gutter, nothing moves. A margin of 20 on a 12 dp gutter: 8 dp further in on each side.
        assertEquals(DashSpacing(12f, 0f), dashSpacing(null, null, 12f))
        val s = dashSpacing(4, 20, 12f)
        assertEquals(4f, s.gapDp)
        assertEquals(984f, s.width(1000f))
        assertEquals(384f, s.height(400f))
        // No margin: the cards reach 12 dp further out, to the screen's edge.
        assertEquals(1024f, dashSpacing(null, 0, 12f).width(1000f))
    }

    @Test
    fun aLayoutFitsAtItsOwnGapAndBorder() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        // Three map cards side by side: 480 dp of cards, plus the gaps.
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, (1..3).map { DashNode.Leaf("m$it", DashCard.MAP.id) }, listOf(1f, 1f, 1f))
        fun source(gap: Int?, margin: Int?, width: Float) = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", tree, gapDp = gap, marginDp = margin), activate = true)
            .resolveLayout(car, width, 400f, 12f, DEFAULT_MIN_SIZES).source
        // 470 dp: too narrow at the theme's spacing (504 needed), wide enough with no Gap or Border (494 of 480).
        assertEquals(DashLayoutSource.FALLBACK_TOO_SMALL, source(null, null, 470f))
        assertNotEquals(DashLayoutSource.FALLBACK_TOO_SMALL, source(0, 0, 470f))
        // 520 dp: fits at the theme's spacing, not with a 32 dp Gap and Border (480 of 544).
        assertNotEquals(DashLayoutSource.FALLBACK_TOO_SMALL, source(null, null, 520f))
        assertEquals(DashLayoutSource.FALLBACK_TOO_SMALL, source(32, 32, 520f))
    }

    @Test
    fun forgettingACarRemovesEveryScreenSizeOfIt() {
        val wide = HeadUnitKey("Mazda Connect", 1700, 640)
        val narrow = HeadUnitKey("Mazda Connect", 800, 480)
        val other = HeadUnitKey("AAWireless", 1280, 720)
        val leaf = DashNode.Leaf("map", DashCard.MAP.id)
        val store = DashLayoutStore()
            .saveLayout(wide, NamedDashLayout("a", "A", leaf))
            .rememberHeadUnit(narrow)
            .saveLayout(other, NamedDashLayout("b", "B", leaf))
        // Forgetting the car takes all its screen sizes and layouts, and nothing else.
        val forgotten = store.forgetCar("Mazda Connect")
        assertEquals(listOf(other), forgotten.knownHeadUnits())
        assertEquals("b", forgotten.forHeadUnit(other).activeLayoutId)
        // A car with nothing remembered: the same store, so nothing is saved.
        assertTrue(forgotten.forgetCar("Unknown") === forgotten)
    }

    @Test
    fun theCarEditorsCornerStepperGoesBothWays() {
        // Up is the old button's step.
        assertEquals(0, stepCorner(LAYOUT_CORNER_STEPS, null, up = true))
        assertEquals(DASH_CORNER_ROUND, stepCorner(CARD_CORNER_STEPS, DASH_CORNER_MAX, up = true))
        // Down: the next step below; from Square back to the theme's (or the layout's).
        assertEquals(16, stepCorner(LAYOUT_CORNER_STEPS, 24, up = false))
        assertNull(stepCorner(LAYOUT_CORNER_STEPS, 0, up = false))
        // Down from the theme's or the layout's wraps to the roundest: Round for a card.
        assertEquals(DASH_CORNER_MAX, stepCorner(LAYOUT_CORNER_STEPS, null, up = false))
        assertEquals(DASH_CORNER_ROUND, stepCorner(CARD_CORNER_STEPS, null, up = false))
        assertEquals(DASH_CORNER_MAX, stepCorner(CARD_CORNER_STEPS, DASH_CORNER_ROUND, up = false))
        // A value set on the phone between steps goes to the nearest one below.
        assertEquals(8, stepCorner(LAYOUT_CORNER_STEPS, 10, up = false))
    }

    @Test
    fun aCardIsOneEditorStopAndItsDialogKeepsTheKnob() {
        assertTrue(EditMode.Card("a").isDialog && EditMode.Layouts.isDialog && EditMode.Settings.isDialog && EditMode.Pick("a", add = false).isDialog)
        assertFalse(EditMode.None.isDialog || EditMode.Swap("a").isDialog)
    }

    @Test
    fun aLayoutsDensityIsSavedAndOldLayoutsReadAsAuto() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val leaf = DashNode.Leaf("map", DashCard.MAP.id)
        val store = DashLayoutStore()
            .saveLayout(car, NamedDashLayout("a", "A", leaf, densityDpi = 180), activate = true)
            .saveLayout(car, NamedDashLayout("b", "B", leaf), activate = false)
            .rememberContentSize(car, 1500, 600, carDensityDpi = 160)
        val back = DashLayoutStore.fromJson(store.toJson())
        assertEquals(store, back)
        assertEquals(180, back.forHeadUnit(car).layouts.first { it.id == "a" }.densityDpi)
        assertNull(back.forHeadUnit(car).layouts.first { it.id == "b" }.densityDpi)
        assertEquals(160, back.forHeadUnit(car).carDensityDpi)
        // Saved before densities: Auto, and the car's density unknown.
        val old = """{"v":1,"hus":[{"hu":"Mazda Connect","w":1700,"h":640,"layouts":[{"id":"a","name":"A","root":{"t":"l","id":"map","c":"map"}}]}]}"""
        val oldEntry = DashLayoutStore.fromJson(old).forHeadUnit(car)
        assertEquals(1, oldEntry.layouts.size)
        assertTrue(oldEntry.layouts.all { it.densityDpi == null })
        assertEquals(0, oldEntry.carDensityDpi)
        // Out of range on disk, or set: clamped.
        assertEquals(DASH_DENSITY_MAX, back.setLayoutDensity(car, "a", 900).forHeadUnit(car).layouts.first { it.id == "a" }.densityDpi)
        assertEquals(DASH_DENSITY_MIN, back.setLayoutDensity(car, "a", 20).forHeadUnit(car).layouts.first { it.id == "a" }.densityDpi)
        assertNull(back.setLayoutDensity(car, "a", null).forHeadUnit(car).layouts.first { it.id == "a" }.densityDpi)
    }

    @Test
    fun theDensityIsVehiclesJsonThenTheLayoutThenTheCar() {
        assertEquals(200, resolveCarDensity(vehicleDpi = 200, layoutDpi = 180, carDpi = 160))
        assertEquals(180, resolveCarDensity(vehicleDpi = null, layoutDpi = 180, carDpi = 160))
        assertEquals(160, resolveCarDensity(vehicleDpi = null, layoutDpi = null, carDpi = 160))
    }

    @Test
    fun withoutALayoutsDensityTheDisplaysOwnIsLeftAlone() {
        // Not worked out again from the dpi: the display's is a float of its own.
        val base = 140 * (1f / 160)
        assertEquals(base, drawnDensity(base, carDpi = 140, drawnDpi = 140), 0f)
        // Before the video is set up, and on the phone.
        assertEquals(2.75f, drawnDensity(2.75f, carDpi = 0, drawnDpi = 0), 0f)
        assertEquals(1.25f, drawnDensity(base, carDpi = 140, drawnDpi = 200), 0f)
    }

    @Test
    fun theLayoutsDensityAppliesOnlyWhileItShows() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val state = CarUiState().apply { headUnitName = car.headUnitName; screenWidthDp = car.widthDp; screenHeightDp = car.heightDp }
        state.dashLayouts = DashLayoutStore().saveLayout(HeadUnitKey.SHARED, NamedDashLayout("a", "A", DashNode.Leaf("map", DashCard.MAP.id), densityDpi = 200), activate = true)
        assertNull(state.layoutDensityDpi) // the shared dashboard on Automatic: Auto
        state.dashboardCustom = true
        assertEquals(200, state.layoutDensityDpi)
        state.dashLayouts = state.dashLayouts.selectLayout(HeadUnitKey.SHARED, null)
        assertNull(state.layoutDensityDpi) // Automatic chosen
    }

    @Test
    fun aLayoutWithItsOwnDensityGetsTheAreaScaled() {
        // Measured 1500 x 600 dp at the car's 160 dpi: at 200 dpi the same pixels are 1200 x 480 dp.
        val (w, h) = contentSizeAt(1500f, 600f, carDensityDpi = 160, layoutDensityDpi = 200)
        assertEquals(1200f, w, 0.01f)
        assertEquals(480f, h, 0.01f)
        assertEquals(1500f to 600f, contentSizeAt(1500f, 600f, carDensityDpi = 160, layoutDensityDpi = null))
        assertEquals(1500f to 600f, contentSizeAt(1500f, 600f, carDensityDpi = 0, layoutDensityDpi = 200))
    }

    /** Actions that switch layouts like the runtime does (Custom on for a saved one), and count opening the app list. */
    private class SwitchActions(val state: CarUiState) {
        var launcherOpened = 0
        val actions: CarActions = java.lang.reflect.Proxy.newProxyInstance(CarActions::class.java.classLoader, arrayOf(CarActions::class.java)) { _, m, args ->
            when (m.name) {
                "switchDashLayout" -> {
                    val id = args?.get(0) as String?
                    val key = state.headUnitKey!!
                    state.dashLayouts = state.dashLayouts.selectLayout(key, id)
                    if (id != null) state.dashboardCustom = true
                }
                "openLauncher" -> launcherOpened++
                "goHome" -> state.screen = CarScreen.Dashboard
            }
            if (m.returnType == java.lang.Boolean.TYPE) false else null
        } as CarActions
    }

    private fun carWithLayouts(vararg layouts: NamedDashLayout): CarUiState {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        return CarUiState().apply {
            headUnitName = car.headUnitName; screenWidthDp = car.widthDp; screenHeightDp = car.heightDp
            dashLayouts = layouts.fold(DashLayoutStore().rememberHeadUnit(car)) { s, l -> s.saveLayout(car, l, activate = false) }
        }
    }

    @Test
    fun theLayoutsButtonShowsTheLayoutOnScreenOrTheOneTried() {
        val saved = DashNode.Leaf("map", DashCard.MAP.id)
        val state = carWithLayouts(NamedDashLayout("a", "A", saved))
        // Before the first dashboard nothing is known of the automatic layout.
        assertNull(state.dashLayoutOnScreen())
        val automatic = DashNode.Leaf("music", DashCard.MEDIA.id)
        state.automaticDashLayout = automatic
        assertEquals(automatic, state.dashLayoutOnScreen())
        state.layoutPickerOpen = true
        state.layoutPreviewId = "a"
        assertEquals(saved, state.dashLayoutOnScreen())
        // On another screen nothing is being tried.
        state.screen = CarScreen.Launcher
        assertEquals(automatic, state.dashLayoutOnScreen())
    }

    @Test
    fun homeOnTheDashboardIsTheLayoutSwitchAndPutsTheLayoutBack() {
        val state = carWithLayouts(NamedDashLayout("a", "A", DashNode.Leaf("map", DashCard.MAP.id)))
        val fake = SwitchActions(state)
        // Home on the dashboard opens the shelf; it never opens the app list (the rail's Apps does).
        state.homePressed(fake.actions, touchscreen = true, rotary = true)
        assertTrue(state.layoutPickerOpen)
        assertEquals(0, fake.launcherOpened)
        // A long press of the knob tries the next one; Home closes the shelf and the layout stays as it was.
        state.layoutSwitchPressed(fake.actions)
        assertEquals("a", state.layoutPreviewId)
        state.homePressed(fake.actions, touchscreen = true, rotary = true)
        assertFalse(state.layoutPickerOpen)
        assertNull(state.activeDashLayoutId())
        // An app opened by a wheel key with the shelf open: nothing waits for it there.
        state.layoutSwitchPressed(fake.actions)
        assertTrue(state.layoutShelfOpen)
        state.screen = CarScreen.App("maps")
        assertFalse(state.layoutShelfOpen)
        state.layoutPickerOpen = false
        // From the app list, Home goes back to the dashboard and opens nothing.
        state.screen = CarScreen.Launcher
        state.homePressed(fake.actions, touchscreen = true, rotary = true)
        assertEquals(CarScreen.Dashboard, state.screen)
        assertFalse(state.layoutPickerOpen)
    }

    @Test
    fun withPreviewTheShelfTriesLayoutsAndOnlyAPressKeepsOne() {
        val a = NamedDashLayout("a", "A", DashNode.Leaf("map", DashCard.MAP.id), favorite = true)
        val b = NamedDashLayout("b", "B", DashNode.Leaf("media", DashCard.MEDIA.id), favorite = true)
        val state = carWithLayouts(a, b)
        val fake = SwitchActions(state)
        state.layoutSwitchPressed(fake.actions)
        assertTrue(state.layoutPickerOpen)
        assertNull(state.layoutPreviewId) // starts on Automatic, the one shown
        state.stepDashLayoutPreview(1, wrap = false)
        state.stepDashLayoutPreview(1, wrap = false)
        state.stepDashLayoutPreview(1, wrap = false) // a turn stops at the last
        assertEquals("b", state.layoutPreviewId)
        assertNull(state.activeDashLayoutId()) // only tried, not kept
        state.layoutSwitchPressed(fake.actions) // the switch goes round
        assertNull(state.layoutPreviewId)
        state.stepDashLayoutPreview(1, wrap = false)
        state.keepDashLayoutPreview(fake.actions)
        assertFalse(state.layoutPickerOpen)
        assertEquals("a", state.activeDashLayoutId())
    }

    @Test
    fun theShelfLeavesRoomForTheDashboardOnAnyScreen() {
        for (w in listOf(50f, 300f, 700f, 1500f, 2300f)) for (h in listOf(40f, 120f, 240f, 440f, 900f)) {
            val (side, size) = dashShelfSize(w, h)
            val k = dashPreviewScale(side, size, w, h, padDp = 12f, gutterDp = 12f)
            assertTrue("$w x $h: $k", k in 0.25f..1f)
        }
        val (side, size) = dashShelfSize(700f, 440f)
        assertFalse(side)
        assertEquals(440f, dashPreviewScale(side, size, 700f, 440f, 12f, 12f) * 440f + size, 0.01f)
        assertEquals(1f, dashPreviewScale(side = false, shelfSize = 130f, widthDp = 0f, heightDp = 0f, padDp = 12f, gutterDp = 12f), 0f)
        // The same pixels at a lower density are more dp: the shelf takes as many of the pixels.
        val (_, low) = dashShelfSize(700f * 1.6f, 440f * 1.6f, touchScale = 1.6f)
        assertEquals(size * 1.6f, low, 0.01f)
    }

    @Test
    fun whileACallRingsTheSwitchStaysOutOfItsWay() {
        for (preview in listOf(true, false)) {
            val state = carWithLayouts(NamedDashLayout("a", "A", DashNode.Leaf("map", DashCard.MAP.id))).apply { dashboardLayoutPreview = preview }
            val fake = SwitchActions(state)
            state.call = CarCall(ringing = true, name = "Jo", sinceMs = 1_000)
            state.homePressed(fake.actions, touchscreen = true, rotary = true)
            assertFalse(state.layoutPickerOpen)
            assertNull(state.activeDashLayoutId())
            // Answered: it's there again, for the time of the call too.
            state.call = CarCall(ringing = false, name = "Jo", sinceMs = 2_000)
            state.homePressed(fake.actions, touchscreen = true, rotary = true)
            assertEquals(preview, state.layoutPickerOpen)
        }
    }

    @Test
    fun withoutPreviewTheSwitchGoesStraightToTheNextAndNamesIt() {
        val a = NamedDashLayout("a", "A", DashNode.Leaf("map", DashCard.MAP.id))
        val b = NamedDashLayout("b", "B", DashNode.Leaf("media", DashCard.MEDIA.id))
        val state = carWithLayouts(a, b).apply { dashboardLayoutPreview = false }
        val fake = SwitchActions(state)
        state.layoutSwitchPressed(fake.actions, now = 1_000)
        assertFalse(state.layoutPickerOpen)
        assertEquals("a", state.activeDashLayoutId())
        assertTrue(state.layoutNameShowing(now = 1_000 + LAYOUT_NAME_MS - 1))
        assertFalse(state.layoutNameShowing(now = 1_000 + LAYOUT_NAME_MS))
        // While the name shows, a turn steps on and stops at the ends.
        state.stepDashLayout(fake.actions, 1, wrap = false, now = 2_000)
        state.stepDashLayout(fake.actions, 1, wrap = false, now = 2_100)
        assertEquals("b", state.activeDashLayoutId())
        state.layoutSwitchPressed(fake.actions, now = 3_000) // pressed again: round to Automatic
        assertNull(state.activeDashLayoutId())
    }

    @Test
    fun aDeletedLayoutComesBackWhereItWas() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val (a, b, c) = listOf("a", "b", "c").map { NamedDashLayout(it, it.uppercase(), DashNode.Leaf("l$it", "map")) }
        val before = listOf(a, b, c).fold(DashLayoutStore().rememberHeadUnit(car)) { s, l -> s.saveLayout(car, l, activate = l == b) }
        val deleted = before.deleteLayout(car, "b")
        assertNull(deleted.forHeadUnit(car).activeLayoutId)
        assertEquals(before, deleted.restoreLayout(car, b, 1, wasActive = true))
        // Another layout was picked since: it stays the one the car shows.
        assertEquals("c", deleted.selectLayout(car, "c").restoreLayout(car, b, 1, wasActive = true).forHeadUnit(car).activeLayoutId)
        // One made since took its id: both stay.
        val reused = deleted.saveLayout(car, c.copy(id = "b", name = "New"), activate = false).restoreLayout(car, b, 1, wasActive = false)
        assertEquals(listOf("A", "B", "C", "New"), reused.forHeadUnit(car).layouts.map { it.name })
        assertEquals(4, reused.forHeadUnit(car).layouts.map { it.id }.toSet().size)
        // The car was forgotten since: nothing to put it back into.
        assertEquals(DashLayoutStore(), deleted.forgetHeadUnit(car).restoreLayout(car, b, 1, wasActive = true))
    }

    @Test
    fun theReadyMadeLayoutsAreOnlyOffered() {
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val starters = starterDashLayouts("Commute", "Music first")
        fun offered(layouts: List<NamedDashLayout>, w: Float = 1500f, h: Float = 600f) = offeredStarters(starters, layouts, w, h).map { it.id }
        // Nothing is added by connecting: a car without layouts has nothing to switch to, as before.
        val store = DashLayoutStore().rememberHeadUnit(car).rememberContentSize(car, 1500, 600)
        assertTrue(store.forHeadUnit(car).layouts.isEmpty())
        assertEquals(listOf(STARTER_COMMUTE, STARTER_MUSIC_FIRST), offered(emptyList()))
        // One added isn't offered again, until it's deleted; and not on a screen too small for it.
        val added = store.saveLayout(car, starters[0], activate = true)
        assertEquals(listOf(STARTER_MUSIC_FIRST), offered(added.forHeadUnit(car).layouts))
        assertEquals(listOf(STARTER_COMMUTE, STARTER_MUSIC_FIRST), offered(added.deleteLayout(car, STARTER_COMMUTE).forHeadUnit(car).layouts))
        assertTrue(offered(emptyList(), 300f, 200f).isEmpty())
        // They use only cards this build knows.
        starters.forEach { l -> assertTrue(l.root.leaves().all { leaf -> DashCard.entries.any { it.id == leaf.cardId } }) }
    }

    @Test
    fun aReadyMadeLayoutDoesntPushTheUsersOwnOutOfTheSwitch() {
        // None of the user's own is starred, so the switch offers all of them: a starred one would hide them.
        val car = HeadUnitKey("Mazda Connect", 1700, 640)
        val leaf = DashNode.Leaf("map", DashCard.MAP.id)
        val state = CarUiState().apply {
            headUnitName = car.headUnitName; screenWidthDp = car.widthDp; screenHeightDp = car.heightDp
            dashLayouts = DashLayoutStore().saveLayout(car, NamedDashLayout("a", "Roadtrip", leaf), activate = false)
                .saveLayout(car, starterDashLayouts("Commute", "Music first")[0], activate = false)
        }
        assertEquals(listOf("a", STARTER_COMMUTE), state.pickableDashLayouts().map { it.id })
    }
}
