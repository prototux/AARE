package net.prototux.aare.host

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.location.Location
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Alert
import androidx.car.app.navigation.model.Trip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import net.prototux.aare.Settings
import net.prototux.aare.car.shown
import net.prototux.aare.media.MediaHub
import net.prototux.aare.notify.CarNotificationListener
import net.prototux.aare.player.VideoSession
import net.prototux.aare.ui.car.CarActions
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.CarUiState
import net.prototux.aare.ui.car.headUnitKey
import net.prototux.aare.ui.car.layoutShelfOpen
import net.prototux.aare.ui.car.leftAlone

/**
 * Everything on the car screen that doesn't depend on how it reaches the car: the app list,
 * hosted car apps, media, notices and the root composable. A projection session (real head unit)
 * and the on-phone preview both drive one of these.
 *
 * Main thread only, except the properties documented as thread-safe for [HostEnvironment].
 */
class CarRuntime(
    val context: Context,
    private val scope: CoroutineScope,
    val settings: Settings,
    val media: MediaHub,
    /** Release [media] in [stop]: true when this runtime created it (the preview), false when shared. */
    private val ownsMedia: Boolean = true,
    /** The car session's runtime (false for the on-phone preview): it takes [active] over a preview. */
    private val primary: Boolean = true,
    /** Offer the "Phone screen" entry at all (off for sessions from the developer TCP server unless opted in). */
    private val phoneScreenAllowed: Boolean = true,
) : HostEnvironment {
    val ui = CarUiState()

    private val main = Handler(Looper.getMainLooper())

    private val shared = RuntimeShared(context, scope, settings, media, ui, main, this)
    internal val hosted = HostedApps(shared)
    internal val panes = CarPanes(shared)
    private val notices = CarNotices(shared)
    val icons = IconLoader(context, this)
    private val navigation = CarNavigation(shared, hosted, panes, notices, icons)
    private val apps = CarAppList(shared, hosted, phoneScreenAllowed)
    internal val voice = CarAssistant(shared, hosted, panes, notices, apps)
    private val feeds = CarFeeds(shared, notices, apps, primary)
    private val screen = CarScreenSettings(shared, hosted)
    private val controls = CarControls(shared, hosted, panes, apps, navigation, voice, feeds)
    internal val video = CarVideoDock(shared, controls)
    val actions: CarActions get() = controls

    // ------------------------------------------------------------------ hooks of the projection session

    /** Navigation status for the cluster. */
    var onTrip by navigation::onTrip
    /** The car's microphone, for the apps on its screen. */
    var microphone by voice::microphone
    var onAssistant by voice::onAssistant
    /**
     * The car session's hook: the car's microphone for the phone's apps during a phone assistant's
     * session (true), whatever the setting, or back to the setting (false). Main thread.
     */
    var phoneAssistantMic: ((Boolean) -> Unit)?
        get() = voice.phoneAssistant.carMic
        set(value) { voice.phoneAssistant.carMic = value }
    /** The screen-capture consent (car audio), which also lets the phone screen be mirrored. */
    var projection: () -> MediaProjection? = { null }
    /** Guidance from a navigation app on the phone (Google Maps, Waze…) changed, or ended (null). */
    var onPhoneGuidance by feeds::onPhoneGuidance
    /** Hands the screen back to the car's own UI (see [CarAppList.exitToCar]). Set before [start]. */
    var exitToCar by apps::exitToCar
    /** The "Exit to car" entry's label after the car. Main thread, then [refreshApps]. */
    var exitLabel by apps::exitLabel
    /** The driving restrictions came on or went off (the car's signal, or the passenger-mode setting). */
    var onDrivingRestricted by screen::onDrivingRestricted

    // ------------------------------------------------------------------ HostEnvironment

    override val driving: Boolean get() = ui.drivingRestricted
    override val night: Boolean get() = ui.night
    override val tryingLayouts: Boolean get() = ui.layoutShelfOpen
    override var screenWidthDp by screen::screenWidthDp
    override var screenHeightDp by screen::screenHeightDp
    override var densityDpi by screen::densityDpi
    /** The car's screen takes touch (false for cars with only a knob or a touchpad), from its input service. */
    var touchscreen by mutableStateOf(true)
    @Volatile override var carLocation: Location? = null
    @Volatile override var carHeading: Float? = null
    // From the setting at once: an app asking before the car's first sensor batch must get the right answer.
    @Volatile override var carLocationShared: Boolean = settings.driving.carGpsForPhone

    override fun contentLimit(type: Int): Int = when (type) {
        // Android Auto's usual limits: generous when parked, shorter lists while driving.
        ConstraintManager.CONTENT_LIMIT_TYPE_LIST -> if (ui.drivingRestricted) 6 else 100
        ConstraintManager.CONTENT_LIMIT_TYPE_GRID -> if (ui.drivingRestricted) 6 else 100
        ConstraintManager.CONTENT_LIMIT_TYPE_PLACE_LIST -> 6
        ConstraintManager.CONTENT_LIMIT_TYPE_ROUTE_LIST -> 3
        ConstraintManager.CONTENT_LIMIT_TYPE_PANE -> 4
        else -> 6
    }

    override fun toast(app: CarAppConnection, text: CharSequence, long: Boolean) {
        notices.notice(app.info.label, text.toString(), app.info.icon, if (long) 6_000 else 3_500)
    }

    override fun startCarApp(from: CarAppConnection, intent: Intent) = navigation.startCarApp(from, intent)
    override fun navigationStarted(app: CarAppConnection) = navigation.navigationStarted(app)
    override fun navigationEnded(app: CarAppConnection) = navigation.navigationEnded(app)
    override fun tripUpdated(app: CarAppConnection, trip: Trip) = navigation.tripUpdated(app, trip)
    override fun alertChanged(app: CarAppConnection, alert: Alert?) = navigation.alertChanged(app, alert)
    override fun openMicrophone(app: CarAppConnection, sink: (ByteArray, Int, Int) -> Unit, onStopped: () -> Unit) =
        voice.openMicrophone(app, sink, onStopped)

    override fun finish(app: CarAppConnection) {
        val id = hosted.idOf(app) ?: return
        if (panes.shows(id)) {
            ui.screen = leftAlone(id, (ui.screen as? CarScreen.App)?.appId, ui.secondaryAppId)?.let { CarScreen.App(it) } ?: CarScreen.Dashboard
            panes.closeSplit()
        }
        if (ui.assistantAppId == id) ui.assistantAppId = null
        // The dashboard's map card would start it again at once. Don't start another one in its
        // place either: two apps that both finish on start would take turns forever.
        if (ui.activeNavAppId == id) ui.activeNavAppId = null
        navigation.navigationEnded(app)
        hosted.finish(id, app)
    }

    // ------------------------------------------------------------------ what the car tells

    /** The session laid the car screen out (see [CarScreenSettings.showCarScreen]). */
    fun showCarScreen(logicalWidth: Int, logicalHeight: Int, carDpi: Int, vehicleDpi: Int?) =
        screen.showCarScreen(logicalWidth, logicalHeight, carDpi, vehicleDpi)
    /** The head unit's driver position. */
    var rightHandDrive by screen::rightHandDrive
    /** The status items the head unit draws itself: the bar leaves them out unless a setting says otherwise. */
    var headUnitChrome by screen::headUnitChrome
    /** The car says it's moving (true) or parked. */
    fun carDriving(driving: Boolean) = screen.carDriving(driving)
    /** The car is moving by its speed, whatever it says itself: see [net.prototux.aare.car.MovingBySpeed]. */
    fun carMoving(moving: Boolean) = screen.carMoving(moving)
    /** Whether a speed would change anything: the limits aren't on already, nor lifted by passenger mode. */
    val speedDecidesLimits: Boolean get() = screen.speedDecidesLimits
    /** Where night mode comes from in this car, null for what every car has. */
    var carNightSource by screen::carNightSource
    /** The car's day/night signal changed. */
    fun carNightMode(night: Boolean) = screen.carNightMode(night)
    /** Pushes the car's GPS ([location]) and/or compass ([compass]) to subscribed apps. Any thread. */
    fun carSensorsChanged(location: Boolean, compass: Boolean) = hosted.carSensorsChanged(location, compass)

    // ------------------------------------------------------------------ start and stop

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "car_theme", "rail_position", "style_theme", "style_layout", "style_accent", "car_themes", "theme_edits", "dark_bar", "hide_bar", "bar_button_x", "bar_button_y", "dashboard_cards", "dashboard_map_big", "dashboard_layouts", "dashboard_custom", "dashboard_layout_preview", "dashboard_take_turns", "dashboard_rotate_seconds", "media_card_buttons_sink", "clock_face", "show_weather", "car_chrome", "ignore_driving",
            "car_text_size", "car_control_size", "night_source", "assistant_stop", "rail_apps", "compact_rail", "rail_spacing", "rail_widgets", "split_screen", "app_list_style", "app_list_look" -> main.post { screen.apply() }
            "wallpaper" -> main.post { ui.wallpaper = ""; screen.apply() }
            "rail_buttons" -> main.post { screen.apply() }
            "video_small_window" -> main.post { if (!settings.videos.videoSmallWindow) VideoSession.closeWindow() }
            // Apps shown or hidden from the phone: update the car's app list now.
            "hidden_apps", "phone_screen", "assistant_pkg", "app_order", "standalone_driving_rules",
            "standalone_apps", "standalone_app_pkgs", "browser", "car_data_app", "videos" -> main.post { refreshApps() }
        }
    }

    fun start() {
        running += this
        // Messages, directions and now playing all need the listener bound: make sure it is.
        CarNotificationListener.rebind(context)
        screen.apply()
        settings.registerListener(settingsListener)
        refreshApps()
        apps.watch()
        feeds.start()
    }

    fun stop() {
        shared.stopped = true
        running.remove(this)
        // The video is the car's while a car is connected: closing the preview on the phone leaves it
        // alone. At once, not posted: the end of the session gives the player its sound on the phone back.
        if (running.none { it.primary }) VideoSession.close()
        voice.phoneAssistant.disconnect()
        feeds.stopHome()
        apps.stopWatching()
        settings.unregisterListener(settingsListener)
        feeds.releasePlaybackGuard()
        screen.stop()
        hosted.release()
        if (ownsMedia) media.release()
    }

    // ------------------------------------------------------------------ for the session, the screens and the car tools

    /** Rescans car apps (package manager work and icons on a background thread). */
    fun refreshApps() = apps.refresh()
    /** The connection for a car app entry, created on first use. */
    fun connection(id: String): CarAppConnection? = hosted.connection(id)
    /** The instrument cluster's session of [nav], if the app has one (FEATURE_CLUSTER). */
    fun clusterConnection(nav: CarAppEntry): CarAppConnection? = hosted.clusterConnection(nav)
    fun acquireVisible(conn: CarAppConnection) = hosted.acquireVisible(conn)
    fun releaseVisible(conn: CarAppConnection) = hosted.releaseVisible(conn)
    /** Packages of the navigation apps hosted on the car screen. */
    fun navigationPackages(): Set<String> = hosted.navigationPackages()

    /** Navigates to [place] in the car's navigation app (geo: query), or false without one. */
    fun navigateTo(place: String): Boolean = navigation.navigateTo(place)
    fun stopNavigation(): Boolean = navigation.stopNavigation()
    /** See [CarNavigation.askToCall]. */
    fun askToCall(number: String, name: String?, by: String, durationMs: Long, said: String?) = navigation.askToCall(number, name, by, durationMs, said)
    /** A launched navigation app on screen didn't take the place it was sent. */
    fun noticeDestinationNotOpened() = navigation.noticeDestinationNotOpened()
    /** Places waiting for a launched phone app, by package (see [CarNavigation.standaloneViews]). Main thread. */
    val standaloneViews get() = navigation.standaloneViews

    /** Opens [packageName]'s app on the car screen, as a tap on its message does; null if the car screen has none. */
    fun opener(packageName: String): (() -> Unit)? = controls.opener(packageName)
    /** Keeps a notification for the notification centre (see [CarNotices.remember]). */
    fun remember(title: String, text: String, icon: Bitmap?, actions: List<Pair<String, () -> Unit>>, source: String? = null, open: (() -> Unit)? = null, message: Boolean = source != null) =
        notices.remember(title, text, icon, actions, source, open, message)
    /** The phone notification [source] was read or removed: drop its entries from the notification centre. */
    fun forget(source: String) = notices.forget(source)
    fun notice(title: String, text: String, icon: Bitmap? = null, durationMs: Long = 4_000, actions: List<Pair<String, () -> Unit>> = emptyList(), message: Boolean = false, source: String? = null, open: (() -> Unit)? = null) =
        notices.notice(title, text, icon, durationMs, actions, message, source, open)

    /** Steering-wheel voice button or the rail's mic (see [CarAssistant.voiceButton]). */
    fun assistant() = voice.voiceButton()
    /** The assistant opened on the car screen through the launcher ([ui].assistantStandalonePkg) failed to start. */
    fun assistantStandaloneFailed(pkg: String) = voice.standaloneFailed(pkg)
    /** The driver closed the assistant bar (see [CarAssistant.stop]). */
    fun stopAssistant() = voice.stop()
    /** The phone assistant's session runs (its bar shows). Main thread. */
    val phoneAssistantRunning: Boolean get() = voice.phoneAssistant.running
    /** A phone app started recording (the assistant, voice typing). Main thread. */
    fun voiceStarted() = voice.voiceStarted()
    /** The recording is done. Main thread. */
    fun voiceEnded() = voice.voiceEnded()
    /** A call took over from the voice input: the full screen stays closed. Main thread. */
    fun voiceCancelled() = voice.voiceCancelled()
    /** Starts the last media app playing again (the "resume music" setting). */
    fun resumeMedia() = feeds.resumeMedia()

    /**
     * Set by a screen that intercepts car keys before normal routing (the video player: waking
     * hidden controls on the first knob press or turn, and taking the car's media keys). Set on
     * the main thread; the car session reads it from its reader thread too.
     */
    @Volatile var screenInput: CarScreenInput? = null

    interface CarScreenInput {
        /** A car key went down or up; true if handled (the car screen's focus doesn't see it). */
        fun onKey(code: Int, down: Boolean, longPress: Boolean): Boolean
        /** The knob turned [delta] detents (positive: clockwise); true if handled. */
        fun onRotary(delta: Int): Boolean
    }

    /** A screen with its own back stack, by the app id that installed the handler (see [CarPanes]). */
    fun registerScreenBack(appId: String, handler: () -> Boolean) = panes.registerScreenBack(appId, handler)
    fun unregisterScreenBack(appId: String, handler: () -> Boolean) = panes.unregisterScreenBack(appId, handler)
    /** Back has nothing left to close: the dashboard, with no editor, assistant or second app over it. */
    val backAtHome: Boolean get() = controls.backAtHome
    /** Back key from the car: applies to the focused pane while split, the one app otherwise. */
    fun back() = controls.back()

    /** The whole car screen. */
    @Composable
    fun Root(modifier: Modifier = Modifier) = CarScreenRoot(this, modifier)

    companion object {
        fun carId(app: CarAppInfo) = "car:${app.service.flattenToShortString()}"
        fun mediaId(pkg: String) = "media:$pkg"
        fun messagingId(pkg: String) = "messages:$pkg"
        fun standaloneId(pkg: String) = "standalone:$pkg"
        const val PHONE_SCREEN_ID = "phone-screen"
        const val BROWSER_ID = "browser"
        const val CAR_DATA_ID = "car-data"
        const val VIDEOS_ID = "videos"
        const val HOME_ID = "home"
        const val OBD_ID = "obd"
        const val PHONE_ID = "phone"
        const val SETTINGS_ID = "car-settings"
        const val NOTIFICATIONS_ID = "notifications"
        const val EXIT_ID = "exit-to-car"

        /**
         * Built-in apps the user may hide from the car's app grid, the same way as any third-party
         * app (`Settings.apps.hiddenApps`, keyed by these fixed ids instead of a package). Only the grid:
         * they stay in [CarUiState.apps] for the bell, the call card and the call keys.
         * [SETTINGS_ID] is deliberately not here: hiding it would lock the user out of the car-side
         * settings from the car itself, with no way back in short of reconnecting and using the phone.
         */
        val HIDEABLE_BUILTIN_IDS = setOf(PHONE_ID, NOTIFICATIONS_ID)

        /** The built-ins of [hidden] (Settings.apps.hiddenApps) the app grid leaves out; never Settings. */
        fun launcherHiddenIds(hidden: Set<String>): Set<String> = HIDEABLE_BUILTIN_IDS intersect hidden

        /**
         * Whether [pkg]'s entry of [kind] goes in the car's app list, with [hidden] the packages
         * hidden on the phone (Settings.apps.hiddenApps). Hiding a package takes its native entries off
         * (car app, media, messaging). A launched phone app ([CarAppKind.STANDALONE]) stays: picking
         * it is a later, more explicit choice than hiding the package. The native entries stay as
         * they are, not replaced by it: the launched version is parked-only by default, so a visible
         * native media entry is what keeps working while driving.
         */
        fun inAppList(pkg: String, kind: CarAppKind, hidden: Set<String>): Boolean =
            kind == CarAppKind.STANDALONE || pkg !in hidden

        /** Started runtimes, oldest first. Main thread. */
        private val running = ArrayList<CarRuntime>()

        /**
         * The car screen being driven now, for the voice assistant's car tools: the car session's
         * runtime, or the preview's when no car is connected (opening or closing the preview
         * during a drive doesn't take the car away). Main thread.
         */
        val active: CarRuntime? get() = running.lastOrNull { it.primary } ?: running.lastOrNull()

        /**
         * The saved-layout key of the car connected now: null with no car, before its name and
         * screen size are known, or for the on-phone preview. Main thread. Its name and size are
         * Compose state; which runtime is the car's isn't, so a reader also watches the connection
         * state (ProjectionService.state) to see a car come or go.
         */
        internal val connectedHeadUnitKey: net.prototux.aare.ui.car.HeadUnitKey?
            get() = running.lastOrNull { it.primary }?.ui?.headUnitKey
    }
}
