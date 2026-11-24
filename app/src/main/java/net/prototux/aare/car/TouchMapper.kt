package net.prototux.aare.car

import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction
import aap_protobuf.service.inputsource.message.TouchEventOuterClass.TouchEvent
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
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
 * All of that is a guess from what the car declared. A [TouchCalibration] learnt from the driver
 * (four targets, see [TouchCalibration.fit]) replaces it entirely when there is one.
 *
 * Output is clamped to the visible area (or the frame, with a calibration) so a stray report never
 * dispatches off the surface.
 */
class TouchMapper(
    touchWidth: Int,
    touchHeight: Int,
    private val layout: ProjectionLayout,
    calibration: TouchCalibration? = null,
    nativeWidth: Int = layout.visibleWidth,
    nativeHeight: Int = layout.visibleHeight,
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
    private var srcX = if (visiblePixels) natW else if (touchWidth > 0) touchWidth else visW
    private var srcY = if (visiblePixels) natH else if (touchHeight > 0) touchHeight else visH

    private var downTime = 0L

    /** A mapping learnt from the driver: it replaces the panel heuristics above. */
    @Volatile private var calibration: TouchCalibration? = calibration

    /**
     * While true, each DOWN is reported to [onTap] and swallowed: nothing reaches the car UI, so a
     * calibration run sees raw reports without the driver's taps landing on whatever is behind.
     */
    @Volatile var capturing = false

    /** During [capturing]: the raw report, and where it lands with the current mapping. */
    @Volatile var onTap: ((rawX: Int, rawY: Int, frameX: Float, frameY: Float) -> Unit)? = null

    /** Use [calibration] from now on; null goes back to the heuristics. */
    fun setCalibration(calibration: TouchCalibration?) {
        this.calibration = calibration
    }

    /** The source resolution each axis is mapped from: the declared panel, or the visible area. */
    val panelWidth get() = srcX
    val panelHeight get() = srcY

    /** A coordinate past the declared panel means the panel is too small: fall back to the visible area. */
    internal fun observe(x: Int, y: Int) {
        if (declX > 0 && srcX == declX && x > declX) srcX = visW
        if (declY > 0 && srcY == declY && y > declY) srcY = visH
    }

    internal fun mapX(x: Int): Float {
        calibration?.let { return it.frameX(x).coerceIn(0f, (layout.width - 1).toFloat()) }
        return (x * (visW.toFloat() / srcX) + layout.marginLeft)
            .coerceIn(layout.marginLeft.toFloat(), (layout.marginLeft + visW).toFloat())
    }

    internal fun mapY(y: Int): Float {
        calibration?.let { return it.frameY(y).coerceIn(0f, (layout.height - 1).toFloat()) }
        return (y * (visH.toFloat() / srcY) + layout.marginTop)
            .coerceIn(layout.marginTop.toFloat(), (layout.marginTop + visH).toFloat())
    }

    fun map(e: TouchEvent): MotionEvent? {
        val n = e.pointerDataCount
        if (n == 0) return null
        if (capturing) {
            if (e.action == PointerAction.ACTION_DOWN) {
                val p = e.getPointerData(0)
                onTap?.invoke(p.x, p.y, mapX(p.x), mapY(p.y))
            }
            return null
        }
        for (i in 0 until n) observe(e.getPointerData(i).x, e.getPointerData(i).y)
        val now = SystemClock.uptimeMillis()
        val index = e.actionIndex.coerceIn(0, n - 1)
        val action = when (e.action) {
            PointerAction.ACTION_DOWN -> { downTime = now; MotionEvent.ACTION_DOWN }
            PointerAction.ACTION_UP -> MotionEvent.ACTION_UP
            PointerAction.ACTION_MOVED -> MotionEvent.ACTION_MOVE
            PointerAction.ACTION_POINTER_DOWN -> MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            PointerAction.ACTION_POINTER_UP -> MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            else -> return null
        }
        if (downTime == 0L) downTime = now
        val props = Array(n) { i ->
            MotionEvent.PointerProperties().apply {
                id = e.getPointerData(i).pointerId
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        val coords = Array(n) { i ->
            val p = e.getPointerData(i)
            MotionEvent.PointerCoords().apply {
                x = mapX(p.x)
                y = mapY(p.y)
                pressure = 1f
                size = 1f
            }
        }
        return MotionEvent.obtain(downTime, now, action, n, props, coords, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0)
    }

    private companion object {
        /** The two rectangles share an aspect ratio within ~1%. */
        fun aspectClose(aw: Int, ah: Int, bw: Int, bh: Int): Boolean {
            val a = aw.toFloat() / ah
            val b = bw.toFloat() / bh
            return abs(a - b) <= 0.01f * b
        }
    }
}
