package net.prototux.aare.ui.car

import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import android.util.Log
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusTargetModifierNode
import androidx.compose.ui.focus.Focusability
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.traverseAncestors
import androidx.compose.ui.platform.LocalFocusManager

/**
 * A clear focus highlight for non-touch head units driven by a rotary controller or D-pad: a thick
 * border on the element's shape while it holds focus, so the driver can see where they are.
 *
 * Place it directly before the element's own `.clickable`, whose focus target it observes (a
 * clickable is focusable by default, so Compose's D-pad traversal already reaches it; this only
 * makes the focus visible). It draws nothing until something is focused, so touch head units,
 * which never move focus, are unaffected; and nothing after a touch, see [CarFocusVisibility].
 *
 * Prefer [carClickable], which pairs this with the click itself so the two can't drift apart.
 */
fun Modifier.carFocusHighlight(shape: Shape, card: Boolean = false): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.primary
    val shown = focusRingShown(focused, CarFocusVisibility.keyInput, LocalCardGlowing.current)
    // A whole card's ring ([card]): a thin line, after the card's glow, that fades to half after a while.
    var dimmed by remember { mutableStateOf(false) }
    if (card) LaunchedEffect(shown) {
        dimmed = false
        if (shown) { delay(CARD_RING_DIM_MS); dimmed = true }
    }
    val alpha = if (card) animateFloatAsState(if (dimmed) CARD_RING_DIM_ALPHA else 1f, tween(600), label = "cardRingDim").value else 1f
    val inner = MaterialTheme.colorScheme.onPrimary
    onFocusChanged { focused = it.isFocused }
        .border(
            width = if (!shown) 0.dp else if (card) CARD_RING_WIDTH else 3.dp,
            color = if (!shown) Color.Transparent else if (card) color.copy(alpha = alpha) else color,
            shape = shape,
        )
        // A button's ring gets a dim veil and a second ring inside it, in the color that reads on the
        // first: on a button filled with the ring's own color (the play button), the ring alone can't
        // be seen. Not on whole cards, which keep their thin ring.
        .drawWithContent {
            val button = shown && !card
            // Under the content (over the element's own background), so labels stay sharp.
            if (button) drawOutline(shape.createOutline(size, layoutDirection, this), inner.copy(alpha = 0.3f))
            drawContent()
            if (!button) return@drawWithContent
            val w = 4.dp.toPx()
            val at = 3.dp.toPx() + w / 2 // the middle of the inner ring, past the 3 dp border
            if (size.minDimension > at * 4) {
                val outline = shape.createOutline(Size(size.width - at * 2, size.height - at * 2), layoutDirection, this)
                translate(at, at) { drawOutline(outline, inner, style = Stroke(w)) }
            }
        }
}

/** A whole dashboard card's focus ring: thinner than a button's, the card being much bigger. */
internal val CARD_RING_WIDTH = 1.dp
/** After this long on one card, its ring fades to [CARD_RING_DIM_ALPHA]: still there, less in the way. */
internal const val CARD_RING_DIM_MS = 10_000L
internal const val CARD_RING_DIM_ALPHA = 0.5f

/**
 * Whether a focused item's focus ring is drawn: while driven by keys ([keyInput]), except while
 * its dashboard card is glowing ([cardGlowing]) so the driver sees the card first, then the item
 * inside it (or the single-item card itself once the glow fades).
 */
internal fun focusRingShown(focused: Boolean, keyInput: Boolean, cardGlowing: Boolean): Boolean =
    focused && keyInput && !cardGlowing

/**
 * True while a dashboard card glows because focus just entered its area on a knob car (see Card
 * in CarShell): the focus ring waits until the glow fades or the knob moves again, so the driver
 * sees the card, then the item.
 */
internal val LocalCardGlowing = compositionLocalOf { false }

/** How long a dashboard card glows when focus enters its area, before the focus ring takes over. */
internal const val CARD_GLOW_MS = 1000L

/**
 * The knob-friendly way to make a car-screen element clickable: [carFocusHighlight] plus the click
 * itself, in one call, so a new clickable can't forget the highlight (and an old one can't lose it
 * in a refactor). [onClick] null means this element isn't clickable right now (e.g. a card with no
 * action) and is a no-op, matching the common null-check-then-click pattern it replaces. [card]:
 * the element is a whole dashboard card, with a card's thin ring (see [carFocusHighlight]).
 */
fun Modifier.carClickable(
    shape: Shape,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    card: Boolean = false,
    onClick: (() -> Unit)?,
): Modifier = when {
    onClick == null -> this
    onLongClick != null -> carFocusHighlight(shape, card)
        .combinedClickable(enabled = enabled, onLongClickLabel = onLongClickLabel, onLongClick = onLongClick, onClick = onClick)
    else -> carFocusHighlight(shape, card).clickable(enabled = enabled, onClick = onClick)
}

/**
 * The knob-friendly way to make a car-screen value adjustable, for what a touch changes with a
 * gesture (a divider's position, a seek bar): focusable, with [carFocusHighlight]'s highlight.
 * Select (the knob's press, D-pad centre) starts adjusting, shown by a thicker highlight; then
 * each knob detent, or each D-pad press along the control (left/right, up/down when [vertical]),
 * calls [onStep] with +1 or -1 (clockwise, right, up: +1). Select again, or a D-pad press across
 * the control, which moves the focus on, stops adjusting.
 *
 * Adjusting is a mode rather than the default because the knob's turn and the D-pad are also what
 * move the focus: a control that took them whenever it was focused would trap the focus on it.
 * Keep the touch gesture next to it (e.g. a `pointerInput` drag): this only adds the key path.
 */
fun Modifier.carAdjustable(shape: Shape, vertical: Boolean = false, onAdjustingChange: (Boolean) -> Unit = {}, onStep: (Int) -> Unit): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.primary
    val shown = focusRingShown(focused, CarFocusVisibility.keyInput, LocalCardGlowing.current)
    // Back stops adjusting (e.g. scrubbing a video seek bar) instead of leaving the screen.
    androidx.activity.compose.BackHandler(enabled = adjusting) {
        adjusting = false
        CarFocusVisibility.adjusting = false
        onAdjustingChange(false)
    }
    // While adjusting, the knob's keys are this control's: rotaryWrap lets them through.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { if (adjusting) CarFocusVisibility.adjusting = false } }
    onFocusChanged {
        focused = it.isFocused
        if (!it.isFocused && adjusting) {
            adjusting = false
            CarFocusVisibility.adjusting = false
            onAdjustingChange(false)
        }
    }
        .border(width = if (!shown) 0.dp else if (adjusting) 6.dp else 3.dp, color = if (shown) color else Color.Transparent, shape = shape)
        .onKeyEvent { event ->
            val down = event.type == KeyEventType.KeyDown
            if (!down && event.type != KeyEventType.KeyUp) return@onKeyEvent false
            val key = carAdjustKey(event.nativeKeyEvent.keyCode, event.isShiftPressed, vertical, adjusting)
            // Act on the press; the release of a key the press used goes with it.
            if (down) {
                if (adjusting != key.adjusting) onAdjustingChange(key.adjusting)
                adjusting = key.adjusting
                CarFocusVisibility.adjusting = key.adjusting
                if (key.step != 0) onStep(key.step)
            }
            key.consumed
        }
        .focusable()
}

/** What one key does to a [carAdjustable] control: whether it's adjusting after it, the step, whether the key is used up. */
internal data class CarAdjustKey(val adjusting: Boolean, val step: Int = 0, val consumed: Boolean = true)

/**
 * The key handling of [carAdjustable], as a pure function of the Android [keyCode] (the knob's
 * turn comes in as Tab, Shift+Tab turning back) and whether the control was [adjusting].
 */
internal fun carAdjustKey(keyCode: Int, shift: Boolean, vertical: Boolean, adjusting: Boolean): CarAdjustKey {
    val select = keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
    if (select) return CarAdjustKey(adjusting = !adjusting)
    // Not adjusting: every other key goes on to move the focus as usual.
    if (!adjusting) return CarAdjustKey(adjusting = false, consumed = false)
    val step = when (keyCode) {
        KeyEvent.KEYCODE_TAB -> if (shift) -1 else 1
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (vertical) null else 1
        KeyEvent.KEYCODE_DPAD_LEFT -> if (vertical) null else -1
        KeyEvent.KEYCODE_DPAD_UP -> if (vertical) 1 else null
        KeyEvent.KEYCODE_DPAD_DOWN -> if (vertical) -1 else null
        else -> 0
    }
    return when (step) {
        // A D-pad press across the control: stop adjusting and let it move the focus on.
        null -> CarAdjustKey(adjusting = false, consumed = false)
        // Any other key (Back, a media key): not ours, and the adjusting goes on.
        0 -> CarAdjustKey(adjusting = true, consumed = false)
        else -> CarAdjustKey(adjusting = true, step = step)
    }
}

/**
 * Whether the car's last input was a navigation key rather than a touch (main thread). Car touches
 * are injected straight into the window, so they never put it back in touch mode once a knob took
 * it out: on a unit with both, the highlight would otherwise stay up and follow the taps.
 */
object CarFocusVisibility {
    var keyInput by mutableStateOf(false)

    /**
     * Whether the car has a rotary knob (it sent a turn). Only then does a tilt jump between
     * [rotaryArea]s, and (with a tilt too, [cursor]) do touch-only screens get a cursor, see
     * [CursorPane]: a D-pad alone keeps moving from item to item, as before. Reset when the session ends.
     */
    var rotary by mutableStateOf(false)

    /**
     * Whether the car has sent a tilt (a D-pad direction), in this session or an earlier one (kept per
     * head unit, KnownHeadUnits.tilts, and for the Bluetooth knob, Settings.controls.bleKnobTilts). A knob that
     * only turns and presses has no other way out of an area, and can't move a cursor: its turns walk
     * the whole screen, as before, until the car tilts. Reset when the session ends.
     */
    var tilt by mutableStateOf(false)

    /** Touch-only screens get the knob's cursor ([CursorPane]): the car's knob both turns and tilts. */
    val cursor: Boolean get() = rotary && tilt

    /** A car key that is a tilt: D-pad up, down, left or right. */
    fun isTilt(keycode: Int): Boolean = keycode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT

    /**
     * Counts the knob's moves (turns and tilts, on the press). A screen that puts the focus somewhere
     * for the driver when it opens (a music app's play/pause) does so only while this is unchanged:
     * once the knob has moved, the driver has chosen where to go.
     */
    var knobMoves by mutableIntStateOf(0)

    /** A key that moves focus (a knob's turn or tilt), not one that presses. */
    fun isMoveKey(keycode: Int): Boolean = isTilt(keycode) || keycode == KeyEvent.KEYCODE_TAB

    /** A [carAdjustable] control is adjusting: the knob's turns and tilts go to it, not to [rotaryWrap]. */
    var adjusting = false

    /**
     * Whether the car's screen takes touch, from its input service at connection (false: a knob or
     * a touchpad only). Known from the start, unlike [rotary], which waits for the first turn.
     */
    var touchscreen by mutableStateOf(true)

    /** When the car screen was last touched, or a knob or key used (elapsedRealtime), for things that wake on any input. */
    var inputAt by mutableLongStateOf(0L)
}

/**
 * Something on the car screen that takes the knob's keys before the focus moves (main thread): the
 * dashboard's layout editor, which steps through its own controls. The handler returns null for a
 * key it leaves alone, which then goes to the car screen as usual. See ProjectionDisplay.
 */
internal object CarKnobCapture {
    var handler: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean?)? = null
}

/**
 * Focus-entry state of one dashboard card: whether it currently holds focus, which
 * [CarFocusVisibility.knobMoves] count entered it (-1 when unfocused or suppressed), and a
 * per-card entry counter so each fresh entry restarts the glow timer.
 */
internal data class CardFocusState(
    val focused: Boolean = false,
    val landedOn: Int = -1,
    val glowId: Int = 0,
)

/**
 * Updates a dashboard card's [CardFocusState] when its focus changes. Any focus entry on a knob
 * car (a tilt, a turn on a turn-only knob, or focus returning to the dashboard) records
 * [knobMoves] and advances [CardFocusState.glowId], unless [rotaryWrap] is wrapping within the
 * same area ([wrapping]) or the layout editor is open ([editing]). Staying focused keeps the
 * previous state so turning between items in the same card never restarts the glow.
 */
internal fun nextCardFocusState(
    current: CardFocusState,
    hasFocus: Boolean,
    knobMoves: Int,
    rotary: Boolean,
    wrapping: Boolean,
    editing: Boolean,
): CardFocusState = when {
    !hasFocus -> current.copy(focused = false, landedOn = -1)
    current.focused -> if (wrapping || editing) current.copy(landedOn = -1) else current
    !rotary || wrapping || editing -> current.copy(focused = true, landedOn = -1)
    else -> CardFocusState(focused = true, landedOn = knobMoves, glowId = current.glowId + 1)
}

/**
 * Whether a dashboard card should glow right now: only on a knob car ([rotary]), on a saved
 * layout ([savedLayout]: the automatic dashboard stays as before), while driven by
 * keys ([keyInput]), outside the layout editor ([editing]), during the initial glow window
 * ([fresh]), and before the next turn or tilt ([knobMoves] still equal to [landedOn]).
 */
internal fun cardShouldGlow(
    rotary: Boolean,
    keyInput: Boolean,
    editing: Boolean,
    fresh: Boolean,
    landedOn: Int,
    knobMoves: Int,
    savedLayout: Boolean = true,
): Boolean = rotary && savedLayout && keyInput && !editing && fresh && landedOn >= 0 && knobMoves == landedOn

/**
 * One knob area: turning the knob (Tab and Shift+Tab, see
 * CarSession) moves focus only among this area's items, looping from the last back to the first,
 * see [rotaryWrap] (on a car whose knob also tilts). Tilting the knob (the D-pad) moves to the next area that way, except in an
 * area laid out as a grid ([tiltWithin], a keyboard), where it moves from key to key and leaves at
 * the edge.
 *
 * A [floating] area lies over the others (the call strip, a banner): it isn't beside anything, so
 * a tilt reaches it, and leaves it, by the areas' centres instead of their edges. An [upFirst] area
 * (a banner, up for a few seconds) is where a tilt up goes from anywhere.
 *
 * An area that [loops] does so for a knob that can't tilt as well: it has a way out among its own items.
 */
fun Modifier.rotaryArea(tiltWithin: Boolean = false, floating: Boolean = false, upFirst: Boolean = false, loops: Boolean = false): Modifier = composed {
    // Entering through a FocusRequester lands on the area's first item (as a screen's starting
    // focus does); the node's own requestFocus doesn't, a group isn't focusable itself.
    val entry = remember { FocusRequester() }
    focusRequester(entry) then RotaryAreaElement(entry, tiltWithin, floating, upFirst, loops)
}

private data class RotaryAreaElement(val entry: FocusRequester, val tiltWithin: Boolean, val floating: Boolean, val upFirst: Boolean, val loops: Boolean) : ModifierNodeElement<RotaryAreaNode>() {
    override fun create() = RotaryAreaNode(entry, tiltWithin, floating, upFirst, loops)
    override fun update(node: RotaryAreaNode) { node.entry = entry; node.tiltWithin = tiltWithin; node.floating = floating; node.upFirst = upFirst; node.loops = loops }
}

/** A focus group whose focus state reads synchronously, unlike onFocusChanged's (dispatched later). */
internal class RotaryAreaNode(var entry: FocusRequester, var tiltWithin: Boolean, var floating: Boolean, var upFirst: Boolean, var loops: Boolean) :
    DelegatingNode(), GlobalPositionAwareModifierNode, TraversableNode {
    val target = delegate(FocusTargetModifierNode(Focusability.Never))
    val hasFocus: Boolean get() = isAttached && target.focusState.hasFocus
    var bounds: Rect = Rect.Zero
    override val traverseKey: Any get() = RotaryAreaKey
    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        bounds = if (coordinates.isAttached) coordinates.boundsInRoot() else Rect.Zero
    }
    override fun onAttach() { RotaryAreas.areas += this }
    override fun onDetach() { RotaryAreas.areas -= this }
}

private object RotaryAreaKey

/** The car screen's [rotaryArea]s (main thread; one car screen at a time). */
internal object RotaryAreas {
    val areas = mutableListOf<RotaryAreaNode>()

    /** True while [rotaryWrap] is moving or wrapping focus inside the current area (main thread). */
    var wrapping = false

    /** The areas holding others (the content around the dashboard's cards). */
    private fun parents(): Set<RotaryAreaNode> {
        val out = HashSet<RotaryAreaNode>()
        for (a in areas) if (a.isAttached) a.traverseAncestors(RotaryAreaKey) { out += it as RotaryAreaNode; true }
        return out
    }

    /** The innermost area holding focus. */
    fun focused(): RotaryAreaNode? {
        val focused = areas.filter { it.hasFocus }
        val outer = parents()
        return focused.firstOrNull { it !in outer } ?: focused.lastOrNull()
    }

    /** The innermost areas beside [from] towards [dir], nearest first, see [rankAreas]. */
    fun beside(from: RotaryAreaNode, dir: FocusDirection): List<RotaryAreaNode> {
        if (from.bounds.isEmpty) return emptyList()
        val outer = parents()
        val candidates = areas.filter { it !== from && it.isAttached && it !in outer && !it.bounds.isEmpty }
        return rankAreas(AreaBox(from.bounds, from.floating, from.upFirst), dir, candidates) { AreaBox(it.bounds, it.floating, it.upFirst) }
    }
}

/** Where a [rotaryArea] is and how it sits, for [rankAreas]. */
internal data class AreaBox(val bounds: Rect, val floating: Boolean = false, val upFirst: Boolean = false)

/**
 * The [candidates] a tilt [dir] from [from] can go to, nearest first: closest edge, then best lined
 * up. Floating areas, which overlap the others, are compared by their centres and come after the
 * areas beside [from], so a tilt only lands on one where nothing else is that way; an [AreaBox.upFirst]
 * one comes first for a tilt up.
 */
internal fun <T> rankAreas(from: AreaBox, dir: FocusDirection, candidates: List<T>, box: (T) -> AreaBox): List<T> {
    val f = from.bounds
    fun score(b: Rect, byCentre: Boolean): Float? {
        val (gap, off) = when (dir) {
            FocusDirection.Left -> (if (byCentre) f.center.x - b.center.x else f.left - b.right) to (b.center.y - f.center.y)
            FocusDirection.Right -> (if (byCentre) b.center.x - f.center.x else b.left - f.right) to (b.center.y - f.center.y)
            FocusDirection.Up -> (if (byCentre) f.center.y - b.center.y else f.top - b.bottom) to (b.center.x - f.center.x)
            else -> (if (byCentre) b.center.y - f.center.y else b.top - f.bottom) to (b.center.x - f.center.x)
        }
        // Beyond from's edge (a little overlap allowed), not merely overlapping it; by centre, that way at all.
        if (if (byCentre) gap <= 0f else gap < -EDGE_SLACK) return null
        return 13 * gap.coerceAtLeast(0f).let { it * it } + off * off
    }
    val first = if (dir == FocusDirection.Up) candidates.filter { box(it).upFirst } else emptyList()
    val (overlapping, beside) = candidates.partition { from.floating || box(it).floating }
    fun ranked(list: List<T>, byCentre: Boolean) =
        list.mapNotNull { a -> score(box(a).bounds, byCentre)?.let { a to it } }.sortedBy { it.second }.map { it.first }
    return first + (ranked(beside, false) + ranked(overlapping, true)).filter { it !in first }
}

/** How far (px) areas may overlap and still count as side by side. */
private const val EDGE_SLACK = 24f

/**
 * On the car screen's root: a knob turn moves focus as usual, and if that took it out of the area
 * it was in, puts it back at that area's other end instead. (Compose's own focus-exit veto can't
 * do this: a vetoed move counts as a failed one, and Compose then wraps around the whole screen.)
 * With no area focused yet (touch mode), the turn goes through as usual, so the first detent
 * still finds the screen's starting point. A tilt goes to the next area, see [tiltToArea].
 *
 * Only once the car has sent both a turn and a tilt ([turnsStayInArea]): a knob that can't tilt
 * would otherwise never leave its first area (the rail, a ringing call's Answer, a keyboard).
 * Or in an area with its own way out ([rotaryArea]'s loops), for any knob.
 */
fun Modifier.rotaryWrap(): Modifier = composed {
    val focus = LocalFocusManager.current
    onPreviewKeyEvent { e ->
        if (CarFocusVisibility.adjusting) return@onPreviewKeyEvent false
        val tilt = when (e.key) {
            Key.DirectionLeft -> FocusDirection.Left
            Key.DirectionRight -> FocusDirection.Right
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            else -> null
        }
        if (tilt != null) return@onPreviewKeyEvent tiltToArea(e.type, tilt)
        if (e.key != Key.Tab) return@onPreviewKeyEvent false
        val area = RotaryAreas.focused() ?: return@onPreviewKeyEvent false
        if (!turnsStayInArea(CarFocusVisibility.rotary, CarFocusVisibility.tilt, area.loops)) return@onPreviewKeyEvent false
        if (e.type == KeyEventType.KeyDown) {
            val dir = if (e.isShiftPressed) FocusDirection.Previous else FocusDirection.Next
            RotaryAreas.wrapping = true
            try {
                val moved = focus.moveFocus(dir)
                // Left the area (or found nothing): enter it again from the far end, the first item
                // going forward, the last going back.
                if (!moved || !area.hasFocus) {
                    val back = if (dir == FocusDirection.Next) {
                        runCatching { area.entry.requestFocus() }.getOrDefault(false) && area.hasFocus
                    } else {
                        // The last item: enter at the first, walk forward until the next step would
                        // leave, then step back (bounded, a long list doesn't hang the car screen).
                        var ok = runCatching { area.entry.requestFocus() }.getOrDefault(false) && area.hasFocus
                        if (ok) {
                            for (i in 0 until MAX_WRAP_STEPS) {
                                if (!focus.moveFocus(FocusDirection.Next)) break
                                if (!area.hasFocus) { focus.moveFocus(FocusDirection.Previous); break }
                            }
                            ok = area.hasFocus
                        }
                        ok
                    }
                    Log.d("AareFocus", "knob ${if (dir == FocusDirection.Next) "next" else "previous"}: left the area (moved=$moved), wrapped=$back")
                }
            } finally {
                RotaryAreas.wrapping = false
            }
        }
        true
    }
}

/**
 * Whether a knob turn stays inside its area ([rotaryWrap]): only on a car with a knob that has
 * also tilted, or in an area that [loops] for any knob. Elsewhere a turn-and-press knob, or a D-pad
 * alone, walks the whole screen as on main.
 */
internal fun turnsStayInArea(rotary: Boolean, tilt: Boolean, loops: Boolean = false): Boolean = rotary && (tilt || loops)

/** How many items a backward wrap walks at most: past that, a long list stops short of its end. */
private const val MAX_WRAP_STEPS = 200

/**
 * A knob tilt (D-pad) on a car with a knob: focus jumps to the next area that way, whatever item
 * it was on; the turn then moves within it. With no area that way, the tilt
 * moves focus as usual (a list or a hosted app inside the area). Cars without a knob, whose D-pad
 * is the only way to move between items, keep the usual D-pad behaviour.
 */
private fun tiltToArea(type: KeyEventType, dir: FocusDirection): Boolean {
    if (!CarFocusVisibility.rotary) return false
    val from = RotaryAreas.focused() ?: return false
    // A keyboard: the tilt moves to the next key, and past its edge to whatever is that way.
    if (from.tiltWithin) return false
    val areas = RotaryAreas.beside(from, dir)
    if (areas.isEmpty()) return false
    if (type != KeyEventType.KeyDown) return true
    // The nearest area with something to focus (a card with no buttons can't take it).
    val to = areas.firstOrNull { runCatching { it.entry.requestFocus() }.getOrDefault(false) && it.hasFocus }
    Log.d("AareFocus", "knob tilt $dir: ${if (to != null) "moved to the next area" else "no focusable area that way"}")
    // Nothing to land on: let the tilt move focus as usual.
    return to != null
}
