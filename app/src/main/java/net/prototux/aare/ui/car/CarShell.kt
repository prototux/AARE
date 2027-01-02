package net.prototux.aare.ui.car

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.DpSize
import kotlinx.coroutines.delay
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.ui.theme.carBackdrop

/**
 * Root of the car screen: a rail on the driver's side and the content area.
 *
 * [appContent] renders an app full screen (templates or the media browser); [navMap] renders a
 * navigation app's map surface, both on the dashboard card and behind its templates.
 */
@Composable
fun CarShell(
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    /** Drawn over everything but notices: the voice assistant's bar. */
    overlay: @Composable (Modifier) -> Unit = {},
    /** Insets the UI into the head unit's visible area (the codec frame minus its margins). */
    modifier: Modifier = Modifier,
) {
    when (state.layout) {
        CarLayout.DOCK -> { DockShell(state, actions, appContent, navMap, overlay, modifier.rotaryWrap()); return }
        CarLayout.CLASSIC -> { ClassicShell(state, actions, appContent, navMap, overlay, modifier.rotaryWrap()); return }
        CarLayout.TASKBAR -> Unit
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize().carBackdrop()) {
        BoxWithConstraints(Modifier.fillMaxSize().then(modifier).rotaryWrap()) {
            val portrait = maxHeight > maxWidth
            // The visible area, not LocalConfiguration: that is the whole codec frame, margins included.
            val area = DpSize(maxWidth, maxHeight)
            // A layout may hide the rail on the dashboard, only where keys stand in for it: a screen
            // without touch (known as the car connects), or a knob seen turning on a touch screen.
            if (railHiddenForLayout(state.layoutHidesRail, CarFocusVisibility.touchscreen, CarFocusVisibility.rotary)) {
                ContentArea(state, actions, appContent, navMap, Modifier.fillMaxSize())
            } else if (state.barHideable) {
                // The bar hidden behind its button (a setting): the content takes the whole screen.
                ContentArea(state, actions, appContent, navMap, Modifier.fillMaxSize())
                val bottom = portrait || state.railBottom
                val side = when { bottom -> Alignment.BottomCenter; state.railOnRight -> Alignment.CenterEnd; else -> Alignment.CenterStart }
                HiddenBar(state, actions, area, barButtonDefaultX(bottom, state.railOnRight), side) {
                    Rail(state, actions, horizontal = bottom, area)
                }
            } else if (portrait || state.railBottom) {
                Column(Modifier.fillMaxSize()) {
                    ContentArea(state, actions, appContent, navMap, Modifier.weight(1f))
                    Rail(state, actions, horizontal = true, area)
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    if (!state.railOnRight) Rail(state, actions, horizontal = false, area)
                    ContentArea(state, actions, appContent, navMap, Modifier.weight(1f))
                    if (state.railOnRight) Rail(state, actions, horizontal = false, area)
                }
            }
            overlay(Modifier.align(Alignment.BottomCenter))
            OverMap { NoticeOverlay(state, actions, Modifier.align(Alignment.TopCenter)) }
            CallOverlay(state, actions, Modifier.align(Alignment.TopCenter))
        }
    }
}

/** The screen's content: the dashboard (or, with [launcherHome], the app grid as the home screen), the app grid or an app. */
@Composable
internal fun ContentArea(
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
    launcherHome: Boolean = false,
) {
    val gutter = LocalCarDimens.current.gutter
    // Give rotary / D-pad head units a starting point: focus lands on the first focusable of each
    // screen when it opens, so the highlight is visible without a touch. Harmless on touch units.
    // Asked again on an input mode change: in touch mode the request fails, so the first knob
    // detent (which leaves touch mode) asks again. Not when the content still holds focus (a tap
    // between two knob turns), or focus would jump back to the first item.
    val focusEntry = remember { FocusRequester() }
    var contentFocused by remember { mutableStateOf(false) }
    val inputMode = LocalInputModeManager.current.inputMode
    // The old screen fades out for a moment and can catch this first request, or the new one isn't
    // there yet: the focus then stays where it was (the rail, after opening an app from it) and the
    // next knob turn moves there. On a knob car, ask again until the new screen holds it.
    // Only until it lands once, and not from a picker, a capture or a floating pane (a call, a
    // banner, an assistant bar) that took the knob meanwhile.
    LaunchedEffect(state.screen) {
        // Not while the layout shelf is open on a knob car: it holds the knob (see DashLayoutShelf).
        if (!state.layoutShelfOpen) runCatching { focusEntry.requestFocus() }
        repeat(SCREEN_FOCUS_TRIES) {
            delay(SCREEN_FOCUS_RETRY_MS)
            if (contentFocused) return@LaunchedEffect
            val elsewhere = state.layoutShelfOpen || CarKnobCapture.handler != null || RotaryAreas.focused()?.floating == true
            if (CarFocusVisibility.rotary && !elsewhere) runCatching { focusEntry.requestFocus() }
        }
    }
    // Nor with the layout shelf open, which then takes the knob itself.
    LaunchedEffect(inputMode) { if (!contentFocused && !state.layoutShelfOpen) runCatching { focusEntry.requestFocus() } }
    // A screen whose app answers late (a media app's buttons, a hosted app's list) replaces the
    // item that held focus, and focus falls off the screen: the next knob turn would start from
    // the rail. On a knob car, when focus leaves the content for nowhere (not a tilt to the rail
    // or a banner: some area holds it then), put it back. Not while the layout shelf is open: it
    // keeps the knob to itself. An assistant bar closing with the knob on it leaves the focus
    // nowhere too: checked again then.
    val assistantShown = state.assistantAppId != null || state.assistantStandalonePkg != null || state.phoneAssistant != null
    LaunchedEffect(contentFocused, state.screen, state.layoutShelfOpen, assistantShown) {
        if (contentFocused || !CarFocusVisibility.rotary || state.layoutShelfOpen) return@LaunchedEffect
        delay(FOCUS_LOST_GRACE_MS)
        if (RotaryAreas.focused() == null) {
            val ok = runCatching { focusEntry.requestFocus() }.getOrDefault(false)
            android.util.Log.d("AareFocus", "screen ${state.screen}: focus fell off the screen, back into the content (ok=$ok)")
        }
    }
    AnimatedContent(
        targetState = state.screen,
        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
        modifier = modifier.fillMaxHeight().onFocusChanged { contentFocused = it.hasFocus }
            .focusRequester(focusEntry).rotaryArea(),
        label = "screen",
    ) { screen ->
        when (screen) {
            CarScreen.Dashboard -> if (launcherHome) Launcher(state, actions, Modifier.fillMaxSize()) else Box(Modifier.fillMaxSize()) {
                Wallpaper(state, Modifier.fillMaxSize())
                Dashboard(state, actions, navMap, Modifier.fillMaxSize(), gutter)
            }
            CarScreen.Launcher -> Launcher(state, actions, Modifier.fillMaxSize())
            is CarScreen.App -> {
                val app = state.app(screen.appId)
                val secondary = app?.let { state.app(state.secondaryAppId) }
                when {
                    app != null && secondary != null -> SplitPane(app, secondary, state, actions, appContent, Modifier.fillMaxSize())
                    app != null -> appContent(app, Modifier.fillMaxSize())
                    launcherHome -> Launcher(state, actions, Modifier.fillMaxSize())
                    else -> Dashboard(state, actions, navMap, Modifier.fillMaxSize(), gutter)
                }
            }
        }
    }
}

/** How long focus may be nowhere (an app swapping its items) before it's put back into the content. */
private const val FOCUS_LOST_GRACE_MS = 150L
/** After a screen change, how often and how many times the content asks again for the focus. */
private const val SCREEN_FOCUS_RETRY_MS = 250L
private const val SCREEN_FOCUS_TRIES = 6
