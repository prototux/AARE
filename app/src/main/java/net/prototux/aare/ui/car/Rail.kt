package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTouchScale
import net.prototux.aare.ui.theme.carBackdrop

/**
 * The rail, laid out like a car taskbar: the voice button at the driver's end with the
 * menu button (the app grid on the home screen, home anywhere else) next to it, or the buttons
 * chosen for that end ([RailEndButton]), the apps in the
 * middle (navigation, media, phone, settings), the clock and the phone's status at the far end.
 */
@Composable
internal fun Rail(state: CarUiState, actions: CarActions, horizontal: Boolean, area: DpSize) {
    // The "dark bar" setting: night colors for the rail even when the rest is in day colors.
    if (state.darkBar && !state.night) {
        // carBackdrop: a glass theme's rail is transparent, over its night backdrop here, not the day one.
        CarTheme(night = true) { Box(Modifier.carBackdrop()) { RailContent(state, actions, horizontal, area) } }
    } else {
        RailContent(state, actions, horizontal, area)
    }
}

/** What a side rail has room for besides the status button, menu and mic, from [sideRailFit]. */
internal data class SideRailFit(val recentSlots: Int, val status: Boolean, val settings: Boolean, val phone: Boolean = true)

/**
 * Fits the side rail to its [height] inside the padding. Everything takes about 594 dp (the clock,
 * battery and bell 76, network and weather 30, the four apps 328, menu and mic 160), so on shorter screens
 * the phone status and weather go first, then Settings (the launcher has it), then Phone on 480 dp
 * screens (#269: it was cut off; calls still show their card, and the launcher and the steering
 * wheel's call button open it). Dropping items rather than shrinking them keeps every button a full
 * touch target. Those are [touchScale] times as many dp on a layout with a lower density
 * (`carTouchScale`), so the taller screen it gives doesn't hold more of them.
 */
internal fun sideRailFit(height: Dp, touchScale: Float = 1f) = (height / touchScale).let { room -> SideRailFit(
    // A recent app only on tall screens: what an 800 dp screen leaves inside the padding, with Home a button of its own.
    recentSlots = if (room >= 684.dp) 1 else 0,
    status = room >= 594.dp,
    settings = room >= 564.dp,
    // The status button 76, navigation, media and Phone 244, menu and mic 160.
    phone = room >= 480.dp,
) }

/** Whether Home and Apps are two buttons on a side rail of this [height] with so many [apps]: only when nothing has to leave for it. */
internal fun homeFitsSideRail(height: Dp, touchScale: Float = 1f, apps: Int = 4): Boolean =
    sideRailFit(height - 84.dp * (1 + maxOf(0, apps - 4)) * touchScale, touchScale).status

@Composable
private fun RailContent(state: CarUiState, actions: CarActions, horizontal: Boolean, area: DpSize) {
    val look = railLook(state, horizontal)
    val touch = look.touch
    val iconSize = look.iconSize
    // A bottom bar on a portrait screen is short of width (76 dp per button): fewer apps and no
    // weather there, the launcher has them all. Landscape bars keep everything.
    val touchScale = LocalCarTouchScale.current
    val tightBar = horizontal && area.height > area.width && area.width / touchScale < 800.dp
    val tighterBar = tightBar && area.width / touchScale < 640.dp
    val apps = railApps(state, actions, look)
    // A long press: the layout switch (see DashLayoutSwitch), once there's a saved layout.
    val pick = if (state.canPickDashLayout()) ({ state.layoutSwitchPressed(actions) }) else null
    val home: @Composable () -> Unit = { RailButton(Icons.Rounded.Home, stringResource(R.string.dash_menu_home), false, touch, iconSize, onLongClick = pick) { actions.goHome() } }
    val appList: @Composable () -> Unit = { RailButton(Icons.Rounded.Apps, stringResource(R.string.dash_menu_apps), false, touch, iconSize, onLongClick = pick) { actions.openLauncher() } }
    // One button for both, where the bar is too short for two: Apps on the dashboard, Home elsewhere.
    val menu: @Composable () -> Unit = {
        if (state.screen == CarScreen.Dashboard) appList() else home()
    }
    val mic: @Composable () -> Unit = { MicButton(state.listening, touch, iconSize, stop = state.voiceButtonIsStop) { actions.assistant() } }
    val layouts: @Composable () -> Unit = {
        val label = stringResource(R.string.rail_button_layouts)
        RailButton(false, touch, null, { state.layoutSwitchPressed(actions) }) { tint -> DashLayoutIcon(state, area.width / area.height, iconSize, tint, label) }
    }
    // The driver's end, the corner first. Each button past the two the bar is made for takes its room from the rest, one fewer leaves it.
    val ends = state.railButtons.forDisplay(canPickLayout = state.canPickDashLayout(), stopNeeded = state.voiceButtonIsStop)
    val room = area.height - 32.dp - (touch + 8.dp) * (ends.size - 2)
    val homeApart = if (horizontal) !tightBar && area.width / touchScale >= 1000.dp else homeFitsSideRail(room, touchScale, state.railApps.size)
    val endButton: @Composable (RailEndButton) -> Unit = {
        when (it) { RailEndButton.MIC -> mic(); RailEndButton.APPS -> if (homeApart) HomeAndApps(state, look, horizontal, home, appList) else menu(); RailEndButton.LAYOUTS -> layouts() }
    }
    val bell = { state.apps.firstOrNull { it.kind == CarAppKind.NOTIFICATIONS }?.let(actions::openApp) }
    // One poll of the phone's status for the whole rail: its battery widget and network icons share it.
    val phoneStatus = rememberPhoneStatus()
    // What the head unit draws itself (its clock, signal or battery) is left out of the rail.
    val railWidgets = state.railWidgets.filter {
        when (it) { RailWidget.CLOCK -> state.chrome.clock; RailWidget.BATTERY -> state.chrome.battery; else -> true }
    }
    if (horizontal) {
        // On a tight bar the weather gives up its spot first; the clock and battery stay.
        val widgets = if (tightBar) railWidgets - RailWidget.WEATHER else railWidgets
        BottomRail(state, look, widgets, phoneStatus, { bell() }, ends, endButton) {
            apps(if (tightBar) 0 else 2, !tighterBar, true)
        }
    } else {
        val fit = sideRailFit(if (homeApart) room - touch - 8.dp else room, touchScale)
        SideRail(state, look, fit, railWidgets, phoneStatus, { bell() }, ends, endButton) {
            apps(fit.recentSlots, fit.settings, fit.phone)
        }
    }
}

/** Home next to Apps, Home nearer to the corner. */
@Composable
private fun HomeAndApps(state: CarUiState, look: RailLook, horizontal: Boolean, home: @Composable () -> Unit, apps: @Composable () -> Unit) {
    if (!horizontal) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { apps(); home() }
    else Row(horizontalArrangement = Arrangement.spacedBy(look.appSpacing)) { if (state.driverOnRight) { apps(); home() } else { home(); apps() } }
}

/** The side bar's sizes: the theme's, or tighter with the compact rail setting. */
private class RailLook(
    val touch: Dp,
    val iconSize: Dp,
    val logoSize: Dp,
    val railSize: Dp,
    val outerPadding: Dp,
    val appSpacing: Dp,
    val appGap: Dp,
)

@Composable
private fun railLook(state: CarUiState, horizontal: Boolean): RailLook {
    val d = LocalCarDimens.current
    // The compact rail setting: smaller icons and tighter gaps, so it shows the same things in less
    // room. The touch target never shrinks: 76 dp is the car-safety floor (glance and tap while
    // driving), so only what is drawn inside it, the gaps and the rail's margin around it get smaller.
    val compact = state.compactRail
    val scale = if (compact) 0.78f else 1f
    return RailLook(
        touch = d.touchTarget,
        iconSize = d.iconSize * scale,
        logoSize = 48.dp * scale,
        railSize = if (compact) minOf(d.railWidth, d.touchTarget + 4.dp) else d.railWidth,
        outerPadding = if (compact) 10.dp else 16.dp,
        appSpacing = if (compact) 6.dp else 8.dp,
        appGap = (state.railSpacing ?: railGapDp(compact, horizontal)).dp,
    )
}

/**
 * The apps in the middle of the rail, for (recent apps to show, with Settings, with Phone): the ones
 * chosen on the phone, or else the built-in set.
 */
@Composable
private fun railApps(state: CarUiState, actions: CarActions, look: RailLook): @Composable (Int, Boolean, Boolean) -> Unit {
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
    // Like a car taskbar: the apps used last, besides the fixed ones (one on a side rail, for height).
    val fixed = setOfNotNull(nav?.id, media?.id, phone?.id, settings?.id)
    val recent = state.recentAppIds.filter { it !in fixed }.mapNotNull(state::app)
    // The apps chosen on the phone (Settings.bar.railApps), resolved against what's installed now; empty
    // (nothing chosen, or everything chosen is gone) falls back to the rail's built-in set below.
    val selfPackage = LocalContext.current.packageName
    val chosen = resolveRailApps(state.railApps, state.apps, selfPackage)
    val touch = look.touch
    val iconSize = look.iconSize
    val logoSize = look.logoSize
    return if (chosen.isNotEmpty()) { _, _, _ ->
        chosen.forEach { app -> RailApp(app, Icons.Rounded.Apps, on(app), touch, iconSize, logoSize, onLongClick = beside(app)) { actions.openApp(app) } }
    } else { recentSlots, withSettings, withPhone ->
        RailApp(nav, Icons.Rounded.Map, on(nav), touch, iconSize, logoSize, onLongClick = beside(nav)) { nav?.let(actions::openApp) ?: actions.openLauncher() }
        RailApp(media, Icons.Rounded.MusicNote, on(media), touch, iconSize, logoSize, onLongClick = beside(media)) { media?.let(actions::openApp) ?: actions.openLauncher() }
        recent.take(recentSlots).forEach { app -> RailApp(app, Icons.Rounded.Apps, on(app), touch, iconSize, logoSize, onLongClick = beside(app)) { actions.openApp(app) } }
        phone?.takeIf { withPhone }?.let { RailApp(it, Icons.Rounded.Call, on(it), touch, iconSize, logoSize, onLongClick = beside(it)) { actions.openApp(it) } }
        settings?.takeIf { withSettings }?.let { RailApp(it, Icons.Rounded.Settings, on(it), touch, iconSize, logoSize, onLongClick = beside(it)) { actions.openApp(it) } }
    }
}

/** The rail along the bottom: the driver's end, the apps scrolling in the middle, the status at the far end. */
@Composable
private fun BottomRail(
    state: CarUiState,
    look: RailLook,
    widgets: List<RailWidget>,
    phoneStatus: PhoneStatusInfo?,
    onBell: () -> Unit,
    ends: List<RailEndButton>,
    endButton: @Composable (RailEndButton) -> Unit,
    apps: @Composable () -> Unit,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerLowest
    Row(
        Modifier.fillMaxWidth().height(look.railSize).background(container).padding(horizontal = look.outerPadding).rotaryArea(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val driverEnd: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(look.appSpacing), verticalAlignment = Alignment.CenterVertically) {
            (if (state.driverOnRight) ends.asReversed() else ends).forEach { endButton(it) }
        } }
        val status: @Composable () -> Unit = { Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            RailWidgets(widgets - StatusButtonWidgets, state.weather.takeIf { state.weatherInBar }, phoneStatus, horizontal = true, spacing = 10.dp)
            if (state.chrome.phoneSignal) NetworkStatusIcons(phoneStatus)
            StatusButton(state, widgets, phoneStatus, horizontal = true, onBell)
        } }
        if (state.driverOnRight) status() else driverEnd()
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(look.appGap)) {
                apps()
            }
        }
        if (state.driverOnRight) driverEnd() else status()
    }
}

/** The rail down the side: status on top, the apps in the room left, the end's buttons at the bottom. */
@Composable
private fun SideRail(
    state: CarUiState,
    look: RailLook,
    fit: SideRailFit,
    railWidgets: List<RailWidget>,
    phoneStatus: PhoneStatusInfo?,
    onBell: () -> Unit,
    ends: List<RailEndButton>,
    endButton: @Composable (RailEndButton) -> Unit,
    apps: @Composable () -> Unit,
) {
    val container = MaterialTheme.colorScheme.surfaceContainerLowest
    Column(
        Modifier.fillMaxHeight().width(look.railSize).background(container).padding(vertical = look.outerPadding).rotaryArea(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StatusButton(state, railWidgets, phoneStatus, horizontal = false, onBell)
        // Short on room: the other widgets and the network icons give up their place.
        if (fit.status) {
            RailWidgets(railWidgets - StatusButtonWidgets, state.weather.takeIf { state.weatherInBar }, phoneStatus, horizontal = false, spacing = 6.dp)
            Spacer(Modifier.height(4.dp))
            if (state.chrome.phoneSignal) NetworkStatusIcons(phoneStatus)
        }
        // The apps are the only weighted child, so they are measured last and are the part that
        // gives up space: the end's buttons (Apps, the only way home on touch-only units) keep their size.
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(look.appGap),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { apps() }
        }
        ends.asReversed().forEachIndexed { i, button ->
            if (i > 0) Spacer(Modifier.height(8.dp))
            endButton(button)
        }
    }
}
