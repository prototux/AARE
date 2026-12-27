package net.prototux.aare.ui.car

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.SpaceDashboard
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
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import net.prototux.aare.ui.theme.ButtonIcon
import net.prototux.aare.ui.theme.ButtonText
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.host.templates.CarKeyboard
import net.prototux.aare.host.templates.CarTextField
import net.prototux.aare.host.templates.KeyboardMode
import net.prototux.aare.host.templates.KeyboardSink
import net.prototux.aare.media.SongRating
import kotlin.math.roundToInt
import net.prototux.aare.notify.PhoneGuidance
import net.prototux.aare.ui.theme.buttonColors
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarDimens
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.LocalFlowOrigin
import net.prototux.aare.ui.theme.LocalFlowTime
import net.prototux.aare.ui.theme.SegmentFont
import net.prototux.aare.ui.theme.appIconFilter
import net.prototux.aare.ui.theme.glassLook
import net.prototux.aare.ui.theme.onePane
import net.prototux.aare.ui.theme.rememberFlowMotion
import net.prototux.aare.ui.theme.stirs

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
    /** The picture of a launched phone app on a card, only to look at ([CarUiState.sharesScreen]). */
    appOnCard: @Composable (CarAppEntry, Modifier) -> Unit = { _, _ -> },
) {
    val origin = remember { mutableStateOf(Offset.Zero) }
    // Nothing moves by itself while driving, a theme's colors neither.
    val motion = rememberFlowMotion(moving = !state.drivingRestricted && state.onCarScreen, state.colorsMusicDelayMs)
    // The list of apps opens with its icons ready.
    val icon = with(LocalDensity.current) { LIST_ICON.dp.roundToPx() }
    val listed = state.launcherApps
    LaunchedEffect(listed, icon) { withContext(Dispatchers.Default) { listed.forEach { app -> app.icon?.let { Shrunk.of(it, icon) } } } }
    CompositionLocalProvider(LocalFlowTime provides motion.time, LocalFlowOrigin provides origin) {
        LayoutShell(state, actions, appContent, navMap, appOnCard, overlay, modifier.stirs(motion).onGloballyPositioned { origin.value = it.positionInRoot() })
    }
}

/** The shell of the layout chosen. */
@Composable
private fun LayoutShell(
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    appOnCard: @Composable (CarAppEntry, Modifier) -> Unit,
    overlay: @Composable (Modifier) -> Unit,
    modifier: Modifier,
) {
    when (state.layout) {
        CarLayout.DOCK -> { DockShell(state, actions, appContent, navMap, overlay, modifier.rotaryWrap()); return }
        CarLayout.CLASSIC -> { ClassicShell(state, actions, appContent, navMap, overlay, modifier.rotaryWrap()); return }
        CarLayout.FLOATING, CarLayout.FLOATING_ROW -> { FloatingShell(state, actions, appContent, navMap, appOnCard, overlay, modifier); return }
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
            OverMap { DashLayoutPicker(state, actions) }
            val hidden = state.barTucked || railHiddenForLayout(state.layoutHidesRail, CarFocusVisibility.touchscreen, CarFocusVisibility.rotary)
            val rail = if (hidden) 0.dp else railSize(LocalCarDimens.current, state.compactRail, low = (portrait || state.railBottom) && LocalCarTheme.current.onePane)
            CompositionLocalProvider(LocalBarRoom provides barRoom(rail, bottom = portrait || state.railBottom, onRight = state.railOnRight)) {
                overlay(Modifier.align(Alignment.BottomCenter))
            }
            OverMap { NoticeOverlay(state, actions, Modifier.align(Alignment.TopCenter)) }
            CallOverlay(state, actions, Modifier.align(Alignment.TopCenter))
        }
    }
}

/** What a layout's bar takes from the edges of the screen: the assistant's bar floats beside it, not over it. */
internal val LocalBarRoom = compositionLocalOf { PaddingValues(0.dp) }

/** A bar of [size] along the bottom, or down one side. */
internal fun barRoom(size: Dp, bottom: Boolean, onRight: Boolean = false): PaddingValues = when {
    bottom -> PaddingValues(bottom = size)
    onRight -> PaddingValues(end = size)
    else -> PaddingValues(start = size)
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
    /** What the app grid keeps free at the bottom, for a bar that floats over it. */
    pageBottom: Dp = 0.dp,
    /** The home screen, in place of the dashboard. */
    home: (@Composable (Modifier) -> Unit)? = null,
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
    LaunchedEffect(state.screen) { runCatching { focusEntry.requestFocus() } }
    LaunchedEffect(inputMode) { if (!contentFocused && !state.panelOpen) runCatching { focusEntry.requestFocus() } }
    // A screen whose app answers late (a media app's buttons, a hosted app's list) replaces the
    // item that held focus, and focus falls off the screen: the next knob turn would start from
    // the rail. On a knob car, when focus leaves the content for nowhere (not a tilt to the rail
    // or a banner: some area holds it then), put it back. Not while the layout picker is open: it
    // sits over the screen outside any area and keeps the knob to itself. Nor behind the control panel.
    LaunchedEffect(contentFocused, state.screen, state.layoutPickerOpen, state.panelOpen) {
        if (contentFocused || !CarFocusVisibility.rotary || state.layoutPickerOpen || state.panelOpen) return@LaunchedEffect
        delay(FOCUS_LOST_GRACE_MS)
        if (RotaryAreas.focused() == null) {
            val ok = runCatching { focusEntry.requestFocus() }.getOrDefault(false)
            android.util.Log.d("AareFocus", "screen ${state.screen}: focus fell off the screen, back into the content (ok=$ok)")
        }
    }
    AnimatedContent(
        targetState = state.screen,
        transitionSpec = { screenChange(page = state.isPage(targetState), leavesPage = state.isPage(initialState)) },
        modifier = modifier.fillMaxHeight().onFocusChanged { contentFocused = it.hasFocus }
            .focusRequester(focusEntry).rotaryArea(),
        label = "screen",
    ) { screen ->
        when (screen) {
            CarScreen.Dashboard -> if (home != null) home(Modifier.fillMaxSize()) else if (launcherHome) Launcher(state, actions, Modifier.fillMaxSize()) else Box(Modifier.fillMaxSize()) {
                Wallpaper(state, Modifier.fillMaxSize())
                Dashboard(state, actions, navMap, Modifier.fillMaxSize(), gutter)
            }
            CarScreen.Launcher -> Launcher(state, actions, Modifier.fillMaxSize().padding(bottom = pageBottom))
            is CarScreen.App -> {
                val app = state.app(screen.appId)
                val secondary = app?.let { state.app(state.secondaryAppId) }
                when {
                    app != null && secondary != null -> SplitPane(app, secondary, state, actions, appContent, Modifier.fillMaxSize())
                    app != null -> appContent(app, Modifier.fillMaxSize())
                    home != null -> home(Modifier.fillMaxSize())
                    launcherHome -> Launcher(state, actions, Modifier.fillMaxSize())
                    else -> Dashboard(state, actions, navMap, Modifier.fillMaxSize(), gutter)
                }
            }
        }
    }
}

/** [screen] is a page AARE draws all by itself: the app grid, the settings; not a map or another app's screen. */
internal fun CarUiState.isPage(screen: CarScreen): Boolean = when (screen) {
    CarScreen.Launcher -> true
    CarScreen.Dashboard -> false
    is CarScreen.App -> secondaryAppId == null && app(screen.appId)?.kind in OWN_PAGES
}

private val OWN_PAGES = setOf(CarAppKind.SETTINGS, CarAppKind.PHONE, CarAppKind.NOTIFICATIONS, CarAppKind.MESSAGING, CarAppKind.HOME, CarAppKind.CAR_DATA)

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
 * menu button (the app grid on the home screen, home anywhere else) next to it, the apps in the
 * middle (navigation, media, phone, settings), the clock and the phone's status at the far end.
 */
@Composable
internal fun Rail(state: CarUiState, actions: CarActions, horizontal: Boolean, area: DpSize) = RailColors(state) { dark ->
    // carBackdrop: a glass theme's rail is transparent, over its night backdrop here, not the day one.
    if (dark) Box(Modifier.carBackdrop()) { RailContent(state, actions, horizontal, area) } else RailContent(state, actions, horizontal, area)
}

/**
 * The "dark bar" setting: night colors ([content] is told) for the rail even when the rest is in day colors. A theme as dark by
 * day has them: its own backdrop again would only be a band across the glass, or the page, it goes on from.
 */
@Composable
internal fun RailColors(state: CarUiState, content: @Composable (dark: Boolean) -> Unit) {
    val theme = LocalCarTheme.current
    if (state.darkBar && !state.night && theme.day != theme.night) CarTheme(night = true) { content(true) } else content(false)
}

/**
 * How wide the rail is, or how high along the bottom. [low]: along the bottom as one piece with the cards, where nothing
 * around its buttons needs any room. They are lower than a full touch target then, but as wide, and stand [LOW_BAR_FOOT] above
 * the screen's end: right at it they looked cut off.
 */
internal fun railSize(d: CarDimens, compact: Boolean, low: Boolean = false): Dp = when {
    low -> d.railWidth * (if (compact) 7 / 12f else 2 / 3f) + LOW_BAR_FOOT
    compact -> minOf(d.railWidth, d.touchTarget + 4.dp)
    else -> d.railWidth
}

/** What a low bar leaves free under its buttons. */
private val LOW_BAR_FOOT = 12.dp

/**
 * The recent apps a bar along the bottom has [room] for beside its [fixed] ones, of [recent], and how far apart they all
 * stand: closer than [gap] where that is what lets one more in, and none is cut at the end.
 */
internal fun barFit(room: Dp, touch: Dp, gap: Dp, fixed: Int, recent: Int): Pair<Int, Dp> {
    val slots = ((room / touch).toInt() - fixed).coerceIn(0, recent)
    val apps = fixed + slots
    return slots to if (apps < 2) gap else ((room - touch * apps) / (apps - 1)).coerceIn(0.dp, gap)
}

/** What a side rail has room for besides the clock, bell, menu and mic, from [sideRailFit]. */
internal data class SideRailFit(val recentSlots: Int, val status: Boolean, val settings: Boolean, val phone: Boolean = true)

/**
 * Fits the side rail to its [height] inside the padding. Everything takes about 614 dp (clock and
 * bell 72, phone status and weather 54, the four apps 328, menu and mic 160), so on shorter screens
 * the phone status and weather go first, then Settings (the launcher has it), then Phone on 480 dp
 * screens (#269: it was cut off; calls still show their card, and the launcher and the steering
 * wheel's call button open it). Dropping items rather than shrinking them keeps every button a full
 * touch target.
 */
internal fun sideRailFit(height: Dp) = SideRailFit(
    // A recent app only on tall screens: what an 800 dp screen leaves inside the padding.
    recentSlots = if (height >= 768.dp) 1 else 0,
    status = height >= 614.dp,
    settings = height >= 560.dp,
    // Clock and bell 72, navigation, media and Phone 244, menu and mic 160.
    phone = height >= 476.dp,
)

@Composable
internal fun RailContent(state: CarUiState, actions: CarActions, horizontal: Boolean, area: DpSize) {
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
    val tightBar = horizontal && area.height > area.width && area.width < 800.dp
    val tighterBar = tightBar && area.width < 640.dp
    // The compact rail setting: smaller icons and tighter gaps, so it shows the same things in less
    // room. The touch target never shrinks: 76 dp is the car-safety floor (glance and tap while
    // driving), so only what is drawn inside it, the gaps and the rail's margin around it get smaller.
    val compact = state.compactRail
    val low = horizontal && LocalCarTheme.current.onePane
    val scale = (if (compact) 0.78f else 1f) * if (low) (if (compact) 0.94f else 0.84f) else 1f
    val touch = d.touchTarget
    val iconSize = d.iconSize * scale
    val railSize = railSize(d, compact, low)
    // A low bar's apps are nearly as high as it is, like the voice button's disc while it listens.
    val foot = if (low) LOW_BAR_FOOT else 0.dp
    val logoSize = if (low) railSize - foot - 12.dp else 48.dp * scale
    val outerPadding = if (compact) 10.dp else 16.dp
    val appSpacing = if (compact) 6.dp else 8.dp
    val appGap = (state.railSpacing ?: railGapDp(compact, horizontal)).dp
    // The apps chosen on the phone (Settings.railApps), resolved against what's installed now; empty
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
        // A long press: the dashboard's layout picker (see DashLayoutPicker), once there's a saved layout.
        val pick = if (state.canPickDashLayout()) ({ state.openLayoutPicker(actions) }) else null
        if (state.screen == CarScreen.Dashboard) RailButton(Icons.Rounded.Apps, stringResource(R.string.dash_menu_apps), false, touch, iconSize, onLongClick = pick) { actions.openLauncher() }
        else RailButton(Icons.Rounded.Home, stringResource(R.string.dash_menu_home), false, touch, iconSize, onLongClick = pick) { actions.goHome() }
    }
    // A phone app on screen: the map and the cards come beside it, or leave it the whole screen.
    val hasSharing = state.secondaryAppId == null && state.app((state.screen as? CarScreen.App)?.appId)?.let(state::canShare) == true
    val sharing: @Composable () -> Unit = {
        if (hasSharing) {
            if (state.sharesScreen) RailButton(Icons.Rounded.Fullscreen, stringResource(R.string.app_whole_screen), false, touch, iconSize) { actions.setSharesScreen(false) }
            else RailButton(Icons.Rounded.SpaceDashboard, stringResource(R.string.app_with_map_and_cards), false, touch, iconSize) { actions.setSharesScreen(true) }
        }
    }
    val mic: @Composable () -> Unit = { MicButton(state.listening, touch, iconSize, stop = state.voiceButtonIsStop, rings = state.listensInApp) { actions.assistant() } }
    // Floating, it is on a pane of glass already.
    val container = when {
        LocalGlass.current != null -> Color.Transparent
        // One piece with the cards beside it.
        LocalCarTheme.current.onePane -> MaterialTheme.colorScheme.surfaceContainer
        else -> MaterialTheme.colorScheme.surfaceContainerLowest
    }
    // One poll of the phone's status for the whole rail: its battery widget and network icons share it.
    val phoneStatus = rememberPhoneStatus()
    // What the head unit draws itself (its clock, signal or battery) is left out of the rail.
    val railWidgets = state.railWidgets.withCarBattery(given = carBatteryTemperature() != null, warming = batteryWarmingUp()).filter {
        when (it) { RailWidget.CLOCK -> state.chrome.clock; RailWidget.BATTERY -> state.chrome.battery; else -> true }
    }
    if (horizontal) {
        Row(
            // The status area goes on to the screen's edge, where it is the easiest to hit.
            Modifier.fillMaxWidth().height(railSize).background(container)
                .padding(start = if (state.driverOnRight) 0.dp else outerPadding, end = if (state.driverOnRight) outerPadding else 0.dp, bottom = foot).rotaryArea(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val driverEnd: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(appSpacing), verticalAlignment = Alignment.CenterVertically) {
                if (state.driverOnRight) { sharing(); menu(); mic() } else { mic(); menu(); sharing() }
            } }
            val large = if (tightBar) StatusSize.SMALL else StatusSize.LARGE
            // On a tight bar the weather gives up its spot first; the clock and battery stay.
            val widgets = if (tightBar) railWidgets - RailWidget.WEATHER else railWidgets
            val status: @Composable () -> Unit = { Row(
                Modifier.fillMaxHeight().opensPanel(actions)
                    .padding(start = if (state.driverOnRight) outerPadding else STATUS_EDGE, end = if (state.driverOnRight) STATUS_EDGE else outerPadding),
                horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                RailWidgets(widgets, state.weather.takeIf { state.weatherInBar }, phoneStatus, horizontal = true, spacing = 10.dp, size = large)
                if (state.chrome.phoneSignal) NetworkStatusIcons(phoneStatus, large)
                NotificationBell(state, large, onClick = null)
            } }
            if (state.driverOnRight) status() else driverEnd()
            BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                // On a bar as wide as the F-150 Lightning's, the sharing button takes the settings' place.
                val withSettings = !tighterBar && !(hasSharing && area.width < 1000.dp)
                val fixedApps = if (chosen.isNotEmpty()) chosen.size else 2 + (if (phone != null) 1 else 0) + (if (settings != null && withSettings) 1 else 0)
                val (recentSlots, gap) = barFit(maxWidth, touch, appGap, fixedApps, if (chosen.isNotEmpty() || tightBar) 0 else minOf(recent.size, 2))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(gap)) { apps(recentSlots, withSettings, true) }
            }
            if (state.driverOnRight) driverEnd() else status()
        }
    } else {
        val fit = sideRailFit(area.height - 32.dp)
        Column(
            Modifier.fillMaxHeight().width(railSize).background(container).padding(vertical = outerPadding).rotaryArea(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Short on room: only the clock stays, or the car's battery in its place; the rest (and the network icons) give up their place.
            val widgets = if (fit.status) railWidgets else railWidgets.filter { it == RailWidget.CLOCK || it == RailWidget.CAR_BATTERY }
            Column(Modifier.fillMaxWidth().opensPanel(actions), horizontalAlignment = Alignment.CenterHorizontally) {
                RailWidgets(widgets, state.weather.takeIf { state.weatherInBar }, phoneStatus, horizontal = false, spacing = 6.dp)
                if (fit.status) {
                    Spacer(Modifier.height(4.dp))
                    if (state.chrome.phoneSignal) NetworkStatusIcons(phoneStatus)
                }
                NotificationBell(state, onClick = null)
            }
            // The apps are the only weighted child, so they are measured last and are the part that
            // gives up space: menu and mic (the only way home on touch-only units) keep their size.
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(appGap),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) { apps(fit.recentSlots, fit.settings, fit.phone) }
            }
            menu()
            Spacer(Modifier.height(8.dp))
            mic()
        }
    }
}

/**
 * The bar's status area, all of it one button for the control panel: the clock, the temperatures, the batteries and the
 * signal as much as the bell, which is small to hit while driving.
 */
@Composable
internal fun Modifier.opensPanel(actions: CarActions): Modifier {
    val shape = MaterialTheme.shapes.large
    return clip(shape).carClickable(shape, onClick = actions::togglePanel)
}

/** Between the status area's first item and its edge, which shows while it is pressed. */
private val STATUS_EDGE = 8.dp

@Composable
internal fun Clock() {
    val now = minuteNow()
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

/** The bar's buttons: a theme with its own has them round. */
@Composable
private fun railShape(): Shape = if (LocalCarTheme.current.buttons != null) CircleShape else MaterialTheme.shapes.medium

/** The fill of one: all of it, or a disc that leaves some room to the next, and is seen around the [icon] on it. */
@Composable
private fun Modifier.railFill(color: Color, icon: Dp = 0.dp): Modifier =
    if (LocalCarTheme.current.buttons == null) background(color)
    else drawBehind { drawCircle(color, radius = maxOf(size.minDimension * RAIL_DISC, (icon + 8.dp).toPx()) / 2) }

private const val RAIL_DISC = 0.86f

/**
 * Whether a button of the bar filled with [fill] is only an icon, in a theme that has such. The usual light of a press can
 * hardly be seen on its colors, and is as wide as the button's whole room: it has its own ([pressLight]).
 */
@Composable
private fun isBare(fill: Color): Boolean = LocalCarTheme.current.buttons != null && fill == Color.Transparent

/** The disc a bare button has while a finger is on it, fainter than that of one that is on; it goes out when the finger is off. */
@Composable
private fun pressLight(presses: InteractionSource): Color {
    val pressed by presses.collectIsPressedAsState()
    val alpha by animateFloatAsState(if (pressed) 0.28f else 0f, tween(if (pressed) 40 else 320), label = "press light")
    return (LocalCarTheme.current.buttons?.fill ?: Color.White).copy(alpha = alpha)
}

@Composable
private fun RailButton(
    icon: ImageVector, label: String, selected: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = buttonColors(selected, if (selected) scheme.primaryContainer else Color.Transparent, if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant)
    val shape = railShape()
    val presses = remember { MutableInteractionSource() }
    val bare = isBare(bg)
    Box(
        Modifier.size(size).clip(shape).railFill(if (bare) pressLight(presses) else bg)
            .carClickable(shape, onLongClick = onLongClick, presses = presses, lights = !bare, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        ButtonIcon(icon, label, tint = fg, modifier = Modifier.springs(presses).size(iconSize))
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
    val ring by animateColorAsState((LocalCarTheme.current.buttons?.fill ?: MaterialTheme.colorScheme.primaryContainer).let { if (selected) it else it.copy(alpha = 0f) }, tween(180), label = "selected")
    val shape = railShape()
    val presses = remember { MutableInteractionSource() }
    Box(
        Modifier.size(size).clip(shape).railFill(ring, logoSize).carClickable(shape,
            onLongClick = onLongClick, onLongClickLabel = stringResource(R.string.car_split_open_beside), presses = presses, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(sharp(app.icon, logoSize), app.label, Modifier.springs(presses).size(logoSize).clip(LocalCarTheme.current.appIcon), colorFilter = appIconFilter())
    }
}

@Composable
internal fun MicButton(
    listening: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize,
    /** The assistant is on and this button stops it (Settings.assistantStopStyle): red, with a stop icon. */
    stop: Boolean = false,
    /** Rings go out from it with the voice: nothing else on the screen shows that it is heard. */
    rings: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val theme = LocalCarTheme.current
    // Solid only while it listens: a white disc on the bar is what is on.
    val (bg, fg) = if (stop) scheme.error to scheme.onError else buttonColors(
        solid = listening,
        fill = when { listening -> scheme.primary; theme.quietControls -> Color.Transparent; else -> scheme.surfaceContainerHigh },
        ink = if (listening) scheme.onPrimary else scheme.primary,
    )
    val presses = remember { MutableInteractionSource() }
    val bare = isBare(bg)
    Box(
        Modifier.size(size).voiceRings(rememberVoicePulse(if (rings) Voice.LISTENS else Voice.QUIET), if (stop) scheme.error else theme.buttons?.fill ?: scheme.primary, core = RAIL_DISC)
            .clip(theme.controlShape).railFill(if (bare) pressLight(presses) else bg)
            .carClickable(theme.controlShape, presses = presses, lights = !bare, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val drawn = Modifier.springs(presses).size(iconSize)
        if (stop) ButtonIcon(Icons.Rounded.Stop, stringResource(R.string.assistant_stop), tint = fg, modifier = drawn)
        else ButtonIcon(Icons.Rounded.Mic, stringResource(R.string.assistant_mic_label), tint = fg, modifier = drawn)
    }
}

// ---------------------------------------------------------------- dashboard

/** Whether the card of an id has something to show now. */
@Composable
internal fun rememberDashContent(state: CarUiState): (String) -> Boolean {
    // Whether the OBD2 adapter is reading (the car card), without redrawing the dashboard on every reading.
    val obdReading by remember { net.prototux.aare.obdapp.ObdApp.snapshot.map { it.readings != null }.distinctUntilChanged() }
        .collectAsState(net.prototux.aare.obdapp.ObdApp.snapshot.value.readings != null)
    // Whether the car reports these, without redrawing the dashboard on every sample of its sensors.
    val hasSpeed by remember { CarData.state.map { it.speed != null }.distinctUntilChanged() }.collectAsState(CarData.state.value.speed != null)
    val hasCarInfo = carInfoGiven(state.carInfo)
    // The map and the music always have something to show (a "where to?", "nothing playing").
    return { id ->
        when (id) {
            DashCard.MAP.id, DashCard.MEDIA.id -> true
            DashCard.CALENDAR.id -> state.nextEvents.isNotEmpty()
            DashCard.NOTIFICATION.id -> state.history.isNotEmpty()
            DashCard.WEATHER.id -> state.weather != null
            DashCard.HOME.id -> !state.home.isEmpty
            DashCard.CAR.id -> obdReading
            DashCard.TRIP.id -> state.guiding()
            DashCard.CLOCK.id, DashCard.PHONE.id -> true
            DashCard.SPEED.id -> hasSpeed
            DashCard.VEHICLE.id -> hasCarInfo
            DashCard.QUEUE.id -> state.mediaQueue.isNotEmpty()
            DashCard.VISUALIZER.id -> state.nowPlaying?.playing == true && !state.drivingRestricted
            // One of the user's cards: while its file is there.
            else -> FaceCard.of(id)?.let { it.faceId in state.faces } == true
        }
    }
}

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
    val hasContent = rememberDashContent(state)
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
        if (key != null) LaunchedEffect(key, w.roundToInt(), h.roundToInt()) {
            val next = state.dashLayouts.rememberContentSize(key, w.roundToInt(), h.roundToInt())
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
        val automatic = defaultDashLayout(w, h, gutter.value, state.dashboardCards.map { it.id }, hasContent, mapBig = state.dashboardMapBig)
        val saved = if (editor != null || key == null || !state.dashboardCustom) null
            else state.dashLayouts.resolveLayout(key, w, h, gutter.value, DISPLAY_MIN_SIZES, state.dashboardCards.map { it.id }, hasContent, known,
                emptyPolicy = EmptyCardPolicy.PER_CARD, mapBig = state.dashboardMapBig)
        val resolved = editor?.tree ?: saved?.root ?: automatic
        val spacing = editSpacing ?: saved?.layoutId?.let { id -> state.dashLayouts.forHeadUnit(key!!).layouts.firstOrNull { it.id == id } }
            ?.let { dashSpacing(it.gapDp, it.marginDp, gutter.value) } ?: dashSpacing(null, null, gutter.value)
        val cw = spacing.width(w)
        val ch = spacing.height(h)
        // The corners and background of the layout shown (null: the theme's), which each card can override.
        val shownLayout = if (editor != null) editor.active
            else saved?.layoutId?.let { id -> state.dashLayouts.forHeadUnit(key!!).layouts.firstOrNull { it.id == id } }
        val layoutCorner = shownLayout?.cornerDp
        val layoutColor = shownLayout?.cardColorArgb
        val layoutImage = shownLayout?.cardImageId
        val themeRadius = LocalCarDimens.current.cardRadius
        // A card set to hide when empty that always shows a little (the phone, between calls) shrinks to a strip
        // instead. Not in the editor, which shows every card at its size.
        val minimized = if (editor != null) emptySet() else resolved.leaves()
            .filter { it.hideWhenEmpty && it.cardId in MINIMIZING_CARDS && state.call == null }.mapTo(HashSet()) { it.id }
        val tree = minimizeLeaves(resolved, minimized, cw, ch, spacing.gapDp)
        val ox = pad + spacing.inset
        val oy = pad + spacing.inset
        val geometry = remember(tree, cw, ch, spacing) { layoutGeometry(tree, cw, ch, spacing.gapDp) }
        val primaryMap = tree.leaves().firstOrNull { it.cardId == DashCard.MAP.id }?.id
        // A saved layout's cards fit their text and controls to any size (see LocalDashFit). The
        // automatic layout draws them exactly as before the editor, a small screen's strip compact.
        val fit = editor != null || tree != automatic
        val strip = !fit && dashboardLayout(w, h, gutter.value) == DashLayout.NARROW && geometry.leaves.size > 1
        // The automatic dashboard only, with the setting on: the cards with no room take turns in its last place.
        val turns = if (editor != null || tree != automatic || !state.dashTakeTurns) emptyList()
            else dashboardTurns(state.dashboardCards.map { it.id }, tree.leaves().map { it.cardId }, hasContent)
        val big = geometry.leaves.maxByOrNull { it.rect.width * it.rect.height }?.leaf?.id
        Box(Modifier.fillMaxSize().onFocusChanged { editor?.dashFocused = it.hasFocus }) {
            // All the cards side by side under one parent, keyed by card, the same with or without the
            // editor: moving or resizing one, or opening the editor, doesn't re-create it, so the map
            // card keeps the navigation app's surface.
            geometry.leaves.forEachIndexed { i, (leaf, rect) ->
                key(leaf.id) {
                    // The card's own padding shrinks it inside its slot.
                    val card = rect.padded(leaf.padDp)
                    val placed = DashRect(card.left + ox, card.top + oy, card.width, card.height)
                    Box(Modifier.snapTo(placed).editorDrag(editor, leaf.id)) {
                        val corner = resolveCardCorner(leaf.cornerDp, layoutCorner)
                        val takesColor = cardTakesColor(leaf.cardId)
                        val image = rememberCardImage(resolveCardImage(leaf.imageId, layoutImage)?.takeIf { takesColor })
                        val color = if (!takesColor) null else
                            resolveCardTint(leaf.colorArgb, layoutColor, ownImage = leaf.imageId?.let(::validCardImageId) == true, hasImage = image != null)
                        CompositionLocalProvider(
                            LocalDashEditing provides (editor != null),
                            LocalDashFit provides fit,
                            LocalCardShape provides cardShape(corner, themeRadius),
                            // A picture is shaded by the card's colour, or enough for its text to read.
                            LocalCardColor provides color,
                            LocalCardImage provides image,
                            LocalCardChannel provides leaf.channel,
                            LocalCardBars provides leaf.barColors,
                            LocalCardBorder provides leaf.borderArgb?.takeIf { leaf.borderDp > 0 }?.let { CardBorder(Color(it), leaf.borderDp.dp) },
                            LocalCardArt provides (if (leaf.showArt && cardTakesArt(leaf.cardId)) leaf.artOpacity / 100f else 0f),
                            LocalCardInset provides cardInsets(corner, card.width, card.height),
                            LocalOwnCards provides ownCards,
                        ) {
                            // A strip too low for the full card (a small screen's second card) gets the compact one.
                            val compact = if (fit) card.height < 140f else strip && leaf.id != big
                            if (turns.isNotEmpty() && leaf.cardId == turns.first()) CardStack(
                                turns, turns,
                                current = { state.dashTurnCard?.takeIf { it in turns } ?: turns.first() },
                                onCurrent = { state.dashTurnCard = it },
                                seconds = state.dashRotateSeconds, modifier = Modifier.fillMaxSize(),
                            ) { id, m -> DashSlot(id, primaryMap = false, state, actions, navMap, m, compact = compact) }
                            else if (hasContent(leaf.cardId)) DashSlot(leaf.cardId, leaf.id == primaryMap, state, actions, navMap, Modifier.fillMaxSize(), compact = compact)
                            // A calendar kept on screen with nothing today: the coming week's first event, else "No events".
                            else if (leaf.cardId == DashCard.CALENDAR.id && state.laterEvents.isNotEmpty())
                                Card(Modifier.fillMaxSize()) { CalendarAgendaCard(state.laterEvents, actions::navigateTo, Modifier.fillMaxSize()) }
                            else EmptyCard(leaf.cardId, Modifier.fillMaxSize())
                        }
                        if (editor != null) EditorVeil(editor, leaf, i, card, geometry)
                    }
                }
            }
            if (editor != null) CompositionLocalProvider(LocalOwnCards provides ownCards) { EditorOverlay(editor, geometry, ox, pad) }
        }
    }
}

/**
 * Lays a card out at [rect] (dp) on whole pixels: each edge is rounded once, so a card's right edge
 * is the next one's left edge. With offset and size rounded apart, two cards with no gap can leave
 * a pixel between them, or overlap by one.
 */
internal fun Modifier.snapTo(rect: DashRect): Modifier = layout { measurable, _ ->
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

/** One dashboard card in its slot ([modifier] sizes it); [compact] for a thin strip. */
@Composable
internal fun DashSlot(
    cardId: String,
    /** The first map card: it shows the navigation app (there is one map surface); another shows a plain tile. */
    primaryMap: Boolean,
    state: CarUiState,
    actions: CarActions,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    modifier: Modifier,
    compact: Boolean,
) {
    // Over a map in every theme: they are made for the room there.
    val rich = LocalCarTheme.current.richCards || LocalGlass.current != null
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
        DashCard.MEDIA -> if (rich && !compact) RichMediaCard(state, actions, modifier) else MediaCard(state, actions, compact = compact, modifier = modifier)
        DashCard.CALENDAR -> if (rich) Card(modifier) { RichCalendarCard(state.nextEvents.ifEmpty { state.laterEvents }, actions::navigateTo) }
            else state.nextEvents.takeIf { it.isNotEmpty() }?.let { events -> Card(modifier) { CalendarAgendaCard(events, actions::navigateTo, Modifier.fillMaxSize()) } }
        DashCard.NOTIFICATION -> state.history.firstOrNull()?.let { latest ->
            Card(modifier, onClick = { state.apps.firstOrNull { it.kind == CarAppKind.NOTIFICATIONS }?.let(actions::openApp) }) {
                LatestNotification(latest, state.drivingRestricted)
            }
        }
        DashCard.WEATHER -> state.weather?.let { weather -> Card(modifier) { if (rich) RichWeatherCard(weather) else WeatherCard(weather) } }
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
        DashCard.SPEED -> SpeedCard(modifier)
        DashCard.VEHICLE -> CarInfoCard(state.carInfo, modifier, onChoose = actions::chooseCarInfo.takeUnless { state.drivingRestricted })
        DashCard.QUEUE -> QueueCard(state, actions, modifier)
        DashCard.VISUALIZER -> VisualizerCard(state, actions, modifier)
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

/** The card here lies on glass of its own size already: it draws none itself (see FloatingCard). */
internal val LocalOnCardGlass = staticCompositionLocalOf { false }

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
    // Over a map, unless the card has a background of its own.
    val glass = LocalGlass.current != null && own == null && picture == null
    val editing = LocalDashEditing.current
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
    val glowing by remember(editing, savedLayout) {
        derivedStateOf {
            cardShouldGlow(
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
    CompositionLocalProvider(LocalCardGlowing provides glowing) {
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
                .rotaryArea()
                .clip(shape)
                .let { if (picture != null) it.paint(picture, sizeToIntrinsics = false, contentScale = ContentScale.Crop) else it }
                .let { if (glass && LocalOnCardGlass.current) it else if (glass) it.glass(shape) else it.background(own ?: MaterialTheme.colorScheme.surfaceContainer) }
                .let { if (border > 0.dp && ownBorder == null && !glass) it.border(border, MaterialTheme.colorScheme.outline, shape) else it }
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
                    CompositionLocalProvider(LocalContentColor provides cardScheme.onSurface) { CardWithControl(content) }
                }
            }
        }
    }
}

@Composable
internal fun NavCard(state: CarUiState, actions: CarActions, navMap: @Composable (CarAppEntry, Modifier) -> Unit, modifier: Modifier) {
    val nav = state.app(state.activeNavAppId)
    val guidance = state.phoneGuidance
    Card(modifier) {
        if (nav != null && nav.kind == CarAppKind.STANDALONE) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                if (navShowsMap(state, nav, maxWidth, maxHeight)) {
                    navMap(nav, Modifier.fillMaxSize())
                } else if (guidance != null) {
                    GuidanceCard(guidance)
                } else {
                    StandaloneNavCard(nav, actions)
                }
            }
        } else if (guidance != null) {
            GuidanceCard(guidance)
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

/** Whether the map of [nav] itself shows on a [width] x [height] card, rather than its directions or an offer to open it. */
internal fun navShowsMap(state: CarUiState, nav: CarAppEntry, width: Dp, height: Dp): Boolean {
    val guidance = state.phoneGuidance
    // Its own map says more than its notification; another app's directions still come first.
    return if (nav.kind == CarAppKind.STANDALONE) state.launchedMapOnDashboard && launchedMapFits(width, height) && (guidance == null || guidance.packageName == nav.packageName)
        else guidance == null
}

/** Whether a card this big can hold a phone app's screen: a phone app needs about a small phone's width. */
internal fun launchedMapFits(width: Dp, height: Dp): Boolean = width >= 300.dp && height >= 300.dp

/**
 * A phone navigation app launched on the car screen, where its own map doesn't show: on a card too
 * small for a phone app ([launchedMapFits]) and in the phone's preview of the car screen. The card
 * offers to open it instead; its directions show here once it posts them (see [GuidanceCard]).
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
    val (bg, fg) = buttonColors(solid = true, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
    Row(
        Modifier.height(64.dp).clip(MaterialTheme.shapes.extraLarge).background(bg)
            .carClickable(MaterialTheme.shapes.extraLarge, onClick = onClick).padding(start = 10.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(app, 44)
        Spacer(Modifier.width(12.dp))
        ButtonText(app.label, MaterialTheme.typography.labelLarge, fg)
    }
}

@Composable
fun AppIcon(app: CarAppEntry, sizeDp: Int) {
    Box(contentAlignment = Alignment.BottomEnd) {
        if (app.icon != null) {
            Image(sharp(app.icon, sizeDp.dp), app.label, Modifier.size(sizeDp.dp).clip(LocalCarTheme.current.appIcon), colorFilter = appIconFilter())
        } else {
            Box(Modifier.size(sizeDp.dp).clip(LocalCarTheme.current.appIcon).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text(app.label.take(1), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        // A corner badge marks an ordinary phone app (not an Android Auto one), so a NewPipe that
        // appears both as its car app and as a launched phone app is told apart at a glance.
        if (app.kind == CarAppKind.STANDALONE && !app.projected) {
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
    Card(modifier, onClick = { media?.let(actions::openApp) ?: actions.openLauncher() }) { BoxWithConstraints(Modifier.fillMaxSize()) {
        // A narrow card (a saved layout): less padding and smaller art. The buttons keep their full
        // size: without room for three, only play/pause shows.
        val narrow = LocalDashFit.current && !compact && maxWidth < 280.dp
        val pad = cardPad(if (narrow) 14.dp else 24.dp)
        val touch = LocalCarDimens.current.touchTarget
        val skips = !LocalDashFit.current || mediaSkipsFit(maxWidth - pad * 2, touch)
        if (np?.art != null && !compact) {
            Image(np.art.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.35f)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surfaceContainer))))
        }
        // Behind the text and buttons: the lower half of a full card, the whole of a compact one.
        LocalMediaCardBackdrop.current?.let { backdrop ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                backdrop(if (compact) Modifier.fillMaxSize() else Modifier.fillMaxWidth().fillMaxHeight(0.5f))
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Art(np, if (narrow) 56 else 72)
                    Spacer(Modifier.width(if (narrow) 10.dp else 16.dp))
                    if (media != null) AppIcon(media, if (narrow) 24 else 28)
                }
                Spacer(Modifier.weight(1f))
                content()
                Spacer(Modifier.height(if (narrow) 8.dp else 12.dp))
                if (np != null && np.durationMs > 0) {
                    TrackProgress(np)
                    Spacer(Modifier.height(if (narrow) 8.dp else 12.dp))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) { MediaButtons(np, actions, skips = skips) }
            }
        }
    } }
}

/** How far the track is, moving while it plays. */
@Composable
internal fun TrackProgress(np: NowPlaying) {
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
}

@Composable
internal fun Art(np: NowPlaying?, sizeDp: Int) = Art(np, sizeDp.dp, sizeDp.dp)

/** The cover, or a note without one, filling [width] x [height]. */
@Composable
internal fun Art(np: NowPlaying?, width: Dp, height: Dp) {
    val shape = MaterialTheme.shapes.small
    val art = np?.art
    if (art != null) {
        // As large as its shorter side gets when it fills the space.
        val side = maxOf(width / art.width, height / art.height) * minOf(art.width, art.height)
        Image(sharp(art, side), null, Modifier.size(width, height).clip(shape), contentScale = ContentScale.Crop)
    } else {
        Box(Modifier.size(width, height).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(minOf(width, height) / 2))
        }
    }
}

/** Each [size] across. With [thumbs], like and dislike are at the ends, for a player that takes them ([NowPlaying.rating]). */
@Composable
internal fun MediaButtons(np: NowPlaying?, actions: CarActions, skips: Boolean = true, thumbs: Boolean = false, size: Dp = LocalCarDimens.current.touchTarget) {
    // Shown as asked at once: the player says so itself a moment later, or not at all.
    var asked by remember(np?.title, np?.subtitle, np?.rating) { mutableStateOf<SongRating?>(null) }
    LaunchedEffect(asked) {
        delay(RATING_MS)
        asked = null
    }
    val rating = (asked ?: np?.rating).takeIf { thumbs }
    /** The button for [to], filled when the song has it. */
    val thumb: @Composable (SongRating, Int, ImageVector, ImageVector) -> Unit = { to, label, on, off ->
        if (rating != null) Box(Modifier.semantics(mergeDescendants = true) { selected = rating == to }) {
            RoundIcon(if (rating == to) on else off, stringResource(label), filled = false, size = size) { rating.pressed(to).let { asked = it; actions.mediaRate(it) } }
        }
    }
    thumb(SongRating.LIKED, R.string.media_action_like, Icons.Rounded.ThumbUp, Icons.Outlined.ThumbUp)
    if (skips) RoundIcon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_action_previous), filled = false, size = size) { actions.mediaPrevious() }
    RoundIcon(if (np?.playing == true) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, stringResource(R.string.media_action_play_pause), filled = true, size = size) { actions.mediaPlayPause() }
    if (skips) RoundIcon(Icons.Rounded.SkipNext, stringResource(R.string.media_action_next), filled = false, size = size) { actions.mediaNext() }
    thumb(SongRating.DISLIKED, R.string.media_action_dislike, Icons.Rounded.ThumbDown, Icons.Outlined.ThumbDown)
}

/** How long a rating stands as asked for without a word from the player. */
private const val RATING_MS = 3_000L

/** Whether previous, play/pause and next all fit across [width] at full touch size [touch]; else only play/pause shows. */
internal fun mediaSkipsFit(width: Dp, touch: Dp): Boolean = width >= touch * 3

@Composable
fun RoundIcon(icon: ImageVector, label: String, filled: Boolean, size: Dp = LocalCarDimens.current.touchTarget, onClick: () -> Unit) {
    val d = LocalCarDimens.current
    val theme = LocalCarTheme.current
    val scheme = MaterialTheme.colorScheme
    val bg = if (!filled) Color.Transparent else if (theme.quietControls) scheme.secondaryContainer else scheme.primary
    val fg = if (!filled) scheme.onSurface else if (theme.quietControls) scheme.onSecondaryContainer else scheme.onPrimary
    val iconSize = if (size >= d.touchTarget) d.iconSize else d.iconSize * (size / d.touchTarget)
    val presses = remember { MutableInteractionSource() }
    Box(Modifier.size(size).clip(theme.controlShape).background(bg).carClickable(theme.controlShape, presses = presses, onClick = onClick), contentAlignment = Alignment.Center) {
        AnimatedContent(icon, Modifier.springs(presses), transitionSpec = { iconChange() }, contentAlignment = Alignment.Center, label = "icon") {
            ButtonIcon(it, label, tint = fg, modifier = Modifier.size(iconSize))
        }
    }
}

// ---------------------------------------------------------------- launcher

/** The launcher's search box: apps matching [query] by label, case-insensitive; all of them when blank. */
internal fun filterLauncherApps(apps: List<CarAppEntry>, query: String): List<CarAppEntry> =
    if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }

/** In dp. */
private const val LIST_ICON = 80

@Composable
internal fun Launcher(state: CarUiState, actions: CarActions, modifier: Modifier) {
    var query by remember { mutableStateOf("") }
    var keyboardWanted by remember { mutableStateOf(false) }
    val keyboard = keyboardWanted && !state.drivingRestricted
    // The keyboard is parked-only, like every other car keyboard (SearchTemplateView): driving
    // starting mid-search hides it, but the typed filter stays so results don't jump as it closes.
    LaunchedEffect(state.drivingRestricted) { if (state.drivingRestricted) keyboardWanted = false }
    val apps = filterLauncherApps(state.launcherApps, query)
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
                    AppIcon(app, LIST_ICON)
                    Spacer(Modifier.height(10.dp))
                    Text(app.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        // At the bottom, where every other keyboard is.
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
    }
}

// ---------------------------------------------------------------- notices

/** How long a banner stays: on a touch screen, and on a car with a knob (it stays while focused). */
private const val NOTICE_MS = 8_000L
private const val NOTICE_KNOB_MS = 15_000L

/** How long focus may be nowhere (an app swapping its items) before it's put back into the content. */
private const val FOCUS_LOST_GRACE_MS = 150L

@Composable
internal fun NoticeOverlay(state: CarUiState, actions: CarActions, modifier: Modifier) {
    val notice = state.notices.firstOrNull() ?: return
    // The next one doesn't begin where a swipe left this one.
    key(notice.key) { Banner(notice, state.drivingRestricted, modifier) { actions.dismissNotice(notice) } }
}

/** [notice] over the screen for a while. A swipe hides it, nothing more: its message stays unread, and in the notification centre. */
@Composable
private fun Banner(notice: CarNotice, driving: Boolean, modifier: Modifier, onDismiss: () -> Unit) {
    // On a car with a knob it stays while the knob is on it (to reach "Read aloud"), and longer:
    // getting to a banner takes a tilt and a turn or two, more than a glance and a tap. Other cars
    // keep today's timing.
    var focused by remember { mutableStateOf(false) }
    val knob = CarFocusVisibility.rotary
    val held = focused && knob
    LaunchedEffect(held) {
        if (held) return@LaunchedEffect
        delay(if (knob) NOTICE_KNOB_MS else NOTICE_MS)
        onDismiss()
    }
    BoxWithConstraints(modifier.padding(16.dp)) {
        // Not across the whole of a wide screen; on an upright one the message needs what there is.
        val width = maxOf(maxWidth * 0.6f, minOf(maxWidth, NOTICE_WIDTH))
        Row(
            // Floats over the screen like the call strip; a knob tilt up goes straight to it from anywhere.
            Modifier.width(width).swipesOff(up = true, onGone = onDismiss).onFocusChanged { focused = it.hasFocus }
                .clip(MaterialTheme.shapes.large).rotaryArea(floating = true, upFirst = true)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .carClickable(MaterialTheme.shapes.large, onClick = notice.open?.let { open -> { open(); onDismiss() } }).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (notice.icon != null) {
                Image(notice.icon.asImageBitmap(), null, Modifier.size(56.dp).aspectRatio(1f).clip(CircleShape))
                Spacer(Modifier.width(16.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(notice.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                // While driving a message shows who wrote, not what: it can be read aloud instead.
                Text(if (driving && notice.message) stringResource(R.string.notif_new_message_placeholder) else notice.text,
                    style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            NoticeActions(notice.actions, after = onDismiss)
            RoundIcon(Icons.Rounded.Close, stringResource(R.string.common_dismiss), filled = false, onClick = onDismiss)
        }
    }
}

/** What a banner takes of the screen if it is there. */
private val NOTICE_WIDTH = 860.dp
