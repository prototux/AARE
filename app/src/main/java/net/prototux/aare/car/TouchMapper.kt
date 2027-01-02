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
 * The head unit reports touches in some source resolution covering the visible part of the video
 * (the frame minus its margins, see [ProjectionLayout]); this scales and offsets them into the full
 * frame. The source resolution is worked out from the declared touch panel and the visible area so
 * every real case maps correctly:
 *
 *  - a 0x0 or nonpositive declared panel (e.g. the Hyundai GEN5, #89): the visible area, per axis;
 *  - a panel strictly larger than the visible area on both axes AND sharing its aspect ratio: the
 *    head unit really reports visible-area pixels, not panel pixels (e.g. Ford SYNC 4, #74), so map
 *    1:1 + margin — scaling by the declared panel would land every tap short of the far edge;
 *  - a head unit known to report the visible area's pixels (`onVisibleArea`: a rule or the car's
 *    *Use touches as sent*): 1:1 + margin, whatever panel it declares. The car knows which picture
 *    it shows and where, so this is probably how all of them count; but nothing a car declares
 *    proves it, and scaling is what works today in the others, so it's never guessed;
 *  - otherwise the declared panel, scaled into the visible area — correct whether the panel is
 *    smaller than the display (upscale) or larger (downscale);
 *  - plus a runtime guard: a coordinate past the declared panel proves the panel is too small, so
 *    that axis falls back to the visible area.
 *
 * The head unit's touches belong to its own screen, not to the stream AARE chose: with a lower
 * resolution picked (a setting or a vehicles.json cap), a panel the size of the car's screen is
 * larger than the stream's visible area, and must not be taken for visible-area pixels (#269:
 * every tap landed 1.5x off at 720p on a 1080p unit). So that check uses [nativeWidth] x
 * [nativeHeight], the visible area of the car's largest resolution; the same as the stream's when
 * nothing lowered it.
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
    /** This head unit reports pixels of the visible area, whatever panel it declares (vehicles.json `touchOnVisibleArea`). */
    private val onVisibleArea: Boolean = false,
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

    // The source extent each axis's coordinates are expressed in; may latch to the visible area.
    private var srcX = when {
        onVisibleArea -> visW
        visiblePixels -> natW
        touchWidth > 0 -> touchWidth
        else -> visW
    }
    private var srcY = when {
        onVisibleArea -> visH
        visiblePixels -> natH
        touchHeight > 0 -> touchHeight
        else -> visH
    }

    private var downTime = 0L
    private val gesture = TouchGesture()

    /** The farthest raw position to believe, per axis: well past every size the head unit may count in. */
    private val maxX = 2 * maxOf(declX, natW)
    private val maxY = 2 * maxOf(declY, natH)

    /** The source resolution each axis is mapped from: the declared panel, or the visible area. */
    val panelWidth get() = srcX
    val panelHeight get() = srcY

    /** A coordinate past the declared panel means the panel is too small: fall back to the visible area. */
    internal fun observe(x: Int, y: Int) {
        if (declX > 0 && srcX == declX && x > declX) srcX = visW
        if (declY > 0 && srcY == declY && y > declY) srcY = visH
    }

    internal fun mapX(x: Int): Float = clampX(x * (visW.toFloat() / srcX) + layout.marginLeft)

    internal fun mapY(y: Int): Float = clampY(y * (visH.toFloat() / srcY) + layout.marginTop)

    /**
     * For the connection log: where the raw touch [x], [y] lands, and where it would as sent. A tap in
     * a far corner tells which of the two this head unit means.
     */
    internal fun explain(x: Int, y: Int): String {
        val how = if (calibration != null) "calibrated" else if (onVisibleArea) "used as sent" else
            "counted in ${srcX}x$srcY, lands at ${mapX(x).toInt()},${mapY(y).toInt()}"
        return "$x,$y (declared ${declX}x$declY, visible ${visW}x$visH; $how; as sent ${x + layout.marginLeft},${y + layout.marginTop})"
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
            val p = e.points[i]
            MotionEvent.PointerCoords().apply {
                if (calibration != null) {
                    // The raw values are unsigned.
                    val rx = (p.x.toLong() and 0xffffffffL).toDouble()
                    val ry = (p.y.toLong() and 0xffffffffL).toDouble()
                    x = clampX((calibration.x(rx, ry) * layout.width).toFloat())
                    y = clampY((calibration.y(rx, ry) * layout.height).toFloat())
                } else {
                    x = mapX(positions[i].first)
                    y = mapY(positions[i].second)
                }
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
