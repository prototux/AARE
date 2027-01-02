package net.prototux.aare.ui.car

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import net.prototux.aare.ui.theme.AppsForm
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.MapLook
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.carSurfaceColor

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
    Surface(color = carSurfaceColor(), contentColor = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxSize().carBackdrop()) {
        BoxWithConstraints(Modifier.fillMaxSize().then(modifier).rotaryWrap()) {
            val portrait = maxHeight > maxWidth
            // The visible area, not LocalConfiguration: that is the whole codec frame, margins included.
            val area = DpSize(maxWidth, maxHeight)
            val skin = LocalCarSkin.current
            // A theme that draws the map edge to edge: the content gets the bar's place too, to put a map there (see MapStageRules).
            val whole = if (skin.map == MapLook.EDGES) IntSize(constraints.maxWidth, constraints.maxHeight) else null
            // A layout may hide the rail on the dashboard, only where keys stand in for it: a screen
            // without touch (known as the car connects), or a knob seen turning on a touch screen.
            if (railHiddenForLayout(state.layoutHidesRail, CarFocusVisibility.touchscreen, CarFocusVisibility.rotary)) {
                ContentArea(state, actions, appContent, navMap, Modifier.fillMaxSize(), whole = whole)
            } else if (state.barHideable) {
                // The bar hidden behind its button (a setting): the content takes the whole screen.
                ContentArea(state, actions, appContent, navMap, Modifier.fillMaxSize(), whole = whole)
                val bottom = portrait || state.railBottom
                val side = when { bottom -> Alignment.BottomCenter; state.railOnRight -> Alignment.CenterEnd; else -> Alignment.CenterStart }
                HiddenBar(state, actions, area, barButtonDefaultX(bottom, state.railOnRight), side) {
                    Rail(state, actions, horizontal = bottom, area)
                }
            } else if (portrait || state.railBottom) {
                Column(Modifier.fillMaxSize()) {
                    ContentArea(state, actions, appContent, navMap, Modifier.weight(1f), whole = whole)
                    OverContent(whole != null) { Rail(state, actions, horizontal = true, area) }
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    if (!state.railOnRight) OverContent(whole != null) { Rail(state, actions, horizontal = false, area) }
                    ContentArea(state, actions, appContent, navMap, Modifier.weight(1f), whole = whole)
                    if (state.railOnRight) OverContent(whole != null) { Rail(state, actions, horizontal = false, area) }
                }
            }
            overlay(Modifier.align(Alignment.BottomCenter))
            val barThere = !state.barHideable && !railHiddenForLayout(state.layoutHidesRail, CarFocusVisibility.touchscreen, CarFocusVisibility.rotary)
            val bar = if (barThere && (portrait || state.railBottom)) LocalCarDimens.current.railWidth else 0.dp
            // A theme can give a message a place among the dashboard's cards instead.
            if (!state.messageAmongCards(skin)) OverMap { NoticeOverlay(state, actions, Modifier.align(Alignment.TopCenter), bottomBar = bar) }
            CallOverlay(state, actions, Modifier.align(Alignment.TopCenter), bottomBar = bar)
        }
    }
}

/** The bar over a map that reaches under it ([over]): drawn after it, and its touches are its own. As it is elsewhere. */
@Composable
private fun OverContent(over: Boolean, bar: @Composable () -> Unit) {
    if (over) Box(Modifier.zIndex(1f).holdsTouches()) { bar() } else bar()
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
    /** The whole screen in px, where the theme draws a map under the bar too; null: the content stays in its place. */
    whole: IntSize? = null,
) {
    val skin = LocalCarSkin.current
    // The app list as a drawer (a theme's choice): what was on the screen stays, and the list opens over a part of it.
    val behind = state.behindDrawer(skin.apps.form, rememberScreenBefore(state.screen))
    val screenShown = behind ?: state.screen
    // Give rotary / D-pad head units a starting point: focus lands on the first focusable of each
    // screen when it opens, so the highlight is visible without a touch. Harmless on touch units.
    // Asked again on an input mode change: in touch mode the request fails, so the first knob
    // detent (which leaves touch mode) asks again. Not when the content still holds focus (a tap
    // between two knob turns), or focus would jump back to the first item.
    val screenEntry = remember { FocusRequester() }
    var screenFocused by remember { mutableStateOf(false) }
    // The drawer is the content while it is open: the knob goes into it, not into what goes on behind it.
    val drawerEntry = remember { FocusRequester() }
    var drawerFocused by remember { mutableStateOf(false) }
    val drawerOpen by rememberUpdatedState(behind != null)
    val focusEntry by rememberUpdatedState(if (behind != null) drawerEntry else screenEntry)
    val contentFocused by remember { derivedStateOf { if (drawerOpen) drawerFocused else screenFocused } }
    val inputMode = LocalInputModeManager.current.inputMode
    // The old screen fades out for a moment and can catch this first request, or the new one isn't
    // there yet: the focus then stays where it was (the rail, after opening an app from it) and the
    // next knob turn moves there. On a knob car, ask again until the new screen holds it.
    // Only until it lands once, and not from a picker, a capture or a floating pane (a call, a
    // banner, an assistant bar) that took the knob meanwhile.
    // A map under the cards stays the same between the dashboard and its app: a knob on it, or on a card, stays there.
    val screenKey = state.screenKey(skin.map, state.screen)
    val keyBefore = remember { arrayOfNulls<Any>(1) }
    LaunchedEffect(state.screen) {
        val stays = keyBefore[0] == screenKey && contentFocused
        keyBefore[0] = screenKey
        if (stays) return@LaunchedEffect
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
    val screens: @Composable (Modifier, StageInsets, DashRect?) -> Unit = { place, insets, drawer ->
        AnimatedContent(
            targetState = screenShown,
            transitionSpec = { screenChange(skin.motion) },
            modifier = place,
            label = "screen",
            contentKey = { state.screenKey(skin.map, it) },
        ) { screen -> ScreenContent(screen, state, actions, appContent, navMap, launcherHome, insets, drawer) }
    }
    val area = modifier.fillMaxHeight().onFocusChanged { screenFocused = it.hasFocus }.focusRequester(screenEntry).rotaryArea()
    if (whole == null && skin.apps.form != AppsForm.DRAWER) { screens(area, StageInsets(), null); return }
    BoxWithConstraints(area) {
        // The content is laid out on the whole screen; all but a map keeps to its place beside the bar.
        val insets = whole?.let { StageInsets.of(it, constraints.maxWidth, constraints.maxHeight, state.railOnRight) } ?: StageInsets()
        val drawer = drawerPlace(maxWidth.value, maxHeight.value, LocalCarDimens.current.gutter.value, atEnd = state.railOnRight)
        screens(Modifier.fillMaxSize().overWhole(insets).outOfReach(behind != null), insets, drawer.takeIf { behind != null })
        AppDrawer(state, actions, behind, drawer, skin.motion, drawerEntry) { drawerFocused = it }
    }
}

/** One screen of the [ContentArea], laid out on the whole screen where [insets] says what the bar takes of it. */
@Composable
private fun ScreenContent(
    screen: CarScreen,
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    launcherHome: Boolean,
    insets: StageInsets,
    /** Where the app list lies over it, while it is open. */
    drawer: DashRect?,
) {
    val gutter = LocalCarDimens.current.gutter
    val place = if (insets == StageInsets()) Modifier.fillMaxSize() else with(LocalDensity.current) {
        Modifier.fillMaxSize().padding(insets.start.toDp(), insets.top.toDp(), insets.end.toDp(), insets.bottom.toDp())
    }
    val nav = state.mapAtEdges(LocalCarSkin.current.map, screen)
    if (nav != null) {
        val open = screen is CarScreen.App
        val stage = DashStage(nav, open, insets, state.layoutScreen, drawer) { m ->
            // The app as it is when open, so that both show the same surface. In a picture of the car no app runs: its map is drawn.
            if (state.preview && !open) navMap(nav, m) else appContent(nav, m)
        }
        Dashboard(state, actions, navMap, place, gutter, stage)
        return
    }
    when (screen) {
        CarScreen.Dashboard -> if (launcherHome) Launcher(state, actions, place) else Box(Modifier.fillMaxSize()) {
            Wallpaper(state, Modifier.fillMaxSize())
            Dashboard(state, actions, navMap, place, gutter)
        }
        CarScreen.Launcher -> Launcher(state, actions, place)
        is CarScreen.App -> {
            val app = state.app(screen.appId)
            val secondary = app?.let { state.app(state.secondaryAppId) }
            when {
                app != null && secondary != null -> SplitPane(app, secondary, state, actions, appContent, place)
                // The classic layout with a theme's own: cards beside the app.
                app != null && launcherHome && state.themeDashLayouts.isNotEmpty() -> AppWithCards(app, state, actions, appContent, navMap, place)
                app != null -> appContent(app, place)
                launcherHome -> Launcher(state, actions, place)
                else -> Dashboard(state, actions, navMap, place, gutter)
            }
        }
    }
}

/** How long focus may be nowhere (an app swapping its items) before it's put back into the content. */
private const val FOCUS_LOST_GRACE_MS = 150L
/** After a screen change, how often and how many times the content asks again for the focus. */
private const val SCREEN_FOCUS_RETRY_MS = 250L
private const val SCREEN_FOCUS_TRIES = 6
