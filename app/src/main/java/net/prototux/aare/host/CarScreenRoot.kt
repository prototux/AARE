package net.prototux.aare.host

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import net.prototux.aare.R
import net.prototux.aare.car.shown
import net.prototux.aare.launch.StandaloneDisplay
import net.prototux.aare.launch.standaloneDisplay
import net.prototux.aare.mirror.MirrorScreen
import net.prototux.aare.notify.MessagingScreen
import net.prototux.aare.player.VideoCard
import net.prototux.aare.player.VideoDock
import net.prototux.aare.player.VideoFloating
import net.prototux.aare.player.VideoSession
import net.prototux.aare.player.VideosScreen
import net.prototux.aare.settings.AssistantPrefs
import net.prototux.aare.ui.car.BrowserScreen
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarDataScreen
import net.prototux.aare.ui.car.CarFocusVisibility
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.CarSettingsScreen
import net.prototux.aare.ui.car.CarShell
import net.prototux.aare.ui.car.DashCardHooks
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.HomeScreen
import net.prototux.aare.ui.car.LocalDashCardHooks
import net.prototux.aare.ui.car.LocalMediaCardBackdrop
import net.prototux.aare.ui.car.MediaVideoScreen
import net.prototux.aare.ui.car.NotificationsScreen
import net.prototux.aare.ui.car.PhoneScreen
import net.prototux.aare.ui.car.StandaloneAppScreen
import net.prototux.aare.ui.car.barHideable
import net.prototux.aare.ui.car.drawnDensity
import net.prototux.aare.ui.car.headUnitKey
import net.prototux.aare.ui.car.layoutDensityDpi
import net.prototux.aare.ui.car.layoutHidesRail
import net.prototux.aare.ui.car.layoutKey
import net.prototux.aare.ui.car.layoutShelfOpen
import net.prototux.aare.ui.car.railHiddenForLayout
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.LocalCarControlScale
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTouchScale
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.ui.theme.carTouchScale

/** The whole car screen. */
@Composable
internal fun CarScreenRoot(runtime: CarRuntime, modifier: Modifier = Modifier) {
    val ui = runtime.ui
    val media = runtime.media
    val settings = runtime.settings
    val actions = runtime.actions
    val hosted = runtime.hosted
    val assistant = runtime.voice
    val video = runtime.video
    val mediaApps by media.apps.collectAsState()
    // Ambient, not reset by a nested CarTheme (the dark-bar rail calls it again): see LocalCarControlScale.
    val baseDensity = LocalDensity.current
    // No bars while driving (the sound tap is let go too).
    val dashCardHooks = androidx.compose.runtime.remember {
        DashCardHooks(
            icon = runtime.icons::load,
            visualizer = { mod, channel, bars ->
                if (!ui.drivingRestricted) media.CardVisual(mod, ownCard = true, channel = channel, bars = bars)
            },
            cachedMediaArt = media::cachedArt,
            loadMediaArt = media::loadArt,
            video = { mod -> VideoCard(ui.drivingRestricted, settings, onExpand = video::expand, modifier = mod) },
            hasVideo = { VideoSession.item != null },
        )
    }
    val cardBackdrop = remember<@Composable (Modifier) -> Unit> { { mod -> media.CardVisual(mod) } }
    val showCardBackdrop = !ui.drivingRestricted && media.cardVisualOn
    CompositionLocalProvider(
        // The density the car screen is drawn at: the car's, or the shown layout's own (applyDensity).
        LocalDensity provides Density(drawnDensity(baseDensity.density, ui.carDensityDpi, ui.densityDpi), baseDensity.fontScale * ui.textScale),
        LocalCarControlScale provides ui.controlScale,
        // From the layout itself on the phone's preview, which has no density of the car's to draw at.
        LocalCarTouchScale provides carTouchScale(ui.carDensityDpi, if (ui.densityDpi > 0) ui.densityDpi else ui.layoutDensityDpi ?: 0),
        LocalDashCardHooks provides dashCardHooks,
        LocalMediaCardBackdrop provides if (showCardBackdrop) cardBackdrop else null,
    ) {
        CarTheme(night = ui.night, theme = ui.theme) {
            CarShell(
                state = ui,
                actions = actions,
                appContent = { app, mod ->
                    when (app.kind) {
                        CarAppKind.MEDIA -> {
                            val m = mediaApps.firstOrNull { it.packageName == app.packageName }
                            if (m != null) MediaVideoScreen(runtime, m, ui.drivingRestricted, mod)
                        }
                        CarAppKind.MESSAGING -> MessagingScreen(app, ui.drivingRestricted, runtime, mod)
                        CarAppKind.PHONE_SCREEN -> MirrorScreen(runtime, ui.drivingRestricted, mod)
                        CarAppKind.STANDALONE -> {
                            // isNavigation: a navigation app with the navigation rule, shown while driving.
                            val shown = standaloneDisplay(settings.apps.standaloneDrivingRules[app.packageName],
                                ui.drivingRestricted, navigation = app.isNavigation)
                            // Parked only also means its sound stops: see playbackGuard.
                            StandaloneAppScreen(runtime, shown != StandaloneDisplay.SHOWN, app.packageName, mod,
                                audioOnly = shown == StandaloneDisplay.AUDIO_ONLY)
                        }
                        CarAppKind.BROWSER -> BrowserScreen(runtime, ui.drivingRestricted, settings.apps.browserUrl, mod)
                        CarAppKind.CAR_DATA -> CarDataScreen(mod, ui.drivingRestricted)
                        CarAppKind.VIDEOS -> VideosScreen(runtime, ui.drivingRestricted, settings, mod)
                        CarAppKind.HOME -> HomeScreen(ui.home, actions, mod)
                        CarAppKind.OBD -> net.prototux.aare.ui.car.obd.ObdAppScreen(mod, ui.drivingRestricted, location = { runtime.carLocation })
                        CarAppKind.PHONE -> PhoneScreen(runtime, mod)
                        CarAppKind.SETTINGS -> CarSettingsScreen(settings, mod, ui.settingsSection, { ui.settingsSection = it }, ui.drivingRestricted, car = ui.headUnitKey?.headUnitName, layoutEditorAllowed = !ui.drivingRestricted && ui.headUnitKey != null && ui.layout != CarLayout.CLASSIC,
                            layoutEditorShown = ui.layout != CarLayout.CLASSIC) {
                            // Personalizing means using the layouts: switch the shared dashboard to them, if that is the one edited.
                            if (ui.layoutKey == HeadUnitKey.SHARED) {
                                if (!settings.dashboard.dashboardCustom) settings.dashboard.dashboardCustom = true
                                ui.dashboardCustom = true
                            }
                            ui.editingLayout = true
                            ui.screen = CarScreen.Dashboard
                        }
                        CarAppKind.NOTIFICATIONS -> NotificationsScreen(ui, mod)
                        else -> hosted.shownConnection(app.id)?.let { CarAppScreen(it, runtime, mod) }
                    }
                },
                navMap = { app, mod ->
                    val info = hosted.carApps[app.id]
                    if (info != null && !AppQuirks.dashboardNavigationSupported(info.packageName, info.versionCode)) {
                        CarAppLauncherCard(info, mod) { actions.openApp(app) }
                    } else {
                        hosted.shownConnection(app.id)?.let { CarAppScreen(it, runtime, mod, compact = true, onOpen = { actions.openApp(app) }) }
                    }
                },
                // The assistant bar can sit over a navigation app's map: solid in a glass theme.
                overlay = { mod ->
                    assistant.FullScreenAfterVoiceEffect()
                    // Not over the layout shelf, which it would cover in part: the sound plays on meanwhile.
                    if (!media.fullScreen && !ui.layoutShelfOpen && VideoSession.mode == VideoSession.Mode.FLOATING && VideoSession.item != null) {
                        val d = LocalCarDimens.current
                        val rail = if (ui.compactRail && ui.layout == CarLayout.TASKBAR) minOf(d.railWidth, d.touchTarget + 4.dp) else d.railWidth
                        val portrait = runtime.screenHeightDp > runtime.screenWidthDp
                        val barHidden = ui.barHideable || (ui.layout == CarLayout.TASKBAR &&
                            railHiddenForLayout(ui.layoutHidesRail, CarFocusVisibility.touchscreen, CarFocusVisibility.rotary))
                        val bottomBar = !barHidden && (ui.layout == CarLayout.CLASSIC || portrait || (ui.layout == CarLayout.TASKBAR && ui.railBottom))
                        val sideBar = !barHidden && !bottomBar
                        val barOnRight = if (ui.layout == CarLayout.DOCK) ui.driverOnRight else ui.railOnRight
                        val contentWidth = runtime.screenWidthDp.dp - if (sideBar) rail else 0.dp
                        val dockLabel = when (video.target(contentWidth)) {
                            VideoDock.BESIDE -> stringResource(R.string.video_dock_beside)
                            VideoDock.CARD -> stringResource(R.string.video_dock_card)
                            null -> null
                        }
                        VideoFloating(
                            ui.drivingRestricted,
                            onExpand = video::expand,
                            onDock = { video.dock(video.target(contentWidth)) },
                            modifier = mod,
                            dockLabel = dockLabel,
                            insetStart = if (sideBar && !barOnRight) rail else 0.dp,
                            insetEnd = if (sideBar && barOnRight) rail else 0.dp,
                            insetBottom = if (bottomBar) rail else 0.dp,
                        )
                    }
                    if (media.fullScreen) MediaFullScreen(runtime, mod)
                    OverMap {
                    val entry = ui.app(ui.assistantAppId)
                    val conn = entry?.let { hosted.shownConnection(it.id) }
                    val standalonePkg = ui.assistantStandalonePkg
                    val onPhone = ui.phoneAssistant
                    if (entry != null && conn != null) {
                        AssistantBar(entry, conn, runtime, mod,
                            onClose = { ui.assistantAppId = null },
                            onStop = assistant::stop,
                            bigStop = ui.assistantStopStyle != AssistantPrefs.ASSISTANT_STOP_VOICE_BUTTON,
                            onExpand = { ui.assistantAppId = null; runtime.panes.showApp(entry.id) })
                    } else if (standalonePkg != null) {
                        StandaloneAssistantBar(standalonePkg, runtime, mod, onClose = { ui.assistantStandalonePkg = null })
                    } else if (onPhone != null) {
                        PhoneAssistantBar(onPhone, runtime, mod, onStop = assistant.phoneAssistant::stop,
                            bigStop = ui.assistantStopStyle != AssistantPrefs.ASSISTANT_STOP_VOICE_BUTTON)
                    }
                } },
                modifier = modifier,
            )
        }
    }
}


/**
 * A media view on the whole screen (the full-screen visualizer), over the rail too. Back and a
 * knob press leave it. It holds the focus and keeps the knob's turns and the D-pad, so they
 * can't move the focus on the screen hidden under it. Leaving the screen it was opened from closes it.
 */
@Composable
private fun MediaFullScreen(runtime: CarRuntime, modifier: Modifier) {
    val ui = runtime.ui
    val media = runtime.media
    val openedOn = remember { ui.screen }
    // The car's Back reaches Compose's handlers first (SessionInput.back), and the media screen
    // under this one has its own (now playing -> browse): this one, composed later, comes first.
    androidx.activity.compose.BackHandler { media.exitFullScreen() }
    LaunchedEffect(ui.screen) { if (ui.screen != openedOn) media.exitFullScreen() }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    media.FullScreen(ui.drivingRestricted, modifier.fillMaxSize()
        .focusRequester(focus)
        .onPreviewKeyEvent { e ->
            when (e.key) {
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (e.type == KeyEventType.KeyUp) media.exitFullScreen(); true }
                // The knob's turns (Tab) and the D-pad: nothing to move to here.
                Key.Tab, Key.DirectionLeft, Key.DirectionRight, Key.DirectionUp, Key.DirectionDown -> true
                else -> false
            }
        }
        .focusable())
}
