package net.prototux.aare.car

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import net.prototux.aare.car.calibration.TouchCalibration
import net.prototux.aare.link.CarTouch
import net.prototux.aare.link.TouchAction
import kotlin.math.abs

/**
 * Turns the head unit's touch reports into Android [MotionEvent]s in projection coordinates.
 *
 * The head unit knows which picture it shows and where, and counts a touch in the pixels of the part it
 * shows: the frame minus its margins (see [ProjectionLayout]). So a touch is used as sent, plus the left
 * and top margin. The touchscreen size it declares says nothing about that: many declare another one than
 * they count in (a Citroën 800x480 for a 1920x640 picture, #172; a Ford 1200x1244 for 1042x1080, #74),
 * or none (#89).
 *
 * [scaled] is for a head unit that does count in the touchscreen it declares:
 *
 *  - the declared panel is scaled into the visible area, whether it is smaller or larger;
 *  - a 0x0 or nonpositive panel is the visible area, per axis;
 *  - a panel strictly larger than the visible area on both axes and of the same shape is taken for
 *    visible-area pixels (#74). That is checked against [nativeWidth] x [nativeHeight], the visible area
 *    of the car's largest resolution: with a lower one picked, a panel the size of the car's screen is
 *    larger than the stream's visible area too, without being in its pixels (#269);
 *  - a coordinate past the declared panel proves the panel too small: that axis falls back to the
 *    visible area.
 *
 * Reports that would spoil a gesture (a garbage position with the lift, a first finger reported as
 * a second one) are put right first, see [TouchGesture].
 *
 * Output is clamped to the visible area so a stray report never dispatches off the surface.
 *
 * A [calibration] the user measured for this head unit replaces all of the above.
 */
class TouchMapper(
    touchWidth: Int,
    touchHeight: Int,
    private val layout: ProjectionLayout,
    nativeWidth: Int = layout.visibleWidth,
    nativeHeight: Int = layout.visibleHeight,
    private val calibration: TouchCalibration? = null,
    /** This head unit counts touches in the panel it declares ([VehicleOverride.scalesTouches]). */
    private val scaled: Boolean = false,
) {
    private val visW = layout.visibleWidth.coerceAtLeast(1)
    private val visH = layout.visibleHeight.coerceAtLeast(1)
    private val natW = nativeWidth.coerceAtLeast(visW)
    private val natH = nativeHeight.coerceAtLeast(visH)
    private val declX = touchWidth
    private val declY = touchHeight

    /** The declared panel is larger than, but the same shape as, the car's visible area: visible-area pixels. */
    private val visiblePixels = touchWidth > natW && touchHeight > natH &&
        aspectClose(touchWidth, touchHeight, natW, natH)

    // The source extent each axis's coordinates are expressed in; scaled, it may latch to the visible area.
    private var srcX = when {
        !scaled -> visW
        visiblePixels -> natW
        touchWidth > 0 -> touchWidth
        else -> visW
    }
    private var srcY = when {
        !scaled -> visH
        visiblePixels -> natH
        touchHeight > 0 -> touchHeight
        else -> visH
    }

    private var downTime = 0L
    private val gesture = TouchGesture()

    /** The farthest raw position to believe, per axis: well past every size the head unit may count in. */
    private val maxX = 2 * maxOf(declX, natW)
    private val maxY = 2 * maxOf(declY, natH)

    /** The source resolution each axis is mapped from: the visible area, or the declared panel. */
    val panelWidth get() = srcX
    val panelHeight get() = srcY

    /** A coordinate past the declared panel means the panel is too small: fall back to the visible area. */
    internal fun observe(x: Int, y: Int) {
        if (declX > 0 && srcX == declX && x > declX) srcX = visW
        if (declY > 0 && srcY == declY && y > declY) srcY = visH
    }

    internal fun mapX(x: Int): Float = clampX(x * (visW.toFloat() / srcX) + layout.marginLeft)

    internal fun mapY(y: Int): Float = clampY(y * (visH.toFloat() / srcY) + layout.marginTop)

    /** Where the raw touch [x], [y] lands in the frame. */
    internal fun land(x: Int, y: Int): Pair<Float, Float> {
        if (calibration == null) return mapX(x) to mapY(y)
        // The raw values are unsigned.
        val rx = (x.toLong() and 0xffffffffL).toDouble()
        val ry = (y.toLong() and 0xffffffffL).toDouble()
        return clampX((calibration.x(rx, ry) * layout.width).toFloat()) to clampY((calibration.y(rx, ry) * layout.height).toFloat())
    }

    /**
     * For the connection log: where the raw touch [x], [y] lands as sent, and where it would counted in
     * the declared panel. A tap in a far corner tells which of the two this head unit means.
     */
    internal fun explain(x: Int, y: Int): String {
        val how = if (calibration != null) "calibrated" else if (scaled) "counted in ${srcX}x$srcY, lands at ${mapX(x).toInt()},${mapY(y).toInt()}" else "used as sent"
        val other = if (calibration == null && !scaled && declX > 0 && declY > 0)
            "; in the declared panel ${x.toLong() * visW / declX + layout.marginLeft},${y.toLong() * visH / declY + layout.marginTop}" else ""
        return "$x,$y (declared ${declX}x$declY, visible ${visW}x$visH; $how; as sent ${x + layout.marginLeft},${y + layout.marginTop}$other)"
    }

    private fun clampX(x: Float) = x.coerceIn(layout.marginLeft.toFloat(), (layout.marginLeft + visW).toFloat())
    private fun clampY(y: Float) = y.coerceIn(layout.marginTop.toFloat(), (layout.marginTop + visH).toFloat())

    fun map(e: CarTouch): MotionEvent? {
        val n = e.points.size
        if (n == 0) return null
        val action = gesture.action(e)
        // A calibrated head unit's raw values can be in any unit: taken as they are.
        val positions = List(n) { i ->
            val p = e.points[i]
            if (calibration != null) p.x to p.y else gesture.position(p.id, p.x, p.y, maxX, maxY)
        }
        gesture.done(e, action, positions)
        if (calibration == null) for ((x, y) in positions) if (believable(x, y)) observe(x, y)
        val now = SystemClock.uptimeMillis()
        val index = e.actionIndex.coerceIn(0, n - 1)
        val motion = when (action) {
            TouchAction.DOWN -> { downTime = now; MotionEvent.ACTION_DOWN }
            TouchAction.UP -> MotionEvent.ACTION_UP
            TouchAction.MOVE -> MotionEvent.ACTION_MOVE
            TouchAction.POINTER_DOWN -> MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            TouchAction.POINTER_UP -> MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        }
        if (downTime == 0L) downTime = now
        val props = Array(n) { i ->
            MotionEvent.PointerProperties().apply {
                id = e.points[i].id
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        val coords = Array(n) { i ->
            val (left, top) = land(positions[i].first, positions[i].second)
            MotionEvent.PointerCoords().apply {
                x = left
                y = top
                pressure = 1f
                size = 1f
            }
        }
        return MotionEvent.obtain(downTime, now, motion, n, props, coords, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0)
    }

    private fun believable(x: Int, y: Int) = TouchGesture.plausible(x, maxX) && TouchGesture.plausible(y, maxY)

    private companion object {
        /** The two rectangles share an aspect ratio within ~1%. */
        fun aspectClose(aw: Int, ah: Int, bw: Int, bh: Int): Boolean {
            val a = aw.toFloat() / ah
            val b = bw.toFloat() / bh
            return abs(a - b) <= 0.01f * b
        }
    }
}
