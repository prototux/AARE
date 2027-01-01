package net.prototux.aare.ui.car

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.RoundedCornerShape

/**
 * The dashboard's quick layout switch: once a car has a saved layout, Home pressed on the dashboard
 * (the car's key, or a long press on the rail's Apps/Home button or the Dock's) opens a small
 * picker, the layouts starred in the editor (Automatic and all of them while none is), and picking
 * one shows it at once, without the editor. Home from an app still goes straight to the dashboard.
 * The wheel's "Next layout" key (`CarKeyAction.NEXT_LAYOUT`) cycles the same choices.
 */

/** This car's saved layouts, none before the editor has saved one. */
internal fun CarUiState.savedDashLayouts(): List<NamedDashLayout> =
    headUnitKey?.let { dashLayouts.forHeadUnit(it).layouts }.orEmpty()

/** The saved layouts the picker offers: the starred ones, or all of them while none is starred. */
internal fun CarUiState.pickableDashLayouts(): List<NamedDashLayout> {
    val saved = savedDashLayouts()
    return saved.filter { it.favorite }.ifEmpty { saved }
}

/**
 * What the picker and "Next layout" go through, in order: the starred layouts, or Automatic (null)
 * and all of them while none is starred. The one shown now stays in it, starred or not, so it's
 * marked and switching starts from it.
 */
internal fun CarUiState.dashLayoutChoices(): List<String?> {
    val active = activeDashLayoutId()
    val saved = pickableDashLayouts()
    val ids = saved.map { it.id }
    return (if (active == null || saved.none { it.favorite }) listOf(null) else emptyList<String?>()) +
        ids + listOfNotNull(active?.takeIf { it !in ids })
}

/** The layout the dashboard shows now: a saved one's id, or null for Automatic. */
internal fun CarUiState.activeDashLayoutId(): String? =
    if (!dashboardCustom) null else headUnitKey?.let { dashLayouts.forHeadUnit(it).activeLayoutId }

/**
 * "Next layout" (a wheel key): the dashboard's next layout, cycling [dashLayoutChoices].
 * Nothing without a saved layout, or in the Classic look, whose home is the app grid.
 */
internal fun CarUiState.switchToNextDashLayout(actions: CarActions) {
    if (headUnitKey == null || layout == CarLayout.CLASSIC) return
    val choices = dashLayoutChoices()
    if (choices.size < 2) return
    val i = choices.indexOf(activeDashLayoutId()).coerceAtLeast(0)
    actions.switchDashLayout(choices[(i + 1) % choices.size])
}

/** Whether there's a layout to pick: a saved one, and a dashboard (not Classic's app grid, not while editing). */
internal fun CarUiState.canPickDashLayout(): Boolean =
    layout != CarLayout.CLASSIC && !editingLayout && savedDashLayouts().isNotEmpty()

/**
 * Home: from elsewhere, the dashboard; on the dashboard, the launcher when the layout hides the
 * app rail (so the apps stay reachable), otherwise the layout picker (opened or closed) when
 * there's a layout to pick.
 */
internal fun CarUiState.homePressed(
    actions: CarActions,
    touchscreen: Boolean = CarFocusVisibility.touchscreen,
    rotary: Boolean = CarFocusVisibility.rotary,
) {
    when {
        screen != CarScreen.Dashboard -> actions.goHome()
        railHiddenForLayout(layoutHidesRail, touchscreen, rotary) -> {
            layoutPickerOpen = false
            actions.openLauncher()
        }
        canPickDashLayout() -> layoutPickerOpen = !layoutPickerOpen
        else -> actions.goHome()
    }
}

/**
 * "Home / Apps" (a wheel key): from elsewhere, the dashboard; on it, the app list. For cars whose
 * layout picker has a button of its own. Over the dashboard, it closes the picker first; the layout
 * editor and Classic, whose home is the app list, stay as they are.
 */
internal fun CarUiState.homeOrApps(actions: CarActions) {
    when {
        screen != CarScreen.Dashboard -> actions.goHome()
        layoutPickerOpen -> layoutPickerOpen = false
        !editingLayout && layout != CarLayout.CLASSIC -> actions.openLauncher()
    }
}

/** A long press on the Apps/Home button: the dashboard with its layout picker open. */
internal fun CarUiState.openLayoutPicker(actions: CarActions) {
    if (!canPickDashLayout()) return
    if (screen != CarScreen.Dashboard) actions.goHome()
    layoutPickerOpen = true
}

/** "Choose the dashboard layout" (a wheel key, or one held): the picker, from any screen; again, it closes. */
internal fun CarUiState.toggleLayoutPicker(actions: CarActions) {
    if (layoutPickerOpen) layoutPickerOpen = false else openLayoutPicker(actions)
}

/** The picker over the dashboard while [CarUiState.layoutPickerOpen]; a tap outside or Back closes it. */
@Composable
internal fun BoxScope.DashLayoutPicker(state: CarUiState, actions: CarActions) {
    val open = state.layoutPickerOpen && state.screen == CarScreen.Dashboard && state.canPickDashLayout()
    // Leaving the dashboard (or the last saved layout going) closes it for next time.
    LaunchedEffect(open) { if (!open) state.layoutPickerOpen = false }
    if (!open) return
    BackHandler { state.layoutPickerOpen = false }
    val active = state.activeDashLayoutId()
    // The dashboard's own area, as the car last drew it (the screen if not measured yet).
    val entry = state.headUnitKey?.let { state.dashLayouts.forHeadUnit(it) }
    val w = (entry?.contentWidthDp?.takeIf { it > 0 } ?: state.screenWidthDp).toFloat().coerceAtLeast(1f)
    val h = (entry?.contentHeightDp?.takeIf { it > 0 } ?: state.screenHeightDp).toFloat().coerceAtLeast(1f)
    val automatic = remember(w, h, state.dashboardCards, state.dashboardMapBig) {
        defaultDashLayout(w, h, cardOrder = state.dashboardCards.map { it.id }, mapBig = state.dashboardMapBig)
    }
    class Choice(val id: String?, val name: String, val root: DashNode, val starred: Boolean, val cornerDp: Int? = null)
    val saved = state.savedDashLayouts().associateBy { it.id }
    val automaticName = stringResource(R.string.dash_layout_automatic)
    val choices = state.dashLayoutChoices().mapNotNull { id ->
        if (id == null) Choice(null, automaticName, automatic, false)
        else saved[id]?.let { Choice(it.id, it.name, it.root, it.favorite, it.cornerDp) }
    }
    fun pick(id: String?) {
        state.layoutPickerOpen = false
        if (id != active) actions.switchDashLayout(id)
    }
    val list = rememberLazyListState()
    val focus = remember { FocusRequester() }
    val anyTile = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    fun take(): Boolean = listOf(focus, anyTile).any { runCatching { it.requestFocus(FocusDirection.Enter) }.getOrDefault(false) }
    // The knob starts on the layout shown now. Its tile is composed only once the list has scrolled
    // to it, so focus is asked for after the next frames, not straight after the scroll. Asked again
    // when the first detent ends touch mode, where focus can't be taken (see ContentArea): that
    // detent alone puts it on the first tile in view.
    val inputMode = LocalInputModeManager.current.inputMode
    LaunchedEffect(inputMode) {
        list.scrollToItem(choices.indexOfFirst { it.id == active }.coerceAtLeast(0))
        repeat(3) { withFrameNanos { }; if (runCatching { focus.requestFocus(FocusDirection.Enter) }.getOrDefault(false)) return@LaunchedEffect }
    }
    // Whatever took the focus, the knob works the picker and not the cards behind it: a move or a press
    // with the focus elsewhere only brings it here. Not from a ringing call, over the picker.
    DisposableEffect(Unit) {
        val handler: (KeyEvent) -> Boolean? = { e ->
            if (focused || state.call?.ringing == true || !isPickerKey(e.key)) null
            else if (e.type == KeyEventType.KeyDown) true.takeIf { take() } else true
        }
        CarKnobCapture.handler = handler
        onDispose { if (CarKnobCapture.handler === handler) CarKnobCapture.handler = null }
    }
    Box(
        Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.4f)).pointerInput(Unit) {
            awaitEachGesture { awaitFirstDown().consume(); state.layoutPickerOpen = false }
        },
    )
    Column(
        Modifier.align(Alignment.Center).fillMaxWidth(0.94f).fillMaxHeight(0.82f)
            .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(vertical = 12.dp),
    ) {
        Text(stringResource(R.string.dash_layout_switch), style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        // Most of the screen's height, so a layout's small cards can be made out; at most about 60 %
        // of the width, so the next one shows beside it and there's clearly more to scroll to.
        BoxWithConstraints(Modifier.weight(1f)) {
            val tall = (maxHeight - NAME_ROOM) * (w / h)
            val thumb = minOf(tall, maxWidth * 0.6f).coerceAtLeast(160.dp)
            // The knob stays in the picker: turning past the first or last layout goes nowhere. A focus
            // asked for from outside (a ringing call) still gets through.
            LazyRow(Modifier.onFocusChanged { focused = it.hasFocus }.focusRequester(anyTile).focusProperties { onExit = { if (requestedFocusDirection != FocusDirection.Enter) cancelFocusChange() } }.focusGroup(),
                state = list, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(choices) { i, c ->
                    DashLayoutTile(c.name, c.root, w, h, current = c.id == active, starred = c.starred,
                        thumbWidth = thumb, cornerDp = c.cornerDp, modifier = Modifier.let { if (c.id == active) it.focusRequester(focus) else it }.carClickable(RoundedCornerShape(16.dp)) { pick(c.id) })
                }
            }
        }
    }
}

/** The knob's turns, tilts and press, which work the picker while it's open. */
private fun isPickerKey(key: Key): Boolean = when (key) {
    Key.Tab, Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown, Key.DirectionCenter, Key.Enter -> true
    else -> false
}

/** Room under a preview for its name, and the tile's padding. */
private val NAME_ROOM = 72.dp
