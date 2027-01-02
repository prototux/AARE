package net.prototux.aare.ui.car

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SpaceDashboard
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.AppsLook
import net.prototux.aare.ui.theme.BarForm
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.IconDrawing
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.LocalCarTouchScale
import net.prototux.aare.ui.theme.OpenMark
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.ui.theme.Pattern
import net.prototux.aare.ui.theme.appIconFilter
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.carSurfaceColor

/**
 * The dock layout, like CarPlay's: a dock on the driver's side with the time, the chosen apps, voice and
 * the home button; a home screen of app icons in pages; the dashboard. The theme gives the colours
 * and shapes; the dock and the home screen stay in night colours, unless the theme's bar floats
 * ([dockNight]).
 */
@Composable
internal fun DockShell(
    state: CarUiState,
    actions: CarActions,
    appContent: @Composable (CarAppEntry, Modifier) -> Unit,
    navMap: @Composable (CarAppEntry, Modifier) -> Unit,
    overlay: @Composable (Modifier) -> Unit,
    /** Insets the UI into the head unit's visible area (the codec frame minus its margins). */
    modifier: Modifier = Modifier,
) {
    // A Surface, not a background: it also sets the content colour, which text without its own
    // colour (song titles, events) takes. Without it that text is black, unreadable at night.
    Surface(color = carSurfaceColor(), contentColor = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxSize().carBackdrop()) {
        BoxWithConstraints(Modifier.fillMaxSize().then(modifier)) {
            val content: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier.rotaryArea()) {
                    when (val screen = state.screen) {
                        CarScreen.Dashboard -> Dashboard(state, actions, navMap, Modifier.fillMaxSize(), 12.dp)
                        CarScreen.Launcher -> Home(state, actions)
                        is CarScreen.App -> state.app(screen.appId)?.let { appContent(it, Modifier.fillMaxSize()) } ?: Home(state, actions)
                    }
                }
            }
            val portrait = maxHeight > maxWidth
            val screen = DpSize(maxWidth, maxHeight)
            if (state.barHideable) {
                // The dock hidden behind its button (a setting): the content takes the whole screen.
                content(Modifier.fillMaxSize())
                val side = when { portrait -> Alignment.BottomCenter; state.driverOnRight -> Alignment.CenterEnd; else -> Alignment.CenterStart }
                HiddenBar(state, actions, screen, barButtonDefaultX(portrait, state.driverOnRight), side) {
                    Dock(state, actions, if (portrait) screen.width else screen.height, horizontal = portrait)
                }
            } else if (portrait) {
                // Portrait screens: the dock along the bottom, as in CarPlay on tall screens.
                Column(Modifier.fillMaxSize()) {
                    content(Modifier.weight(1f).fillMaxWidth())
                    Dock(state, actions, screen.width, horizontal = true)
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    if (!state.driverOnRight) Dock(state, actions, screen.height)
                    content(Modifier.weight(1f).fillMaxHeight())
                    if (state.driverOnRight) Dock(state, actions, screen.height)
                }
            }
            overlay(Modifier.align(Alignment.BottomCenter))
            val bar = if (portrait && !state.barHideable) dockSize() else 0.dp
            OverMap { NoticeOverlay(state, actions, Modifier.align(Alignment.TopCenter), bottomBar = bar) }
            CallOverlay(state, actions, Modifier.align(Alignment.TopCenter), bottomBar = bar)
        }
    }
}

/** Whether the dock and its home screen are in night colours now: always, but a theme whose bar floats has both follow the day, except for the "dark bar" setting. */
internal fun dockNight(form: BarForm, night: Boolean, darkBar: Boolean = false): Boolean = form != BarForm.PILL || night || darkBar

@Composable
private fun Dock(state: CarUiState, actions: CarActions, length: Dp, horizontal: Boolean = false) {
    // Before the night colours, whose skin may be another one.
    val wanted = LocalCarSkin.current.bar.form
    val night = dockNight(wanted, state.night, state.darkBar)
    CarTheme(night) {
        val edge = when { horizontal -> BarEdge.BOTTOM; state.driverOnRight -> BarEdge.END; else -> BarEdge.START }
        // Nothing of the dock's stands on a shelf: there it's a strip.
        val form = if (wanted == BarForm.PILL) BarForm.PILL else BarForm.STRIP
        // A short screen (480 dp): less room around the buttons and no network icons, so the three apps stay in view.
        val short = !horizontal && length / LocalCarTouchScale.current < 520.dp
        val shape = barShape(form, edge, length, dockSize(), LocalCarDimens.current.touchTarget, strip = if (short) 8.dp else 14.dp, counted = 28.dp)
        DockContent(state, actions, shape, length - shape.shorter, short, darkened = night && !state.night)
    }
}

@Composable
private fun DockContent(state: CarUiState, actions: CarActions, shape: BarShape, length: Dp, short: Boolean, darkened: Boolean) {
    val horizontal = shape.edge == BarEdge.BOTTOM
    val floats = shape.form == BarForm.PILL
    val nav = state.app(state.activeNavAppId) ?: state.apps.firstOrNull { it.isNavigation }
    val media = state.app(state.activeMediaAppId) ?: state.apps.firstOrNull { it.kind == CarAppKind.MEDIA }
    val phone = state.apps.firstOrNull { it.kind == CarAppKind.PHONE }
    val dockApps = resolveRailApps(state.railApps, state.apps, LocalContext.current.packageName)
        .ifEmpty { listOfNotNull(nav, media, phone) }
    val voiceLook = LocalCarSkin.current.bar.voice
    val voice: @Composable () -> Unit = if (voiceLook != null) {
        { MicButton(state.listening, stop = state.voiceButtonIsStop) { actions.assistant() } }
    } else {
        {
            val scheme = MaterialTheme.colorScheme
            val stop = state.voiceButtonIsStop
            val idle = if (floats) Color.Transparent else scheme.secondaryContainer
            Box(Modifier.size(LocalCarDimens.current.touchTarget).clip(CircleShape).background(when { stop -> scheme.error; state.listening -> scheme.primary; else -> idle })
                .carClickable(CircleShape) { actions.assistant() }, contentAlignment = Alignment.Center) {
                if (stop) Icon(Icons.Rounded.Stop, stringResource(R.string.assistant_stop), tint = scheme.onError, modifier = Modifier.size(LocalCarDimens.current.iconSize))
                else Icon(Icons.Rounded.Mic, stringResource(R.string.dash_menu_voice),
                    tint = when { state.listening -> scheme.onPrimary; floats -> scheme.onSurface; else -> scheme.onSecondaryContainer },
                    modifier = Modifier.size(LocalCarDimens.current.iconSize))
            }
        }
    }
    // Long presses: the layout switch (see DashLayoutSwitch), once there's a saved layout.
    val pick = if (state.canPickDashLayout()) ({ state.layoutSwitchPressed(actions) }) else null
    val apps: @Composable () -> Unit = { DockControl(Icons.Rounded.Apps, stringResource(R.string.dash_menu_apps), floats, pick) { actions.openLauncher() } }
    val home: @Composable () -> Unit = { DockControl(Icons.Rounded.SpaceDashboard, stringResource(R.string.dash_menu_dashboard), floats, pick) { actions.goHome() } }
    // Two buttons where the dock is long enough, else one: the dashboard on the app grid, the app grid elsewhere.
    val apart = dockHasHome(length / LocalCarTouchScale.current, horizontal)
    val menu: @Composable () -> Unit = { if (state.screen == CarScreen.Launcher) home() else apps() }
    val phoneStatus = rememberPhoneStatus()
    val status: @Composable () -> Unit = {
        val shown = listOfNotNull(RailWidget.CLOCK.takeIf { state.chrome.clock }, RailWidget.BATTERY.takeIf { state.chrome.battery })
        StatusButton(state, shown, phoneStatus, horizontal = false) { state.apps.firstOrNull { it.kind == CarAppKind.NOTIFICATIONS }?.let(actions::openApp) }
    }
    val appButtons: @Composable () -> Unit = {
        dockApps.forEach { app ->
            DockButton(app, open = state.screen == CarScreen.App(app.id), shape.edge) { actions.openApp(app) }
        }
    }
    // carBackdrop: a glass theme's dock is transparent, over the backdrop of its own colours.
    val strip = Modifier.carBackdrop().background(MaterialTheme.colorScheme.surfaceContainerLowest)
    val body = Modifier.bar(shape, dockSize(), statusFirst = true, overContent = darkened || barOverContent(state), strip).rotaryArea()
    if (horizontal) {
        Row(body, verticalAlignment = Alignment.CenterVertically) {
            status()
            if (state.chrome.phoneSignal) NetworkStatusIcons(phoneStatus)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) { appButtons() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { voice(); if (apart) { home(); apps() } else menu() }
        }
        return
    }
    Column(body, horizontalAlignment = Alignment.CenterHorizontally) {
        status()
        if (!short) {
            if (state.chrome.phoneSignal) NetworkStatusIcons(phoneStatus)
            WeatherChip(state.weather.takeIf { state.weatherInBar })
        }
        // Only the apps are weighted: on a short screen they scroll, and voice and home keep their size.
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { appButtons() }
        }
        val gap = if (short) 8.dp else 12.dp
        voice()
        Spacer(Modifier.height(gap))
        if (apart) { apps(); Spacer(Modifier.height(gap)); home() } else menu()
    }
}

/** The home screen: app icons in pages of two rows (more on portrait screens), with page dots; or the list ([AppListStyle]). */
@Composable
private fun Home(state: CarUiState, actions: CarActions) = CarTheme(night = dockNight(LocalCarSkin.current.bar.form, state.night)) {
    val scheme = MaterialTheme.colorScheme
    val skin = LocalCarSkin.current
    BoxWithConstraints(
        Modifier.fillMaxSize().carBackdrop().then(
            // A theme's own background is the one of its home screen too.
            if (skin.background != Pattern.NONE) Modifier
            else Modifier.background(Brush.verticalGradient(listOf(scheme.primaryContainer, scheme.surfaceContainerLowest, scheme.background))),
        ),
    ) {
        if (state.appListStyle == AppListStyle.LIST) {
            AppListBackdrop(state, Modifier.fillMaxSize()) { AppList(state.launcherApps, state.appListLook, actions::openApp, it, onBack = actions::goHome) }
            return@BoxWithConstraints
        }
        if (skin.apps != AppsLook()) {
            AppPages(state.launcherApps, actions::openApp, Modifier.fillMaxSize(), icon = { app, size -> DockIcon(app, size) })
            return@BoxWithConstraints
        }
        val columns = maxOf(3, (maxWidth / 150.dp).toInt())
        // Two rows in landscape; a portrait screen has room for more.
        val rows = if (maxHeight > maxWidth) (maxHeight / 170.dp).toInt().coerceIn(2, 5) else 2
        val perPage = columns * rows
        val apps = state.launcherApps
        val pages = maxOf(1, (apps.size + perPage - 1) / perPage)
        val pager = rememberPagerState { pages }
        Column(Modifier.fillMaxSize().padding(vertical = 24.dp)) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                    apps.drop(page * perPage).take(perPage).chunked(columns).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { app ->
                                Column(Modifier.width(130.dp).carClickable(MaterialTheme.shapes.medium) { actions.openApp(app) }, horizontalAlignment = Alignment.CenterHorizontally) {
                                    DockIcon(app, 88)
                                    Spacer(Modifier.height(8.dp))
                                    Text(app.label, color = scheme.onSurface, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                                }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.width(130.dp)) }
                        }
                    }
                }
            }
            if (pages > 1) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) {
                    repeat(pages) { i ->
                        Box(Modifier.padding(4.dp).size(8.dp).clip(CircleShape)
                            .background(if (i == pager.currentPage) scheme.onSurface else scheme.onSurface.copy(alpha = 0.35f)))
                    }
                }
            }
        }
    }
}

/** Whether a dock this long ([length] in full-size buttons' dp) has Home and Apps as two buttons: with its three apps still in view. */
internal fun dockHasHome(length: Dp, horizontal: Boolean) = length >= if (horizontal) 640.dp else 660.dp

/** One of the dock's own buttons, in the shape of its app icons; only its symbol in a dock that [floats]. */
@Composable
private fun DockControl(icon: ImageVector, label: String, floats: Boolean, onLongClick: (() -> Unit)?, onClick: () -> Unit) {
    val d = LocalCarDimens.current
    val shape = LocalCarTheme.current.appIcon
    val colors = MaterialTheme.colorScheme
    val fill = if (floats) Color.Transparent else colors.secondaryContainer
    Box(Modifier.size(d.touchTarget).clip(shape).background(fill).carClickable(shape, onLongClick = onLongClick, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = if (floats) colors.onSurface else colors.onSecondaryContainer, modifier = Modifier.size(d.iconSize))
    }
}

/** How wide the dock is, or how high along the bottom: a full-size button and some room around it. */
@Composable
private fun dockSize(): Dp = maxOf(96.dp, LocalCarDimens.current.touchTarget + 12.dp)

/** An app in the dock: the icon as it was, with the space around it to press too, and the theme's mark while it's [open]. The tint never marked it here. */
@Composable
private fun DockButton(app: CarAppEntry, open: Boolean, edge: BarEdge, onClick: () -> Unit) {
    val shape = LocalCarTheme.current.appIcon
    val marked = open && LocalCarSkin.current.openApp != OpenMark.TINT
    Box(
        Modifier.size(LocalCarDimens.current.touchTarget).openMark(marked, edge).clip(shape).background(openFill(marked)).carClickable(shape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { DockIcon(app, 60, marked) }
}

/** An app's icon on a plate of its own, so a round one fills the same square as the others; a symbol needs none. */
@Composable
private fun DockIcon(app: CarAppEntry, sizeDp: Int, open: Boolean = false) {
    val shape = LocalCarTheme.current.appIcon
    val skin = LocalCarSkin.current
    val scheme = MaterialTheme.colorScheme
    if (skin.icons.drawing == IconDrawing.SYMBOL) {
        AppPicture(app, sizeDp.dp, scheme.onPrimary.takeIf { open && skin.openApp == OpenMark.FILLED }, open)
        return
    }
    val framed = open && skin.openApp == OpenMark.FRAME
    val look = (if (skin.icons.gloss) Modifier.glossy() else Modifier).then(if (skin.icons.frame || framed) Modifier.iconFrame(framed) else Modifier)
    Box(Modifier.size(sizeDp.dp).clip(shape).background(scheme.secondaryContainer).then(look), contentAlignment = Alignment.Center) {
        val icon = app.icon
        if (icon != null) Image(icon.asImageBitmap(), app.label, Modifier.size((sizeDp * 0.82f).dp).clip(shape), colorFilter = appIconFilter())
        else Text(app.label.take(1), color = scheme.onSecondaryContainer, fontSize = (sizeDp / 2.5f).sp, fontWeight = FontWeight.SemiBold)
    }
}
