package net.prototux.aare.ui.layout

import net.prototux.aare.ui.car.CARD_SWATCHES
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.HeadUnitLayouts
import net.prototux.aare.ui.car.NamedDashLayout
import net.prototux.aare.ui.car.SplitAxis
import net.prototux.aare.ui.car.findLeaf
import net.prototux.aare.ui.car.layoutGeometry
import net.prototux.aare.ui.car.nextLayoutId
import net.prototux.aare.ui.car.nextLayoutName
import net.prototux.aare.ui.car.opacityOf
import net.prototux.aare.ui.car.setLeafColor
import net.prototux.aare.ui.car.setLeafImage
import net.prototux.aare.ui.car.withOpacity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashLayoutPhoneEditorTest {
    @Test
    fun aDropGoesToTheNearestSideOfTheCardUnderIt() {
        assertEquals(AddSide.LEFT, nearestSide(400f, 200f, 20f, 100f))
        assertEquals(AddSide.RIGHT, nearestSide(400f, 200f, 390f, 100f))
        assertEquals(AddSide.ABOVE, nearestSide(400f, 200f, 200f, 10f))
        assertEquals(AddSide.BELOW, nearestSide(400f, 200f, 200f, 195f))
        // Relative to the card's size: a point a quarter in from the left of a wide card is still "left".
        assertEquals(AddSide.LEFT, nearestSide(1000f, 200f, 100f, 80f))
    }

    @Test
    fun aDropFindsTheCardUnderTheFingerOnTheScaledCanvas() {
        // Two cards side by side on a 1000 x 400 car screen, drawn at half size, the canvas at (100, 50) px, density 2.
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(DashNode.Leaf("a", "map"), DashNode.Leaf("b", "media")), listOf(0.5f, 0.5f))
        val place = CanvasPlace(androidx.compose.ui.geometry.Offset(100f, 50f), scale = 0.5f)
        // Car (900, 200) is in "b", near its right edge: px = 100 + 900 * 0.5 * 2 = 1000, 50 + 200 * 0.5 * 2 = 250.
        assertEquals("b" to AddSide.RIGHT, dropTargetAt(tree, 1000f, 400f, place, androidx.compose.ui.geometry.Offset(1000f, 250f), density = 2f))
        // Car (100, 380): "a", bottom edge.
        assertEquals("a" to AddSide.BELOW, dropTargetAt(tree, 1000f, 400f, place, androidx.compose.ui.geometry.Offset(200f, 430f), density = 2f))
        // Off the canvas: nothing.
        assertNull(dropTargetAt(tree, 1000f, 400f, place, androidx.compose.ui.geometry.Offset(10f, 10f), density = 2f))
    }

    private val mapLeaf = DashNode.Leaf("map", "map")
    private val mediaLeaf = DashNode.Leaf("media", "media")

    @Test
    fun contentSizeUsesMeasuredDashboardAreaOrEstimatesMinusRailAndMargins() {
        val mazda = HeadUnitKey("Mazda Connect", 1700, 640)
        // Measured content size wins when present.
        val measured = HeadUnitLayouts(mazda, contentWidthDp = 1580, contentHeightDp = 616)
        assertEquals(1580f to 616f, phoneEditorContentSize(measured))

        // Unmeasured landscape: width - 96 rail - 24 margins, height - 24 margins.
        val unmeasuredLandscape = HeadUnitLayouts(mazda)
        assertEquals(1580f to 616f, phoneEditorContentSize(unmeasuredLandscape))

        // Unmeasured portrait: rail is at bottom, so height loses 96 + 24 and width loses 24.
        val portrait = HeadUnitLayouts(HeadUnitKey("Portrait HU", 720, 1280))
        assertEquals(696f to 1160f, phoneEditorContentSize(portrait))
    }

    @Test
    fun theSharedLayoutsAreDrawnForACarsScreenThatIsNotSavedWithThem() {
        val mazda = HeadUnitKey("Mazda Connect", 1700, 640)
        val store = DashLayoutStore().saveLayout(HeadUnitKey.SHARED, NamedDashLayout("s", "S", mapLeaf)).rememberContentSize(mazda, 1580, 616, 160)
        val entry = store.editorEntry(HeadUnitKey.SHARED)
        assertEquals(1580f to 616f, phoneEditorContentSize(entry))
        assertEquals(160, entry.carDensityDpi)
        assertEquals("s", entry.activeLayout?.id)
        assertEquals(0, store.forHeadUnit(HeadUnitKey.SHARED).contentWidthDp)
        assertEquals(store.forHeadUnit(mazda), store.editorEntry(mazda))
    }

    @Test
    fun fitCanvasScalePreservesAspectRatioWithinPhoneBounds() {
        // Wide Mazda dashboard fits phone width 340 dp.
        val wide = fitCanvasScale(1580f, 616f, maxCanvasWidthDp = 340f, maxCanvasHeightDp = 360f)
        assertEquals(340f, wide.canvasWidthDp, 0.1f)
        assertEquals(1580f / 616f, wide.canvasWidthDp / wide.canvasHeightDp, 0.001f)
        assertTrue(wide.canvasHeightDp <= 360f)

        // Portrait dashboard fits phone height cap 360 dp without overflowing vertically.
        val tall = fitCanvasScale(696f, 1160f, maxCanvasWidthDp = 340f, maxCanvasHeightDp = 360f)
        assertEquals(360f, tall.canvasHeightDp, 0.1f)
        assertEquals(696f / 1160f, tall.canvasWidthDp / tall.canvasHeightDp, 0.001f)
        assertTrue(tall.canvasWidthDp <= 340f)
    }

    @Test
    fun leafAtPointHitsExactTileAndReturnsNullOnGutterOrOutside() {
        val tree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf), listOf(0.6f, 0.4f))
        val geom = layoutGeometry(tree, widthDp = 1012f, heightDp = 500f, gutterDp = 12f)
        assertEquals(mapLeaf, leafAtPoint(geom, 100f, 250f))
        assertEquals(mediaLeaf, leafAtPoint(geom, 800f, 250f))
        // Inside the 12 dp gutter between 600 and 612: no leaf.
        assertNull(leafAtPoint(geom, 606f, 250f))
        assertNull(leafAtPoint(geom, -5f, 250f))
        assertNull(leafAtPoint(geom, 1020f, 250f))
    }

    @Test
    fun nextLayoutNameAndIdPickFirstUnusedNumber() {
        assertEquals("Layout 1", nextLayoutName(emptyList()) { "Layout $it" })
        assertEquals("Layout 2", nextLayoutName(listOf("Layout 1", "Layout 3")) { "Layout $it" })
        assertEquals("l1", nextLayoutId(emptyList()))
        assertEquals("l2", nextLayoutId(listOf("l1", "l3")))
    }

    @Test
    fun commitPhoneEditForksAutomaticIntoNamedActiveLayoutAndUpdatesExistingInPlace() {
        val hu = HeadUnitKey("Mazda Connect", 1700, 640)
        val initial = DashLayoutStore().rememberContentSize(hu, 1580, 616)
        val editedTree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mapLeaf, mediaLeaf), listOf(0.5f, 0.5f))

        // First edit from Automatic creates "Layout 1" and makes it active.
        val first = commitPhoneEdit(initial, hu, editingLayoutId = null, newTree = editedTree) { "Layout $it" }
        assertEquals("Layout 1", first.layoutName)
        assertEquals(first.layoutId, first.store.forHeadUnit(hu).activeLayoutId)
        assertEquals(editedTree, first.store.forHeadUnit(hu).activeLayout!!.root)

        // Subsequent edit updates "Layout 1" in place without duplicating it.
        val secondTree = DashNode.Split(SplitAxis.HORIZONTAL, listOf(mediaLeaf, mapLeaf), listOf(0.5f, 0.5f))
        val second = commitPhoneEdit(first.store, hu, editingLayoutId = first.layoutId, newTree = secondTree) { "Layout $it" }
        assertEquals(first.layoutId, second.layoutId)
        assertEquals(1, second.store.forHeadUnit(hu).layouts.size)
        assertEquals(secondTree, second.store.forHeadUnit(hu).activeLayout!!.root)

        // Editing an inactive layout puts it on the car, so a connected car shows the edit live.
        val withSecond = second.store.saveLayout(hu, NamedDashLayout("l2", "Trip", mapLeaf), activate = false)
        val updatedInactive = commitPhoneEdit(withSecond, hu, editingLayoutId = "l2", newTree = mediaLeaf) { "Layout $it" }
        assertEquals("l2", updatedInactive.store.forHeadUnit(hu).activeLayoutId)
        assertEquals(mediaLeaf, updatedInactive.store.forHeadUnit(hu).layouts.first { it.id == "l2" }.root)
    }

    @Test
    fun undoStackPushesPopsAndBoundsHistory() {
        var stack = PhoneUndoStack(maxEntries = 2)
        assertFalse(stack.canUndo)
        assertNull(stack.pop().first)

        val t1 = PhoneUndoStep("l1", before = null, activeBefore = null)
        val t2 = PhoneUndoStep("l1", NamedDashLayout("l1", "Layout 1", mapLeaf), activeBefore = "l1")
        val t3 = PhoneUndoStep("l1", NamedDashLayout("l1", "Layout 1", mediaLeaf), activeBefore = "l1")
        stack = stack.push(t1).push(t2).push(t3)
        assertTrue(stack.canUndo)
        assertEquals(2, stack.steps.size)

        val (p1, s1) = stack.pop()
        assertEquals(t3, p1)
        val (p2, s2) = s1.pop()
        assertEquals(t2, p2)
        assertFalse(s2.canUndo)
    }

    @Test
    fun layoutSummaryListsActiveOverridesOrFallsBackToCardCount() {
        fun summarize(corner: Int? = null, hideRail: Boolean = false, cards: Int = 4) =
            formatLayoutSummary(
                cornerDp = corner,
                hideRail = hideRail,
                cardCount = cards,
                cornerLabel = { if (it == 0) "Square" else "$it dp corners" },
                railHiddenLabel = "Rail hidden",
                cardCountLabel = { if (it == 1) "1 card" else "$it cards" },
            )

        assertEquals("Square · Rail hidden", summarize(corner = 0, hideRail = true))
        assertEquals("16 dp corners", summarize(corner = 16))
        assertEquals("Rail hidden", summarize(hideRail = true))
        assertEquals("4 cards", summarize(cards = 4))
        assertEquals("1 card", summarize(cards = 1))
    }

    @Test
    fun shortOrPaddedCanvasTilesHideLabelToAvoidClipping() {
        // Normal card: plenty of room inside 4 dp padding.
        assertTrue(phoneCanvasTileShowsLabel(tileWidthDp = 96f, tileHeightDp = 96f, padDp = 4f))
        // Short pill card (e.g. 42 dp tall with 8.4 dp round inset): icon only.
        assertFalse(phoneCanvasTileShowsLabel(tileWidthDp = 80f, tileHeightDp = 42f, padDp = 8.4f))
        // Narrow square card: icon only.
        assertFalse(phoneCanvasTileShowsLabel(tileWidthDp = 44f, tileHeightDp = 80f, padDp = 4f))
        // Just tall enough after 4 dp padding (46 - 8 = 38 dp).
        assertTrue(phoneCanvasTileShowsLabel(tileWidthDp = 60f, tileHeightDp = 46f, padDp = 4f))
        assertFalse(phoneCanvasTileShowsLabel(tileWidthDp = 60f, tileHeightDp = 45f, padDp = 4f))
    }

    @Test
    fun aCopyIsNamedAfterItsLayoutAndStaysUnique() {
        val fmt: (String) -> String = { "$it copy" }
        assertEquals("Music first copy", copyLayoutName("Music first", listOf("Music first"), fmt))
        assertEquals("Music first copy 2", copyLayoutName("Music first", listOf("Music first", "Music first copy"), fmt))
        assertEquals("Music first copy 3", copyLayoutName("Music first", listOf("Music first copy", "Music first copy 2"), fmt))
    }

    @Test
    fun pickSwatchColorPreservesNonZeroOpacityAndDefaultsToOpaque() {
        val blue = 0xFF1F3A5F.toInt()
        val green = 0xFF2E7D32.toInt()
        // Starting from null (Theme / Layout's): opaque.
        assertEquals(blue, pickSwatchColor(null, blue))
        // Switching swatch keeps existing opacity.
        val halfBlue = withOpacity(blue, 60)
        val halfGreen = pickSwatchColor(halfBlue, green)
        assertEquals(green and 0x00FFFFFF, halfGreen and 0x00FFFFFF)
        assertEquals(60, opacityOf(halfGreen))
        // Switching from 0 % invisible recovers to 100 % opaque.
        assertEquals(green, pickSwatchColor(withOpacity(blue, 0), green))
    }

    @Test
    fun isCustomCardColorMatchesPresetRgbIgnoringAlpha() {
        assertFalse(isCustomCardColor(null))
        assertFalse(isCustomCardColor(CARD_SWATCHES.first()))
        assertFalse(isCustomCardColor(withOpacity(CARD_SWATCHES[3], 45)))
        assertTrue(isCustomCardColor(0xFF123456.toInt()))
        assertTrue(isCustomCardColor(withOpacity(0xFF123456.toInt(), 75)))
    }

    @Test
    fun hsvRoundTripPreservesPrimariesGreysCustomColorsAndOpacity() {
        val samples = listOf(
            0xFFFF0000.toInt(), // red
            0xFF00FF00.toInt(), // green
            0xFF0000FF.toInt(), // blue
            0xFFFFFF00.toInt(), // yellow
            0xFF00FFFF.toInt(), // cyan
            0xFFFF00FF.toInt(), // magenta
            0xFF000000.toInt(), // black
            0xFFFFFFFF.toInt(), // white
            0xFF808080.toInt(), // mid grey
            0xFF1F3A5F.toInt(), // slate blue
            0xFFE65100.toInt(), // orange
        )
        for (argb in samples) {
            val hsv = argbToHsv(argb)
            assertEquals(argb, hsvToArgb(hsv.hue, hsv.saturation, hsv.value, opacityPercent = 100))
        }
        // Opacity parameter and hue wrap-around (360° == 0°).
        assertEquals(withOpacity(0xFFFF0000.toInt(), 50), hsvToArgb(360f, 1f, 1f, opacityPercent = 50))
        assertEquals(0xFF0000FF.toInt(), hsvToArgb(-120f, 1f, 1f, opacityPercent = 100))
    }

    @Test
    fun undoRestoresRemovedCardPictureIdIntoStoreImageIds() {
        val hu = HeadUnitKey("Mazda Connect", 1700, 640)
        val picId = "11111111-1111-1111-1111-111111111111"
        val layoutPicId = "22222222-2222-2222-2222-222222222222"
        val withPic = setLeafImage(mediaLeaf, mediaLeaf.id, picId)
        val initial = DashLayoutStore()
            .saveLayout(hu, NamedDashLayout("l1", "Layout 1", withPic, cardImageId = layoutPicId), activate = true)
        assertEquals(setOf(picId, layoutPicId), initial.imageIds())

        // Removing the card's picture keeps the old layout in the undo step and drops picId from live store.
        val step = PhoneUndoStep("l1", initial.forHeadUnit(hu).activeLayout, activeBefore = "l1")
        val removedTree = setLeafImage(withPic, mediaLeaf.id, null)
        val afterRemove = commitPhoneEdit(initial, hu, "l1", removedTree) { "Layout $it" }.store
        assertEquals(setOf(layoutPicId), afterRemove.imageIds())

        // Undoing before the editor closes brings picId back into store.imageIds().
        val afterUndo = undoPhoneEdit(afterRemove, hu, step)
        assertEquals(setOf(picId, layoutPicId), afterUndo.imageIds())
    }

    @Test
    fun applyCardPictureLowersOpaqueOwnColorTo55AndLeavesTranslucentOrNullAlone() {
        val picId = "11111111-1111-1111-1111-111111111111"
        val blue = 0xFF1F3A5F.toInt()

        // Fully opaque own colour -> lowered to 55 % so the picture shows through.
        val opaqueCard = setLeafColor(mediaLeaf, mediaLeaf.id, blue)
        val tinted = applyCardPicture(opaqueCard, mediaLeaf.id, picId).findLeaf(mediaLeaf.id)!!
        assertEquals(picId, tinted.imageId)
        assertEquals(withOpacity(blue, PICTURE_TINT_OPACITY), tinted.colorArgb)
        assertEquals(55, opacityOf(tinted.colorArgb!!))

        // Already translucent own colour -> opacity preserved.
        val translucentCard = setLeafColor(mediaLeaf, mediaLeaf.id, withOpacity(blue, 40))
        val kept = applyCardPicture(translucentCard, mediaLeaf.id, picId).findLeaf(mediaLeaf.id)!!
        assertEquals(picId, kept.imageId)
        assertEquals(40, opacityOf(kept.colorArgb!!))

        // No own colour -> stays null (car uses CARD_IMAGE_SHADE).
        val plain = applyCardPicture(mediaLeaf, mediaLeaf.id, picId).findLeaf(mediaLeaf.id)!!
        assertEquals(picId, plain.imageId)
        assertNull(plain.colorArgb)

        // Invalid picture id -> ignored without altering the card's colour.
        val rejected = applyCardPicture(opaqueCard, mediaLeaf.id, "../bad").findLeaf(mediaLeaf.id)!!
        assertNull(rejected.imageId)
        assertEquals(blue, rejected.colorArgb)
    }
}
