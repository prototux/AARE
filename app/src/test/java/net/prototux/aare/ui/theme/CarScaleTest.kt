package net.prototux.aare.ui.theme

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.car.DASH_DENSITY_MAX
import net.prototux.aare.ui.car.DASH_DENSITY_MIN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text size and control size are independent settings, each resolved from a stored id. */
class CarScaleTest {
    @Test
    fun unknownOrMissingIdFallsBackToDefault() {
        assertEquals(CarTextSize.DEFAULT, CarTextSize.byId("nonsense"))
        assertEquals(CarControlSize.DEFAULT, CarControlSize.byId(""))
    }

    @Test
    fun idsRoundTripToTheRightStep() {
        assertEquals(CarTextSize.LARGER, CarTextSize.byId("larger"))
        assertEquals(CarTextSize.LARGEST, CarTextSize.byId("largest"))
        assertEquals(CarControlSize.LARGER, CarControlSize.byId("larger"))
        assertEquals(CarControlSize.LARGEST, CarControlSize.byId("largest"))
    }

    @Test
    fun defaultScaleLeavesDimensUntouched() {
        val dimens = CarDimens()
        assertSame(dimens, dimens.scaled(1f))
    }

    @Test
    fun scalingGrowsTouchTargetsIconsAndGutterButNotCornerRadius() {
        val dimens = CarDimens(touchTarget = 76.dp, railWidth = 96.dp, gutter = 12.dp, cardRadius = 28.dp, iconSize = 36.dp)
        val scaled = dimens.scaled(CarControlSize.LARGEST.scale)
        assertEquals(76.dp * 1.3f, scaled.touchTarget)
        assertEquals(96.dp * 1.3f, scaled.railWidth)
        assertEquals(12.dp * 1.3f, scaled.gutter)
        assertEquals(36.dp * 1.3f, scaled.iconSize)
        assertEquals(28.dp, scaled.cardRadius)
    }

    @Test
    fun smallerControlsKeepTheirTouchTargets() {
        for (size in listOf(CarControlSize.SMALLER, CarControlSize.SMALLEST)) {
            val scaled = CarDimens(touchTarget = 76.dp, railWidth = 96.dp, gutter = 12.dp, iconSize = 36.dp).scaled(size.scale)
            assertEquals(76.dp, scaled.touchTarget)
            assertTrue("${size.id}: ${scaled.railWidth}", scaled.railWidth >= 76.dp && scaled.railWidth < 96.dp)
            assertEquals(12.dp * size.scale, scaled.gutter)
            assertEquals(36.dp * size.scale, scaled.iconSize)
        }
    }

    /** At a lower density than the car's, 76 dp would be a smaller spot on the same screen. */
    @Test
    fun aLayoutsLowerDensityKeepsTouchTargetsTheirSizeOnTheScreen() {
        fun px(size: Dp, dpi: Int) = size.value * dpi / 160
        for (carDpi in listOf(120, 160, 240)) for (drawn in DASH_DENSITY_MIN..DASH_DENSITY_MAX step 10) for (size in CarControlSize.entries) {
            val dimens = CarDimens().scaled(size.scale, carTouchScale(carDpi, drawn))
            val least = px(76.dp, carDpi) - 0.01f
            assertTrue("$carDpi, $drawn, ${size.id}: ${dimens.touchTarget}", px(dimens.touchTarget, drawn) >= least)
            assertTrue("$carDpi, $drawn, ${size.id}: ${dimens.railWidth}", px(dimens.railWidth, drawn) >= least && dimens.railWidth >= dimens.touchTarget)
        }
    }

    @Test
    fun withoutALayoutsDensityNothingIsScaled() {
        assertEquals(1f, carTouchScale(160, 160), 0f)
        // Drawn larger than the car does, the targets are already larger on the screen.
        assertEquals(1f, carTouchScale(160, 240), 0f)
        assertEquals(1f, carTouchScale(0, 0), 0f)
        assertEquals(1f, carTouchScale(0, 120), 0f)
        val dimens = CarDimens()
        assertSame(dimens, dimens.scaled(1f, carTouchScale(160, 160)))
    }
}
