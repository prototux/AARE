package net.prototux.aare.ui.car

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Visibility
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
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.ButtonText
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.buttonColors
import net.prototux.aare.ui.theme.buttonShape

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
}

/** How far one knob detent moves a divider. */
private const val KNOB_STEP_DP = 16f

/** Knob order of the editor's controls: each card's buttons, then the dividers, then the bar; the picker apart. */
private const val ORDER_DIVIDERS = 10_000
private const val ORDER_BAR = 20_000
private const val ORDER_PICKER = 30_000

/**
 * The dashboard's layout editor. The dashboard draws its cards as always (the map keeps its surface:
 * opening or closing the editor doesn't rebuild it) and the editor lays its controls over them: a
 * veil on each card with its name and buttons ([EditorVeil]), and the dividers' handles, the card
 * picker and the layout bar ([EditorOverlay]). Every change is saved at once, so the phone's editor
 * and the car always agree; Undo steps back, and "Automatic" returns to the layout AARE picks.
 *
 * Touch: drag a divider's handle; long-press a card and drop it on another to swap them. Knob:
 * turning goes through the editor's controls in a fixed order (the cards' own buttons are left out,
 * so a press can't play music or open an app); press a handle to take it, turn to move it, press
 * again to let go. Back first closes what's open (a swap, the picker, a taken divider).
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
    var mode by mutableStateOf<EditMode>(EditMode.None)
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
    /** Focus is somewhere in the dashboard (an editor control, or a card's own control reached by a tilt). */
    var dashFocused = false

    val entry: HeadUnitLayouts get() = state.dashLayouts.forHeadUnit(key)
    val active: NamedDashLayout? get() = entry.activeLayout
    /** The tree being edited. Automatic: what the dashboard shows now, so editing starts from what's on the screen. */
    val tree: DashNode get() = active?.root ?: defaultDashLayout(widthDp, heightDp, gutterDp, state.dashboardCards.map { it.id }, hasContent, mapBig = state.dashboardMapBig)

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

    /** A change to the tree. On the automatic layout, it becomes a new layout of the user's own. */
    fun commit(next: DashNode) {
        val current = tree
        mode = EditMode.None
        if (next == current) return
        if (!fits(next, widthDp, heightDp, gutterDp, DEFAULT_MIN_SIZES)) { tooSmall = true; return }
        tooSmall = false
        save(state.dashLayouts.saveLayout(key, active?.copy(root = next) ?: newLayout(next), activate = true))
    }

    /** The next saved layout for this car, Automatic among them. */
    fun nextLayout() {
        reset()
        save(state.dashLayouts.selectLayout(key, state.dashLayouts.layoutAfter(key, active?.id)))
    }

    fun newLayoutFromCurrent() { reset(); save(state.dashLayouts.saveLayout(key, newLayout(tree), activate = true)) }

    /** Stars the layout shown (or takes the star off): Home's layout picker offers the starred ones. */
    fun toggleFavorite() { active?.let { save(state.dashLayouts.setFavorite(key, it.id, !it.favorite)) } }

    /** The shown layout's corners, to the next of [LAYOUT_CORNER_STEPS] (the theme's after the roundest). */
    fun stepLayoutCorner() {
        val a = active ?: return
        save(state.dashLayouts.setLayoutCorner(key, a.id, nextCornerStep(LAYOUT_CORNER_STEPS, a.cornerDp)))
    }

    /** [leafId]'s own corners, to the next of [CARD_CORNER_STEPS] (its layout's after Round). */
    fun stepCardCorner(leafId: String) {
        val leaf = tree.findLeaf(leafId) ?: return
        commit(setLeafCorner(tree, leafId, nextCornerStep(CARD_CORNER_STEPS, leaf.cornerDp)))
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
            EditMode.None -> false
        }
        if (stale) mode = EditMode.None
    }

    /** The knob and the D-pad while editing; null leaves the key to the screen. */
    fun onKey(e: KeyEvent, geometry: DashGeometry): Boolean? {
        (mode as? EditMode.Grab)?.let { grab -> return onGrabbedKey(e, grab, geometry) }
        val picking = mode is EditMode.Pick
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
            val order = focusItems.keys.filter { (it >= ORDER_PICKER) == picking }.sorted()
            if (order.isNotEmpty()) {
                val i = order.indexOf(focusedItem)
                val next = when {
                    i < 0 -> if (forward) order.first() else order.last()
                    forward -> order[(i + 1) % order.size]
                    else -> order[(i - 1 + order.size) % order.size]
                }
                runCatching { focusItems[next]?.requestFocus() }
            }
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
    val tree = editor.tree
    val canRemove = canRemoveLeaf(tree, leaf.id)
    val currentRect by rememberUpdatedState(rect)
    val currentGeometry by rememberUpdatedState(geometry)
    var fingerX by remember { mutableStateOf(0f) }
    var fingerY by remember { mutableStateOf(0f) }
    fun onSwap() {
        when (val m = editor.mode) {
            is EditMode.Swap -> if (m.source == leaf.id) editor.mode = EditMode.None else editor.commit(swapLeaves(editor.tree, m.source, leaf.id))
            else -> { editor.tooSmall = false; editor.mode = EditMode.Swap(leaf.id) }
        }
    }
    Box(
        Modifier
            .matchParentSize()
            .background(Color.Black.copy(alpha = if (isSource) 0.35f else 0.68f), shape)
            .let { if (isSource) it.border(3.dp, MaterialTheme.colorScheme.primary, shape) else it }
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
            Text(cardName(leaf.cardId), style = MaterialTheme.typography.titleMedium, color = Color.White,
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
                        stringResource(if (leaf.cardId in MINIMIZING_CARDS) R.string.dash_layout_shrinks_empty else R.string.dash_layout_hides_empty),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            leaf.cornerDp?.let { cardCorner ->
                Row(
                    Modifier
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.RoundedCorner, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(16.dp))
                    Text(cornerLabel(cardCorner, R.string.dash_layout_corners_theme), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
                }
            }
            val base = index * 10
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (swapping != null && !isSource) {
                    ToolbarButton(stringResource(R.string.dash_layout_swap_here), Icons.Rounded.SwapHoriz, Modifier.editorItem(editor, base), ::onSwap)
                } else {
                    // The source of a swap keeps its buttons, so the knob stays where it was; its swap button cancels.
                    RoundButton(Icons.Rounded.Edit, stringResource(R.string.dash_layout_change), Modifier.editorItem(editor, base)) {
                        editor.tooSmall = false; editor.mode = EditMode.Pick(leaf.id, add = false)
                    }
                    if (isSource) RoundButton(Icons.Rounded.Close, stringResource(R.string.common_cancel), Modifier.editorItem(editor, base + 1), onClick = ::onSwap)
                    else RoundButton(Icons.Rounded.SwapHoriz, stringResource(R.string.dash_layout_swap), Modifier.editorItem(editor, base + 1), onClick = ::onSwap)
                    RoundButton(Icons.Rounded.Add, stringResource(R.string.dash_layout_add), Modifier.editorItem(editor, base + 2)) {
                        editor.tooSmall = false; editor.mode = EditMode.Pick(leaf.id, add = true)
                    }
                    if (canRemove) RoundButton(Icons.Rounded.Remove, stringResource(R.string.dash_layout_remove), Modifier.editorItem(editor, base + 3)) {
                        editor.commit(removeLeaf(editor.tree, leaf.id))
                    }
                    RoundButton(
                        icon = if (leaf.hideWhenEmpty) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                        label = stringResource(if (leaf.cardId in MINIMIZING_CARDS) R.string.dash_layout_shrink_empty else R.string.dash_layout_hide_empty),
                        modifier = Modifier.editorItem(editor, base + 4),
                        selected = leaf.hideWhenEmpty,
                    ) {
                        editor.commit(setHideWhenEmpty(editor.tree, leaf.id, !leaf.hideWhenEmpty))
                    }
                    // Its own corners, up to Round; after that back to the layout's.
                    RoundButton(Icons.Rounded.RoundedCorner, stringResource(R.string.dash_layout_card_corners), Modifier.editorItem(editor, base + 5),
                        selected = leaf.cornerDp != null) { editor.stepCardCorner(leaf.id) }
                }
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
    // Opened, or a press that removed the focused button (a removed card, the picker closing): the
    // knob goes to the first control. In touch mode the request just fails.
    LaunchedEffect(editor.mode is EditMode.Pick, geometry) {
        delay(100)
        if (editor.focusedItem == null) {
            val picking = editor.mode is EditMode.Pick
            editor.focusItems.keys.filter { (it >= ORDER_PICKER) == picking }.minOrNull()?.let { runCatching { editor.focusItems[it]?.requestFocus() } }
        }
    }

    geometry.dividers.forEachIndexed { i, divider ->
        key(divider.id) {
            DividerHandle(editor, divider, ORDER_DIVIDERS + i, inset)
        }
    }

    (editor.mode as? EditMode.Pick)?.let { pick ->
        // A veil over everything: a tap beside the picker closes it.
        Box(Modifier.matchParentSize().zIndex(3f).background(Color.Black.copy(alpha = 0.45f)).pointerInput(Unit) { detectTapGestures { editor.mode = EditMode.None } })
        CardPicker(
            editor = editor,
            onPick = { cardId ->
                val tree = editor.tree
                editor.commit(
                    if (pick.edge != null) addEdgeCard(tree, cardId, pick.edge)
                    else if (pick.add) addCard(tree, pick.leafId, cardId, widthDp = editor.widthDp, heightDp = editor.heightDp, gutterDp = editor.gutterDp)
                    else changeCard(tree, pick.leafId, cardId),
                )
            },
            onCancel = { editor.mode = EditMode.None },
            modifier = Modifier.align(Alignment.Center).zIndex(4f),
        )
    }

    // The layout's own controls, floating over the cards' bottom edge.
    Column(Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = (8f + padding).dp).zIndex(2f), horizontalAlignment = Alignment.CenterHorizontally) {
        val active = editor.active
        val hint = when {
            editor.tooSmall -> stringResource(R.string.dash_layout_too_small)
            editor.mode is EditMode.Grab -> stringResource(R.string.dash_layout_divider_grabbed)
            active == null -> stringResource(R.string.dash_layout_automatic_hint)
            else -> null
        }
        if (hint != null) {
            Text(hint, style = MaterialTheme.typography.bodyMedium, color = Color.White,
                modifier = Modifier.padding(bottom = 6.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 6.dp))
        }
        // Wraps onto a second line on a narrow screen, so Done always stays on it.
        FlowRow(
            Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(36.dp)).padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The layouts saved for this car, and Automatic: a press goes to the next.
            ToolbarButton(active?.name ?: stringResource(R.string.dash_layout_automatic), null, Modifier.editorItem(editor, ORDER_BAR), editor::nextLayout)
            if (active != null) ToolbarButton(stringResource(if (active.favorite) R.string.dash_layout_unfavorite else R.string.dash_layout_favorite),
                if (active.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, Modifier.editorItem(editor, ORDER_BAR + 1), editor::toggleFavorite)
            // The cards' corners: each press the next step, then back to the theme's.
            if (active != null) ToolbarButton(cornerLabel(active.cornerDp, R.string.dash_layout_corners_theme), Icons.Rounded.RoundedCorner,
                Modifier.editorItem(editor, ORDER_BAR + 2), editor::stepLayoutCorner)
            // A whole column or row, then its card: easier than splitting one card after another.
            ToolbarButton(stringResource(R.string.dash_layout_add_column), Icons.Rounded.ViewColumn, Modifier.editorItem(editor, ORDER_BAR + 3)) {
                editor.tooSmall = false; editor.mode = EditMode.Pick("", add = true, edge = SplitAxis.HORIZONTAL)
            }
            ToolbarButton(stringResource(R.string.dash_layout_add_row), Icons.Rounded.TableRows, Modifier.editorItem(editor, ORDER_BAR + 4)) {
                editor.tooSmall = false; editor.mode = EditMode.Pick("", add = true, edge = SplitAxis.VERTICAL)
            }
            ToolbarButton(stringResource(R.string.dash_layout_new), Icons.Rounded.Add, Modifier.editorItem(editor, ORDER_BAR + 5), editor::newLayoutFromCurrent)
            if (active != null) ToolbarButton(stringResource(R.string.dash_layout_delete), Icons.Rounded.Delete, Modifier.editorItem(editor, ORDER_BAR + 6), editor::deleteActive)
            if (editor.canUndo) ToolbarButton(stringResource(R.string.dash_layout_undo), Icons.AutoMirrored.Rounded.Undo, Modifier.editorItem(editor, ORDER_BAR + 7), editor::undo)
            ToolbarButton(stringResource(R.string.dash_layout_done), Icons.Rounded.Check, Modifier.editorItem(editor, ORDER_BAR + 8), editor::close)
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
                ToolbarButton(cardName(id), null, Modifier.editorItem(editor, ORDER_PICKER + i)) { onPick(id) }
            }
            ToolbarButton(stringResource(R.string.common_cancel), Icons.Rounded.Close, Modifier.editorItem(editor, ORDER_PICKER + 99), onCancel)
        }
    }
}

@Composable
private fun ToolbarButton(label: String, icon: ImageVector?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = buttonShape(RoundedCornerShape(28.dp))
    val (bg, fg) = buttonColors(solid = true, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
    Row(
        modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .background(bg)
            .carClickable(shape, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) ButtonIcon(icon, null, tint = fg)
        ButtonText(label, MaterialTheme.typography.titleSmall, fg)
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

@Composable
private fun RoundButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, selected: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val own = LocalCarTheme.current.buttons
    val (bg, fg) = when {
        // White already: the other way round when selected.
        own != null -> if (selected) own.ink to own.fill else own.fill to own.ink
        selected -> scheme.primary to scheme.onPrimary
        else -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }
    Box(
        modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(bg)
            .carClickable(CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { ButtonIcon(icon, label, tint = fg) }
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
    else -> R.string.dash_layout_pick_card
}
