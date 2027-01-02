package net.prototux.aare.ui.car

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LocalCarDimens

/** What the layout editor is in the middle of, besides showing the cards. */
internal sealed interface EditMode {
    data object None : EditMode
    /** Swap: [source] picked, the next card pressed takes its place. */
    data class Swap(val source: String) : EditMode
    /**
     * Picking a card type for [leafId]: to change it, or to add a new card beside it; with [edge],
     * for a new column (HORIZONTAL) or row (VERTICAL) of the whole dashboard, [leafId] unused.
     */
    data class Pick(val leafId: String, val add: Boolean, val edge: SplitAxis? = null) : EditMode
    /** A divider taken with the knob (or D-pad): turns move it by [deltaDp], a press lets go. */
    data class Grab(val divider: DividerId, val deltaDp: Float) : EditMode
    /** The Card dialog for [leafId]: its actions and options. */
    data class Card(val leafId: String) : EditMode
    /** The Layouts dialog: Automatic and the saved layouts, then Star, New, Delete. */
    data object Layouts : EditMode
    /** The Layout settings dialog: density, corners, the app rail, a new column or row. */
    data object Settings : EditMode
}

/** A dialog is open over the editor (the knob stays in it). */
internal val EditMode.isDialog: Boolean
    get() = this is EditMode.Pick || this is EditMode.Card || this is EditMode.Layouts || this is EditMode.Settings

/** Mockups only: the mode the editor opens in, to render its dialogs. */
@VisibleForTesting
internal var editorStartMode: EditMode = EditMode.None

/** How far one knob detent moves a divider. */
private const val KNOB_STEP_DP = 16f

/** Knob order of the editor's controls: the cards, then the dividers, then the bar; an open dialog apart. */
private const val ORDER_DIVIDERS = 10_000
internal const val ORDER_BAR = 20_000
internal const val ORDER_DIALOG = 30_000

/**
 * The editor control the knob goes to next, from [current] among [order] (sorted, the controls
 * shown now). A turn, or a tilt left or right, steps through them in order, wrapping. Outside a
 * dialog ([picking] false), a tilt down jumps to the bar under the cards (it's the next control
 * anyway when there are no others) and a tilt up from the bar goes back to [barReturn], the control
 * it came from, or else steps back as before. Null: nothing to move to.
 */
internal fun editorKnobTarget(order: List<Int>, current: Int?, forward: Boolean, tilt: Int, picking: Boolean, barReturn: Int?): Int? {
    if (order.isEmpty()) return null
    if (!picking && tilt != 0) {
        val inBar = current != null && current >= ORDER_BAR
        if (tilt > 0 && !inBar) return order.firstOrNull { it >= ORDER_BAR } ?: step(order, current, forward)
        if (tilt > 0) return current
        if (inBar && barReturn != null && barReturn in order) return barReturn
    }
    return step(order, current, forward)
}

private fun step(order: List<Int>, current: Int?, forward: Boolean): Int {
    val i = order.indexOf(current)
    return when {
        i < 0 -> if (forward) order.first() else order.last()
        forward -> order[(i + 1) % order.size]
        else -> order[(i - 1 + order.size) % order.size]
    }
}

/**
 * The dashboard's layout editor. The dashboard draws its cards as always (the map keeps its surface:
 * opening or closing the editor doesn't rebuild it) and the editor lays its controls over them: a
 * veil on each card with its name and buttons ([EditorVeil]), and the dividers' handles, the card
 * picker and the layout bar ([EditorOverlay]). Every change is saved at once, so the phone's editor
 * and the car always agree; Undo steps back, and "Automatic" returns to the layout AARE picks.
 *
 * A card shows only its name (and a chip for what it overrides); pressing it opens its Card dialog
 * (Change, Swap, Add beside, Remove, Hide when empty, its corners). The bar has four buttons: the
 * layout's name (the Layouts dialog), Layout (its settings), Undo and Done. So the knob visits one
 * stop per card and divider, then the bar, and stays inside a dialog while one is open.
 *
 * Touch: drag a divider's handle; long-press a card and drop it on another to swap them. Knob:
 * turning goes through the editor's controls in a fixed order (the cards' own buttons are left out,
 * so a press can't play music or open an app); press a handle to take it, turn to move it, press
 * again to let go. Back first closes what's open (a dialog, a swap, a taken divider).
 */
@Stable
internal class DashEditor(
    private val state: CarUiState,
    private val actions: CarActions,
    private val context: Context,
    val key: HeadUnitKey,
    val widthDp: Float,
    val heightDp: Float,
    val gutterDp: Float,
    private val hasContent: (String) -> Boolean,
) {
    var mode by mutableStateOf(editorStartMode)
    /** Where the knob goes back to when a dialog closes: the card or bar button that opened it. */
    var returnFocus: Int? = null
    var tooSmall by mutableStateOf(false)
    /** Undo steps: this car's layouts before each change (another car's, edited on the phone meanwhile, stay). */
    private val undo = mutableStateListOf<HeadUnitLayouts>()
    val canUndo: Boolean get() = undo.isNotEmpty()

    /** A card being dragged by touch, and how far (dp). */
    var dragging by mutableStateOf<String?>(null)
    var dragX by mutableStateOf(0f)
    var dragY by mutableStateOf(0f)

    /** The controls the knob goes through, by order; the one focused now, if any. */
    val focusItems = mutableStateMapOf<Int, FocusRequester>()
    var focusedItem: Int? = null
    /** The control a tilt down into the bar came from, for a tilt up to go back to. */
    private var barReturn: Int? = null
    /** Focus is somewhere in the dashboard (an editor control, or a card's own control reached by a tilt). */
    var dashFocused = false

    val entry: HeadUnitLayouts get() = state.dashLayouts.forHeadUnit(key)
    val active: NamedDashLayout? get() = entry.activeLayout
    /** The tree being edited. Automatic: what the dashboard shows now, so editing starts from what's on the screen. */
    val tree: DashNode get() = active?.root ?: state.themeLayoutInUse()?.root ?: defaultDashLayout(widthDp, heightDp, gutterDp, state.dashboardCards.map { it.id }, hasContent, mapBig = state.dashboardMapBig)

    private fun save(next: DashLayoutStore) {
        val current = state.dashLayouts
        if (next == current) return
        undo.add(current.forHeadUnit(key))
        if (undo.size > 30) undo.removeAt(0)
        actions.saveDashLayouts(next.toJson())
    }

    fun undo() {
        reset()
        val previous = undo.removeLastOrNull() ?: return
        val store = state.dashLayouts
        actions.saveDashLayouts(store.copy(entries = store.entries + (key to previous)).toJson())
    }

    fun reset() { mode = EditMode.None; tooSmall = false }

    private fun newLayout(root: DashNode) = NamedDashLayout(
        nextLayoutId(entry.layouts.map { it.id }),
        nextLayoutName(entry.layouts.map { it.name }) { context.getString(R.string.dash_layout_name, it) },
        root,
    )

    /** Opens a dialog from the control at [from] (where the knob comes back to). */
    fun open(dialog: EditMode, from: Int) {
        tooSmall = false
        if (!mode.isDialog) returnFocus = from
        mode = dialog
    }

    /**
     * A change to the tree. On the automatic layout, it becomes a new layout of the user's own.
     * [stay]: the open dialog stays open (a card's option changed in its Card dialog).
     */
    fun commit(next: DashNode, stay: Boolean = false) {
        val current = tree
        if (!stay) mode = EditMode.None
        if (next == current) return
        if (!fits(next, widthDp, heightDp, gutterDp, DEFAULT_MIN_SIZES)) { tooSmall = true; return }
        tooSmall = false
        save(state.dashLayouts.saveLayout(key, active?.copy(root = next) ?: newLayout(next), activate = true))
    }

    /** Shows the saved layout [id] (null: Automatic) and closes the Layouts dialog. */
    fun selectLayout(id: String?) {
        reset()
        save(state.dashLayouts.selectLayout(key, id))
    }

    fun newLayoutFromCurrent() { reset(); save(state.dashLayouts.saveLayout(key, newLayout(tree), activate = true)) }

    /** Adds a ready-made layout and shows it. Not starred: a star would take the user's unstarred layouts out of the switch. */
    fun addStarter(layout: NamedDashLayout) { reset(); save(state.dashLayouts.saveLayout(key, layout, activate = true)) }

    /** Stars the layout shown (or takes the star off): Home's layout picker offers the starred ones. */
    fun toggleFavorite() { active?.let { save(state.dashLayouts.setFavorite(key, it.id, !it.favorite)) } }

    /**
     * The shown layout's screen density [by] steps of [DASH_DENSITY_STEP] from where it is (Auto:
     * the car's own); the car screen follows at once (CarRuntime.applyDensity), so this is its preview.
     */
    fun stepDensity(by: Int) {
        val a = active ?: return
        val from = a.densityDpi ?: state.carDensityDpi.takeIf { it > 0 } ?: 160
        val next = (Math.round((from + by * DASH_DENSITY_STEP) / DASH_DENSITY_STEP.toFloat()) * DASH_DENSITY_STEP).coerceIn(DASH_DENSITY_MIN, DASH_DENSITY_MAX)
        save(state.dashLayouts.setLayoutDensity(key, a.id, next))
    }

    /** The shown layout back to Auto density: what the car reports. */
    fun autoDensity() { active?.let { save(state.dashLayouts.setLayoutDensity(key, it.id, null)) } }

    /** The shown layout's corners, a step of [LAYOUT_CORNER_STEPS] up ([up]) or down, wrapping round the theme's. */
    fun stepLayoutCorner(up: Boolean) {
        val a = active ?: return
        save(state.dashLayouts.setLayoutCorner(key, a.id, stepCorner(LAYOUT_CORNER_STEPS, a.cornerDp, up)))
    }

    /** The shown layout back to the theme's corners. */
    fun themeCorners() { active?.let { save(state.dashLayouts.setLayoutCorner(key, it.id, null)) } }

    fun toggleHideRail() { active?.let { save(state.dashLayouts.setLayoutHideRail(key, it.id, !it.hideRail)) } }

    /** [leafId]'s own corners, a step of [CARD_CORNER_STEPS] up or down (null: its layout's); null [up]: back to the layout's. */
    fun stepCardCorner(leafId: String, up: Boolean?) {
        val leaf = tree.findLeaf(leafId) ?: return
        commit(setLeafCorner(tree, leafId, up?.let { stepCorner(CARD_CORNER_STEPS, leaf.cornerDp, it) }), stay = true)
    }

    fun toggleHideWhenEmpty(leafId: String) {
        val leaf = tree.findLeaf(leafId) ?: return
        commit(setHideWhenEmpty(tree, leafId, !leaf.hideWhenEmpty), stay = true)
    }

    fun deleteActive() { reset(); active?.let { save(state.dashLayouts.deleteLayout(key, it.id)) } }

    fun close() { reset(); state.editingLayout = false }

    /** Drops what refers to a card or divider that's gone (the phone changed the layout meanwhile). */
    fun forgetStale(geometry: DashGeometry) {
        val ids = geometry.leaves.map { it.leaf.id }.toSet()
        val stale = when (val m = mode) {
            is EditMode.Swap -> m.source !in ids
            is EditMode.Pick -> m.edge == null && m.leafId !in ids
            is EditMode.Grab -> geometry.divider(m.divider) == null
            is EditMode.Card -> m.leafId !in ids
            EditMode.None, EditMode.Layouts, EditMode.Settings -> false
        }
        if (stale) mode = EditMode.None
    }

    /** The knob and the D-pad while editing; null leaves the key to the screen. */
    fun onKey(e: KeyEvent, geometry: DashGeometry): Boolean? {
        (mode as? EditMode.Grab)?.let { grab -> return onGrabbedKey(e, grab, geometry) }
        val picking = mode.isDialog
        val press = e.key == Key.Enter || e.key == Key.NumPadEnter || e.key == Key.DirectionCenter
        val forward = when (e.key) {
            Key.Tab -> !e.isShiftPressed
            Key.DirectionRight, Key.DirectionDown -> true
            Key.DirectionLeft, Key.DirectionUp -> false
            // A press on a card's own control (reached by a tilt from the rail) would open an app:
            // it goes to the editor's first control instead.
            else -> if (press && focusedItem == null && dashFocused) true else return null
        }
        // Focus elsewhere (the rail): turns and tilts work as usual there, unless the picker is open.
        if (focusedItem == null && !dashFocused && !picking) return null
        if (e.type == KeyEventType.KeyDown) {
            val order = focusItems.keys.filter { (it >= ORDER_DIALOG) == picking }.sorted()
            val tilt = when (e.key) { Key.DirectionDown -> 1; Key.DirectionUp -> -1; else -> 0 }
            val from = focusedItem
            val next = editorKnobTarget(order, from, forward, tilt, picking, barReturn)
            // Into the bar by a tilt down: a tilt up comes back here.
            if (tilt > 0 && next != null && next >= ORDER_BAR && (from == null || from < ORDER_BAR)) barReturn = from
            if (next != null && next != from) runCatching { focusItems[next]?.requestFocus() }
        }
        return true
    }

    private fun onGrabbedKey(e: KeyEvent, grab: EditMode.Grab, geometry: DashGeometry): Boolean? {
        val step = when (e.key) {
            Key.Tab -> if (e.isShiftPressed) -KNOB_STEP_DP else KNOB_STEP_DP
            Key.DirectionLeft, Key.DirectionUp -> -KNOB_STEP_DP
            Key.DirectionRight, Key.DirectionDown -> KNOB_STEP_DP
            Key.Enter, Key.NumPadEnter, Key.DirectionCenter -> {
                if (e.type == KeyEventType.KeyUp) moveDivider(grab.divider, grab.deltaDp, snap = false)
                return true
            }
            else -> return null
        }
        if (e.type == KeyEventType.KeyDown && geometry.divider(grab.divider) != null) {
            val bounds = dividerBounds(tree, grab.divider, widthDp, heightDp, gutterDp, DEFAULT_MIN_SIZES)
            val d = grab.deltaDp + step
            mode = grab.copy(deltaDp = bounds?.clampDelta(d) ?: d)
        }
        return true
    }

    fun moveDivider(divider: DividerId, deltaDp: Float, snap: Boolean) =
        commit(moveDivider(tree, divider, deltaDp, widthDp, heightDp, gutterDp, DEFAULT_MIN_SIZES, snap = snap))

    fun bounds(divider: DividerId): DividerBounds? = dividerBounds(tree, divider, widthDp, heightDp, gutterDp, DEFAULT_MIN_SIZES)
}

@Composable
internal fun rememberDashEditor(
    state: CarUiState,
    actions: CarActions,
    key: HeadUnitKey,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float,
    hasContent: (String) -> Boolean,
): DashEditor {
    val context = LocalContext.current
    val editor = remember(key, widthDp, heightDp, gutterDp) { DashEditor(state, actions, context, key, widthDp, heightDp, gutterDp, hasContent) }
    DisposableEffect(editor) {
        val back: () -> Boolean = { if (editor.mode != EditMode.None) { editor.reset(); true } else false }
        state.layoutEditorBack = back
        onDispose {
            if (state.layoutEditorBack === back) state.layoutEditorBack = null
        }
    }
    // Leaving the dashboard (an app opened from the rail) ends editing: Home won't land back in it.
    DisposableEffect(Unit) { onDispose { state.editingLayout = false } }
    return editor
}

/** Registers a control in the editor's knob order. */
private fun Modifier.editorItem(editor: DashEditor, order: Int): Modifier = composed {
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    DisposableEffect(editor, order) {
        editor.focusItems[order] = requester
        // Renumbered while focused (a card before it removed): the knob goes on from the new place.
        if (focused) editor.focusedItem = order
        onDispose { if (editor.focusItems[order] === requester) editor.focusItems.remove(order) }
    }
    focusRequester(requester).onFocusChanged {
        focused = it.isFocused
        if (it.isFocused) editor.focusedItem = order else if (editor.focusedItem == order) editor.focusedItem = null
    }
}

/** A card's place on the dashboard: moved by a touch drag while editing. */
internal fun Modifier.editorDrag(editor: DashEditor?, leafId: String): Modifier =
    if (editor == null) this else composed {
        val density = LocalDensity.current.density
        val dragged = editor.dragging == leafId
        zIndex(if (dragged) 1f else 0f).graphicsLayer {
            if (dragged) {
                translationX = editor.dragX * density
                translationY = editor.dragY * density
                scaleX = 0.96f; scaleY = 0.96f; alpha = 0.9f
            }
        }
    }

/** Over one card while editing: a veil with its name and buttons; a long-press drags it onto another card to swap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.EditorVeil(editor: DashEditor, leaf: DashNode.Leaf, index: Int, rect: DashRect, geometry: DashGeometry) {
    val density = LocalDensity.current.density
    // The card's own shape, so the veil and its outline follow round corners.
    val corner = resolveCardCorner(leaf.cornerDp, editor.active?.cornerDp)
    val shape = cardShape(corner, LocalCarDimens.current.cardRadius)
    // The name and buttons kept clear of round corners, as the card's own content is.
    val inset = cardInset(corner, rect.width, rect.height)
    val mode = editor.mode
    val swapping = mode as? EditMode.Swap
    val isSource = swapping?.source == leaf.id
    val currentRect by rememberUpdatedState(rect)
    val currentGeometry by rememberUpdatedState(geometry)
    var fingerX by remember { mutableStateOf(0f) }
    var fingerY by remember { mutableStateOf(0f) }
    val order = index * 10
    fun onPress() {
        when (val m = editor.mode) {
            is EditMode.Swap -> if (m.source == leaf.id) editor.mode = EditMode.None else editor.commit(swapLeaves(editor.tree, m.source, leaf.id))
            else -> editor.open(EditMode.Card(leaf.id), from = order)
        }
    }
    Box(
        Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = if (isSource) 0.35f else 0.68f), shape)
            .let { if (isSource) it.border(3.dp, MaterialTheme.colorScheme.primary, shape) else it }
            // The whole card is one knob stop: a press opens its Card dialog (or, while swapping, swaps).
            .editorItem(editor, order)
            .carClickable(shape, onClick = ::onPress)
            // Touches stop here (siblings don't share them): the card under the veil isn't used while editing.
            .pointerInput(leaf.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { at ->
                        fingerX = at.x / density; fingerY = at.y / density
                        editor.dragX = 0f; editor.dragY = 0f; editor.dragging = leaf.id
                    },
                    onDragEnd = {
                        // Dropped where the finger is, not where the card's middle is: a big card onto a small one.
                        val x = currentRect.left + fingerX + editor.dragX
                        val y = currentRect.top + fingerY + editor.dragY
                        editor.dragging = null; editor.dragX = 0f; editor.dragY = 0f
                        val target = currentGeometry.leaves.firstOrNull { (l, r) -> l.id != leaf.id && x in r.left..r.right && y in r.top..r.bottom }
                        if (target != null) editor.commit(swapLeaves(editor.tree, leaf.id, target.leaf.id))
                    },
                    onDragCancel = { editor.dragging = null; editor.dragX = 0f; editor.dragY = 0f },
                ) { change, amount ->
                    change.consume()
                    editor.dragX += amount.x / density
                    editor.dragY += amount.y / density
                }
            },
        // At the top: the layout bar floats over the bottom edge.
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.padding(start = inset, top = maxOf(20.dp, inset), end = inset, bottom = inset), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // A shared slot: all its cards. They are chosen on the phone; here the slot moves, resizes and swaps whole.
            Text(leaf.cards.map { cardName(it) }.joinToString(" · "), style = MaterialTheme.typography.titleMedium, color = Color.White,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 8.dp))
            if (leaf.hideWhenEmpty) {
                Row(
                    Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.VisibilityOff, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(if (leaf.shrinksWhenEmpty) R.string.dash_layout_shrinks_empty else R.string.dash_layout_hides_empty),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            leaf.cornerDp?.let { corner ->
                Row(
                    Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.RoundedCorner, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    Text(cornerLabel(corner, R.string.dash_layout_corners_theme), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
                }
            }
            if (swapping != null) {
                Text(stringResource(if (isSource) R.string.dash_layout_swap_cancel else R.string.dash_layout_swap_here),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
            }
        }
    }
}

/**
 * Over the whole dashboard while editing: the dividers' handles, the card picker and the layout bar.
 * [inset]: where the cards start, in dp from the dashboard's top left (the layout's margin, see dashSpacing).
 * [padding]: the dashboard's default space around the cards, which the layout bar keeps clear of.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BoxScope.EditorOverlay(editor: DashEditor, geometry: DashGeometry, inset: Float = 0f, padding: Float = 0f) {
    LaunchedEffect(geometry) { editor.forgetStale(geometry) }
    // The knob goes through the editor's controls only (see DashEditor.onKey).
    DisposableEffect(editor, geometry) {
        val handler: (KeyEvent) -> Boolean? = { e -> editor.onKey(e, geometry) }
        CarKnobCapture.handler = handler
        onDispose { if (CarKnobCapture.handler === handler) CarKnobCapture.handler = null }
    }
    // A dialog opened: the knob goes to its first control, and stays on the control it's on while a
    // press there changes the layout (a corner or density step). Closed: back to what opened it. A
    // press that removed the focused control (a removed card): the first control. In touch mode the
    // request just fails.
    val dialog = editor.mode.takeIf { it.isDialog }
    LaunchedEffect(dialog, geometry) {
        delay(100)
        val keys = editor.focusItems.keys
        val target = when {
            dialog != null && editor.focusedItem.let { it != null && it >= ORDER_DIALOG && it in keys } -> null
            dialog != null -> keys.filter { it >= ORDER_DIALOG }.minOrNull()
            editor.returnFocus != null -> editor.returnFocus.also { editor.returnFocus = null }?.takeIf { it in keys }
                ?: keys.filter { it < ORDER_DIALOG }.minOrNull()
            editor.focusedItem == null || editor.focusedItem !in keys -> keys.filter { it < ORDER_DIALOG }.minOrNull()
            else -> null
        }
        target?.let { runCatching { editor.focusItems[it]?.requestFocus() } }
    }

    geometry.dividers.forEachIndexed { i, divider ->
        key(divider.id) {
            DividerHandle(editor, divider, ORDER_DIVIDERS + i, inset)
        }
    }

    if (dialog != null) {
        // A veil over everything: a tap beside the dialog closes it.
        Box(Modifier.matchParentSize().zIndex(3f).background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { editor.mode = EditMode.None } })
        val at = Modifier.align(Alignment.Center).zIndex(4f)
        when (dialog) {
            is EditMode.Pick -> CardPicker(
                editor = editor,
                onPick = { cardId ->
                    val tree = editor.tree
                    editor.commit(
                        if (dialog.edge != null) addEdgeCard(tree, cardId, dialog.edge)
                        else if (dialog.add) addCard(tree, dialog.leafId, cardId, widthDp = editor.widthDp, heightDp = editor.heightDp, gutterDp = editor.gutterDp)
                        else changeCard(tree, dialog.leafId, cardId),
                    )
                },
                onCancel = { editor.mode = EditMode.None },
                modifier = at,
            )
            is EditMode.Card -> editor.tree.findLeaf(dialog.leafId)?.let { CardDialog(editor, it, at) }
            EditMode.Layouts -> LayoutsDialog(editor, at)
            EditMode.Settings -> LayoutSettingsDialog(editor, at)
            else -> Unit
        }
    }

    // The bar, floating over the cards' bottom edge: which layout, its settings, Undo, Done.
    Column(Modifier.align(Alignment.BottomCenter).padding(bottom = (8f + padding).dp).zIndex(2f), horizontalAlignment = Alignment.CenterHorizontally) {
        val active = editor.active
        val hint = when {
            editor.tooSmall -> stringResource(R.string.dash_layout_too_small)
            editor.mode is EditMode.Grab -> stringResource(R.string.dash_layout_divider_grabbed)
            editor.mode is EditMode.Swap -> stringResource(R.string.dash_layout_swap_hint)
            active == null -> stringResource(R.string.dash_layout_automatic_hint)
            else -> null
        }
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = Color.White,
                modifier = Modifier.padding(bottom = 6.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
        // Wraps onto a second line on a narrow screen, so Done always stays on it.
        FlowRow(
            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(40.dp)).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolbarButton(active?.name ?: stringResource(R.string.dash_layout_automatic), null, Modifier.editorItem(editor, ORDER_BAR),
                trailing = Icons.Rounded.ArrowDropDown) { editor.open(EditMode.Layouts, from = ORDER_BAR) }
            ToolbarButton(stringResource(R.string.dash_layout_layout), Icons.Rounded.Tune, Modifier.editorItem(editor, ORDER_BAR + 1)) {
                editor.open(EditMode.Settings, from = ORDER_BAR + 1)
            }
            if (editor.canUndo) ToolbarButton(stringResource(R.string.dash_layout_undo), Icons.AutoMirrored.Rounded.Undo, Modifier.editorItem(editor, ORDER_BAR + 2), onClick = editor::undo)
            ToolbarButton(stringResource(R.string.dash_layout_done), Icons.Rounded.Check, Modifier.editorItem(editor, ORDER_BAR + 3), onClick = editor::close)
        }
    }
}

/** A dialog over the editor, in the card picker's style: a title, then its rows. */
@Composable
private fun EditorDialog(title: String, modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .widthIn(max = 760.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp))
            .pointerInput(Unit) { detectTapGestures { } }
            // A short screen or many layouts: it scrolls (the knob brings its control into view).
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        content()
    }
}

/** A row in a dialog: a [label] in front, then its buttons, wrapping onto more lines on a narrow screen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DialogRow(label: String?, content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (label != null) Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.align(Alignment.CenterVertically).widthIn(min = 140.dp), maxLines = 1)
        content()
    }
}

/** − value + : the value pressed sets it back ([onReset]). */
@Composable
private fun Stepper(editor: DashEditor, order: Int, value: String, onStep: (up: Boolean) -> Unit, onReset: () -> Unit) {
    ToolbarButton("", Icons.Rounded.Remove, Modifier.editorItem(editor, order)) { onStep(false) }
    ToolbarButton(value, null, Modifier.editorItem(editor, order + 1).widthIn(min = 132.dp), onClick = onReset)
    ToolbarButton("", Icons.Rounded.Add, Modifier.editorItem(editor, order + 2)) { onStep(true) }
}

/** On/Off as a button: its [label] and the state, filled when on. */
@Composable
private fun ToggleButton(editor: DashEditor, order: Int, label: String, on: Boolean, onClick: () -> Unit) {
    ToolbarButton(stringResource(if (on) R.string.dash_layout_toggle_on else R.string.dash_layout_toggle_off, label), null,
        Modifier.editorItem(editor, order), selected = on, onClick = onClick)
}

/** A card's actions and options, opened by pressing the card. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardDialog(editor: DashEditor, leaf: DashNode.Leaf, modifier: Modifier) {
    val o = ORDER_DIALOG
    EditorDialog(leaf.cards.map { cardName(it) }.joinToString(" · "), modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolbarButton(stringResource(R.string.dash_layout_change), Icons.Rounded.Edit, Modifier.editorItem(editor, o)) {
                editor.mode = EditMode.Pick(leaf.id, add = false)
            }
            ToolbarButton(stringResource(R.string.dash_layout_swap), Icons.Rounded.SwapHoriz, Modifier.editorItem(editor, o + 1)) {
                editor.mode = EditMode.Swap(leaf.id)
            }
            ToolbarButton(stringResource(R.string.dash_layout_add_beside), Icons.Rounded.Add, Modifier.editorItem(editor, o + 2)) {
                editor.mode = EditMode.Pick(leaf.id, add = true)
            }
            if (canRemoveLeaf(editor.tree, leaf.id)) ToolbarButton(stringResource(R.string.dash_layout_remove), Icons.Rounded.Remove, Modifier.editorItem(editor, o + 3)) {
                editor.commit(removeLeaf(editor.tree, leaf.id))
            }
        }
        DialogRow(null) {
            ToggleButton(editor, o + 10, stringResource(if (leaf.shrinksWhenEmpty) R.string.dash_layout_shrink_empty else R.string.dash_layout_hide_empty),
                leaf.hideWhenEmpty) { editor.toggleHideWhenEmpty(leaf.id) }
        }
        DialogRow(stringResource(R.string.dash_layout_card_corners)) {
            Stepper(editor, o + 20, cornerLabel(leaf.cornerDp, R.string.dash_layout_corners_layout),
                onStep = { editor.stepCardCorner(leaf.id, it) }, onReset = { editor.stepCardCorner(leaf.id, null) })
            ToolbarButton(stringResource(R.string.common_close), Icons.Rounded.Close, Modifier.editorItem(editor, o + 99)) { editor.mode = EditMode.None }
        }
    }
}

/** Automatic and this car's saved layouts (press one to show it), then Star, New, the ready-made ones not added yet, Delete. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayoutsDialog(editor: DashEditor, modifier: Modifier) {
    val o = ORDER_DIALOG
    val active = editor.active
    EditorDialog(stringResource(R.string.dash_layout_layouts), modifier) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ToolbarButton(stringResource(R.string.dash_layout_automatic), if (active == null) Icons.Rounded.Check else null,
                Modifier.editorItem(editor, o), selected = active == null) { editor.selectLayout(null) }
            editor.entry.layouts.forEachIndexed { i, l ->
                ToolbarButton(l.name, if (l.id == active?.id) Icons.Rounded.Check else if (l.favorite) Icons.Rounded.Star else null,
                    Modifier.editorItem(editor, o + 1 + i), selected = l.id == active?.id) { editor.selectLayout(l.id) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (active != null) ToolbarButton(stringResource(if (active.favorite) R.string.dash_layout_unfavorite else R.string.dash_layout_favorite),
                if (active.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, Modifier.editorItem(editor, o + 900), onClick = editor::toggleFavorite)
            ToolbarButton(stringResource(R.string.dash_layout_new), Icons.Rounded.Add, Modifier.editorItem(editor, o + 901), onClick = editor::newLayoutFromCurrent)
            offeredStarters(starterDashLayouts(stringResource(R.string.dash_layout_starter_commute), stringResource(R.string.dash_layout_starter_music)),
                editor.entry.layouts, editor.widthDp, editor.heightDp).forEachIndexed { i, l ->
                ToolbarButton(l.name, Icons.Rounded.Add, Modifier.editorItem(editor, o + 902 + i)) { editor.addStarter(l) }
            }
            if (active != null) ToolbarButton(stringResource(R.string.dash_layout_delete), Icons.Rounded.Delete, Modifier.editorItem(editor, o + 910), onClick = editor::deleteActive)
            ToolbarButton(stringResource(R.string.common_close), Icons.Rounded.Close, Modifier.editorItem(editor, o + 999)) { editor.mode = EditMode.None }
        }
    }
}

/** The shown layout's settings: density, corners, the app rail; a new column or row. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayoutSettingsDialog(editor: DashEditor, modifier: Modifier) {
    val o = ORDER_DIALOG
    val active = editor.active
    EditorDialog(active?.name ?: stringResource(R.string.dash_layout_automatic), modifier) {
        // Automatic has none of its own: any change makes it a saved layout (Add column and Add row do).
        if (active != null) {
            DialogRow(stringResource(R.string.dash_layout_density_title)) {
                Stepper(editor, o, active.densityDpi?.let { stringResource(R.string.dash_layout_density_value, it) } ?: stringResource(R.string.dash_layout_density_auto),
                    onStep = { editor.stepDensity(if (it) 1 else -1) }, onReset = editor::autoDensity)
            }
            DialogRow(stringResource(R.string.dash_layout_corners_title)) {
                Stepper(editor, o + 10, cornerLabel(active.cornerDp, R.string.dash_layout_corners_theme),
                    onStep = editor::stepLayoutCorner, onReset = editor::themeCorners)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (active != null) ToggleButton(editor, o + 20, stringResource(R.string.dash_layout_hide_rail_title), active.hideRail, editor::toggleHideRail)
            // A whole column or row, then its card: easier than splitting one card after another.
            ToolbarButton(stringResource(R.string.dash_layout_add_column), Icons.Rounded.ViewColumn, Modifier.editorItem(editor, o + 21)) {
                editor.mode = EditMode.Pick("", add = true, edge = SplitAxis.HORIZONTAL)
            }
            ToolbarButton(stringResource(R.string.dash_layout_add_row), Icons.Rounded.TableRows, Modifier.editorItem(editor, o + 22)) {
                editor.mode = EditMode.Pick("", add = true, edge = SplitAxis.VERTICAL)
            }
            ToolbarButton(stringResource(R.string.common_close), Icons.Rounded.Close, Modifier.editorItem(editor, o + 99)) { editor.mode = EditMode.None }
        }
    }
}

/**
 * The handle on a divider. Touch: drag it, it follows within the allowed range and the layout
 * changes on release (the map is resized once, not on every frame). Knob or D-pad: press to take
 * it, turn (or tilt) to move it, press again to let go; Back lets go without moving it.
 */
@Composable
private fun DividerHandle(editor: DashEditor, divider: DividerLayout, order: Int, inset: Float) {
    val density = LocalDensity.current.density
    val vertical = divider.orientation == DividerOrientation.VERTICAL
    // While dragging: where the finger is (unclamped) and where the line is shown (clamped).
    var touchRaw by remember { mutableStateOf<Float?>(null) }
    var touchDelta by remember { mutableStateOf<Float?>(null) }
    val grabbed = (editor.mode as? EditMode.Grab)?.takeIf { it.divider == divider.id }?.deltaDp
    val delta = touchDelta ?: grabbed ?: 0f
    val active = touchDelta != null || grabbed != null
    val r = divider.rect.let { DashRect(it.left + inset, it.top + inset, it.width, it.height) }
    // A pill across the gutter, centred on the divider, big enough to hit with a finger.
    val long = 96f
    val thick = 36f
    val pw = if (vertical) thick else minOf(long, r.width)
    val ph = if (vertical) minOf(long, r.height) else thick
    val x = r.left + r.width / 2 - pw / 2 + if (vertical) delta else 0f
    val y = r.top + r.height / 2 - ph / 2 + if (vertical) 0f else delta
    // The divider's line while it moves, across the whole split.
    if (active) Box(
        Modifier
            .offset((if (vertical) r.left + r.width / 2 - 2 + delta else r.left).dp, (if (vertical) r.top else r.top + r.height / 2 - 2 + delta).dp)
            .size((if (vertical) 4f else r.width).dp, (if (vertical) r.height else 4f).dp)
            .zIndex(1.5f)
            .background(MaterialTheme.colorScheme.primary),
    )
    Box(
        Modifier
            .offset(x.dp, y.dp)
            .size(pw.dp, ph.dp)
            .zIndex(2f)
            .editorItem(editor, order)
            .clip(CircleShape)
            .background(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
            .carClickable(CircleShape) {
                if (grabbed != null) editor.moveDivider(divider.id, grabbed, snap = false)
                else { editor.tooSmall = false; editor.mode = EditMode.Grab(divider.id, 0f) }
            }
            // Keyed by the orientation too: the same divider id can be the other way in another layout.
            .pointerInput(divider.id, vertical) {
                var bounds: DividerBounds? = null
                detectDragGestures(
                    onDragStart = { bounds = editor.bounds(divider.id); touchRaw = 0f; touchDelta = 0f; editor.tooSmall = false },
                    onDragEnd = { val d = touchDelta ?: 0f; touchRaw = null; touchDelta = null; editor.moveDivider(divider.id, d, snap = true) },
                    onDragCancel = { touchRaw = null; touchDelta = null },
                ) { change, amount ->
                    change.consume()
                    val raw = (touchRaw ?: 0f) + (if (vertical) amount.x else amount.y) / density
                    touchRaw = raw
                    touchDelta = bounds?.clampDelta(raw) ?: raw
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Grip lines.
        Box(Modifier.size(if (vertical) 4.dp else 32.dp, if (vertical) 32.dp else 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(2.dp)))
    }
}

/** The card types, to change a card or add one. Any type can be used more than once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardPicker(editor: DashEditor, onPick: (String) -> Unit, onCancel: () -> Unit, modifier: Modifier) {
    Column(
        modifier
            .widthIn(max = 640.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp))
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.dash_layout_pick_card), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            (DashCard.entries.map { it.id } + LocalOwnCards.current.keys).forEachIndexed { i, id ->
                ToolbarButton(cardName(id), null, Modifier.editorItem(editor, ORDER_DIALOG + i)) { onPick(id) }
            }
            ToolbarButton(stringResource(R.string.common_cancel), Icons.Rounded.Close, Modifier.editorItem(editor, ORDER_DIALOG + 99), onClick = onCancel)
        }
    }
}

@Composable
private fun ToolbarButton(
    label: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    trailing: ImageVector? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer
    Row(
        modifier
            .heightIn(min = LocalCarDimens.current.touchTarget)
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer)
            .carClickable(shape, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg)
        if (label.isNotEmpty()) Text(label, style = MaterialTheme.typography.titleSmall, color = fg, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 260.dp))
        if (trailing != null) Icon(trailing, null, tint = fg)
    }
}

/** A corner radius as the editors show it: [unset] for null, Square, a size in dp, or Round. */
@Composable
internal fun cornerLabel(cornerDp: Int?, unset: Int): String = when {
    cornerDp == null -> stringResource(unset)
    cornerDp == 0 -> stringResource(R.string.dash_layout_corners_square)
    cornerDp >= DASH_CORNER_ROUND -> stringResource(R.string.dash_layout_corners_round)
    else -> stringResource(R.string.dash_layout_corners_value, cornerDp)
}

/** The user's own cards' names by card id (`face:…`), where cards are listed or named ([cardName]). */
internal val LocalOwnCards = staticCompositionLocalOf<Map<String, String>> { emptyMap() }

/** A card's name: AARE's, translated ([cardLabel]), or one of the user's cards' own ([LocalOwnCards]). */
@Composable
internal fun cardName(cardId: String): String = LocalOwnCards.current[cardId] ?: stringResource(cardLabel(cardId))

/** A card type's name, for the editors (an unknown id from a newer version: the generic name). */
internal fun cardLabel(cardId: String): Int = when (cardId) {
    DashCard.MAP.id -> R.string.dash_card_map
    DashCard.MEDIA.id -> R.string.dash_card_media
    DashCard.CALENDAR.id -> R.string.dash_card_calendar
    DashCard.NOTIFICATION.id -> R.string.dash_card_notification
    DashCard.WEATHER.id -> R.string.dash_card_weather
    DashCard.HOME.id -> R.string.dash_card_home
    DashCard.CAR.id -> R.string.obd_dash_card
    DashCard.TRIP.id -> R.string.dash_card_trip
    DashCard.CLOCK.id -> R.string.dash_card_clock
    DashCard.PHONE.id -> R.string.dash_card_phone
    DashCard.SPEED.id -> R.string.dash_card_speed
    DashCard.VEHICLE.id -> R.string.dash_card_vehicle
    DashCard.QUEUE.id -> R.string.dash_card_queue
    DashCard.VISUALIZER.id -> R.string.dash_card_visualizer
    DashCard.MONTH.id -> R.string.dash_card_month
    DashCard.VIDEO.id -> R.string.dash_card_video
    else -> R.string.dash_layout_pick_card
}
