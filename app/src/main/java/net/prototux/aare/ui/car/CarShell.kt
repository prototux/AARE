package net.prototux.aare.ui.car

import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.paint
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.host.templates.CarKeyboard
import net.prototux.aare.host.templates.CarTextField
import net.prototux.aare.host.templates.KeyboardMode
import net.prototux.aare.host.templates.KeyboardSink
import net.prototux.aare.media.Island
import net.prototux.aare.media.islandHide
import net.prototux.aare.media.islandShow
import kotlin.math.roundToInt
import net.prototux.aare.notify.PhoneGuidance
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTouchScale
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.SegmentFont
import net.prototux.aare.ui.theme.appIconFilter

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

// ---------------------------------------------------------------- split screen

/**
 * [primary] and [secondary] side by side with a draggable divider, [secondary] one of the kinds
 * [canOpenBeside] allows there. The pane touched last, or holding the knob's focus, gets Back.
 *
 * The divider is [carAdjustable] too: a knob or D-pad steps it from rest point to rest point.
 *
 * Dragging the divider only moves a handle drawn over the fixed layout; the panes themselves keep
 * [CarUiState.splitRatio] until the drag ends, so a hosted app's map surface resizes once (not on
 * every drag frame, which would otherwise tear it down and rebuild it dozens of times a second).
 */
@Composable
private fun SplitPane(
    primary: CarAppEntry,
    secondary: CarAppEntry,
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier) {
        // Too narrow for two usable panes (a rotation, a smaller mirrored display): show the
        // primary alone. The secondary stays remembered and returns once there's room again.
        if (!splitScreenFits(maxWidth)) { appContent(primary, Modifier.fillMaxSize()); return@BoxWithConstraints }
        val density = LocalDensity.current
        val totalWidth = maxWidth
        val restRatio = state.splitRatio
        // Where the finger has dragged the divider to (0..1), unclamped: the handle drawn on screen
        // stops at the minimum pane width, but releasing it near an edge must still close that pane
        // on any screen width, so the release is judged on the finger, not the clamped handle.
        var dragRatio by remember(totalWidth) { mutableStateOf<Float?>(null) }
        val handleRatio = dragRatio?.let { clampDragRatio(totalWidth, it) } ?: restRatio
        Row(Modifier.fillMaxSize()) {
            Box(
                Modifier.weight(restRatio).fillMaxHeight().focusGroup()
                    .onFocusChanged { if (it.hasFocus) actions.focusPane(CarPane.PRIMARY) }
                    .onTouched { actions.focusPane(CarPane.PRIMARY) },
            ) { CompositionLocalProvider(LocalInSplitPane provides true) { appContent(primary, Modifier.fillMaxSize()) } }
            Spacer(Modifier.width(SPLIT_DIVIDER_WIDTH))
            Box(
                Modifier.weight(1f - restRatio).fillMaxHeight().focusGroup()
                    .onFocusChanged { if (it.hasFocus) actions.focusPane(CarPane.SECONDARY) }
                    .onTouched { actions.focusPane(CarPane.SECONDARY) },
            ) {
                CompositionLocalProvider(LocalInSplitPane provides true) { appContent(secondary, Modifier.fillMaxSize()) }
                if (hasCloseButton(secondary.kind)) Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                    RoundIcon(Icons.Rounded.Close, stringResource(R.string.car_split_close), filled = false) { actions.closeSplit() }
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(((totalWidth - SPLIT_DIVIDER_WIDTH) * handleRatio).roundToPx(), 0) }
                .width(SPLIT_DIVIDER_WIDTH).fillMaxHeight()
                // The knob path: each step moves to the next rest point, committed like a drag.
                .carAdjustable(RoundedCornerShape(8.dp)) { step -> actions.commitSplitRatio(stepSplitRatio(restRatio, step)) }
                .pointerInput(totalWidth) {
                    detectDragGestures(
                        onDragStart = { dragRatio = restRatio },
                        onDrag = { _, drag ->
                            val usablePx = with(density) { (totalWidth - SPLIT_DIVIDER_WIDTH).toPx() }
                            dragRatio = ((dragRatio ?: restRatio) + drag.x / usablePx).coerceIn(0f, 1f)
                        },
                        onDragEnd = { dragRatio?.let(actions::commitSplitRatio); dragRatio = null },
                        onDragCancel = { dragRatio = null },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.width(3.dp).fillMaxHeight(0.4f).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.outlineVariant))
        }
    }
}

/** Calls [onTouch] for every finger put down here, before the content gets it and without taking it. */
internal fun Modifier.onTouched(onTouch: () -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) if (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.changedToDown() }) onTouch()
    }
}

// ---------------------------------------------------------------- rail

/**
 * The rail, laid out like Android Auto's taskbar: the voice button at the driver's end with the
 * menu button (the app grid on the home screen, home anywhere else) next to it, or the buttons
 * chosen for that end ([RailEndButton]), the apps in the
 * middle (navigation, media, phone, settings), the clock and the phone's status at the far end.
 */
@Composable
private fun Rail(state: CarUiState, actions: CarActions, horizontal: Boolean, area: DpSize) {
    // The "dark bar" setting: night colors for the rail even when the rest is in day colors.
    if (state.darkBar && !state.night) {
        // carBackdrop: a glass theme's rail is transparent, over its night backdrop here, not the day one.
        CarTheme(night = true) { Box(Modifier.carBackdrop()) { RailContent(state, actions, horizontal, area) } }
    } else {
        RailContent(state, actions, horizontal, area)
    }
}

/** What a side rail has room for besides the clock, bell, menu and mic, from [sideRailFit]. */
internal data class SideRailFit(val recentSlots: Int, val status: Boolean, val settings: Boolean, val phone: Boolean = true)

/**
 * Fits the side rail to its [height] inside the padding. Everything takes about 614 dp (clock and
 * bell 72, phone status and weather 54, the four apps 328, menu and mic 160), so on shorter screens
 * the phone status and weather go first, then Settings (the launcher has it), then Phone on 480 dp
 * screens (#269: it was cut off; calls still show their card, and the launcher and the steering
 * wheel's call button open it). Dropping items rather than shrinking them keeps every button a full
 * touch target. Those are [touchScale] times as many dp on a layout with a lower density
 * (`carTouchScale`), so the taller screen it gives doesn't hold more of them.
 */
internal fun sideRailFit(height: Dp, touchScale: Float = 1f) = (height / touchScale).let { room -> SideRailFit(
    // A recent app only on tall screens: what an 800 dp screen leaves inside the padding.
    recentSlots = if (room >= 768.dp) 1 else 0,
    status = room >= 614.dp,
    settings = room >= 560.dp,
    // Clock and bell 72, navigation, media and Phone 244, menu and mic 160.
    phone = room >= 476.dp,
) }

@Composable
private fun RailContent(state: CarUiState, actions: CarActions, horizontal: Boolean, area: DpSize) {
    val d = LocalCarDimens.current
    val nav = state.app(state.activeNavAppId)
    val media = state.app(state.activeMediaAppId)
    val phone = state.apps.firstOrNull { it.kind == CarAppKind.PHONE }
    val settings = state.apps.firstOrNull { it.kind == CarAppKind.SETTINGS }
    fun on(app: CarAppEntry?) = app != null && (state.screen == CarScreen.App(app.id) || state.secondaryAppId == app.id)
    // Long-press a rail app to put it in the second pane beside whatever is already open, when
    // split screen is on and the app is one [canOpenBeside] allows there. The rail (not the
    // launcher) because it's the one place reachable without leaving the app that's already open.
    fun beside(app: CarAppEntry?): (() -> Unit)? {
        val primaryId = (state.screen as? CarScreen.App)?.appId
        if (app == null || primaryId == null || app.id == primaryId || !state.splitScreenSetting || !canOpenBeside(app.kind)) return null
        return { actions.openBeside(app) }
    }
    // Like Android Auto's taskbar: the apps used last, besides the fixed ones (one on a side rail, for height).
    val fixed = setOfNotNull(nav?.id, media?.id, phone?.id, settings?.id)
    val recent = state.recentAppIds.filter { it !in fixed }.mapNotNull(state::app)
    // A bottom bar on a portrait screen is short of width (76 dp per button): fewer apps and no
    // weather there, the launcher has them all. Landscape bars keep everything.
    val touchScale = LocalCarTouchScale.current
    val tightBar = horizontal && area.height > area.width && area.width / touchScale < 800.dp
    val tighterBar = tightBar && area.width / touchScale < 640.dp
    // The compact rail setting: smaller icons and tighter gaps, so it shows the same things in less
    // room. The touch target never shrinks: 76 dp is the car-safety floor (glance and tap while
    // driving), so only what is drawn inside it, the gaps and the rail's margin around it get smaller.
    val compact = state.compactRail
    val scale = if (compact) 0.78f else 1f
    val touch = d.touchTarget
    val iconSize = d.iconSize * scale
    val logoSize = 48.dp * scale
    val railSize = if (compact) minOf(d.railWidth, d.touchTarget + 4.dp) else d.railWidth
    val outerPadding = if (compact) 10.dp else 16.dp
    val appSpacing = if (compact) 6.dp else 8.dp
    val appGap = (state.railSpacing ?: railGapDp(compact, horizontal)).dp
    // The apps chosen on the phone (Settings.bar.railApps), resolved against what's installed now; empty
    // (nothing chosen, or everything chosen is gone) falls back to the rail's built-in set below.
    val selfPackage = LocalContext.current.packageName
    val chosen = resolveRailApps(state.railApps, state.apps, selfPackage)
    val apps: @Composable (Int, Boolean, Boolean) -> Unit = if (chosen.isNotEmpty()) { _, _, _ ->
        chosen.forEach { app -> RailApp(app, Icons.Rounded.Apps, on(app), touch, iconSize, logoSize, onLongClick = beside(app)) { actions.openApp(app) } }
    } else { recentSlots, withSettings, withPhone ->
        RailApp(nav, Icons.Rounded.Map, on(nav), touch, iconSize, logoSize, onLongClick = beside(nav)) { nav?.let(actions::openApp) ?: actions.openLauncher() }
        RailApp(media, Icons.Rounded.MusicNote, on(media), touch, iconSize, logoSize, onLongClick = beside(media)) { media?.let(actions::openApp) ?: actions.openLauncher() }
        recent.take(recentSlots).forEach { app -> RailApp(app, Icons.Rounded.Apps, on(app), touch, iconSize, logoSize, onLongClick = beside(app)) { actions.openApp(app) } }
        phone?.takeIf { withPhone }?.let { RailApp(it, Icons.Rounded.Call, on(it), touch, iconSize, logoSize, onLongClick = beside(it)) { actions.openApp(it) } }
        settings?.takeIf { withSettings }?.let { RailApp(it, Icons.Rounded.Settings, on(it), touch, iconSize, logoSize, onLongClick = beside(it)) { actions.openApp(it) } }
    }
    val menu: @Composable () -> Unit = {
        // A long press: the layout switch (see DashLayoutSwitch), once there's a saved layout.
        val pick = if (state.canPickDashLayout()) ({ state.layoutSwitchPressed(actions) }) else null
        if (state.screen == CarScreen.Dashboard) RailButton(Icons.Rounded.Apps, stringResource(R.string.dash_menu_apps), false, touch, iconSize, onLongClick = pick) { actions.openLauncher() }
        else RailButton(Icons.Rounded.Home, stringResource(R.string.dash_menu_home), false, touch, iconSize, onLongClick = pick) { actions.goHome() }
    }
    val mic: @Composable () -> Unit = { MicButton(state.listening, touch, iconSize, stop = state.voiceButtonIsStop) { actions.assistant() } }
    val layouts: @Composable () -> Unit = {
        RailButton(Icons.Rounded.Dashboard, stringResource(R.string.rail_button_layouts), false, touch, iconSize) { state.layoutSwitchPressed(actions) }
    }
    // The driver's end, the corner first.
    val ends = state.railButtons.forDisplay(canPickLayout = state.canPickDashLayout(), stopNeeded = state.voiceButtonIsStop)
    val endButton: @Composable (RailEndButton) -> Unit = {
        when (it) { RailEndButton.MIC -> mic(); RailEndButton.APPS -> menu(); RailEndButton.LAYOUTS -> layouts() }
    }
    val bell = { state.apps.firstOrNull { it.kind == CarAppKind.NOTIFICATIONS }?.let(actions::openApp) }
    val container = MaterialTheme.colorScheme.surfaceContainerLowest
    // One poll of the phone's status for the whole rail: its battery widget and network icons share it.
    val phoneStatus = rememberPhoneStatus()
    // What the head unit draws itself (its clock, signal or battery) is left out of the rail.
    val railWidgets = state.railWidgets.filter {
        when (it) { RailWidget.CLOCK -> state.chrome.clock; RailWidget.BATTERY -> state.chrome.battery; else -> true }
    }
    if (horizontal) {
        Row(
            Modifier.fillMaxWidth().height(railSize).background(container).padding(horizontal = outerPadding).rotaryArea(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val driverEnd: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(appSpacing), verticalAlignment = Alignment.CenterVertically) {
                (if (state.driverOnRight) ends.asReversed() else ends).forEach { endButton(it) }
            } }
            // On a tight bar the weather gives up its spot first; the clock and battery stay.
            val widgets = if (tightBar) railWidgets - RailWidget.WEATHER else railWidgets
            val status: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                RailWidgets(widgets, state.weather.takeIf { state.weatherInBar }, phoneStatus, horizontal = true, spacing = 10.dp)
                if (state.chrome.phoneSignal) NetworkStatusIcons(phoneStatus)
                NotificationBell(state) { bell() }
            } }
            if (state.driverOnRight) status() else driverEnd()
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(appGap)) {
                    apps(if (tightBar) 0 else 2, !tighterBar, true)
                }
            }
            if (state.driverOnRight) driverEnd() else status()
        }
    } else {
        // Made for two buttons at the end: each one more takes its room from the rest, one fewer leaves it.
        val fit = sideRailFit(area.height - 32.dp - (touch + 8.dp) * (ends.size - 2), touchScale)
        Column(
            Modifier.fillMaxHeight().width(railSize).background(container).padding(vertical = outerPadding).rotaryArea(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Short on room: only the clock stays, the rest (and the network icons) give up their place.
            val widgets = if (fit.status) railWidgets else railWidgets.filter { it == RailWidget.CLOCK }
            RailWidgets(widgets, state.weather.takeIf { state.weatherInBar }, phoneStatus, horizontal = false, spacing = 6.dp)
            if (fit.status) {
                Spacer(Modifier.height(4.dp))
                if (state.chrome.phoneSignal) NetworkStatusIcons(phoneStatus)
            }
            NotificationBell(state) { bell() }
            // The apps are the only weighted child, so they are measured last and are the part that
            // gives up space: the end's buttons (Apps, the only way home on touch-only units) keep their size.
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(appGap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { apps(fit.recentSlots, fit.settings, fit.phone) }
            }
            ends.asReversed().forEachIndexed { i, button ->
                if (i > 0) Spacer(Modifier.height(8.dp))
                endButton(button)
            }
        }
    }
}

@Composable
internal fun Clock() {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000 - now % 1_000 + 5)
        }
    }
    // Hours and minutes only: "AM/PM" doesn't fit the rail, and the car shows the period anyway.
    val text = android.text.format.DateFormat.format(
        if (android.text.format.DateFormat.is24HourFormat(androidx.compose.ui.platform.LocalContext.current)) "H:mm" else "h:mm", now,
    ).toString()
    if (LocalCarTheme.current.segmentClock) SegmentClock(text)
    else Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
}

/**
 * The time on a seven-segment display: the lit digits over the unlit "88:88", as on an old digital
 * dashboard. 22 sp keeps "88:88" (3.5 em) inside the 96 dp side bar.
 */
@Composable
private fun SegmentClock(time: String) {
    val style = MaterialTheme.typography.titleMedium.copy(fontFamily = SegmentFont, fontSize = 22.sp, letterSpacing = 0.sp)
    val lit = MaterialTheme.colorScheme.onSurface
    Box(contentAlignment = Alignment.CenterEnd) {
        Text("88:88", style = style.copy(shadow = null), color = lit.copy(alpha = 0.12f), maxLines = 1)
        // "!" is the font's digit-wide blank: "9:41" becomes "!9:41", over "88:88".
        Text(time.padStart(5, '!'), style = style, color = lit, maxLines = 1)
    }
}

@Composable
private fun RailButton(
    icon: ImageVector, label: String, selected: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier.size(size).clip(MaterialTheme.shapes.medium).background(bg).carClickable(MaterialTheme.shapes.medium, onLongClick = onLongClick, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(iconSize))
    }
}

@Composable
private fun RailApp(
    app: CarAppEntry?, fallback: ImageVector, selected: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize, logoSize: Dp = 48.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    if (app?.icon == null) {
        // No custom icon to show "open beside" on; a rare fallback (an app without one at all).
        RailButton(fallback, app?.label ?: "", selected, size, iconSize, onClick = onClick)
        return
    }
    val ring = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Box(
        Modifier.size(size).clip(MaterialTheme.shapes.medium).background(ring).carClickable(MaterialTheme.shapes.medium,
            onLongClick = onLongClick, onLongClickLabel = stringResource(R.string.car_split_open_beside), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(app.icon.asImageBitmap(), app.label, Modifier.size(logoSize).clip(LocalCarTheme.current.appIcon), colorFilter = appIconFilter())
    }
}

@Composable
internal fun MicButton(
    listening: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize,
    /** The assistant is on and this button stops it (Settings.assistant.assistantStopStyle): red, with a stop icon. */
    stop: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = when { stop -> scheme.error; listening -> scheme.primary; else -> scheme.surfaceContainerHigh }
    val fg = when { stop -> scheme.onError; listening -> scheme.onPrimary; else -> scheme.primary }
    Box(
        Modifier.size(size).clip(CircleShape).background(bg).carClickable(CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (stop) Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.assistant_stop), tint = fg, modifier = Modifier.size(iconSize))
        else Icon(Icons.Rounded.Mic, contentDescription = stringResource(R.string.assistant_mic_label), tint = fg, modifier = Modifier.size(iconSize))
    }
}

// ---------------------------------------------------------------- dashboard

@Composable
internal fun Dashboard(
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
    /** The space around the cards by default; a layout's own Border replaces it (see dashSpacing). */
    padding: Dp,
) {
    val gutter = LocalCarDimens.current.gutter
    // Whether the OBD2 adapter is reading (the car card), without redrawing the dashboard on every reading.
    val obdReading by remember { net.prototux.aare.obdapp.ObdApp.snapshot.map { it.readings != null }.distinctUntilChanged() }.collectAsState(false)
    // Whether the car reports these, without redrawing the dashboard on every sample of its sensors.
    val hasSpeed by remember { CarData.state.map { it.speed != null }.distinctUntilChanged() }.collectAsState(CarData.state.value.speed != null)
    val hasVehicleData by remember { CarData.state.map { it.hasVehicleData() }.distinctUntilChanged() }.collectAsState(CarData.state.value.hasVehicleData())
    val hooks = LocalDashCardHooks.current
    // The map and the music always have something to show (a "where to?", "nothing playing").
    val hasContent: (String) -> Boolean = { id ->
        when (id) {
            DashCard.MAP.id, DashCard.MEDIA.id -> true
            DashCard.CALENDAR.id -> state.nextEvents.isNotEmpty()
            DashCard.NOTIFICATION.id -> state.history.isNotEmpty()
            DashCard.WEATHER.id -> state.weather != null
            DashCard.HOME.id -> !state.home.isEmpty
            DashCard.CAR.id -> obdReading
            DashCard.TRIP.id -> state.guiding()
            DashCard.CLOCK.id, DashCard.PHONE.id, DashCard.MONTH.id -> true
            DashCard.SPEED.id -> hasSpeed
            DashCard.VEHICLE.id -> hasVehicleData
            DashCard.QUEUE.id -> state.mediaQueue.isNotEmpty()
            DashCard.VISUALIZER.id -> state.nowPlaying?.playing == true && !state.drivingRestricted
            DashCard.VIDEO.id -> hooks.hasVideo()
            // One of the user's cards: while its file is there.
            else -> FaceCard.of(id)?.let { it.faceId in state.faces } == true
        }
    }
    // The user's cards are known while their file is there: a deleted one's place in a saved layout closes up.
    val known: (String) -> Boolean = { id -> DashCard.byId(id) != null || FaceCard.of(id)?.let { it.faceId in state.faces } == true }
    val ownCards = remember(state.faces) { state.faces.entries.associate { (id, spec) -> FaceCard(id).id to spec.name } }
    // The whole area, not padded by the caller: a layout's Border can be narrower than [padding], and
    // a card laid out past its parent's edge would be cut short and miss touches there.
    BoxWithConstraints(modifier) {
        val pad = padding.value
        val w = maxWidth.value - 2 * pad
        val h = maxHeight.value - 2 * pad
        val key = state.headUnitKey
        // The phone's layout editor draws at this size: the screen minus the rail and margins.
        // Remembered at the car's own density, so only measured there: the rail and margins don't
        // scale with the density, so this area can't be scaled back from it. A layout with its
        // own density is drawn at that size scaled (contentSizeAt). Nothing measured yet: scaled, for a start.
        val drawnAt = state.densityDpi
        val carDpi = state.carDensityDpi
        if (key != null && !state.preview) LaunchedEffect(key, w.roundToInt(), h.roundToInt(), drawnAt, carDpi) {
            val atCarDensity = drawnAt <= 0 || carDpi <= 0 || drawnAt == carDpi
            if (!atCarDensity && state.dashLayouts.forHeadUnit(key).contentWidthDp > 0) return@LaunchedEffect
            val k = if (atCarDensity) 1f else drawnAt.toFloat() / carDpi
            val next = state.dashLayouts.rememberContentSize(key, (w * k).roundToInt(), (h * k).roundToInt(), carDpi)
            if (next !== state.dashLayouts) actions.saveDashLayouts(next.toJson())
        }
        // The layout editor (opened from the car's settings) lays its controls over the same cards.
        // Its spacing: the layout's own gap and margin (see dashSpacing), the cards' room inside that margin.
        val editSpacing = if (state.editingLayout && key != null) state.dashLayouts.forHeadUnit(key).activeLayout
            .let { dashSpacing(it?.gapDp, it?.marginDp, gutter.value) } else null
        val editor = if (editSpacing != null && key != null)
            rememberDashEditor(state, actions, key, editSpacing.width(w), editSpacing.height(h), editSpacing.gapDp, hasContent) else null
        // The layout made for this car in the layout editor, if any and it still fits, every card in
        // its place (one with nothing to show says so: the user put it there); otherwise
        // the automatic one: the screen's shape decides, the user's cards in order (Settings >
        // Dashboard), as many as there is room for, the first getting the big space.
        // With the layout shelf open, the layout tried there (see DashLayoutShelf).
        val previewing = editor == null && key != null && state.layoutPickerOpen
        val custom = if (previewing) state.layoutPreviewId != null else state.dashboardCustom
        val store = if (previewing) state.dashLayouts.selectLayout(key!!, state.layoutPreviewId) else state.dashLayouts
        val automatic = defaultDashLayout(w, h, gutter.value, state.dashboardCards.map { it.id }, hasContent, mapBig = state.dashboardMapBig)
        // A layout only tried isn't drawn at its own density yet: whether its cards have room is asked at that one.
        val (fitW, fitH) = if (previewing) contentSizeAt(w, h, state.densityDpi, store.forHeadUnit(key!!).activeLayout.let { it?.densityDpi ?: state.carDensityDpi.takeIf { dpi -> dpi > 0 } })
            else w to h
        val saved = if (editor != null || key == null || !custom) null
            else store.resolveLayout(key, fitW, fitH, gutter.value, DISPLAY_MIN_SIZES, state.dashboardCards.map { it.id }, hasContent, known,
                emptyPolicy = EmptyCardPolicy.PER_CARD, mapBig = state.dashboardMapBig)
        val resolved = editor?.tree ?: saved?.root ?: automatic
        val spacing = editSpacing ?: saved?.layoutId?.let { id -> store.forHeadUnit(key!!).layouts.firstOrNull { it.id == id } }
            ?.let { dashSpacing(it.gapDp, it.marginDp, gutter.value) } ?: dashSpacing(null, null, gutter.value)
        val cw = spacing.width(w)
        val ch = spacing.height(h)
        // The corners and background of the layout shown (null: the theme's), which each card can override.
        val shownLayout = if (editor != null) editor.active
            else saved?.layoutId?.let { id -> store.forHeadUnit(key!!).layouts.firstOrNull { it.id == id } }
        val layoutCorner = shownLayout?.cornerDp
        val layoutColor = shownLayout?.cardColorArgb
        val layoutImage = shownLayout?.cardImageId
        val themeRadius = LocalCarDimens.current.cardRadius
        // A card set to hide when empty that always shows a little (the phone, between calls) shrinks to a strip
        // instead. Not in the editor, which shows every card at its size.
        val minimized = if (editor != null) emptySet() else resolved.leaves()
            .filter { it.hideWhenEmpty && it.shrinksWhenEmpty && state.call == null }.mapTo(HashSet()) { it.id }
        val tree = minimizeLeaves(resolved, minimized, cw, ch, spacing.gapDp)
        // The shelf open: the dashboard is laid out smaller, the screen's shape kept, to make room
        // for it under it or, on a very wide screen, beside it. Laid out, not drawn smaller: the
        // map is the navigation app's own surface, which a drawing transform doesn't move.
        val (shelfSide, shelfSize) = dashShelfSize(w, h, LocalCarTouchScale.current)
        val k = if (previewing) dashPreviewScale(shelfSide, shelfSize, w, h, pad, gutter.value) else 1f
        val gw = cw * k
        val gh = ch * k
        // The Border shrinks with the preview too, so it stays clear of the shelf.
        val ox = pad + spacing.inset * k + if (shelfSide) 0f else (cw - gw) / 2
        val oy = pad + spacing.inset * k + if (shelfSide) (ch - gh) / 2 else 0f
        val geometry = remember(tree, gw, gh, spacing) { layoutGeometry(tree, gw, gh, spacing.gapDp) }
        val primaryMap = tree.leaves().firstOrNull { it.cardId == DashCard.MAP.id }?.id
        // A saved layout's cards fit their text and controls to any size (see LocalDashFit). The
        // automatic layout draws them exactly as before the editor, a small screen's strip compact.
        val fit = editor != null || tree != automatic
        val strip = !fit && dashboardLayout(w, h, gutter.value) == DashLayout.NARROW && geometry.leaves.size > 1
        // The automatic dashboard only, with the setting on: the cards with no room take turns in its last place.
        val turns = if (editor != null || tree != automatic || !state.dashTakeTurns) emptyList()
            else dashboardTurns(state.dashboardCards.map { it.id }, tree.leaves().map { it.cardId }, hasContent)
        val big = geometry.leaves.maxByOrNull { it.rect.width * it.rect.height }?.leaf?.id
        // The shelf closing: the knob goes back to the card it was on (or into the cards).
        val cardsFocus = remember { FocusRequester() }
        val cardFocus = remember { HashMap<String, FocusRequester>() }
        var lastFocusedCard by remember { mutableStateOf<String?>(null) }
        var wasPreviewing by remember { mutableStateOf(false) }
        LaunchedEffect(previewing) {
            // Not when a ringing call closed it: the knob is on its buttons.
            if (wasPreviewing && !previewing && state.call?.ringing != true && !state.editingLayout && state.screen == CarScreen.Dashboard && CarFocusVisibility.keyInput) {
                withFrameNanos { }
                if (!state.editingLayout && state.screen == CarScreen.Dashboard && state.call?.ringing != true) {
                    val restored = lastFocusedCard?.let { cardFocus[it] }?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true
                    if (!restored) runCatching { cardsFocus.requestFocus() }
                }
            }
            wasPreviewing = previewing
        }
        // Only another layout moves the cards to their places (see morphFrom). Any other change, the
        // dashboard opening or a card with nothing to show going, is there at once.
        val shownNow = previewing to if (previewing) state.layoutPreviewId else state.activeDashLayoutId()
        val shownBefore = remember { arrayOf(shownNow) }
        val switching = editor == null && shownBefore[0] != shownNow
        SideEffect { shownBefore[0] = shownNow }
        Box(Modifier.fillMaxSize().focusRequester(cardsFocus).onFocusChanged { editor?.dashFocused = it.hasFocus }) {
            // All the cards side by side under one parent, keyed by card, the same with or without the
            // editor and from one layout to the next: moving or resizing one, opening the editor or
            // switching layouts doesn't re-create it, so the map card keeps the navigation app's
            // surface. A new layout moves each card from where it was (see morphFrom).
            val seen = HashMap<String, Int>()
            geometry.leaves.forEachIndexed { i, (leaf, rect) ->
                val n = (seen[leaf.cardId] ?: 0) + 1
                seen[leaf.cardId] = n
                val cardKey = "${leaf.cardId}#$n"
                key(cardKey) {
                    val slotFocus = remember { FocusRequester() }
                    DisposableEffect(cardKey) {
                        cardFocus[cardKey] = slotFocus
                        onDispose { if (cardFocus[cardKey] === slotFocus) cardFocus.remove(cardKey) }
                    }
                    // The card's own padding shrinks it inside its slot (smaller with the shelf's preview).
                    val card = rect.padded((leaf.padDp * k).roundToInt())
                    val placed = DashRect(card.left + ox, card.top + oy, card.width, card.height)
                    Box(
                        Modifier.snapTo(placed)
                            .focusRequester(slotFocus)
                            .onFocusChanged { if (it.hasFocus && !previewing) lastFocusedCard = cardKey }
                            .morphFrom(placed, switching).editorDrag(editor, leaf.id),
                    ) {
                        val corner = resolveCardCorner(leaf.cornerDp, layoutCorner)
                        val takesColor = cardTakesColor(leaf.cardId)
                        val image = rememberCardImage(resolveCardImage(leaf.imageId, layoutImage)?.takeIf { takesColor })
                        val color = if (!takesColor) null else
                            resolveCardTint(leaf.colorArgb, layoutColor, ownImage = leaf.imageId?.let(::validCardImageId) == true, hasImage = image != null)
                        CompositionLocalProvider(
                            LocalDashEditing provides (editor != null),
                            LocalDashFit provides fit,
                            LocalDashPreviewing provides previewing,
                            LocalCardShape provides cardShape(corner, themeRadius),
                            // A picture is shaded by the card's colour, or enough for its text to read.
                            LocalCardColor provides color,
                            LocalCardImage provides image,
                            LocalCardChannel provides leaf.channel,
                            LocalCardBars provides leaf.barColors,
                            LocalCardBorder provides leaf.borderArgb?.takeIf { leaf.borderDp > 0 }?.let { CardBorder(Color(it), (leaf.borderDp * k).dp) },
                            LocalCardArt provides (if (leaf.showArt && cardTakesArt(leaf.cardId)) leaf.artOpacity / 100f else 0f),
                            LocalCardInset provides cardInsets(corner, card.width, card.height),
                            LocalOwnCards provides ownCards,
                        ) {
                            // A strip too low for the full card (a small screen's second card) gets the compact one.
                            val compact = if (fit) card.height < 140f else strip && leaf.id != big
                            val shown = leaf.cards.filter(hasContent)
                            if (turns.isNotEmpty() && leaf.cardId == turns.first()) CardStack(
                                turns, turnsByItself(turns),
                                current = { state.dashTurnCard?.takeIf { it in turns } ?: turns.first() },
                                onCurrent = { state.dashTurnCard = it },
                                seconds = state.dashRotateSeconds, modifier = Modifier.fillMaxSize(),
                            ) { id, m -> DashSlot(id, primaryMap = false, state, actions, navMap, m, compact = compact) }
                            // A saved layout's slot: its card, or those sharing it that have something to show.
                            else if (shown.isNotEmpty()) {
                                // The art goes by the card showing, not by the slot's first.
                                val slot: @Composable (String, Modifier) -> Unit = { id, m ->
                                    CompositionLocalProvider(LocalCardArt provides (if (leaf.showArt && cardTakesArt(id)) leaf.artOpacity / 100f else 0f)) {
                                        DashSlot(id, leaf.id == primaryMap, state, actions, navMap, m, compact = compact)
                                    }
                                }
                                if (shown.size == 1) slot(shown[0], Modifier.fillMaxSize())
                                else CardStack(
                                    shown, turnsByItself(shown),
                                    current = { state.dashSlotCards[leaf.id]?.takeIf { it in shown } ?: shown.first() },
                                    onCurrent = { state.dashSlotCards[leaf.id] = it },
                                    // Not while editing: the cards would change under the editor's veil.
                                    seconds = if (editor != null) 0 else leaf.rotateSeconds, modifier = Modifier.fillMaxSize(), card = slot,
                                )
                            }
                            // A calendar kept on screen with nothing today: the coming week's first event, else "No events".
                            else if (leaf.cardId == DashCard.CALENDAR.id && state.laterEvents.isNotEmpty())
                                Card(Modifier.fillMaxSize()) { CalendarAgendaCard(state.laterEvents, actions::navigateTo, actions::dismissEvent, Modifier.fillMaxSize()) }
                            else EmptyCard(leaf.cardId, Modifier.fillMaxSize())
                        }
                        if (editor != null) EditorVeil(editor, leaf, i, card, geometry)
                    }
                }
            }
            if (editor != null) CompositionLocalProvider(LocalOwnCards provides ownCards) { EditorOverlay(editor, geometry, ox, pad) }
        }
        if (editor == null && key != null) {
            // The shelf docks to the screen's edge, like a tab pulled out; the name keeps the dashboard's margin.
            DashLayoutShelf(state, actions, w, h, automatic)
            Box(Modifier.fillMaxSize().padding(padding)) { DashLayoutName(state, actions) }
        }
    }
}

/**
 * Lays a card out at [rect] (dp) on whole pixels: each edge is rounded once, so a card's right edge
 * is the next one's left edge. With offset and size rounded apart, two cards with no gap can leave
 * a pixel between them, or overlap by one.
 */
private fun Modifier.snapTo(rect: DashRect): Modifier = layout { measurable, _ ->
    val (l, w) = snapSpan(rect.left, rect.width, density)
    val (t, h) = snapSpan(rect.top, rect.height, density)
    val placeable = measurable.measure(Constraints.fixed(w.coerceAtLeast(0), h.coerceAtLeast(0)))
    layout(placeable.width, placeable.height) { placeable.placeRelative(l, t) } // mirrored in right-to-left, as offset was
}

/** A span of [lengthDp] from [startDp], in whole pixels: (start, length), each edge rounded once. */
internal fun snapSpan(startDp: Float, lengthDp: Float, density: Float): Pair<Int, Int> {
    val start = (startDp * density).roundToInt()
    return start to ((startDp + lengthDp) * density).roundToInt() - start
}

/** A card's move into a new layout: it's laid out at once at [rect], and drawn sliding and scaling there from its old place. */
private class CardMorph(appears: Boolean) {
    var last: DashRect? = null
    var from: DashRect? = null
    var target: DashRect? by mutableStateOf(null)
    val t = Animatable(1f)
    val appear = Animatable(if (appears) 0f else 1f)
}

/** Moves a card to [rect] from where it was, or fades a new one in, when that comes with a switch of layouts ([switching]). */
@Composable
private fun Modifier.morphFrom(rect: DashRect, switching: Boolean): Modifier {
    val m = remember { CardMorph(appears = switching) }
    if (m.last != rect) { m.from = if (switching) m.last else null; m.last = rect }
    LaunchedEffect(Unit) { if (m.appear.value < 1f) m.appear.animateTo(1f, tween(LAYOUT_MORPH_MS)) }
    LaunchedEffect(rect) {
        if (m.from == null) { m.target = rect; return@LaunchedEffect }
        m.t.snapTo(0f)
        m.target = rect
        m.t.animateTo(1f, tween(LAYOUT_MORPH_MS, easing = FastOutSlowInEasing))
        m.from = null
    }
    return graphicsLayer {
        val a = m.appear.value
        alpha = a
        val f = m.from
        // Until the move starts (the first frame at the new place), still drawn at the old one.
        val t = if (f == null) 1f else if (m.target == rect) m.t.value else 0f
        transformOrigin = TransformOrigin(0f, 0f)
        val grow = 0.94f + 0.06f * a
        if (f == null || t >= 1f || rect.width <= 0f || rect.height <= 0f) { scaleX = grow; scaleY = grow; return@graphicsLayer }
        scaleX = (f.width / rect.width + (1f - f.width / rect.width) * t) * grow
        scaleY = (f.height / rect.height + (1f - f.height / rect.height) * t) * grow
        translationX = ((f.left - rect.left) * (1f - t)).dp.toPx()
        translationY = ((f.top - rect.top) * (1f - t)).dp.toPx()
    }
}

/** One dashboard card in its slot ([modifier] sizes it); [compact] for a thin strip. */
@Composable
private fun DashSlot(
    cardId: String,
    /** The first map card: it shows the navigation app (there is one map surface); another shows a plain tile. */
    primaryMap: Boolean,
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
    compact: Boolean,
) {
    when (DashCard.byId(cardId)) {
        // One of the user's cards (nothing for an id from a later version).
        null -> FaceCard.of(cardId)?.let { state.faces[it.faceId] }?.let { spec ->
            val background = !slotHasBackground()
            Card(modifier) { FaceView(spec, state, Modifier.fillMaxSize(), background) }
        }
        DashCard.MAP -> if (primaryMap) NavCard(state, actions, navMap, modifier) else Card(modifier, onClick = { state.app(state.activeNavAppId)?.let(actions::openApp) }) {
            Box(Modifier.fillMaxSize().padding(cardPadding(16.dp)), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.dash_layout_map_elsewhere), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DashCard.MEDIA -> MediaCard(state, actions, compact = compact, modifier = modifier)
        DashCard.CALENDAR -> state.nextEvents.takeIf { it.isNotEmpty() }?.let { events ->
            Card(modifier) { CalendarAgendaCard(events, actions::navigateTo, actions::dismissEvent, Modifier.fillMaxSize()) }
        }
        DashCard.NOTIFICATION -> state.history.firstOrNull()?.let { latest ->
            Card(modifier, onClick = { state.apps.firstOrNull { it.kind == CarAppKind.NOTIFICATIONS }?.let(actions::openApp) }) {
                LatestNotification(latest, state.drivingRestricted)
            }
        }
        DashCard.WEATHER -> state.weather?.let { weather -> Card(modifier) { WeatherCard(weather) } }
        DashCard.HOME -> if (!state.home.isEmpty) Card(modifier) {
            HomeCard(state.home, actions, compact, onOpen = { state.apps.firstOrNull { it.kind == CarAppKind.HOME }?.let(actions::openApp) })
        }
        DashCard.CAR -> {
            val obd by net.prototux.aare.obdapp.ObdApp.snapshot.collectAsState()
            if (obd.readings != null) Card(modifier, onClick = { state.apps.firstOrNull { it.kind == CarAppKind.OBD }?.let(actions::openApp) }) {
                net.prototux.aare.ui.car.obd.ObdDashCard(obd, compact)
            }
        }
        DashCard.TRIP -> TripCard(state, actions, compact, modifier)
        DashCard.CLOCK -> ClockCard(state, modifier)
        DashCard.PHONE -> PhoneCard(state, actions, modifier)
        DashCard.SPEED -> SpeedCard(CarData.state.collectAsState().value, modifier)
        DashCard.VEHICLE -> VehicleCard(CarData.state.collectAsState().value, modifier)
        DashCard.QUEUE -> QueueCard(state, actions, modifier)
        DashCard.VISUALIZER -> VisualizerCard(state, actions, modifier)
        DashCard.MONTH -> MonthCard(modifier)
        DashCard.VIDEO -> Card(modifier) { LocalDashCardHooks.current.video(Modifier.fillMaxSize()) }
    }
}

/** True inside the layout editor: the cards are shown but not used, so they aren't knob panes. */
internal val LocalDashEditing = staticCompositionLocalOf { false }

/**
 * True on a saved layout (and in the editor), where a card can be any size: its text shrinks to
 * fit and a narrow card tightens up. False on the automatic layout, which draws the cards exactly
 * as it always has.
 */
internal val LocalDashFit = staticCompositionLocalOf { false }

/** True while the layout shelf previews layouts on the dashboard (see DashLayoutShelf). */
internal val LocalDashPreviewing = staticCompositionLocalOf { false }

/**
 * A card with nothing to show now (no event, no notification): in the layout editor, so it can be
 * moved; and on a saved layout where every card is empty, so the dashboard isn't blank.
 */
@Composable
private fun EmptyCard(cardId: String, modifier: Modifier) = Card(modifier) {
    // Some cards say why they're empty; the rest say there's nothing now.
    val message = when (cardId) {
        DashCard.VEHICLE.id -> R.string.dash_vehicle_none
        DashCard.TRIP.id -> R.string.dash_trip_none
        DashCard.QUEUE.id -> R.string.dash_queue_empty
        DashCard.CAR.id -> R.string.dash_car_none
        DashCard.VIDEO.id -> R.string.dash_video_none
        DashCard.CALENDAR.id -> R.string.dash_no_events
        else -> R.string.common_nothing_to_show
    }
    Column(Modifier.fillMaxSize().padding(cardPadding(12.dp)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        FitText(cardName(cardId), MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, minSize = 12.sp)
        FitText(stringResource(message), MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center, minSize = 11.sp, maxLines = 3)
    }
}

/**
 * A dashboard card. On a car with a rotary knob, whenever focus enters the card's area (a tilt,
 * a turn on a turn-only knob, or focus returning to the dashboard) the card glows for
 * [CARD_GLOW_MS] (or until the next turn or tilt), then the focus ring on the focused item—or on
 * the card itself when it's a single clickable item—stays visible. Cards with nothing focusable
 * stay non-focusable, and touch or D-pad-only head units keep the plain focus ring with no glow.
 */
@Composable
internal fun Card(modifier: Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val r = LocalCarDimens.current.cardRadius
    // On the dashboard, the card's corners as set in its layout (the theme's unless changed).
    val shape = LocalCardShape.current ?: RoundedCornerShape(r)
    val border = LocalCarTheme.current.cardBorder
    // A background of its own (the layout editor's): the theme's surfaces and text follow it (cardScheme).
    val own = LocalCardColor.current
    val image = LocalCardImage.current
    val ownBorder = LocalCardBorder.current
    val picture = remember(image) { image?.let(::BitmapPainter) }
    val editing = LocalDashEditing.current
    // Under the layout shelf's preview the cards are only looked at: no glow, no knob area (the shelf has the knob).
    val previewing = LocalDashPreviewing.current && CarFocusVisibility.rotary
    var focusState by remember { mutableStateOf(CardFocusState()) }
    var expiredGlowId by remember { mutableIntStateOf(0) }
    LaunchedEffect(focusState.glowId, CarFocusVisibility.keyInput, editing) {
        val id = focusState.glowId
        if (id == 0 || focusState.landedOn < 0) return@LaunchedEffect
        if (!CarFocusVisibility.keyInput || editing) { expiredGlowId = id; return@LaunchedEffect }
        delay(CARD_GLOW_MS)
        expiredGlowId = id
    }
    val savedLayout = LocalDashFit.current
    val glowing by remember(editing, savedLayout, previewing) {
        derivedStateOf {
            !previewing && cardShouldGlow(
                rotary = CarFocusVisibility.rotary,
                savedLayout = savedLayout,
                keyInput = CarFocusVisibility.keyInput,
                editing = editing,
                fresh = focusState.glowId != expiredGlowId,
                landedOn = focusState.landedOn,
                knobMoves = CarFocusVisibility.knobMoves,
            )
        }
    }
    val glow by animateFloatAsState(if (glowing) 1f else 0f, tween(if (glowing) 120 else 350), label = "cardGlow")
    val color = MaterialTheme.colorScheme.primary
    CompositionLocalProvider(LocalCardGlowing provides (glowing || previewing)) {
        Box(
            modifier
                .onFocusChanged {
                    focusState = nextCardFocusState(
                        current = focusState,
                        hasFocus = it.hasFocus,
                        knobMoves = CarFocusVisibility.knobMoves,
                        rotary = CarFocusVisibility.rotary,
                        wrapping = RotaryAreas.wrapping,
                        editing = editing,
                    )
                }
                // Its own knob area: turning stays on the card's buttons, a tilt goes to the next card.
                .let { if (previewing) it else it.rotaryArea() }
                .clip(shape)
                .let { if (picture != null) it.paint(picture, sizeToIntrinsics = false, contentScale = ContentScale.Crop) else it }
                .background(own ?: MaterialTheme.colorScheme.surfaceContainer)
                .let { if (border > 0.dp && ownBorder == null) it.border(border, MaterialTheme.colorScheme.outline, shape) else it }
                .carClickable(shape, card = true, onClick = onClick)
                .drawWithContent {
                    drawContent()
                    // Its own line, over the content and under the focus ring (half the stroke is clipped off).
                    if (ownBorder != null) drawOutline(shape.createOutline(size, layoutDirection, this), ownBorder.color, style = Stroke(ownBorder.width.toPx() * 2))
                    if (glow > 0f) {
                        val outline = shape.createOutline(size, layoutDirection, this)
                        drawOutline(outline, color.copy(alpha = 0.14f * glow))
                        // Half of the stroke is clipped off: 4 dp inside the card's edge.
                        drawOutline(outline, color.copy(alpha = glow), style = Stroke(8.dp.toPx()))
                    }
                },
        ) {
            CompositionLocalProvider(LocalCardShape provides null, LocalCardOutline provides shape, LocalCardColor provides null, LocalCardImage provides null, LocalCardBorder provides null) {
                // One branch either way, so dragging the opacity doesn't re-create the card's content.
                val scheme = MaterialTheme.colorScheme
                val cardScheme = remember(scheme, own) { own?.let { cardScheme(scheme, it) } ?: scheme }
                MaterialTheme(colorScheme = cardScheme) {
                    CompositionLocalProvider(LocalContentColor provides cardScheme.onSurface) { content() }
                }
            }
        }
    }
}

@Composable
private fun NavCard(state: CarUiState, actions: CarActions, navMap: @Composable (CarAppEntry, Modifier) -> Unit, modifier: Modifier) {
    val nav = state.app(state.activeNavAppId)
    val guidance = state.phoneGuidance
    Card(modifier) {
        if (guidance != null) {
            GuidanceCard(guidance)
        } else if (nav != null && nav.kind == CarAppKind.STANDALONE) {
            StandaloneNavCard(nav, actions)
        } else if (nav != null) {
            navMap(nav, Modifier.fillMaxSize())
        } else {
            val navApps = state.apps.filter { it.isNavigation }
            Column(Modifier.fillMaxSize().padding(cardPadding(28.dp)), verticalArrangement = Arrangement.Center) {
                Icon(Icons.Rounded.Map, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(16.dp))
                Text(if (navApps.isEmpty()) stringResource(R.string.nav_dashboard_no_app_title) else stringResource(R.string.nav_dashboard_where_to), style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (navApps.isEmpty()) stringResource(R.string.nav_dashboard_install_hint) else stringResource(R.string.nav_dashboard_choose_app),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    navApps.take(4).forEach { app -> AppChip(app) { actions.openApp(app) } }
                }
            }
        }
    }
}

/**
 * A phone navigation app launched on the car screen has one virtual display, owned by its full-screen
 * view: a second one on the dashboard would restart the app (and its route) on every switch. The
 * card offers to open it instead; its directions show here once it posts them (see [GuidanceCard]).
 */
@Composable
private fun StandaloneNavCard(nav: CarAppEntry, actions: CarActions) {
    Column(Modifier.fillMaxSize().padding(cardPadding(28.dp)), verticalArrangement = Arrangement.Center) {
        Icon(Icons.Rounded.Map, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.nav_dashboard_where_to), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.nav_dashboard_standalone_hint, nav.label), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(20.dp))
        AppChip(nav) { actions.openApp(nav) }
    }
}

/** Directions from a navigation app running on the phone (Google Maps, Waze…), from its notification. */
@Composable
private fun GuidanceCard(g: PhoneGuidance) {
    Column(Modifier.fillMaxSize().padding(cardPadding(28.dp)), verticalArrangement = Arrangement.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            g.arrow?.let { arrow ->
                Image(arrow.asImageBitmap(), null, Modifier.size(112.dp),
                    colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface, BlendMode.SrcIn))
                Spacer(Modifier.width(24.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(g.primary, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (g.secondary.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(g.secondary, style = MaterialTheme.typography.headlineSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (g.detail.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text(g.detail, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.nav_guidance_on_phone, g.appLabel), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AppChip(app: CarAppEntry, onClick: () -> Unit) {
    Row(
        Modifier.height(64.dp).clip(MaterialTheme.shapes.extraLarge).background(MaterialTheme.colorScheme.secondaryContainer)
            .carClickable(MaterialTheme.shapes.extraLarge, onClick = onClick).padding(start = 10.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app, 44)
        Spacer(Modifier.width(12.dp))
        Text(app.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
fun AppIcon(app: CarAppEntry, sizeDp: Int) {
    Box(contentAlignment = Alignment.BottomEnd) {
        if (app.id == LIST_BACK) {
            Box(Modifier.size(sizeDp.dp).clip(LocalCarTheme.current.appIcon).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, app.label, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size((sizeDp * 0.56f).dp))
            }
        } else if (app.icon != null) {
            Image(app.icon.asImageBitmap(), app.label, Modifier.size(sizeDp.dp).clip(LocalCarTheme.current.appIcon), colorFilter = appIconFilter())
        } else {
            Box(Modifier.size(sizeDp.dp).clip(LocalCarTheme.current.appIcon).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text(app.label.take(1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        // A corner badge marks an ordinary phone app (not an Android Auto one), so a NewPipe that
        // appears both as its car app and as a launched phone app is told apart at a glance.
        if (app.kind == CarAppKind.STANDALONE) {
            Box(
                Modifier.size((sizeDp * 0.36f).dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary)
                    .border((sizeDp * 0.03f).dp, MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Smartphone, stringResource(R.string.standalone_not_native),
                    tint = MaterialTheme.colorScheme.onTertiary, modifier = Modifier.size((sizeDp * 0.22f).dp))
            }
        }
    }
}

/** What the host draws behind the dashboard's media card (the visualizer), or null for nothing. */
val LocalMediaCardBackdrop = staticCompositionLocalOf<(@Composable (modifier: Modifier) -> Unit)?> { null }

@Composable
private fun MediaCard(state: CarUiState, actions: CarActions, compact: Boolean, modifier: Modifier) {
    val np = state.nowPlaying
    val media = state.app(np?.appId ?: state.activeMediaAppId)
    // With the setting on and parked, the buttons float as an island that sinks away when idle while playing, as on now
    // playing: the knob or a new track brings it back, and so does a tap while it's down (the next
    // tap opens the player). Paused, it stays up. Without the visualizer behind it, the title and
    // progress bar sink with it. While driving the buttons stay fixed so pausing is always one tap.
    val backdrop = LocalMediaCardBackdrop.current
    var wokeAt by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
    var awake by remember { mutableStateOf(true) }
    var hasIsland by remember { mutableStateOf(false) }
    LaunchedEffect(np?.title, np?.playing) { wokeAt = android.os.SystemClock.elapsedRealtime() }
    // Knob and keys only: a touch's down would wake it before the tap could tell it was asleep.
    LaunchedEffect(CarFocusVisibility.inputAt) {
        if (CarFocusVisibility.inputAt != 0L && CarFocusVisibility.keyInput) wokeAt = android.os.SystemClock.elapsedRealtime()
    }
    LaunchedEffect(wokeAt) {
        awake = true
        delay(CARD_ISLAND_MS)
        awake = false
    }
    val open = { media?.let(actions::openApp) ?: actions.openLauncher() }
    Card(modifier, onClick = {
        if (hasIsland && !state.drivingRestricted && !cardIslandUp(awake, np?.playing == true)) wokeAt = android.os.SystemClock.elapsedRealtime() else open()
    }) { BoxWithConstraints(Modifier.fillMaxSize()) {
        // A narrow card (a saved layout): less padding and smaller art. The buttons keep their full
        // size: without room for three, only play/pause shows.
        val narrow = LocalDashFit.current && !compact && maxWidth < 280.dp
        val touch = LocalCarDimens.current.touchTarget
        // A low card (800x480 with three cards): the cover row goes, as the buttons, last in the
        // column, would be squeezed instead. The cover still shows behind the card. The island is 8 dp
        // taller than the plain buttons: counted while driving too, so the card doesn't change then.
        val low = !compact && mediaCardLow(maxHeight, if (state.mediaCardButtonsSink) touch + 8.dp else touch)
        val pad = cardPad(if (low) 12.dp else if (narrow) 14.dp else 24.dp)
        val contentWidth = maxWidth - pad * 2
        val skips = mediaSkipsFit(contentWidth, touch)
        val island = mediaCardUsesIsland(
            chosen = state.mediaCardButtonsSink,
            driving = state.drivingRestricted,
            compact = compact,
            narrow = narrow,
            hasNowPlaying = np != null,
            skipsFit = skips,
            contentWidth = contentWidth,
            touch = touch,
        )
        SideEffect { hasIsland = island }
        val up = cardIslandUp(awake, np?.playing == true)
        // The island's animation, here so the title and progress can follow it down (see CardIsland).
        val unfold = remember { Animatable(1f) }
        val rise = remember { Animatable(1f) }
        LaunchedEffect(up) { if (up) islandShow(rise, unfold) else islandHide(rise, unfold) }
        if (np?.art != null && !compact) {
            Image(np.art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainer))))
        }
        // Behind the text and buttons: the lower half of a full card, the whole of a compact one.
        backdrop?.let { drawBackdrop ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                drawBackdrop(if (compact) Modifier.fillMaxSize() else Modifier.fillMaxWidth().fillMaxHeight(0.5f))
            }
        }
        val content: @Composable () -> Unit = {
            if (np != null) {
                CardText(np.title, MaterialTheme.typography.titleMedium, minSize = 12.sp)
                CardText(np.subtitle, MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, minSize = 11.sp)
            } else {
                CardText(media?.label ?: stringResource(R.string.media_fallback_label), MaterialTheme.typography.titleMedium, minSize = 12.sp, ellipsis = false)
                CardText(stringResource(R.string.media_nothing_playing), MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, minSize = 11.sp, ellipsis = false)
            }
        }
        if (compact) {
            Row(Modifier.fillMaxSize().padding(cardPadding(16.dp, 0.dp)), verticalAlignment = Alignment.CenterVertically) {
                Art(np, 80)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) { content() }
                MediaButtons(np, actions)
            }
        } else {
            Column(Modifier.fillMaxSize().padding(pad)) {
                if (!low) Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(np, if (narrow) 56 else 72)
                    Spacer(Modifier.width(if (narrow) 10.dp else 16.dp))
                    if (media != null) AppIcon(media, if (narrow) 24 else 28)
                }
                Spacer(Modifier.weight(1f))
                // No visualizer behind them: the title and progress bar sink to the bottom with the
                // island, instead of sitting over the empty space it leaves.
                val gap = if (narrow) 8.dp else 12.dp
                val follow = island && backdrop == null
                val drop = with(LocalDensity.current) { (touch + 8.dp + gap).toPx() }
                Column(Modifier.offset { IntOffset(0, if (follow) ((1f - rise.value).coerceIn(0f, 1f) * drop).roundToInt() else 0) }) {
                content()
                Spacer(Modifier.height(gap))
                if (np != null && np.durationMs > 0) {
                    var now by remember { mutableLongStateOf(android.os.SystemClock.elapsedRealtime()) }
                    LaunchedEffect(np.playing, np.updatedAtMs) {
                        now = android.os.SystemClock.elapsedRealtime()
                        while (np.playing) {
                            delay(500)
                            now = android.os.SystemClock.elapsedRealtime()
                        }
                    }
                    LinearProgressIndicator(
                        progress = { mediaProgress(np.positionMs, np.durationMs, np.playing, np.updatedAtMs, now) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    )
                    Spacer(Modifier.height(gap))
                }
                }
                if (island) {
                    CardIsland(np, actions, touch, unfold, rise, Modifier.fillMaxWidth())
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { MediaButtons(np, actions, skips = skips) }
                }
            }
        }
    } }
}

/**
 * Whether the dashboard's media card floats its controls as an [Island]: if [chosen] (a setting, off
 * by default: the buttons are always there), parked (never while
 * driving, so pause stays one tap), on a non-compact non-narrow card with a track loaded and room
 * for all three full-size buttons plus the pill's padding. With or without the visualizer behind it.
 */
internal fun mediaCardUsesIsland(
    chosen: Boolean,
    driving: Boolean,
    compact: Boolean,
    narrow: Boolean,
    hasNowPlaying: Boolean,
    skipsFit: Boolean,
    contentWidth: Dp,
    touch: Dp,
): Boolean = chosen && !driving && !compact && !narrow && hasNowPlaying && skipsFit &&
    contentWidth >= touch * 3 + CARD_ISLAND_EXTRA_WIDTH

/** Whether the media card's island is up: for a while after input, and all the time while paused (the visualizer has nothing to show then). */
internal fun cardIslandUp(awake: Boolean, playing: Boolean): Boolean = awake || !playing

/** Extra width needed by [CardIsland] over 3 × touchTarget (8 dp larger center button + 40 dp pill side padding). */
private val CARD_ISLAND_EXTRA_WIDTH = 48.dp

/** The media card's buttons as a floating island ([Island]), as [unfold] and [rise] animate it (see MediaCard). Keeps its height either way. */
@Composable
private fun CardIsland(np: NowPlaying?, actions: CarActions, size: Dp, unfold: Animatable<Float, *>, rise: Animatable<Float, *>, modifier: Modifier) {
    Box(modifier.height(size + 8.dp), contentAlignment = Alignment.Center) {
        Island(
            unfold = { unfold.value }, rise = { rise.value }, fromTop = false,
            pillHeight = size, centerSize = size + 8.dp,
            pillColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.85f),
            start = { RoundIcon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), filled = false, size = size) { actions.mediaPrevious() } },
            center = {
                RoundIcon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.media_action_play_pause), filled = true, size = size + 8.dp) { actions.mediaPlayPause() }
            },
            end = { RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false, size = size) { actions.mediaNext() } },
        )
    }
}

/** How long the media card's island stays up after the last input or track change, as on now playing. */
private const val CARD_ISLAND_MS = 4_000L

@Composable
private fun Art(np: NowPlaying?, sizeDp: Int) {
    val shape = MaterialTheme.shapes.small
    if (np?.art != null) {
        Image(np.art.asImageBitmap(), null, Modifier.size(sizeDp.dp).clip(shape), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.size(sizeDp.dp).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size((sizeDp / 2).dp))
        }
    }
}

@Composable
private fun MediaButtons(np: NowPlaying?, actions: CarActions, skips: Boolean = true) {
    if (skips) RoundIcon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), filled = false) { actions.mediaPrevious() }
    RoundIcon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.media_action_play_pause), filled = true) { actions.mediaPlayPause() }
    if (skips) RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false) { actions.mediaNext() }
}

/** Whether previous, play/pause and next all fit across [width] at full touch size [touch]; else only play/pause shows. */
internal fun mediaSkipsFit(width: Dp, touch: Dp): Boolean = width >= touch * 3

/** Whether a media card of [height] has no room for its cover row above the text, the progress and full-size buttons. */
internal fun mediaCardLow(height: Dp, touch: Dp): Boolean = height < MEDIA_CARD_ABOVE_BUTTONS + touch

/** The full card without its buttons: 48 dp of padding, the cover's 72, about 62 of text, and 30 of progress bar and gaps. */
private val MEDIA_CARD_ABOVE_BUTTONS = 212.dp

@Composable
fun RoundIcon(icon: ImageVector, label: String, filled: Boolean, size: Dp = LocalCarDimens.current.touchTarget, onClick: () -> Unit) {
    val d = LocalCarDimens.current
    val bg = if (filled) MaterialTheme.colorScheme.primary else Color.Transparent
    val fg = if (filled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val iconSize = if (size >= d.touchTarget) d.iconSize else d.iconSize * (size / d.touchTarget)
    Box(Modifier.size(size).clip(CircleShape).background(bg).carClickable(CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = fg, modifier = Modifier.size(iconSize))
    }
}

// ---------------------------------------------------------------- launcher

/** The launcher's search box: apps matching [query] by label, case-insensitive; all of them when blank. */
internal fun filterLauncherApps(apps: List<CarAppEntry>, query: String): List<CarAppEntry> =
    if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }

@Composable
internal fun Launcher(state: CarUiState, actions: CarActions, modifier: Modifier) = AppListBackdrop(state, modifier) { LauncherContent(state, actions, it) }

@Composable
private fun LauncherContent(state: CarUiState, actions: CarActions, modifier: Modifier) {
    var query by remember { mutableStateOf("") }
    var keyboardWanted by remember { mutableStateOf(false) }
    val keyboard = keyboardWanted && !state.drivingRestricted
    // The keyboard is parked-only, like every other car keyboard (SearchTemplateView): driving
    // starting mid-search hides it, but the typed filter stays so results don't jump as it closes.
    LaunchedEffect(state.drivingRestricted) { if (state.drivingRestricted) keyboardWanted = false }
    val apps = filterLauncherApps(state.launcherApps, query)
    // The list has the whole screen, and the search a button in its corner until it's used.
    if (state.appListStyle == AppListStyle.LIST && query.isEmpty() && !keyboard) {
        Box(modifier) {
            AppList(apps, state.appListLook, actions::openApp, onBack = if (launcherHasBack(state.layout)) actions::goHome else null)
            if (!state.drivingRestricted) Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                RoundIcon(Icons.Rounded.Search, stringResource(R.string.launcher_search_hint), filled = false) { keyboardWanted = true }
            }
        }
        return
    }
    Column(modifier) {
        CarTextField(
            value = query,
            hint = stringResource(R.string.launcher_search_hint),
            editing = keyboard,
            onFocus = { if (!state.drivingRestricted) keyboardWanted = true },
            onClear = { query = "" },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            leadingIcon = Icons.Rounded.Search,
        )
        if (keyboard) {
            val sink = remember {
                object : KeyboardSink {
                    override fun type(text: String) { query += text }
                    override fun backspace() { if (query.isNotEmpty()) query = query.dropLast(1) }
                    override fun submit() { keyboardWanted = false }
                    override fun hide() { keyboardWanted = false }
                }
            }
            CarKeyboard(KeyboardMode.Text, sink, Icons.Rounded.Search)
        }
        if (state.appListStyle == AppListStyle.LIST) {
            AppList(apps, state.appListLook, actions::openApp, Modifier.weight(1f))
            return@Column
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (apps.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.common_no_items), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Already in the user's order (CarRuntime.applyApps).
            items(apps, key = { it.id }) { app ->
                Column(
                    Modifier.clip(MaterialTheme.shapes.medium).carClickable(MaterialTheme.shapes.medium) { actions.openApp(app) }.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppIcon(app, 80)
                    Spacer(Modifier.height(10.dp))
                    Text(app.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- notices

/** How long a banner stays: on a touch screen, and on a car with a knob (it stays while focused). */
private const val NOTICE_MS = 8_000L
private const val NOTICE_KNOB_MS = 15_000L

/** How long focus may be nowhere (an app swapping its items) before it's put back into the content. */
private const val FOCUS_LOST_GRACE_MS = 150L
/** After a screen change, how often and how many times the content asks again for the focus. */
private const val SCREEN_FOCUS_RETRY_MS = 250L
private const val SCREEN_FOCUS_TRIES = 6

@Composable
internal fun NoticeOverlay(state: CarUiState, actions: CarActions, modifier: Modifier) {
    val notice = state.notices.firstOrNull() ?: return
    // On a car with a knob it stays while the knob is on it (to reach "Read aloud"), and longer:
    // getting to a banner takes a tilt and a turn or two, more than a glance and a tap. Other cars
    // keep today's timing.
    var focused by remember(notice.key) { mutableStateOf(false) }
    val knob = CarFocusVisibility.rotary
    val held = focused && knob
    LaunchedEffect(notice.key, held) {
        if (held) return@LaunchedEffect
        delay(if (knob) NOTICE_KNOB_MS else NOTICE_MS)
        actions.dismissNotice(notice)
    }
    Row(
        // Floats over the screen like the call strip; a knob tilt up goes straight to it from anywhere.
        modifier.padding(16.dp).fillMaxWidth(0.6f).onFocusChanged { focused = it.hasFocus }
            .clip(MaterialTheme.shapes.large).rotaryArea(floating = true, upFirst = true)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .carClickable(MaterialTheme.shapes.large, onClick = notice.open?.let { open -> { open(); actions.dismissNotice(notice) } }).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (notice.icon != null) {
            Image(notice.icon.asImageBitmap(), null, Modifier.size(56.dp).aspectRatio(1f).clip(CircleShape))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(notice.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // While driving a message shows who wrote, not what: it can be read aloud instead.
            Text(if (state.drivingRestricted && notice.message) stringResource(R.string.notif_new_message_placeholder) else notice.text,
                style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        notice.actions.forEachIndexed { i, (label, run) ->
            val button = Modifier.clip(MaterialTheme.shapes.medium).carClickable(MaterialTheme.shapes.medium) { run(); actions.dismissNotice(notice) }.padding(16.dp)
            val icon = notice.actionIcons.getOrNull(i)
            if (icon != null) Image(icon, null, button.size(32.dp))
            else Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = button)
        }
        RoundIcon(Icons.Rounded.Close, stringResource(R.string.common_dismiss), filled = false) { actions.dismissNotice(notice) }
    }
}
