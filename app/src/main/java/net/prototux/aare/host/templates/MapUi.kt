@file:Suppress("DEPRECATION") // PlaceListNavigation, RoutePreview and Map templates are deprecated but still used

package net.prototux.aare.host.templates

import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.OnContentRefreshDelegate
import androidx.car.app.model.PaneTemplate
import androidx.car.app.model.PlaceListMapTemplate
import androidx.car.app.navigation.model.MapTemplate
import androidx.car.app.navigation.model.MapWithContentTemplate
import androidx.car.app.navigation.model.PanModeDelegate
import androidx.car.app.navigation.model.PlaceListNavigationTemplate
import androidx.car.app.navigation.model.RoutePreviewNavigationTemplate
import android.os.SystemClock
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.CarKnobCapture
import net.prototux.aare.ui.car.carClickable
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------- obstruction tracking

/** Bounds (in root px) of the map and of everything floating over it. */
internal class ObstructionRegistry {
    var map by mutableStateOf(Rect.Zero)
    val rects = mutableStateMapOf<Any, Rect>()
}

internal val LocalObstructions = staticCompositionLocalOf<ObstructionRegistry?> { null }

/**
 * True in the dashboard's map card: the map scaffold leaves out the action strips and gestures,
 * and templates draw only what [MapScaffold]'s `inCompact` overlay asks for (the next turn).
 * Without this the full-screen chrome squeezed into the card covered most of it, and the app,
 * told only the small uncovered part was visible, fitted its map into that (very zoomed in).
 */
internal val LocalCompactMap = staticCompositionLocalOf { false }

/**
 * Marks a card/strip as covering the map: its bounds shrink the visible area reported to the
 * app, and it swallows touches so they do not reach the map gesture layer underneath.
 */
@Composable
internal fun Modifier.obstructsMap(): Modifier {
    val registry = LocalObstructions.current ?: return this
    val key = remember { Any() }
    DisposableEffect(registry) { onDispose { registry.rects.remove(key) } }
    return this
        .onGloballyPositioned { registry.rects[key] = it.boundsInRoot() }
        .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }
}

// ---------------------------------------------------------------- scaffold

/**
 * A map template frame: the app's map surface fills the area, gestures go to its
 * SurfaceCallback, the action strip sits top end and the map action strip bottom end, and
 * [overlay] lays the template's cards on the start (driver) side.
 *
 * Pan mode (Action.PAN in the map action strip, or dragging the map when it is offered) hides
 * the cards and the action strip and reports PanModeDelegate.sendPanModeChanged. The visible
 * area (map minus whatever floats over it) and the stable area (same, outside pan mode) are
 * sent to the app whenever the layout changes.
 */
@Composable
internal fun MapScaffold(
    actionStrip: ActionStrip?,
    mapActionStrip: ActionStrip?,
    panModeDelegate: PanModeDelegate?,
    modifier: Modifier = Modifier,
    inCompact: Boolean = false,
    overlay: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    if (LocalCompactMap.current) {
        CompactMapScaffold(modifier, if (inCompact) overlay else null)
        return
    }
    val host = LocalTemplateHost.current
    val registry = remember { ObstructionRegistry() }
    val panState = remember { mutableStateOf(false) }
    val panMode = panState.value
    val panOffered = mapActionStrip?.getFirstActionOfType(Action.TYPE_PAN) != null
    val delegate by rememberUpdatedState(panModeDelegate)
    val setPan: (Boolean) -> Unit = { on ->
        if (on != panState.value) {
            panState.value = on
            delegate?.let { d -> safeCall("onPanModeChanged") { d.sendPanModeChanged(on, host.done) } }
        }
    }
    if (panMode && !panOffered) LaunchedEffect(Unit) { setPan(false) }
    // Whether the app lets its map be panned (Action.PAN): without it neither drags nor the knob move the map.
    LaunchedEffect(panOffered) { DiagLog.add("car apps: ${host.appLabel} map: panning ${if (panOffered) "offered" else "not offered"}") }
    // the gesture detector outlives recompositions: read the current template through this
    val onMapDrag by rememberUpdatedState { if (panOffered) setPan(true) }
    // As in the official app, drags and flings move the map only where the app offers panning.
    val canPan by rememberUpdatedState(panOffered || panMode)
    // A knob in pan mode, as in the official app: tilts move the map, turns zoom, a press leaves pan mode.
    val exitPan by rememberUpdatedState { setPan(false) }
    val knobScope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val room by rememberUpdatedState(LocalMapRoom.current)
    if (panMode && CarFocusVisibility.rotary) DisposableEffect(host) {
        val knob = MapKnob(host, knobScope, density, { room?.visible ?: registry.map.let { Rect(0f, 0f, it.width, it.height) } }) { exitPan() }
        val handler: (KeyEvent) -> Boolean? = knob::onKey
        CarKnobCapture.handler = handler
        onDispose {
            knob.stop()
            if (CarKnobCapture.handler === handler) CarKnobCapture.handler = null
        }
    }
    DisposableEffect(Unit) {
        onDispose { if (panState.value) delegate?.let { d -> safeCall("onPanModeChanged") { d.sendPanModeChanged(false, host.done) } } }
    }

    Box(modifier.fillMaxSize().onGloballyPositioned { registry.map = it.boundsInRoot() }) {
        // The app's map surface itself is behind this, drawn by CarAppScreen (it must outlive templates).
        Box(Modifier.fillMaxSize().mapGestures(host, canPan = { canPan }) { onMapDrag() })
        CompositionLocalProvider(
            LocalObstructions provides registry,
            LocalPanControl provides PanControl(panMode) { setPan(!panState.value) },
            LocalInCard provides true,
        ) {
            BoxWithConstraints(Modifier.fillMaxSize().controlsRoom()) {
                // obstructsMap() only for a strip that is drawn: its rect goes away with it (an empty strip draws
                // nothing, so its old position would never be updated or removed).
                if (!panMode) {
                    overlay()
                    if (!actionStrip?.actions.isNullOrEmpty()) {
                        ActionStripView(actionStrip, ActionLook.MapStrip, vertical = false, Modifier.align(Alignment.TopEnd).obstructsMap())
                    }
                }
                if (!mapActionStrip?.actions.isNullOrEmpty()) {
                    ActionStripView(mapActionStrip, ActionLook.MapStrip, vertical = true, Modifier.align(Alignment.BottomEnd).obstructsMap())
                }
            }
        }
    }
    ReportAreas(registry, panState)
}

/** The dashboard card: the map alone, plus [overlay] if the template keeps one there; taps go to the card. */
@Composable
private fun CompactMapScaffold(modifier: Modifier, overlay: (@Composable BoxWithConstraintsScope.() -> Unit)?) {
    val registry = remember { ObstructionRegistry() }
    Box(modifier.fillMaxSize().onGloballyPositioned { registry.map = it.boundsInRoot() }) {
        if (overlay != null) {
            CompositionLocalProvider(LocalObstructions provides registry, LocalInCard provides true) {
                BoxWithConstraints(Modifier.fillMaxSize().controlsRoom()) { overlay() }
            }
        }
    }
    // Some apps put their own widgets at the bottom of the visible area, over what they draw at
    // the bottom of the surface (HERE WeGo's speed over its logo): an optional margin lifts them.
    val inset = with(LocalDensity.current) { LocalTemplateHost.current.mapCardBottomInsetDp.dp.toPx() }
    ReportAreas(registry, remember { mutableStateOf(false) }, inset)
}

/** The map's bounds, and what is free of it, in root px. */
private data class MapSeen(val map: Rect, val free: MapGeometry.Box, val pan: Boolean)

/**
 * The part of [map] that nothing covers: neither what the template lays over it ([rects], root px) nor, for a map under
 * the car's bar and cards ([room]), those.
 */
internal fun freeOfMap(map: Rect, rects: List<Rect>, room: MapRoom?): MapGeometry.Box {
    val seen = room?.visible?.translate(map.topLeft) ?: map
    val covers = room?.covers.orEmpty().map { it.translate(map.topLeft) }
    return MapGeometry.unobstructed(seen.toBox(), (rects + covers).map { it.toBox() })
}

/** Sends visible/stable area changes (map-surface px) to the app, deduplicated. */
@Composable
private fun ReportAreas(registry: ObstructionRegistry, panState: androidx.compose.runtime.State<Boolean>, bottomInsetPx: Float = 0f) {
    val host = LocalTemplateHost.current
    val room by rememberUpdatedState(LocalMapRoom.current)
    LaunchedEffect(registry, host, bottomInsetPx) {
        var lastVisible: List<Int>? = null
        var lastStable: List<Int>? = null
        snapshotFlow { MapSeen(registry.map, freeOfMap(registry.map, registry.rects.values.toList(), room), panState.value) }
            .distinctUntilChanged()
            .collect { (map, whole, pan) ->
                if (map.width <= 0f || map.height <= 0f) return@collect
                // never more than a quarter of the free height, so a small card keeps a usable area
                val inset = bottomInsetPx.coerceIn(0f, maxOf(0f, whole.height / 4f))
                val free = MapGeometry.Box(whole.left, whole.top, whole.right, whole.bottom - inset)
                val area = listOf(
                    (free.left - map.left).roundToInt(), (free.top - map.top).roundToInt(),
                    (free.right - map.left).roundToInt(), (free.bottom - map.top).roundToInt(),
                )
                if (area != lastVisible) {
                    lastVisible = area
                    safeCall("setVisibleArea") { host.setVisibleArea(area[0], area[1], area[2], area[3]) }
                }
                // stable area: the layout with all chrome shown, i.e. outside pan mode
                if (!pan && area != lastStable) {
                    lastStable = area
                    safeCall("setStableArea") { host.setStableArea(area[0], area[1], area[2], area[3]) }
                }
            }
    }
}

private fun Rect.toBox() = MapGeometry.Box(left, top, right, bottom)

internal enum class MapGestureAction { SCALE, DRAG, IGNORE }

internal fun mapGestureAction(pointerCount: Int, hadMultiplePointers: Boolean): MapGestureAction = when {
    pointerCount >= 2 -> MapGestureAction.SCALE
    pointerCount == 1 && !hadMultiplePointers -> MapGestureAction.DRAG
    else -> MapGestureAction.IGNORE
}

/**
 * Map gestures in SurfaceCallback conventions: onScroll gets GestureDetector-style distances
 * (previous minus current), onFling velocities in px/s, onScale a per-event factor around the
 * focus point, onClick a tap position. [onDragStart] lets the scaffold enter pan mode; scrolls
 * and flings are only sent while [canPan] (checked after it, so the first drag that enters pan
 * mode already moves the map). Zoom and taps always go through. A double tap zooms in by 2 where it
 * lands, so a single tap is only sent once no second one followed.
 */
private fun Modifier.mapGestures(host: TemplateHost, canPan: () -> Boolean, onDragStart: () -> Unit): Modifier = pointerInput(host) {
    awaitEachGesture {
        var down = awaitFirstDown(requireUnconsumed = false)
        /** A tap waiting to see whether a second one makes it a double tap. */
        var waiting: Offset? = null
        fun clickWaiting() { waiting?.let { host.mapClick(it.x, it.y) }; waiting = null }
        while (true) {
            // The second touch moves the map instead: the first was a tap of its own.
            if (!mapGesture(down, host, canPan) { clickWaiting(); onDragStart() }) break
            val first = waiting
            if (first != null && (down.position - first).getDistance() <= DOUBLE_TAP_SLOP.toPx()) {
                host.mapScale(down.position.x, down.position.y, DOUBLE_TAP_ZOOM)
                break
            }
            clickWaiting()
            waiting = down.position
            val next = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown(requireUnconsumed = false) }
            if (next == null) { clickWaiting(); break }
            down = next
        }
    }
}

/** How far apart the taps of a double tap can be, as in Android's own gesture detector. */
private val DOUBLE_TAP_SLOP = 100.dp
private const val DOUBLE_TAP_ZOOM = 2f

/** Follows one touch from [down] until every finger is up (see [mapGestures]). True if it was a tap, which it doesn't send. */
private suspend fun AwaitPointerEventScope.mapGesture(
    down: PointerInputChange, host: TemplateHost, canPan: () -> Boolean, onDragStart: () -> Unit,
): Boolean {
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)
    var dragging = false
    var multiTouch = false
    var slop = Offset.Zero
    while (true) {
        val event = awaitPointerEvent()
        val pressed = event.changes.filter { it.pressed }
        if (pressed.isEmpty()) break
        when (mapGestureAction(pressed.size, multiTouch)) {
            MapGestureAction.SCALE -> {
                if (!dragging) onDragStart()
                multiTouch = true
                dragging = true
                val zoom = event.calculateZoom()
                val centroid = event.calculateCentroid(useCurrent = true)
                if (zoom != 1f && zoom.isFinite()) host.mapScale(centroid.x, centroid.y, zoom)
                // Keep scale and scroll mutually exclusive. Apps commonly synthesize a scale
                // gesture from onScale and end it when onScroll arrives; forwarding centroid
                // movement as scroll here therefore cancels every pinch frame.
            }
            MapGestureAction.DRAG -> {
                val c = pressed[0]
                tracker.addPosition(c.uptimeMillis, c.position)
                val delta = c.positionChange()
                if (!dragging) {
                    slop += delta
                    if (slop.getDistance() > viewConfiguration.touchSlop) {
                        dragging = true
                        onDragStart()
                        if (canPan()) host.mapScroll(-slop.x, -slop.y)
                    }
                } else if (delta != Offset.Zero && canPan()) {
                    host.mapScroll(-delta.x, -delta.y)
                }
            }
            // Once a gesture has had two pointers, ignore its remaining one-pointer tail.
            // Sending a drag immediately after scaling can cancel pending scale handling.
            MapGestureAction.IGNORE -> Unit
        }
        event.changes.forEach { it.consume() }
    }
    if (dragging && !multiTouch) {
        val v = tracker.calculateVelocity()
        if ((abs(v.x) > 300f || abs(v.y) > 300f) && canPan()) host.mapFling(v.x, v.y)
    }
    return !dragging
}

/**
 * The knob on a map in pan mode, as in the official app: a tilt moves the map that way (speeding up
 * while held), a turn zooms around the map's centre (clockwise in), and a press leaves pan mode.
 */
private class MapKnob(
    private val host: TemplateHost,
    private val scope: CoroutineScope,
    private val density: Float,
    /** What is seen of the map, px from its top left corner. */
    private val seen: () -> Rect,
    private val exit: () -> Unit,
) {
    private var held: Key? = null
    private var job: Job? = null
    /** A press began in pan mode: only its release leaves it (not the release of the press that opened it). */
    private var pressed = false
    /** Off once it has left pan mode: the keys go back to the screen at once, not at the next frame. */
    private var active = true

    fun onKey(e: KeyEvent): Boolean? {
        if (!active) return null
        val down = when (e.type) {
            KeyEventType.KeyDown -> true
            KeyEventType.KeyUp -> false
            else -> return null
        }
        return when (e.key) {
            Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> {
                if (down) pan(e.key) else if (held == e.key) stop()
                true
            }
            Key.Tab -> {
                if (down) zoom(if (e.isShiftPressed) 1f / ZOOM_STEP else ZOOM_STEP)
                true
            }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (down) pressed = true
                else if (pressed) { stop(); active = false; exit() }
                true
            }
            else -> null
        }
    }

    private fun pan(key: Key) {
        if (held == key) return // the car repeating a held key
        stop()
        held = key
        val (x, y) = mapKnobScroll(key.nativeKeyCode) ?: return
        // A nudge right away (a car may send the release with the press), then for as long as it's held.
        val nudge = PAN_NUDGE_DP * density
        safeCall("onScroll") { host.mapScroll(x * nudge, y * nudge) }
        job = scope.launch {
            val start = SystemClock.uptimeMillis()
            var last = start
            // Bounded: a lost release must not leave the map running.
            while (last - start < PAN_MAX_HOLD_MS) {
                delay(PAN_FRAME_MS)
                val now = SystemClock.uptimeMillis()
                val step = mapKnobPanSpeedDpS(now - start) * density * (now - last) / 1000f
                safeCall("onScroll") { host.mapScroll(x * step, y * step) }
                last = now
            }
            if (held == key) held = null
        }
    }

    private fun zoom(factor: Float) {
        val m = seen()
        if (m.width <= 0f || m.height <= 0f) return
        safeCall("onScale") { host.mapScale(m.center.x, m.center.y, factor) }
    }

    fun stop() {
        job?.cancel(); job = null
        held = null
    }
}

/**
 * Which way a tilt ([keyCode], a D-pad key) scrolls the map, as the app's onScroll distances:
 * positive x shows what is to the east, as a drag to the left does. Null for any other key.
 */
internal fun mapKnobScroll(keyCode: Int): Pair<Float, Float>? = when (keyCode) {
    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -1f to 0f
    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 1f to 0f
    android.view.KeyEvent.KEYCODE_DPAD_UP -> 0f to -1f
    android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 0f to 1f
    else -> null
}

/** How fast a tilt held for [heldMs] moves the map (dp a second): slow at first, full speed after [PAN_RAMP_MS]. */
internal fun mapKnobPanSpeedDpS(heldMs: Long): Float =
    PAN_MIN_DP_S + (PAN_MAX_DP_S - PAN_MIN_DP_S) * (heldMs / PAN_RAMP_MS).coerceIn(0f, 1f)

internal const val ZOOM_STEP = 1.25f
private const val PAN_NUDGE_DP = 24f
internal const val PAN_MIN_DP_S = 250f
internal const val PAN_MAX_DP_S = 1000f
internal const val PAN_RAMP_MS = 1500f
private const val PAN_FRAME_MS = 16L
private const val PAN_MAX_HOLD_MS = 10_000L

// ---------------------------------------------------------------- card placement

/** Width of the start-side card column: about 40% of the screen, within readable bounds. */
internal fun BoxWithConstraintsScope.panelWidth(): Dp = (maxWidth * 0.42f).coerceIn(320.dp, 480.dp).coerceAtMost(maxWidth)

/** What narrow screens leave free at the bottom end for the map action strip, beside bottom cards. */
internal val MapActionStripRoom = 96.dp

/** Narrow/portrait screens put cards above/below the map instead of beside it. */
internal val BoxWithConstraintsScope.narrow: Boolean get() = maxWidth < 600.dp || maxHeight > maxWidth

/**
 * The floating content card of map templates: start side and full height on wide screens,
 * a bottom sheet-like card on narrow ones (the dashboard's map card, a portrait screen), which
 * leaves the bottom end to the map action strip so its buttons stay reachable.
 */
@Composable
internal fun BoxWithConstraintsScope.MapContentCard(content: @Composable () -> Unit) {
    val r = LocalCarDimens.current.cardRadius
    val m = if (narrow) {
        Modifier.align(Alignment.BottomStart).width(maxWidth - MapActionStripRoom).height(maxHeight * 0.55f)
    } else {
        Modifier.align(Alignment.TopStart).width(panelWidth()).fillMaxHeight()
    }
    CarCard(m.shadow(8.dp, RoundedCornerShape(r)).obstructsMap()) { content() }
}

// ---------------------------------------------------------------- templates

/** MapWithContentTemplate: the app's map with a List/Grid/Pane/Message template in a card. */
@Composable
internal fun MapWithContentTemplateView(t: MapWithContentTemplate) {
    val controller = t.mapController
    MapScaffold(t.actionStrip, controller?.mapActionStrip, controller?.panModeDelegate) {
        val content = t.contentTemplate
        MapContentCard {
            when (content) {
                is ListTemplate, is GridTemplate, is PaneTemplate, is MessageTemplate -> TemplateContent(content)
                else -> UnsupportedTemplate(content)
            }
        }
    }
}

/** PlaceListMapTemplate (deprecated, still common for POI apps): places list over the map. */
@Composable
internal fun PlaceListMapTemplateView(t: PlaceListMapTemplate) {
    MapScaffold(t.actionStrip, null, null) {
        MapContentCard {
            MapListCard(
                header = headerSpec(null, t.title, t.headerAction),
                list = t.itemList,
                loading = t.isLoading,
                limitType = ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST,
                refresh = t.onContentRefreshDelegate,
            )
        }
    }
}

/** PlaceListNavigationTemplate (deprecated): like PlaceListMapTemplate, for navigation apps. */
@Composable
internal fun PlaceListNavigationTemplateView(t: PlaceListNavigationTemplate) {
    MapScaffold(t.actionStrip, t.mapActionStrip, t.panModeDelegate) {
        MapContentCard {
            @Suppress("DEPRECATION")
            MapListCard(
                header = headerSpec(headerOrNull { t.header }, t.title, t.headerAction),
                list = t.itemList,
                loading = t.isLoading,
                limitType = ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST,
                refresh = t.onContentRefreshDelegate,
            )
        }
    }
}

/** RoutePreviewNavigationTemplate (deprecated): route choices and a big Navigate button. */
@Composable
internal fun RoutePreviewNavigationTemplateView(t: RoutePreviewNavigationTemplate) {
    MapScaffold(t.actionStrip, t.mapActionStrip, t.panModeDelegate) {
        MapContentCard {
            @Suppress("DEPRECATION")
            MapListCard(
                header = headerSpec(headerOrNull { t.header }, t.title, t.headerAction),
                list = t.itemList,
                loading = t.isLoading,
                limitType = ConstraintManager.CONTENT_LIMIT_TYPE_ROUTE_LIST,
                footer = t.navigateAction?.let { action ->
                    { ActionView(action, ActionLook.Button, Modifier.fillMaxWidth().padding(12.dp), fill = true, forcePrimary = true) }
                },
            )
        }
    }
}

/** MapTemplate (deprecated, replaced by MapWithContentTemplate): a Pane or list over the map. */
@Composable
internal fun MapTemplateView(t: MapTemplate) {
    val controller = t.mapController
    MapScaffold(t.actionStrip, controller?.mapActionStrip, controller?.panModeDelegate) {
        val pane = t.pane
        MapContentCard {
            if (pane != null) {
                Column(Modifier.fillMaxSize()) {
                    val header = headerSpec(headerOrNull { t.header })
                    if (!header.isEmpty) HeaderBar(header)
                    PaneContent(pane, Modifier.weight(1f))
                }
            } else {
                MapListCard(headerSpec(headerOrNull { t.header }), t.itemList, loading = false, limitType = ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
            }
        }
    }
}

/** Header, list (or spinner / empty message) and optional footer, for the map list templates. */
@Composable
private fun MapListCard(
    header: HeaderSpec,
    list: ItemList?,
    loading: Boolean,
    limitType: Int,
    refresh: OnContentRefreshDelegate? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    val host = LocalTemplateHost.current
    Column(Modifier.fillMaxSize()) {
        val extra: (@Composable androidx.compose.foundation.layout.RowScope.() -> Unit)? = refresh?.let { d ->
            {
                Box(
                    Modifier.size(LocalCarDimens.current.touchTarget).clip(CircleShape)
                        .carClickable(CircleShape) { safeCall("onContentRefreshRequested") { d.sendContentRefreshRequested(host.done) } },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Refresh, "Refresh", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(32.dp))
                }
            }
        }
        if (!header.isEmpty || extra != null) HeaderBar(header, extra)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                loading -> LoadingBox()
                list == null -> EmptyMessage(null, stringResource(R.string.common_nothing_to_show))
                else -> ItemListView(listOf(ListSection(null, list)), limitType)
            }
        }
        footer?.invoke()
    }
}
