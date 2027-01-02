package net.prototux.aare.ui.car

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LayoutIconColors
import net.prototux.aare.ui.theme.LocalCarTouchScale
import net.prototux.aare.ui.theme.OverMap

/**
 * Switching the dashboard's layout without the editor, once a car has a saved layout: Home pressed on
 * the dashboard, a long press of the knob there (a setting), a long press on the rail's Apps/Home
 * button or the Dock's, or the rail's layout button (where the rail has one). It offers Automatic and the
 * starred layouts (all saved ones while none is starred). Home from an app still goes straight to
 * the dashboard. The wheel's "Next layout" key (`CarKeyAction.NEXT_LAYOUT`) switches straight on.
 *
 * - Preview on ([CarUiState.dashboardLayoutPreview], the default): a shelf of the layouts opens
 *   beside the dashboard, which is laid out smaller to make room; turning (or switching again)
 *   tries each one on the dashboard itself, a press keeps it, Back or Home puts the old one back.
 * - Preview off: it switches straight to the next layout and names it for [LAYOUT_NAME_MS]; while
 *   the name shows, a turn switches on to the next or previous one.
 *
 * A theme can bring layouts of its own ([themeDashLayouts]). They come after the user's and take Automatic's place:
 * with one in all there is nothing to switch, with two a press changes to the other, and from three on it is the shelf.
 * They are the only ones in the classic layout, where the open app has the map's place and there is no shelf.
 */

/** How long the layout's name shows after a switch with preview off (and the knob switches layouts). */
internal const val LAYOUT_NAME_MS = 3000L

/** How long the dashboard's cards take to move into a new layout. */
internal const val LAYOUT_MORPH_MS = 320

/** The saved layouts this car can show, its own or the shared ones; none before the editor has saved one. */
internal fun CarUiState.savedDashLayouts(): List<NamedDashLayout> =
    layoutKey?.let { dashLayouts.forHeadUnit(it).layouts }.orEmpty()

/** The saved layouts the switch offers: the starred ones, or all of them while none is starred. */
internal fun CarUiState.pickableDashLayouts(): List<NamedDashLayout> {
    val saved = savedDashLayouts()
    return saved.filter { it.favorite }.ifEmpty { saved }
}

/** The layout the dashboard shows now: a saved one's or a theme's id, or null for Automatic. */
internal fun CarUiState.activeDashLayoutId(): String? = dashLayoutInUse()?.id

/** The layout on the dashboard now, the one being tried while the shelf is open. Null: the automatic one, not worked out yet. */
internal fun CarUiState.dashLayoutOnScreen(): DashNode? {
    val id = if (layoutShelfOpen) layoutPreviewId else activeDashLayoutId()
    return if (id == null) automaticDashLayout else dashLayoutById(id)?.root
}

/**
 * What the shelf and "Next layout" go through, in order: Automatic (null), always, so the way back
 * to it is in the car too, then the starred layouts, or all of them while none is starred. The one
 * shown now stays in it, starred or not, so it's marked and switching starts from it. A theme's own
 * layouts take Automatic's place, after the user's.
 */
internal fun CarUiState.dashLayoutChoices(): List<String?> {
    val active = activeDashLayoutId()
    val ofTheme = themeDashLayouts.map { it.id }
    if (layout == CarLayout.CLASSIC) return ofTheme
    val saved = pickableDashLayouts().map { it.id }
    val shownToo = listOfNotNull(active?.takeIf { it !in saved && it !in ofTheme })
    return if (ofTheme.isEmpty()) listOf<String?>(null) + saved + shownToo else saved + shownToo + ofTheme
}

/** Whether there's a layout to switch to: a second one, and somewhere to see it (not while editing, and in Classic only beside an open app). */
internal fun CarUiState.canPickDashLayout(): Boolean = when {
    editingLayout -> false
    layout == CarLayout.CLASSIC -> screen is CarScreen.App && themeDashLayouts.size > 1
    themeDashLayouts.isEmpty() -> savedDashLayouts().isNotEmpty()
    else -> dashLayoutChoices().size > 1
}

/** A press goes straight to the other layout, or the next: preview off, two in all with a theme's, or no dashboard to try one on. */
private fun CarUiState.switchesAtOnce(): Boolean =
    !dashboardLayoutPreview || layout == CarLayout.CLASSIC || (themeDashLayouts.isNotEmpty() && dashLayoutChoices().size == 2)

/** The shelf is open, over the dashboard: on another screen it has nothing to say, even before it's closed. */
internal val CarUiState.layoutShelfOpen: Boolean get() = layoutPickerOpen && screen == CarScreen.Dashboard

/** Preview off: the name of the layout just switched to is showing (and the knob switches layouts). */
internal fun CarUiState.layoutNameShowing(now: Long = SystemClock.uptimeMillis()): Boolean = now < layoutNameUntil

/**
 * Home: from elsewhere, the dashboard; on the dashboard, with the shelf open, puts the layout back
 * and closes it; the launcher when the layout hides the app rail (so the apps stay reachable);
 * otherwise the layout switch ([layoutSwitchPressed]) when there's a layout to switch to.
 */
internal fun CarUiState.homePressed(
    actions: CarActions,
    touchscreen: Boolean = CarFocusVisibility.touchscreen,
    rotary: Boolean = CarFocusVisibility.rotary,
) {
    when {
        screen != CarScreen.Dashboard -> actions.goHome()
        layoutPickerOpen -> layoutPickerOpen = false
        railHiddenForLayout(layoutHidesRail, touchscreen, rotary) -> {
            layoutPickerOpen = false
            actions.openLauncher()
        }
        canPickDashLayout() -> layoutSwitchPressed(actions)
        else -> actions.goHome()
    }
}

/**
 * "Home / Apps" (a wheel key): from elsewhere, the dashboard; on it, the app list. For cars whose
 * layout switch has a button of its own. Over the dashboard, it closes the shelf first; the layout
 * editor and Classic, whose home is the app list, stay as they are.
 */
internal fun CarUiState.homeOrApps(actions: CarActions) {
    when {
        screen != CarScreen.Dashboard -> actions.goHome()
        layoutPickerOpen -> layoutPickerOpen = false
        !editingLayout && layout != CarLayout.CLASSIC -> actions.openLauncher()
    }
}

/** "Choose the dashboard layout" (a wheel key, or one held): the layout switch, from any screen; again, the shelf closes. */
internal fun CarUiState.toggleLayoutPicker(actions: CarActions) {
    if (layoutPickerOpen) layoutPickerOpen = false else layoutSwitchPressed(actions)
}

/**
 * The layout switch (Home or a long knob press on the dashboard, a long press on Apps/Home, the
 * rail's layout button): with preview on, opens the shelf, or with it open tries the next layout; with preview off, the next layout.
 * From elsewhere it first goes to the dashboard.
 */
internal fun CarUiState.layoutSwitchPressed(actions: CarActions, now: Long = SystemClock.uptimeMillis()) {
    if (!canPickDashLayout() || ringing) return
    if (screen != CarScreen.Dashboard && layout != CarLayout.CLASSIC) actions.goHome()
    if (switchesAtOnce()) { switchToNextDashLayout(actions, now); return }
    if (!layoutPickerOpen) {
        layoutPreviewId = activeDashLayoutId()
        layoutPickerOpen = true
    } else stepDashLayoutPreview(1, wrap = true)
}

/** A call rings: the knob is for answering it, so the shelf and the name close. */
private val CarUiState.ringing: Boolean get() = call?.ringing == true

/** With the shelf open: tries the layout [by] steps on; a turn stops at the ends, the switch goes round. */
internal fun CarUiState.stepDashLayoutPreview(by: Int, wrap: Boolean) {
    val choices = dashLayoutChoices()
    val i = choices.indexOf(layoutPreviewId).coerceAtLeast(0)
    layoutPreviewId = choices[if (wrap) Math.floorMod(i + by, choices.size) else (i + by).coerceIn(0, choices.size - 1)]
}

/** Keeps the layout tried in the shelf and closes it. */
internal fun CarUiState.keepDashLayoutPreview(actions: CarActions) {
    val id = layoutPreviewId
    layoutPickerOpen = false
    if (id != activeDashLayoutId()) actions.switchDashLayout(id)
}

/**
 * The next layout straight away, its name showing for a moment ("Next layout" on a wheel key, and
 * the switch with preview off). Nothing without a second layout.
 */
internal fun CarUiState.switchToNextDashLayout(actions: CarActions, now: Long = SystemClock.uptimeMillis()) =
    stepDashLayout(actions, 1, wrap = true, now)

/** Switches [by] layouts on and shows its name; a turn stops at the ends, the switch goes round. */
internal fun CarUiState.stepDashLayout(actions: CarActions, by: Int, wrap: Boolean, now: Long = SystemClock.uptimeMillis()) {
    if (headUnitKey == null || !canPickDashLayout()) return
    val choices = dashLayoutChoices()
    if (choices.size < 2) return
    val i = choices.indexOf(activeDashLayoutId()).coerceAtLeast(0)
    val next = choices[if (wrap) Math.floorMod(i + by, choices.size) else (i + by).coerceIn(0, choices.size - 1)]
    if (next != activeDashLayoutId()) actions.switchDashLayout(next)
    layoutNameUntil = now + LAYOUT_NAME_MS
}

/**
 * Knob and D-pad handler for the layout shelf and name banner: turns and tilts step through
 * layouts, and a press confirms/dismisses only after seeing its own KeyDown so a releasing KeyUp
 * from the long press that opened the shelf cannot immediately close it.
 */
internal class LayoutKnobKeys(
    private val onStep: (Int) -> Unit,
    private val onConfirm: () -> Unit,
) {
    private var pressDown = false

    fun onKey(key: Key, down: Boolean, shift: Boolean): Boolean? {
        val step = when (key) {
            Key.Tab -> if (shift) -1 else 1
            Key.DirectionDown, Key.DirectionRight -> 1
            Key.DirectionUp, Key.DirectionLeft -> -1
            else -> null
        }
        return when {
            step != null -> { if (down) onStep(step); true }
            key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter -> {
                if (down) pressDown = true else if (pressDown) { pressDown = false; onConfirm() }
                true
            }
            else -> null
        }
    }

    fun onKeyEvent(e: KeyEvent): Boolean? = onKey(e.key, e.type == KeyEventType.KeyDown, e.isShiftPressed)
}

/** The room left between the shelf tab and the screen's corners, along the edge it's docked to. */
private val SHELF_TAB_INSET = 28.dp

/**
 * How much room the shelf takes: below the dashboard, or beside it (first) on a very wide screen.
 * As large on the glass whatever density the layout shown has ([touchScale], see `carTouchScale`).
 */
internal fun dashShelfSize(widthDp: Float, heightDp: Float, touchScale: Float = 1f): Pair<Boolean, Float> {
    val side = widthDp > heightDp * 2.1f
    return side to if (side) (widthDp * 0.2f).coerceIn(200f * touchScale, 320f * touchScale)
        else (heightDp * 0.27f).coerceIn(130f * touchScale, 210f * touchScale)
}

/**
 * How small the dashboard is laid out to leave room for the shelf, which sits on the screen's edge, in
 * the margin [padDp] too: the cards keep [gutterDp] clear of it. A dashboard hardly larger than the shelf
 * goes under it in part rather than to nothing.
 */
internal fun dashPreviewScale(side: Boolean, shelfSize: Float, widthDp: Float, heightDp: Float, padDp: Float, gutterDp: Float): Float {
    val room = if (side) widthDp else heightDp
    return if (room <= 0f) 1f else ((room + padDp - shelfSize - gutterDp) / room).coerceIn(0.25f, 1f)
}

/**
 * The shelf while [CarUiState.layoutPickerOpen]: a row of the layouts under the dashboard (a column
 * beside it on a very wide screen). The dashboard itself shows the layout tried ([CarUiState.layoutPreviewId]).
 */
@Composable
internal fun BoxScope.DashLayoutShelf(state: CarUiState, actions: CarActions, widthDp: Float, heightDp: Float, automatic: DashNode) {
    val open = state.layoutPickerOpen && state.screen == CarScreen.Dashboard && state.canPickDashLayout() && !state.ringing
    // Leaving the dashboard, a call ringing (or the last saved layout going) closes it, the layout as it was.
    LaunchedEffect(open, state.layoutPickerOpen) { if (!open) state.layoutPickerOpen = false }
    // The dashboard can be gone before that runs: an app opened by a wheel key or by voice.
    DisposableEffect(Unit) { onDispose { state.layoutPickerOpen = false } }
    if (open) {
        BackHandler { state.layoutPickerOpen = false }
        // The knob drives the shelf while open (outside AnimatedVisibility so closing releases it at once).
        DisposableEffect(Unit) {
            val keys = LayoutKnobKeys(
                onStep = { state.stepDashLayoutPreview(it, wrap = false) },
                onConfirm = { state.keepDashLayoutPreview(actions) },
            )
            val handler: (KeyEvent) -> Boolean? = { if (state.ringing) null else keys.onKeyEvent(it) }
            CarKnobCapture.handler = handler
            onDispose { if (CarKnobCapture.handler === handler) CarKnobCapture.handler = null }
        }
    }
    // The cards behind are only a preview: a tap on them closes the shelf, the layout as it was
    // (as the old picker's scrim did), rather than working a card.
    if (open) Box(Modifier.matchParentSize().pointerInput(Unit) {
        awaitEachGesture { awaitFirstDown().consume(); state.layoutPickerOpen = false }
    })
    val (side, size) = dashShelfSize(widthDp, heightDp, LocalCarTouchScale.current)
    AnimatedVisibility(
        open,
        Modifier.align(if (side) Alignment.CenterEnd else Alignment.BottomCenter),
        enter = if (side) slideInHorizontally(tween(LAYOUT_MORPH_MS)) { it } + fadeIn() else slideInVertically(tween(LAYOUT_MORPH_MS)) { it } + fadeIn(),
        exit = if (side) slideOutHorizontally(tween(LAYOUT_MORPH_MS)) { it } + fadeOut() else slideOutVertically(tween(LAYOUT_MORPH_MS)) { it } + fadeOut(),
    ) {
        // Solid over a theme's backdrop, like the rest of what's drawn over the map.
        OverMap { ShelfContent(state, actions, widthDp, heightDp, automatic, side, size.dp, open) }
    }
}

@Composable
private fun ShelfContent(state: CarUiState, actions: CarActions, widthDp: Float, heightDp: Float, automatic: DashNode, side: Boolean, size: Dp, open: Boolean) {
    val active = state.activeDashLayoutId()
    class Choice(val id: String?, val name: String, val root: DashNode, val starred: Boolean, val cornerDp: Int? = null)
    val choices = state.dashLayoutChoices().mapNotNull { id ->
        if (id == null) Choice(null, dashLayoutTitle(state, null), automatic, false)
        else state.dashLayoutById(id)?.let { Choice(it.id, dashLayoutTitle(state, it), it.root, it.favorite, it.cornerDp) }
    }
    val cursor = choices.indexOfFirst { it.id == state.layoutPreviewId }.coerceAtLeast(0)
    // Hold rotary focus inside the shelf while open so shrinking/swapping preview cards can't drop
    // focus off a card and bounce it onto another card.
    val shelfFocus = remember { FocusRequester() }
    LaunchedEffect(open, CarFocusVisibility.keyInput) {
        if (open && CarFocusVisibility.rotary && CarFocusVisibility.keyInput) {
            withFrameNanos { }
            runCatching { shelfFocus.requestFocus() }
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(cursor) { list.animateScrollToItem((cursor - 1).coerceAtLeast(0)) }
    // A tab pulled out of the screen's edge: square where it meets the edge, rounded on the inside.
    val shape = if (side) RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp) else RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
    val padding = 12.dp
    val nameRoom = 26.dp
    val thumbW = if (side) size - padding * 2 - 8.dp else (size - padding * 2 - nameRoom - 8.dp) * (widthDp / heightDp)
    val tile: @Composable (Int, Choice) -> Unit = { i, c ->
        val on = i == cursor
        val ring by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, tween(180), label = "ring")
        Column(
            Modifier.width(thumbW + 8.dp).clip(RoundedCornerShape(14.dp))
                // Touch: a tap tries a layout, a second tap keeps it.
                .carClickable(RoundedCornerShape(14.dp)) {
                    if (on) state.keepDashLayoutPreview(actions) else state.layoutPreviewId = c.id
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            DashLayoutThumbnail(c.root, widthDp, heightDp,
                Modifier.width(thumbW + 8.dp).border(3.dp, ring, RoundedCornerShape(14.dp)).padding(4.dp)
                    .clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(3.dp),
                cornerDp = c.cornerDp)
            Row(Modifier.height(nameRoom).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (c.id == active) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                    Spacer(Modifier.width(6.dp))
                }
                if (c.starred) {
                    Icon(Icons.Rounded.Star, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val surface = Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .let { if (open && CarFocusVisibility.rotary) it.rotaryArea().focusRequester(shelfFocus).focusable() else it }
    if (side) {
        LazyColumn(Modifier.padding(vertical = SHELF_TAB_INSET).then(surface).width(size).fillMaxHeight(), state = list, contentPadding = PaddingValues(padding),
            verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            itemsIndexed(choices) { i, c -> tile(i, c) }
        }
    } else {
        LazyRow(Modifier.padding(horizontal = SHELF_TAB_INSET).then(surface).fillMaxWidth().height(size), state = list, contentPadding = PaddingValues(padding),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            itemsIndexed(choices) { i, c -> tile(i, c) }
        }
    }
}

/**
 * Preview off: the layout's name at the top of the dashboard for [LAYOUT_NAME_MS] after a switch,
 * with a dot per layout. While it shows, a turn switches on and a press or Back hides it.
 */
@Composable
internal fun BoxScope.DashLayoutName(state: CarUiState, actions: CarActions, ratio: Float) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(state.layoutNameUntil) {
        val left = state.layoutNameUntil - SystemClock.uptimeMillis()
        if (left <= 0) { visible = false; return@LaunchedEffect }
        visible = true
        delay(left)
        visible = false
    }
    val shown = visible && state.screen == CarScreen.Dashboard && !state.ringing
    if (shown) {
        BackHandler { state.layoutNameUntil = 0L }
        DisposableEffect(Unit) {
            val keys = LayoutKnobKeys(
                onStep = { state.stepDashLayout(actions, it, wrap = false) },
                onConfirm = { state.layoutNameUntil = 0L },
            )
            val handler: (KeyEvent) -> Boolean? = { if (state.ringing) null else keys.onKeyEvent(it) }
            CarKnobCapture.handler = handler
            onDispose { if (CarKnobCapture.handler === handler) CarKnobCapture.handler = null }
        }
    }
    val choices = state.dashLayoutChoices()
    val active = state.activeDashLayoutId()
    val name = dashLayoutTitle(state, state.dashLayoutById(active))
    AnimatedVisibility(
        shown, Modifier.align(Alignment.TopCenter).padding(top = 16.dp),
        enter = slideInVertically(tween(260)) { -it * 2 } + fadeIn(), exit = slideOutVertically(tween(220)) { -it * 2 } + fadeOut(),
    ) {
        OverMap { Row(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(start = 10.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                // Not the theme's own colours: those are for the bar, not for this background.
                val ink = MaterialTheme.colorScheme.onPrimaryContainer
                DashLayoutIcon(state, ratio, 24.dp, ink, label = null, colors = LayoutIconColors.of(ink))
            }
            Spacer(Modifier.width(14.dp))
            Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                choices.forEach { id ->
                    val w by animateDpAsState(if (id == active) 20.dp else 7.dp, tween(240), label = "dot")
                    Box(Modifier.size(w, 7.dp).clip(CircleShape).background(
                        if (id == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                }
            }
        } }
    }
}
