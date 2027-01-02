package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.prototux.aare.ui.theme.carBackdrop
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.appIconFilter

/**
 * The dock layout, like CarPlay's: a dock on the driver's side with the time, three apps, voice and
 * the home button; a home screen of app icons in pages; the dashboard. The theme gives the colours
 * and shapes; the dock and the home screen stay in night colours, as CarPlay's do.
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
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize().carBackdrop()) {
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
            if (state.barHideable) {
                // The dock hidden behind its button (a setting): the content takes the whole screen.
                content(Modifier.fillMaxSize())
                val side = when { portrait -> Alignment.BottomCenter; state.driverOnRight -> Alignment.CenterEnd; else -> Alignment.CenterStart }
                HiddenBar(state, actions, DpSize(maxWidth, maxHeight), barButtonDefaultX(portrait, state.driverOnRight), side) {
                    Dock(state, actions, horizontal = portrait)
                }
            } else if (portrait) {
                // Portrait screens: the dock along the bottom, as in CarPlay on tall screens.
                Column(Modifier.fillMaxSize()) {
                    content(Modifier.weight(1f).fillMaxWidth())
                    Dock(state, actions, horizontal = true)
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    if (!state.driverOnRight) Dock(state, actions)
                    content(Modifier.weight(1f).fillMaxHeight())
                    if (state.driverOnRight) Dock(state, actions)
                }
            }
            overlay(Modifier.align(Alignment.BottomCenter))
            OverMap { NoticeOverlay(state, actions, Modifier.align(Alignment.TopCenter)) }
            CallOverlay(state, actions, Modifier.align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun Dock(state: CarUiState, actions: CarActions, horizontal: Boolean = false) = CarTheme(night = true) {
    val nav = state.app(state.activeNavAppId) ?: state.apps.firstOrNull { it.isNavigation }
    val media = state.app(state.activeMediaAppId) ?: state.apps.firstOrNull { it.kind == CarAppKind.MEDIA }
    val phone = state.apps.firstOrNull { it.kind == CarAppKind.PHONE }
    val voice: @Composable () -> Unit = {
        val scheme = MaterialTheme.colorScheme
        val stop = state.voiceButtonIsStop
        Box(Modifier.size(LocalCarDimens.current.touchTarget).clip(CircleShape).background(when { stop -> scheme.error; state.listening -> scheme.primary; else -> scheme.secondaryContainer })
            .carClickable(CircleShape) { actions.assistant() }, contentAlignment = Alignment.Center) {
            if (stop) Icon(Icons.Rounded.Stop, stringResource(R.string.assistant_stop), tint = scheme.onError, modifier = Modifier.size(LocalCarDimens.current.iconSize))
            else Icon(Icons.Rounded.Mic, stringResource(R.string.dash_menu_voice), tint = if (state.listening) scheme.onPrimary else scheme.onSecondaryContainer,
                modifier = Modifier.size(LocalCarDimens.current.iconSize))
        }
    }
    // The home button: the app grid, or the dashboard when already on it.
    val homeButton: @Composable () -> Unit = {
        val home = state.screen == CarScreen.Launcher
        Box(Modifier.size(LocalCarDimens.current.touchTarget).clip(LocalCarTheme.current.appIcon).background(MaterialTheme.colorScheme.secondaryContainer)
            // A long press: the layout switch (see DashLayoutSwitch), once there's a saved layout.
            .carClickable(LocalCarTheme.current.appIcon, onLongClick = if (state.canPickDashLayout()) ({ state.layoutSwitchPressed(actions) }) else null) {
                if (home) actions.goHome() else actions.openLauncher()
            }, contentAlignment = Alignment.Center) {
            Icon(if (home) Icons.Rounded.SpaceDashboard else Icons.Rounded.Apps, if (home) stringResource(R.string.dash_menu_dashboard) else stringResource(R.string.dash_menu_home),
                tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(LocalCarDimens.current.iconSize))
        }
    }
    if (horizontal) {
        Row(
            // carBackdrop: a glass theme's dock is transparent, over its night backdrop (the dock is always night).
            Modifier.fillMaxWidth().height(dockSize()).carBackdrop().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(horizontal = 14.dp).rotaryArea(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { if (state.chrome.clock) Clock(); PhoneStatusIcons(state.chrome) }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                listOfNotNull(nav, media, phone).forEach { app -> DockButton(app) { actions.openApp(app) } }
            }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { voice(); homeButton() }
        }
        return@CarTheme
    }
    Column(
        Modifier.fillMaxHeight().width(dockSize()).carBackdrop().background(MaterialTheme.colorScheme.surfaceContainerLowest).padding(vertical = 14.dp).rotaryArea(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.chrome.clock) Clock()
        PhoneStatusIcons(state.chrome)
        WeatherChip(state.weather.takeIf { state.weatherInBar })
        // Only the apps are weighted: on a short screen they scroll, and voice and home keep their size.
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                listOfNotNull(nav, media, phone).forEach { app -> DockButton(app) { actions.openApp(app) } }
            }
        }
        voice()
        Spacer(Modifier.height(12.dp))
        homeButton()
    }
}

/** The home screen: app icons in pages of two rows (more on portrait screens), with page dots; or the list ([AppListStyle]). */
@Composable
private fun Home(state: CarUiState, actions: CarActions) = CarTheme(night = true) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(
        Modifier.fillMaxSize().carBackdrop().background(Brush.verticalGradient(listOf(scheme.primaryContainer, scheme.surfaceContainerLowest, scheme.background))),
    ) {
        if (state.appListStyle == AppListStyle.LIST) {
            AppListBackdrop(state, Modifier.fillMaxSize()) { AppList(state.launcherApps, state.appListLook, actions::openApp, it, onBack = actions::goHome) }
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

/** How wide the dock is, or how high along the bottom: a full-size button and some room around it. */
@Composable
private fun dockSize(): Dp = maxOf(96.dp, LocalCarDimens.current.touchTarget + 12.dp)

/** An app in the dock: the icon as it was, with the space around it to press too. */
@Composable
private fun DockButton(app: CarAppEntry, onClick: () -> Unit) {
    val shape = LocalCarTheme.current.appIcon
    Box(Modifier.size(LocalCarDimens.current.touchTarget).clip(shape).carClickable(shape, onClick = onClick), contentAlignment = Alignment.Center) { DockIcon(app, 60) }
}

@Composable
private fun DockIcon(app: CarAppEntry, sizeDp: Int) {
    val shape = LocalCarTheme.current.appIcon
    Box(Modifier.size(sizeDp.dp).clip(shape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
        val icon = app.icon
        if (icon != null) Image(icon.asImageBitmap(), app.label, Modifier.size((sizeDp * 0.82f).dp).clip(shape), colorFilter = appIconFilter())
        else Text(app.label.take(1), color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = (sizeDp / 2.5f).sp, fontWeight = FontWeight.SemiBold)
    }
}
