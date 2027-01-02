package net.prototux.aare.ui.layout

import net.prototux.aare.ui.car.DashGeometry
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.HeadUnitLayouts
import net.prototux.aare.ui.car.leaves

private const val FALLBACK_RAIL_DP = 96f
private const val FALLBACK_MARGIN_DP = 24f
private const val MIN_ESTIMATED_CONTENT_DP = 160f

/** Scaled phone canvas dimensions preserving the car dashboard's exact aspect ratio. */
internal data class CanvasFit(
    val scale: Float,
    val canvasWidthDp: Float,
    val canvasHeightDp: Float,
)

/**
 * What the phone's editor shows for [key]. The shared layouts have no screen of their own: they get the size of a car
 * that shows them ([DashLayoutStore.sharedScreen]), only to be drawn at. Nothing of it is saved with them.
 */
internal fun DashLayoutStore.editorEntry(key: HeadUnitKey): HeadUnitLayouts {
    val entry = forHeadUnit(key)
    val screen = sharedScreen()?.takeIf { key == HeadUnitKey.SHARED } ?: return entry
    val (w, h) = phoneEditorContentSize(screen)
    return entry.copy(contentWidthDp = w.toInt(), contentHeightDp = h.toInt(), carDensityDpi = screen.carDensityDpi)
}

/**
 * Dashboard content area in dp for [entry]: uses the car's last measured dashboard size when
 * available, otherwise estimates it from the screen size minus the 96 dp rail and 24 dp margins.
 */
internal fun phoneEditorContentSize(entry: HeadUnitLayouts): Pair<Float, Float> {
    if (entry.contentWidthDp > 0 && entry.contentHeightDp > 0) {
        return entry.contentWidthDp.toFloat() to entry.contentHeightDp.toFloat()
    }
    val w = entry.key.widthDp.toFloat()
    val h = entry.key.heightDp.toFloat()
    return if (h > w) {
        (w - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP) to
            (h - FALLBACK_RAIL_DP - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP)
    } else {
        (w - FALLBACK_RAIL_DP - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP) to
            (h - FALLBACK_MARGIN_DP).coerceAtLeast(MIN_ESTIMATED_CONTENT_DP)
    }
}

/** Computes the largest uniform scale fitting `[contentWidthDp] x [contentHeightDp]` into the phone box. */
internal fun fitCanvasScale(
    contentWidthDp: Float,
    contentHeightDp: Float,
    maxCanvasWidthDp: Float,
    maxCanvasHeightDp: Float,
): CanvasFit {
    val cw = contentWidthDp.coerceAtLeast(1f)
    val ch = contentHeightDp.coerceAtLeast(1f)
    val mw = maxCanvasWidthDp.coerceAtLeast(1f)
    val mh = maxCanvasHeightDp.coerceAtLeast(1f)
    val scale = minOf(mw / cw, mh / ch).coerceAtLeast(0.01f)
    return CanvasFit(scale = scale, canvasWidthDp = cw * scale, canvasHeightDp = ch * scale)
}

/** Finds the leaf containing ([xCarDp], [yCarDp]) in car-dp coordinates, or null if outside leaves. */
internal fun leafAtPoint(geometry: DashGeometry, xCarDp: Float, yCarDp: Float): DashNode.Leaf? =
    geometry.leaves.firstOrNull { (_, r) ->
        xCarDp >= r.left && xCarDp <= r.right && yCarDp >= r.top && yCarDp <= r.bottom
    }?.leaf

/**
 * Whether a scaled phone-canvas tile has enough inner room (after [padDp] on each side) for both
 * an icon and a one-line label; short tiles (such as top-row round pills) show only their icon.
 */
internal fun phoneCanvasTileShowsLabel(
    tileWidthDp: Float,
    tileHeightDp: Float,
    padDp: Float,
): Boolean {
    val innerW = tileWidthDp - padDp * 2f
    val innerH = tileHeightDp - padDp * 2f
    return innerW >= 46f && innerH >= 38f
}
