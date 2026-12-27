package net.prototux.aare.host

import kotlinx.coroutines.flow.first
import android.view.Display
import android.hardware.display.DisplayManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.location.Location
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.Looper
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Alert
import androidx.car.app.navigation.model.Trip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.car.CarData
import net.prototux.aare.host.projected.ProjectedApp
import net.prototux.aare.host.projected.ProjectedApps
import net.prototux.aare.host.projected.ProjectedCarInfo
import net.prototux.aare.launch.StandaloneDrivingRule
import net.prototux.aare.ui.car.NoticeAction
import net.prototux.aare.ui.theme.OverMap
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.Calls
import net.prototux.aare.car.CarChrome
import net.prototux.aare.car.DashboardInfo
import net.prototux.aare.faces.FaceNeed
import net.prototux.aare.faces.FaceStore
import net.prototux.aare.home.HomeAction
import net.prototux.aare.home.HomeHub
import net.prototux.aare.car.LightSensorFeed
import net.prototux.aare.media.MediaHub
import net.prototux.aare.media.SongRating
import net.prototux.aare.media.startingMediaApp
import net.prototux.aare.mirror.MirrorScreen
import net.prototux.aare.notify.CarNotificationListener
import net.prototux.aare.notify.MessagingScreen
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.launch.LaunchedApp
import net.prototux.aare.launch.MapDetail
import net.prototux.aare.launch.StandaloneDisplay
import net.prototux.aare.launch.isNavigationApp
import net.prototux.aare.launch.isStandaloneNavigation
import net.prototux.aare.launch.StandalonePlaybackGuard
import net.prototux.aare.launch.standaloneDisplay
import net.prototux.aare.notify.PhoneGuidance
import net.prototux.aare.player.VideosScreen
import net.prototux.aare.ui.car.BrowserScreen
import net.prototux.aare.ui.car.CarActions
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.HISTORY_MAX
import net.prototux.aare.ui.car.CarInfo
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarCall
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarNotice
import net.prototux.aare.ui.car.CarPane
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.CarSettingsScreen
import net.prototux.aare.ui.car.NotificationsPage
import net.prototux.aare.ui.car.PanelTab
import net.prototux.aare.ui.car.CarShell
import net.prototux.aare.ui.car.DashCardHooks
import net.prototux.aare.ui.car.QueueTrack
import net.prototux.aare.ui.car.LocalDashCardHooks
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.headUnitKey
import net.prototux.aare.ui.car.LocalMediaCardBackdrop
import net.prototux.aare.ui.car.CarUiState
import net.prototux.aare.ui.car.MinimizeButton
import net.prototux.aare.ui.car.barHideable
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.HomeButton
import net.prototux.aare.ui.car.HomeScreen
import net.prototux.aare.ui.car.HomeTileUi
import net.prototux.aare.ui.car.HomeUi
import net.prototux.aare.ui.car.ControlPanel
import net.prototux.aare.ui.car.buttons
import net.prototux.aare.ui.car.NowPlaying
import net.prototux.aare.ui.car.RailWidget
import net.prototux.aare.ui.car.orderKey
import net.prototux.aare.ui.car.CarDataScreen
import net.prototux.aare.ui.car.MediaVideoScreen
import net.prototux.aare.ui.car.PhoneScreen
import net.prototux.aare.ui.car.StandaloneAppScreen
import net.prototux.aare.ui.car.StandaloneMapCard
import net.prototux.aare.ui.car.StandaloneOnCard
import net.prototux.aare.ui.car.backClosesPane
import net.prototux.aare.ui.car.canOpenBeside
import net.prototux.aare.ui.car.leftAlone
import net.prototux.aare.ui.car.messageApp
import net.prototux.aare.ui.car.openInPanes
import net.prototux.aare.ui.car.snapSplitRatio
import net.prototux.aare.ui.car.withoutBars
import net.prototux.aare.ui.theme.CarControlSize
import net.prototux.aare.ui.theme.CarTextSize
import net.prototux.aare.ui.theme.CarTheme
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.LocalCarControlScale
import net.prototux.aare.ui.theme.forPhone
import net.prototux.aare.ui.theme.withAccent
import net.prototux.aare.ui.theme.withOnePane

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
    val icons = IconLoader(context, this)
    private val main = Handler(Looper.getMainLooper())

    /** Hosted car app connections by entry id. */
    private val connections = mutableStateMapOf<String, CarAppConnection>()
    /** Apps that finished themselves: only an explicit open ([connection]) starts them again, not the composition. */
    private val finished = HashSet<String>()
    private val carApps = HashMap<String, CarAppInfo>()
    private val visibleCount = HashMap<CarAppConnection, Int>()

    /** Hooks the projection session sets: navigation status to the cluster, microphone, etc. */
    var onTrip: ((CarAppConnection, Trip?) -> Unit)? = null
    var microphone: ((sink: (ByteArray, Int, Int) -> Unit, onStopped: () -> Unit) -> MicHandle?)? = null
    var onAssistant: (() -> Unit)? = null
    /** A phone assistant opened by the voice button, run as a session: music paused, the car's mic, a bar. */
    private val phoneAssistant = PhoneAssistantController(context, scope) { ui.phoneAssistant = it }
    /**
     * The car session's hook: the car's microphone for the phone's apps during a phone assistant's
     * session (true), whatever the setting, or back to the setting (false). Main thread.
     */
    var phoneAssistantMic: ((Boolean) -> Unit)?
        get() = phoneAssistant.carMic
        set(value) { phoneAssistant.carMic = value }
    /** The screen-capture consent (car audio), which also lets the phone screen be mirrored. */
    var projection: () -> MediaProjection? = { null }
    /** Guidance from a navigation app on the phone (Google Maps, Waze…) changed, or ended (null). */
    var onPhoneGuidance: ((PhoneGuidance?) -> Unit)? = null
    /** Hands the screen back to the car's own UI; null (no "Exit to car" entry) without a head unit. Set before [start]. */
    var exitToCar: (() -> Unit)? = null
    /** The "Exit to car" entry's label after the car (see ExitLabel), or null for the generic one. Main thread, then [refreshApps]. */
    var exitLabel: String? = null

    /** The driving restrictions came on or went off (the car's signal, or the passenger-mode setting). */
    var onDrivingRestricted: (() -> Unit)? = null

    // ------------------------------------------------------------------ HostEnvironment

    override val driving: Boolean get() = ui.drivingRestricted
    override val night: Boolean get() = ui.night
    override var screenWidthDp by mutableIntStateOf(1280)
    override var screenHeightDp by mutableIntStateOf(720)
    override var densityDpi by mutableIntStateOf(160)
    /** The car's screen takes touch (false for cars with only a knob or a touchpad), from its input service. */
    var touchscreen by mutableStateOf(true)
    @Volatile override var carLocation: Location? = null
    @Volatile override var carHeading: Float? = null
    // From the setting at once: an app asking before the car's first sensor batch must get the right answer.
    @Volatile override var carLocationShared: Boolean = settings.carGpsForPhone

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
        notice(app.info.label, text.toString(), app.info.icon, if (long) 6_000 else 3_500)
    }

    override fun startCarApp(from: CarAppConnection, intent: Intent) {
        val action = intent.action
        if (isCall(intent)) {
            val id = idOf(from)
            // Car apps stay connected in the background, and AARE hosts any car app (not only Play-approved
            // ones): only the app on screen, or in the assistant bar, calls straight away; any other is asked.
            call(intent, from.info.label, onScreen = id != null && (shows(id) || ui.assistantAppId == id))
            return
        }
        val isNavigate = action == CarContext.ACTION_NAVIGATE || isNavigationData(intent.dataString)
        // As in CarContext.startCarApp's contract, an explicit component may only start the calling app itself:
        // otherwise any app could hand another a crafted intent and take over the screen. A navigation intent
        // naming another app goes to the driver's navigation app instead.
        val own = intent.component?.takeIf { it.packageName == from.info.packageName }
        // A phone navigation app on the car screen takes the place it understands, a geo: URI. Google Maps' own screen, any.
        val standaloneNav = ui.app(ui.activeNavAppId)?.takeIf { it.kind == CarAppKind.STANDALONE && it.isNavigation }
        if (own == null && isNavigate && standaloneNav != null && (intent.data?.scheme == "geo" || standaloneNav.projected && isNavigationData(intent.dataString))) {
            viewStandalone(standaloneNav, intent.data.toString())
            return
        }
        val target = when {
            own != null -> connections.values.firstOrNull { it.info.service == own }
                ?: carApps.entries.firstOrNull { it.value.service == own && it.value.packageName !in settings.hiddenApps }?.let { connection(it.key) }
            isNavigate -> navConnection()
            else -> null
        }
        if (target == null) {
            notice(from.info.label, if (isNavigate) context.getString(R.string.notif_no_nav_app) else context.getString(R.string.notif_cant_open))
            return
        }
        target.connect(if (isNavigate) navigationIntent(intent, target, forNavigationApp = own == null) else intent)
        show(target)
    }

    /**
     * CarContext.startCarApp's documented phone call. Like Android Auto, the host places it for any car app
     * (they use ACTION_DIAL precisely because they don't hold CALL_PHONE).
     */
    private fun isCall(intent: Intent) = (intent.action == Intent.ACTION_DIAL || intent.action == Intent.ACTION_CALL) && intent.data?.scheme == "tel"

    /**
     * Calls the number of [intent] ([isCall]) for the app [label]: at once when it is [onScreen], else asked first.
     *
     * Vanity letters (1-800-FLOWERS) become digits, then only ASCII digits and '+' are kept, so spacing doesn't count
     * toward the length cap. A '*' or '#' makes it a USSD/MMI code ("**21*...#" call forwarding), not a number: refused,
     * as stripping them would dial a different number.
     */
    private fun call(intent: Intent, label: String, onScreen: Boolean) {
        val raw = PhoneNumberUtils.convertKeypadLettersToDigits(
            intent.data?.schemeSpecificPart.orEmpty().substringBefore(',').substringBefore(';'),
        )
        // An unescaped '#' starts the URI's fragment, so it isn't in the scheme-specific part: check that too.
        val code = raw.any { it == '*' || it == '#' } || intent.data?.encodedFragment != null
        val number = if (code) "" else raw.filter { it in '0'..'9' || it == '+' }.take(20)
        when {
            code -> {
                notice(context.getString(R.string.notif_not_calling_title), context.getString(R.string.notif_not_calling_text, label))
                if (onScreen) showApp(PHONE_ID)
            }
            number.isBlank() -> if (onScreen) showApp(PHONE_ID)
            onScreen -> {
                Calls.place(context, number)
                notice(context.getString(R.string.notif_calling_title, number), context.getString(R.string.notif_asked_by, label))
                showApp(PHONE_ID)
            }
            else -> notice(context.getString(R.string.notif_call_confirm_title, number), context.getString(R.string.notif_asked_by, label), durationMs = 10_000, actions = listOf(NoticeAction(context.getString(R.string.common_call)) {
                Calls.place(context, number)
                showApp(PHONE_ID)
            }))
        }
    }

    /** The launched Android Auto screen of [app] wants something opened that isn't its own: a place's phone number. */
    private fun openFor(app: ProjectedApp, intent: Intent) {
        val id = standaloneId(app.packageName)
        if (isCall(intent)) call(intent, app.label, onScreen = shows(id) || ui.screen == CarScreen.Dashboard && ui.activeNavAppId == id)
        else DiagLog.add("projected app: ${app.packageName} wants ${intent.action} opened${intent.component?.let { " in ${it.packageName}" }.orEmpty()}; not done")
    }

    /**
     * [intent] as the navigation app [target] gets it. A car app's request
     * for the navigation app ([forNavigationApp]) goes on as a Google Maps URL, and every
     * navigation intent is then put in the format the target takes (see [toCarAppNavigation]):
     * the Car App Library's geo: form, or Waze's own for the Waze versions that take it.
     */
    private fun navigationIntent(intent: Intent, target: CarAppConnection, forNavigationApp: Boolean): Intent {
        val alias = intent.hasExtra(EXTRA_LOCATION_ALIAS)
        var action = intent.action
        var data = intent.dataString
        if (forNavigationApp && !alias) {
            // Other navigation data (google.navigation:, a Maps URL) and VIEW intents go on as they are;
            // any other action becomes a navigation.
            val maps = data?.takeIf { it.startsWith("geo:") }?.let(::mapsUrlOf)
            when {
                maps != null -> { action = Intent.ACTION_VIEW; data = maps }
                action != Intent.ACTION_VIEW -> action = CarContext.ACTION_NAVIGATE
            }
        }
        val waze = AppQuirks.takesWazeNavigationFormat(target.info.packageName, target.info.versionCode)
        val out = runCatching {
            val request = toCarAppNavigation(action, data, alias, waze)
            if (waze && !wazeTakes(request, alias, target.info.packageName)) return@runCatching null
            Intent(intent).setAction(request.action).setData(request.data?.let(android.net.Uri::parse)).apply {
                if (forNavigationApp) component = null
                request.avoid?.let { putExtra("avoid", it) }
            }
        }.onFailure { Log.w(TAG, "navigation intent for ${target.info.packageName} not converted", it) }.getOrNull()
        // A Waze request that isn't well formed, or that Waze has nothing to open with, goes as the plain
        // navigation intent the app has always been given, so a Waze update can't lose the destination.
        return out ?: if (intent.action != CarContext.ACTION_NAVIGATE) Intent(CarContext.ACTION_NAVIGATE, intent.data) else intent
    }

    /**
     * Whether Waze ([pkg]) takes [request]: well formed, and for a search or a command, one of its
     * activities answers it (a navigation goes to its car app session, which always takes it).
     */
    private fun wazeTakes(request: NavigationRequest, alias: Boolean, pkg: String): Boolean {
        if (!isWazeRequest(request, alias)) return false
        if (request.action == CarContext.ACTION_NAVIGATE) return true
        val probe = Intent(request.action, request.data?.let(android.net.Uri::parse)).setPackage(pkg)
        return context.packageManager.queryIntentActivities(probe, 0).isNotEmpty()
    }

    override fun finish(app: CarAppConnection) {
        val id = idOf(app) ?: return
        if (shows(id)) {
            ui.screen = leftAlone(id, (ui.screen as? CarScreen.App)?.appId, ui.secondaryAppId)?.let { CarScreen.App(it) } ?: CarScreen.Dashboard
            actions.closeSplit()
        }
        if (ui.assistantAppId == id) ui.assistantAppId = null
        // The dashboard's map card would start it again at once. Don't start another one in its
        // place either: two apps that both finish on start would take turns forever.
        if (ui.activeNavAppId == id) ui.activeNavAppId = null
        if (navigatingApp === app) navigationEnded(app)
        visibleCount.remove(app)
        app.release()
        // Before the removal: the screen fading out recomposes on it and would otherwise bind the app again.
        finished += id
        connections.remove(id)
    }

    /** The app whose trip the dashboard and the cluster show. */
    private var navigatingApp: CarAppConnection? = null

    override fun navigationStarted(app: CarAppConnection) {
        if (app.cluster) return
        // One navigation at a time, as in Android Auto: the other app is told to stop.
        connections.values.filter { it !== app && it.navigating }.forEach { it.stopNavigation() }
        navigatingApp = app
        idOf(app)?.let { ui.activeNavAppId = it; settings.lastNavApp = app.info.packageName }
    }

    override fun navigationEnded(app: CarAppConnection) {
        // An app we stopped may end after the new one started: keep the new one's trip.
        if (app.cluster || navigatingApp !== app) return
        navigatingApp = null
        ui.trip = null
        ui.tripPackage = null
        onTrip?.invoke(app, null)
    }

    override fun tripUpdated(app: CarAppConnection, trip: Trip) {
        if (app.cluster) return // the main session reports the same trip
        if (navigatingApp != null && navigatingApp !== app) return
        ui.trip = trip
        ui.tripPackage = app.info.packageName
        onTrip?.invoke(app, trip)
    }

    /** Heads-up notices standing in for apps' alerts while the app's screen isn't up. */
    private val alertNotices = HashMap<CarAppConnection, CarNotice>()

    override fun alertChanged(app: CarAppConnection, alert: Alert?) {
        alertNotices.remove(app)?.let { ui.notices.remove(it) }
        if (alert == null || app.cluster) return
        if (!AppQuirks.NAVIGATION_ALERTS_AS_NOTIFICATIONS.matches(app.info.packageName, app.info.versionCode)) return
        // These apps' alerts ("Accept new route?") also reach a driver who
        // isn't looking at the app (its dashboard card, another app): on its screen, its own card shows it.
        val id = idOf(app) ?: return
        if (shows(id)) return
        val duration = alert.durationMillis.takeIf { it > 0 } ?: ALERT_NOTICE_MS
        val actions = alert.actions.take(2).map { action ->
            NoticeAction(action.title?.toString() ?: context.getString(R.string.common_ok),
                picture = if (action.title != null) null else action.icon?.let { icons.load(it, 96, app.info.packageName) }) { app.alertAction(alert, action) }
        }
        val n = CarNotice("n${++noticeSeq}", alert.title.toString(), alert.subtitle?.toString().orEmpty(), app.info.icon, actions)
        ui.notices.add(n)
        alertNotices[app] = n
        main.postDelayed({
            ui.notices.remove(n)
            if (alertNotices[app] === n) app.alertTimedOut(alert)
        }, duration)
    }

    /** The instrument cluster's session of [nav], if the app has one (FEATURE_CLUSTER). */
    private val clusterConnections = HashMap<String, CarAppConnection>()

    fun clusterConnection(nav: CarAppEntry): CarAppConnection? {
        if (stopped) return null // see connection()
        clusterConnections[nav.id]?.let { return it }
        // Some versions of some apps get no cluster session (AppQuirks.CLUSTER_DISABLED).
        val info = carApps[nav.id]?.takeIf {
            CarAppInfo.CATEGORY_CLUSTER in it.categories && !AppQuirks.CLUSTER_DISABLED.matches(it.packageName, it.versionCode)
        } ?: return null
        return CarAppConnection(context, info, this, cluster = true).also { clusterConnections[nav.id] = it }
    }

    override fun openMicrophone(app: CarAppConnection, sink: (ByteArray, Int, Int) -> Unit, onStopped: () -> Unit): MicHandle? {
        // Binder thread. Car apps stay bound in the background: only one the driver sees (on screen, on the
        // dashboard's map card, in the assistant bar) or the assistant just asked to listen may open the mic.
        if (!app.shown && ui.assistantAppId?.let { connections[it] } !== app) {
            Log.w(TAG, "${app.info.packageName}: microphone refused, not on screen")
            return null
        }
        // The rail's mic and the assistant bar show when an app listens.
        val handle = microphone?.invoke(sink) { main.post { ui.listening = false }; onStopped() } ?: return null
        main.post { ui.listening = true }
        return MicHandle { handle.close(); main.post { ui.listening = false } }
    }

    // ------------------------------------------------------------------ car screen settings

    /** The car's own day/night signal, if it sent one. */
    private var carNight: Boolean? = null
    /** The phone's light sensor's night/day reading, while Settings.nightSource asks for it. */
    private var lightNight: Boolean? = null
    private var lightSensor: LightSensorFeed? = null
    /** Set by [stop]: a settings change queued before it must not start the light sensor again. */
    private var stopped = false
    /** The head unit's driver position. */
    var rightHandDrive = false
        set(v) { field = v; applyScreenSettings() }
    /** The status items the head unit draws itself: the bar leaves them out unless a setting says otherwise. */
    var headUnitChrome = CarChrome.NONE
        set(v) { field = v; applyScreenSettings() }

    /** The car's driving signal (parked or not), before the passenger-mode setting. */
    private var carDriving = false

    /** The car says it's moving (true) or parked. */
    fun carDriving(driving: Boolean) {
        carDriving = driving
        applyScreenSettings()
    }

    /** The car is moving by its speed, whatever it says itself: see [net.prototux.aare.car.MovingBySpeed]. */
    private var carMoving = false

    fun carMoving(moving: Boolean) {
        carMoving = moving
        applyScreenSettings()
    }

    /** Whether a speed would change anything: the limits aren't on already, nor lifted by passenger mode. */
    val speedDecidesLimits: Boolean get() = !carDriving && !settings.ignoreDriving

    /** The car's day/night signal changed. */
    fun carNightMode(night: Boolean) {
        carNight = night
        applyScreenSettings()
    }

    /** Applies the theme and bar position settings (also when they change during a drive). */
    private fun applyScreenSettings() {
        updateLightSensor()
        ui.assistantStopStyle = settings.assistantStopStyle
        val night = when (settings.carTheme) {
            Settings.THEME_DARK -> true
            Settings.THEME_LIGHT -> false
            // The light sensor hasn't reported yet (just switched on, or unavailable): fall back
            // to the car's own signal rather than guessing, so the screen doesn't start wrong.
            else -> if (settings.nightSource == Settings.NIGHT_SOURCE_LIGHT_SENSOR) lightNight ?: carNight ?: true else carNight ?: true
        }
        if (ui.night != night) {
            ui.night = night
            configurationChanged()
        }
        val position = settings.railPosition
        // Passenger mode lifts the driving restrictions (keyboard, list lengths, phone screen).
        val restricted = (carDriving || carMoving) && !settings.ignoreDriving
        val changed = ui.drivingRestricted != restricted
        ui.drivingRestricted = restricted
        // A phone assistant shown through the launcher is parked only, like other launched apps.
        if (ui.drivingRestricted) ui.assistantStandalonePkg = null
        // The Cockpit's track pages (timed runs, lap timer, dyno) are parked only too.
        net.prototux.aare.obdapp.ObdApp.trackAllowed = !ui.drivingRestricted
        if (changed) onDrivingRestricted?.invoke()
        ui.theme = CarThemes.byId(settings.carThemeId).forPhone(context).withAccent(settings.carAccent, context).withOnePane(settings.onePane)
        ui.layout = CarLayout.byId(settings.carLayoutId)
        ui.textScale = CarTextSize.byId(settings.carTextSize).fontScale
        ui.controlScale = CarControlSize.byId(settings.carControlSize).scale
        ui.colorsMusicDelayMs = settings.visualizerDelayMs.takeIf { settings.colorsToMusic }
        ui.darkBar = settings.darkBar
        ui.hideBar = settings.hideBar
        ui.barButtonPosition = settings.barButtonPosition
        // Shown again for good (setting off, or driving): the next time it hides, it starts hidden.
        if (!ui.barHideable) ui.barRevealed = false
        ui.dashboardCards = DashCard.parse(settings.dashboardCards)
        ui.minimizedCards = settings.minimizedCards
        ui.minimizedBefore = settings.minimizedBefore
        ui.minimizeButton = MinimizeButton.byId(settings.minimizeButton)
        ui.hideMinimizeButton = settings.hideMinimizeButton
        val shares = settings.appsShareScreen && ui.layout.floats
        if (shares != ui.sharesScreen) {
            ui.sharesScreen = shares
            // The app on screen now, but none from earlier: that one has ended.
            ui.sharingAppId = ui.app((ui.screen as? CarScreen.App)?.appId)?.takeIf { shares && ui.canShare(it) }?.id
        }
        ui.dashboardMapBig = settings.dashboardMapBig
        ui.dashLayouts = DashLayoutStore.fromJson(settings.dashboardLayouts)
        ui.dashboardCustom = settings.dashboardCustom
        ui.dashTakeTurns = settings.dashboardTakeTurns
        ui.dashRotateSeconds = settings.dashboardRotateSeconds
        applyClockFace(settings.clockFace)
        // Driving without Passenger mode: no layout editing.
        // The classic style has no dashboard to edit.
        if (ui.drivingRestricted || ui.layout == CarLayout.CLASSIC || ui.layout.floats) ui.editingLayout = false
        ui.weatherInBar = settings.showWeather
        ui.chrome = CarChrome.shown(settings.carChrome, headUnitChrome)
        ui.railWidgets = RailWidget.parse(settings.railWidgets)
        ui.carInfo = CarInfo.parse(settings.carInfo)
        ui.railApps = settings.railApps
        ui.compactRail = settings.compactRail
        ui.railSpacing = settings.railSpacing
        val wallpaper = settings.wallpaper
        if (wallpaper != ui.wallpaper || (wallpaper == Settings.WALLPAPER_CUSTOM && ui.wallpaperImage == null)) {
            ui.wallpaper = wallpaper
            ui.wallpaperImage = null
            if (wallpaper == Settings.WALLPAPER_CUSTOM) scope.launch {
                ui.wallpaperImage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { android.graphics.BitmapFactory.decodeFile(java.io.File(context.filesDir, Settings.WALLPAPER_FILE).path) }.getOrNull()
                }
            }
        }
        ui.railBottom = position == Settings.RAIL_BOTTOM
        ui.driverOnRight = rightHandDrive
        ui.railOnRight = when (position) {
            Settings.RAIL_LEFT -> false
            Settings.RAIL_RIGHT -> true
            else -> rightHandDrive
        }
        ui.splitScreenSetting = settings.splitScreen
        // Turned off (or switched to a layout split doesn't support): close an active split rather
        // than leave a pane the setting no longer allows opening another one into.
        if (!ui.splitScreenSetting || (ui.layout != CarLayout.TASKBAR && !ui.layout.floats)) ui.secondaryAppId = null
    }

    private var clockFaceId: String? = null
    private var clockFaceJob: Job? = null

    /** The clock card's style, its design file read off the main thread. */
    private fun applyClockFace(id: String) {
        if (id == clockFaceId) return
        clockFaceId = id
        clockFaceJob?.cancel()
        clockFaceJob = scope.launch { ui.clockFace = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { FaceStore.clock(context, id) } }
    }

    /** The weather for the bar's clock, the weather card, or a clock style or card of the user's that shows it. */
    private fun weatherWanted() = ui.weatherInBar || ui.dashboardUses(DashCard.WEATHER) || FaceNeed.WEATHER in ui.dashboardFaceNeeds()

    /** The calendar for its card, or a clock style or card of the user's that shows the next event. */
    private fun calendarWanted() = ui.dashboardUses(DashCard.CALENDAR) || FaceNeed.CALENDAR in ui.dashboardFaceNeeds()

    /**
     * Starts or stops the phone's light sensor: on only while the colours follow day/night
     * ([Settings.THEME_AUTO]) and [Settings.nightSource] is the light sensor, so a fixed dark or
     * light theme never keeps the sensor awake.
     */
    private fun updateLightSensor() {
        val wanted = !stopped && settings.carTheme == Settings.THEME_AUTO && settings.nightSource == Settings.NIGHT_SOURCE_LIGHT_SENSOR
        if (wanted && lightSensor == null) {
            // Called on the main thread, and never after the feed's stop() (it drops queued callbacks).
            val feed = LightSensorFeed(context) { night -> lightNight = night; applyScreenSettings() }
            // No light sensor on this phone: nothing to start: carNight (or "always dark") still applies.
            if (feed.available) { feed.start(); lightSensor = feed }
        } else if (!wanted && lightSensor != null) {
            lightSensor?.stop()
            lightSensor = null
            lightNight = null
        }
    }

    private val settingsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "car_theme", "rail_position", "style_theme", "style_layout", "style_accent", "style_one_pane", "style_colors_to_music", "visualizer_delay_ms", "dark_bar", "hide_bar", "bar_button_x", "bar_button_y", "dashboard_cards", "dashboard_minimized", "minimize_button", "hide_minimize_button", "apps_share_screen", "dashboard_map_big", "dashboard_layouts", "dashboard_custom", "dashboard_take_turns", "dashboard_rotate_seconds", "clock_face", "show_weather", "car_chrome", "ignore_driving",
            "car_text_size", "car_control_size", "night_source", "assistant_stop", "rail_apps", "compact_rail", "rail_spacing", "rail_widgets", "car_info", "split_screen" -> main.post { applyScreenSettings() }
            "wallpaper" -> main.post { ui.wallpaper = ""; applyScreenSettings() }
            // Apps shown or hidden from the phone: update the car's app list now.
            "hidden_apps", "phone_screen", "assistant_pkg", "app_order", "standalone_driving_rules",
            "standalone_apps", "standalone_app_pkgs", "browser", "car_data_app", "videos" -> main.post { refreshApps() }
        }
    }

    // ------------------------------------------------------------------ apps

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refreshApps()
    }

    /** A calendar app's icon shows today's date (dynamicCalendarIcon): redrawn when the clock or the time zone changes. */
    private val dateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshApps()
            scheduleMidnightRefresh()
        }
    }

    private var midnightRefresh: Job? = null

    /** Redraws the app list just after every midnight, for as long as the car is connected. */
    private fun scheduleMidnightRefresh() {
        midnightRefresh?.cancel()
        midnightRefresh = scope.launch {
            while (true) {
                delay(msUntilNextDay(System.currentTimeMillis()))
                refreshApps()
            }
        }
    }

    fun start() {
        running += this
        // Messages, directions and now playing all need the listener bound: make sure it is.
        CarNotificationListener.rebind(context)
        applyScreenSettings()
        settings.registerListener(settingsListener)
        refreshApps()
        context.registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        context.registerReceiver(dateReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        scheduleMidnightRefresh()
        scope.launch { media.apps.collectLatest { refreshApps() } }
        scope.launch { watchCalls() }
        // Parked-only launched apps stay paused while driving (not in passenger mode), on screen or not.
        scope.launch {
            snapshotFlow { if (ui.drivingRestricted) parkedOnlyPackages() else emptySet() }
                .collect { playbackGuard.keepPaused(it) }
        }
        // Not in the phone's preview: the car session, if any, has the app on its own display.
        ui.launchedMapOnDashboard = primary
        // A launched navigation app that is no longer the car's, nor on screen, gives up its display;
        // so does any other that is on no card either.
        scope.launch {
            snapshotFlow { ui.launchedToKeep }.collect { keep ->
                (launchedApps.keys - keep).forEach { launchedApps.remove(it)?.release() }
            }
        }
        scope.launch { watchDashboardInfo() }
        // The user's cards: read once, then followed as they're imported or deleted on the phone.
        scope.launch {
            FaceStore.load(context)
            FaceStore.own.collect { all -> ui.faces = all.mapNotNull { f -> f.spec?.let { f.id to it } }.toMap() }
        }
        startHome()
        scope.launch {
            CarNotificationListener.guidance.collect { g ->
                // A navigation app hosted on the car screen shows its own guidance.
                val shown = g?.takeUnless { p -> ui.apps.any { it.kind == CarAppKind.NAVIGATION && it.packageName == p.packageName } }
                ui.phoneGuidance = shown
                onPhoneGuidance?.invoke(shown)
            }
        }
        // Play on a card with nothing loaded starts the app the card names.
        media.startWith = { ui.app(ui.activeMediaAppId)?.let { app -> media.apps.value.firstOrNull { it.packageName == app.packageName } } }
        scope.launch { media.starting.collect { ui.mediaStarting = it } }
        scope.launch {
            media.queue.collect { q -> ui.mediaQueue = q.map { QueueTrack(it.id, it.title, it.subtitle, it.current) } }
        }
        scope.launch {
            var cover: Pair<Bitmap, Bitmap>? = null
            media.playback.collectLatest { p ->
                val art = p?.art?.let { art -> cover?.takeIf { it.first === art }?.second ?: withContext(Dispatchers.Default) { withoutBars(art) }.also { cover = art to it } }
                ui.nowPlaying = p?.let {
                    NowPlaying(mediaId(it.packageName), it.title, listOf(it.artist, it.album).filter { s -> s.isNotBlank() }.joinToString(" · "),
                        art, it.playing, it.positionMs, it.durationMs, it.sampledAtMs, it.rating, it.playWanted)
                }
                if (p != null && ui.activeMediaAppId == null) ui.activeMediaAppId = ui.app(mediaId(p.packageName))?.id
            }
        }
    }

    fun stop() {
        stopped = true
        running.remove(this)
        phoneAssistant.disconnect()
        HomeHub.stop(this)
        runCatching { context.unregisterReceiver(packageReceiver) }
        runCatching { context.unregisterReceiver(dateReceiver) }
        midnightRefresh?.cancel()
        midnightRefresh = null
        settings.unregisterListener(settingsListener)
        playbackGuard.release()
        lightSensor?.stop()
        lightSensor = null
        connections.values.forEach { it.release() }
        connections.clear()
        finished.clear()
        clusterConnections.values.forEach { it.release() }
        clusterConnections.clear()
        launchedApps.values.forEach { it.release() }
        launchedApps.clear()
        if (ownsMedia) media.release()
    }

    private val playbackGuard = StandalonePlaybackGuard(context)

    /**
     * The launched apps whose rule pauses them while driving. Not one that is also a hosted media app:
     * its sound is allowed while driving, through the car's media screen.
     */
    private fun parkedOnlyPackages(): Set<String> {
        val hostedMedia = ui.apps.filter { it.kind == CarAppKind.MEDIA }.mapTo(HashSet()) { it.packageName }
        return ui.apps.filter {
            it.kind == CarAppKind.STANDALONE && it.packageName !in hostedMedia &&
                display(it, drivingRestricted = true) == StandaloneDisplay.PAUSED
        }.mapTo(HashSet()) { it.packageName }
    }

    /** How the launched [app] is shown, parked or not. Its own Android Auto screen is made for the road: no rule of the user's is needed. */
    private fun display(app: CarAppEntry, drivingRestricted: Boolean = ui.drivingRestricted): StandaloneDisplay =
        standaloneDisplay(if (app.projected) StandaloneDrivingRule.NAVIGATION else settings.standaloneDrivingRules[app.packageName], drivingRestricted, app.isNavigation)

    /** Rescans car apps (package manager work and icons on a background thread). */
    fun refreshApps() {
        scope.launch {
            val (found, messaging, projected) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                Triple(CarAppCatalog.query(context), AndroidAutoApps.messagingApps(context), ProjectedApps.installed(context))
            }
            applyApps(found, messaging, projected)
        }
    }

    /** The installed apps with an Android Auto screen, as [refreshApps] found them last. */
    private var projectedApps = emptyList<ProjectedApp>()

    private fun applyApps(found: List<CarAppInfo>, messaging: List<PhoneApp>, projected: List<ProjectedApp>) {
        projectedApps = projected
        val hidden = settings.hiddenApps
        val assistantPkg = assistantPackage()
        carApps.clear()
        val entries = ArrayList<CarAppEntry>()
        for (app in found) {
            val id = carId(app)
            carApps[id] = app
            val kind = when {
                app.isNavigation -> CarAppKind.NAVIGATION
                app.packageName == assistantPkg -> CarAppKind.ASSISTANT
                else -> CarAppKind.TEMPLATED
            }
            if (!inAppList(app.packageName, kind, hidden)) continue
            entries += CarAppEntry(id, app.packageName, app.label, app.icon, kind)
        }
        val messagingOnly = AndroidAutoApps.messagingOnly(messaging)
        for (m in media.apps.value) {
            // An app that has a car UI of its own is shown once, as that; a messaging app, as messaging.
            if (!inAppList(m.packageName, CarAppKind.MEDIA, hidden) || m.packageName in messagingOnly || entries.any { it.packageName == m.packageName }) continue
            entries += CarAppEntry(mediaId(m.packageName), m.packageName, m.label, m.icon, CarAppKind.MEDIA)
        }
        // Built in, like Android Auto's: calls, the car-side settings and notifications. Always in
        // the list, even when the user hid Phone or Notifications: the bell, the notification card,
        // the call card, the rail's phone button and the steering-wheel call key all open them from
        // here. Hiding them (keyed by their fixed id, see launcherHidden below) only takes them off
        // the app grid.
        entries += CarAppEntry(PHONE_ID, context.packageName, context.getString(R.string.setup_app_entry_phone), builtinIcon(R.drawable.ic_car_phone), CarAppKind.PHONE)
        entries += CarAppEntry(SETTINGS_ID, context.packageName, context.getString(R.string.setup_app_entry_settings), builtinIcon(R.drawable.ic_car_settings), CarAppKind.SETTINGS)
        entries += CarAppEntry(NOTIFICATIONS_ID, context.packageName, context.getString(R.string.setup_app_entry_notifications), builtinIcon(R.drawable.ic_car_notifications), CarAppKind.NOTIFICATIONS)
        if (settings.phoneScreen && phoneScreenAllowed) {
            entries += CarAppEntry(PHONE_SCREEN_ID, context.packageName, context.getString(R.string.phone_section_title), builtinIcon(R.drawable.ic_phone_screen), CarAppKind.PHONE_SCREEN)
        }
        // Ordinary phone apps the user allowed onto the car screen (parked only by default; needs root/Shizuku).
        // Listed even when the package is hidden (see inAppList).
        if (settings.standaloneApps && Privileged.now(context).appLauncher) {
            val rules = settings.standaloneDrivingRules
            for (pkg in settings.standaloneAppPackages) {
                val info = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
                val label = context.packageManager.getApplicationLabel(info).toString()
                // A calendar app shows today's date on its icon, like it does on the phone's own home screen.
                val icon = dynamicCalendarIcon(context, pkg, 128)
                    ?: runCatching { context.packageManager.getApplicationIcon(info).toBitmap(128, 128) }.getOrNull()
                entries += CarAppEntry(standaloneId(pkg), pkg, label, icon, CarAppKind.STANDALONE,
                    isNavigation = isStandaloneNavigation(rules[pkg], isNavigationApp(info)))
            }
        }
        // Google Maps' own Android Auto screen. Not where the user picked its phone app instead, just above.
        if (Privileged.now(context).appLauncher) for (app in projected) {
            if (app.packageName in hidden || entries.any { it.packageName == app.packageName }) continue
            entries += CarAppEntry(standaloneId(app.packageName), app.packageName, app.label, app.icon, CarAppKind.STANDALONE, isNavigation = true, projected = true)
        }
        if (settings.browser) {
            entries += CarAppEntry(BROWSER_ID, context.packageName, context.getString(R.string.browser_app_label), builtinIcon(R.drawable.ic_car_browser), CarAppKind.BROWSER)
        }
        if (HomeHub.config.value.hasContent) {
            entries += CarAppEntry(HOME_ID, context.packageName, context.getString(R.string.home_app_label), builtinIcon(R.drawable.ic_car_home), CarAppKind.HOME)
        }
        // The OBD2 app: only with the adapter setting on, so turning that off removes it all.
        if (settings.obdAdapter) {
            entries += CarAppEntry(OBD_ID, context.packageName, context.getString(R.string.obd_app_label), builtinIcon(R.drawable.ic_car_obd), CarAppKind.OBD)
        }
        if (settings.carDataApp) {
            entries += CarAppEntry(CAR_DATA_ID, context.packageName, context.getString(R.string.car_data_app_label), builtinIcon(R.drawable.ic_car_data), CarAppKind.CAR_DATA)
        }
        if (settings.videos) {
            entries += CarAppEntry(VIDEOS_ID, context.packageName, context.getString(R.string.videos_app_label), builtinIcon(R.drawable.ic_car_videos), CarAppKind.VIDEOS)
        }
        for (m in messaging) {
            if (!inAppList(m.packageName, CarAppKind.MESSAGING, hidden) || entries.any { it.packageName == m.packageName }) continue
            entries += CarAppEntry(messagingId(m.packageName), m.packageName, m.label, m.icon, CarAppKind.MESSAGING)
        }
        // The order chosen on the phone first, then alphabetical.
        val order = settings.appOrder.withIndex().associate { (i, k) -> k to i }
        entries.sortWith(compareBy<CarAppEntry>({ order[orderKey(it)] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
        // Not an app, so outside the user's order: always last, like Android Auto's "Exit".
        if (exitToCar != null) {
            entries += CarAppEntry(EXIT_ID, context.packageName, exitLabel ?: context.getString(R.string.dash_menu_exit_to_car),
                builtinIcon(R.drawable.ic_car_exit), CarAppKind.EXIT)
        }
        ui.apps.clear()
        ui.apps.addAll(entries)
        // A launched app whose rule is no longer "navigation" gives up the navigation slot.
        if (ui.app(ui.activeNavAppId)?.isNavigation == false) ui.activeNavAppId = null
        ui.launcherHidden = launcherHiddenIds(hidden)
        // Restore the last navigation and media apps, so the dashboard isn't empty. Not a navigation app that
        // finished itself: its map card would stay blank instead of offering the picker.
        if (ui.activeNavAppId == null) {
            // A hosted app first when the same package is also launched as a phone app.
            val nav = entries.filter { it.isNavigation && it.id !in finished }.sortedBy { it.kind != CarAppKind.NAVIGATION }
            // Google Maps is on nearly every phone: that alone doesn't make another one app of several.
            ui.activeNavAppId = (nav.firstOrNull { it.packageName == settings.lastNavApp } ?: nav.singleOrNull { !it.projected } ?: nav.singleOrNull())?.id
        }
        if (ui.activeMediaAppId == null) {
            val installed = entries.filter { it.kind == CarAppKind.MEDIA }.map { it.packageName }
            ui.activeMediaAppId = startingMediaApp(installed, media.playback.value?.packageName, settings.lastMediaApp)?.let(::mediaId)
        }
    }

    /** How many events to read: the setting's, and enough for a detailed calendar card's agenda. */
    private fun agendaCount() = if (ui.theme.richCards || ui.layout.floats) maxOf(settings.calendarAgendaCount, 4) else settings.calendarAgendaCount

    /** The weather (every 30 minutes) and the next calendar event (every 5), for the rail and the dashboard. */
    private suspend fun watchDashboardInfo() {
        var lastWeather = 0L
        while (true) {
            val now = System.currentTimeMillis()
            // For the bar's clock or the dashboard's weather card.
            if (!weatherWanted()) ui.weather = null
            else if (now - lastWeather > 30 * 60_000) {
                val where = carLocation ?: DashboardInfo.phoneLocation(context)
                if (where != null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DashboardInfo.weather(where) }?.let { ui.weather = it; lastWeather = now }
                }
            }
            ui.nextEvents = if (calendarWanted())
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DashboardInfo.nextEvents(context, agendaCount()) } else emptyList()
            // Nothing in the next 12 hours: a week ahead, for a card kept on screen when empty. An
            // agenda (more than one event) already looks a week ahead.
            ui.laterEvents = if (ui.nextEvents.isNotEmpty() || agendaCount() > 1 || !ui.dashboardUses(DashCard.CALENDAR)) emptyList()
                else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DashboardInfo.nextEvents(context, 1, weekAhead = true) }
            // Every 5 minutes, or sooner when a layout starts (or stops) showing the weather or the calendar, and
            // while there is no weather yet: right after connecting the phone may not know where it is.
            val uses = { listOf(weatherWanted(), calendarWanted(), agendaCount()) }
            val before = uses()
            kotlinx.coroutines.withTimeoutOrNull(if (weatherWanted() && ui.weather == null) 30_000L else 5 * 60_000L) {
                androidx.compose.runtime.snapshotFlow(uses).first { it != before }
            }
        }
    }

    // ------------------------------------------------------------------ home actions

    /** The smart-home buttons and values: the hub's state on the car's UI, the Home app shown while there are any. */
    private fun startHome() {
        HomeHub.start(context, this, primary, { carLocation ?: DashboardInfo.phoneLocation(context) }, ::homeArrival)
        scope.launch {
            var hadContent = HomeHub.config.value.hasContent
            combine(HomeHub.config, HomeHub.values, HomeHub.running) { c, v, r -> Triple(c, v, r) }.collect { (c, values, busy) ->
                ui.home = if (!c.enabled) HomeUi() else HomeUi(
                    buttons = c.buttons(busy),
                    tiles = c.tiles.map { t -> values[t.id].let { HomeTileUi(t.id, t.name, it?.text, t.unit, it?.failed == true) } },
                )
                if (c.hasContent != hadContent) { hadContent = c.hasContent; refreshApps() }
            }
        }
    }

    private fun runHome(action: HomeAction) {
        scope.launch {
            val error = HomeHub.run(action)
            if (error == null) notice(action.name, context.getString(R.string.home_action_done), durationMs = 2_500)
            else notice(action.name, context.getString(R.string.home_action_failed, HomeHub.reason(context, error)))
        }
    }

    /**
     * The car arrived at an action's place: always ask, whatever the action's own "Ask first". A
     * position can be wrong (a fix near home on the way past, a neighbour's street), and nobody is
     * looking at the screen when it fires, so a door or a gate never opens without one tap.
     */
    private fun homeArrival(action: HomeAction) {
        notice(context.getString(R.string.home_arrival_title), context.getString(R.string.home_confirm_question, action.name), durationMs = 30_000,
            actions = listOf(NoticeAction(context.getString(R.string.home_confirm_run)) { runHome(action) }))
    }

    /** Navigates to [place] in the car's navigation app (geo: query), or false without one. */
    fun navigateTo(place: String): Boolean {
        val nav = ui.app(ui.activeNavAppId) ?: ui.apps.firstOrNull { it.isNavigation } ?: return false
        val uri = geoQueryUri(place)
        if (nav.kind == CarAppKind.STANDALONE) {
            viewStandalone(nav, uri)
            return true
        }
        val conn = connection(nav.id) ?: return false
        conn.connect(Intent(CarContext.ACTION_NAVIGATE).setData(android.net.Uri.parse(uri)))
        ui.activeNavAppId = nav.id
        showApp(nav.id)
        return true
    }

    /**
     * Tells the driver the place asked for was opened in no navigation app: there is none, or the
     * launched phone app that is the car's did not take it (see StandaloneAppScreen).
     */
    fun noticeNoNavigation() =
        notice(context.getString(R.string.notif_navigation_title), context.getString(R.string.notif_navigation_no_app_text))

    /** An app wants a keyboard, which is for a parked car alone. */
    fun noticeTypingWhenParked() =
        notice(context.getString(R.string.notif_parked_only_title), context.getString(R.string.search_parked_only))

    /** A launched navigation app on screen didn't take the place it was sent. */
    fun noticeDestinationNotOpened() =
        notice(context.getString(R.string.notif_navigation_title), context.getString(R.string.notif_navigation_not_opened_text))

    /**
     * URIs (geo: places) waiting for a launched phone app, by package: its screen opens them on the
     * app's display once it's up (see StandaloneAppScreen). Main thread.
     */
    val standaloneViews = mutableStateMapOf<String, String>()

    /**
     * The launched apps running that are shown in more than one place, by package, whether or not they
     * are on screen: a card and the full screen show the same one. Main thread.
     */
    private val launchedApps = HashMap<String, LaunchedApp>()

    /** [packageName]'s running app, made by the first screen to show it. See [CarUiState.launchedToKeep] for how long it lasts. */
    private fun launchedApp(entry: CarAppEntry): LaunchedApp {
        val pkg = entry.packageName
        // The user changed which of an app's screens it is, on the phone.
        launchedApps[pkg]?.takeIf { it.projected != entry.projected }?.let { it.release(); launchedApps -= pkg }
        return launchedApps.getOrPut(pkg) {
            val key = AppLauncher.appKey(pkg)
            val app = if (entry.projected) projectedApps.find { it.packageName == pkg } else null
            val detail = if (entry.isNavigation && settings.smoothMaps) MapDetail.of(carPixels(), phonePixels()) else 1f
            if (app == null) LaunchedApp.open(context, key, pkg, detail, ::noticeDestinationNotOpened)
            else LaunchedApp.open(context, key, app, carInfo(), detail, onOpen = { openFor(app, it) }, ::noticeDestinationNotOpened)
        }
    }

    private fun carPixels(): Long = (screenWidthDp.toLong() * densityDpi / 160) * (screenHeightDp.toLong() * densityDpi / 160)

    /** Of the phone's screen at its finest, which may be set to less. */
    private fun phonePixels(): Long =
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)?.supportedModes?.maxOfOrNull { it.physicalWidth.toLong() * it.physicalHeight } ?: 0

    /** The car as it told of itself, for an Android Auto screen. */
    private fun carInfo() = CarData.state.value.identity.let { ProjectedCarInfo(it?.make.orEmpty(), it?.model.orEmpty(), it?.year?.toString().orEmpty()) }

    /** Opens the launched phone app [entry] full screen and has it open [uri] there. */
    private fun viewStandalone(entry: CarAppEntry, uri: String) {
        standaloneViews[entry.packageName] = uri
        ui.activeNavAppId = entry.id
        ui.screen = CarScreen.App(entry.id)
    }

    /** Phone calls for the car's call card: polled, as no telephony listener needs fewer permissions. */
    private suspend fun watchCalls() {
        var since = 0L
        var last = TelephonyManager.CALL_STATE_IDLE
        while (true) {
            val state = Calls.state(context)
            if (state != last) { since = System.currentTimeMillis(); last = state }
            val name = CarNotificationListener.caller.value
            val call = when (state) {
                TelephonyManager.CALL_STATE_RINGING -> CarCall(ringing = true, name = name ?: context.getString(R.string.phone_incoming_call), sinceMs = since)
                TelephonyManager.CALL_STATE_OFFHOOK -> CarCall(ringing = false, name = name ?: context.getString(R.string.phone_call_fallback_name), sinceMs = since)
                else -> null
            }
            if (call != ui.call) ui.call = call
            kotlinx.coroutines.delay(if (state == TelephonyManager.CALL_STATE_IDLE) 1_500 else 500)
        }
    }

    /** Starts the last media app playing again (the "resume music" setting). */
    fun resumeMedia() {
        scope.launch {
            // The app list and the media apps come in asynchronously: give them a moment.
            kotlinx.coroutines.delay(1_500)
            val app = media.apps.value.firstOrNull { it.packageName == settings.lastMediaApp } ?: return@launch
            media.select(app)
            // A play before the app is connected is dropped (playPause then only connects).
            val waitMs = 10_000L
            if (!media.awaitConnection(waitMs)) {
                val line = "resume music: ${app.label} wasn't ready, not playing (waited up to ${waitMs / 1_000} s)"
                Log.w(TAG, line)
                DiagLog.add(line)
                return@launch
            }
            if (media.playback.value?.playWanted != true) media.playSelected()
        }
    }

    /** How [Settings.appOrder] names an entry: its package, or its id for AARE's own apps. */
    private fun orderKey(e: CarAppEntry) = e.orderKey(context.packageName)

    private fun builtinIcon(res: Int) = ContextCompat.getDrawable(context, res)?.toBitmap(128, 128)

    /** Packages of the navigation apps hosted on the car screen. */
    fun navigationPackages(): Set<String> = carApps.values.filter { it.isNavigation }.mapTo(HashSet()) { it.packageName }

    /** The connection for a car app entry, created on first use. */
    fun connection(id: String): CarAppConnection? {
        // The car has gone: the screen, still drawn for a moment, can ask for its map again. A
        // connection made now is never released, and kept the app (and its GPS) running for hours.
        if (stopped) { DiagLog.add("car apps: $id asked for after the car left; not started"); return null }
        finished.remove(id)
        connections[id]?.let { return it }
        val info = carApps[id] ?: return null
        return CarAppConnection(context, info, this).also { connections[id] = it }
    }

    /** The connection the car screen draws: like [connection], but doesn't start an app that finished itself again. */
    private fun shownConnection(id: String): CarAppConnection? = if (id in finished) connections[id] else connection(id)

    private fun navConnection(): CarAppConnection? {
        val id = ui.activeNavAppId ?: ui.apps.firstOrNull { it.kind == CarAppKind.NAVIGATION }?.id ?: return null
        ui.activeNavAppId = id
        return connection(id)
    }

    private fun idOf(conn: CarAppConnection): String? = connections.entries.firstOrNull { it.value === conn }?.key

    private fun show(conn: CarAppConnection) {
        idOf(conn)?.let(::showApp)
    }

    fun acquireVisible(conn: CarAppConnection) {
        val n = (visibleCount[conn] ?: 0) + 1
        visibleCount[conn] = n
        if (n == 1) conn.setVisible(true)
    }

    fun releaseVisible(conn: CarAppConnection) {
        val n = (visibleCount[conn] ?: 1) - 1
        if (n <= 0) {
            visibleCount.remove(conn)
            // Let the other copy (dashboard card ↔ full screen) take over before stopping the app.
            main.postDelayed({ if ((visibleCount[conn] ?: 0) == 0) conn.setVisible(false) }, 500)
        } else visibleCount[conn] = n
    }

    /** Pushes the car's GPS ([location]) and/or compass ([compass]) to subscribed apps. Any thread. */
    fun carSensorsChanged(location: Boolean, compass: Boolean) =
        main.post { connections.values.forEach { it.carSensorsChanged(location, compass) } }

    /** Night mode or screen size changed: tell running apps. */
    fun configurationChanged() {
        connections.values.forEach { it.configurationChanged() }
        clusterConnections.values.forEach { it.configurationChanged() }
    }

    // ------------------------------------------------------------------ notices

    /** Notice keys (LazyColumn keys): two notices in the same millisecond must not collide. */
    private var noticeSeq = 0L

    /** Opens [packageName]'s app on the car screen, as a tap on its message does; null if the car screen has none. */
    fun opener(packageName: String): (() -> Unit)? {
        val id = messageApp(ui.apps, packageName)?.id ?: return null
        // Looked up again at the tap: the message outlives a refresh of the app list.
        return { ui.app(id)?.let(actions::openApp) }
    }

    /** Keeps a notification (a message) for the notification centre. */
    fun remember(title: String, text: String, icon: Bitmap?, actions: List<NoticeAction>, source: String? = null, open: (() -> Unit)? = null) {
        ui.history.add(0, CarNotice("h${++noticeSeq}", title, text, icon, actions, message = source != null, source = source, open = open))
        while (ui.history.size > HISTORY_MAX) ui.history.removeAt(ui.history.lastIndex)
        val seen = if (ui.panelOpen) ui.panelTab == PanelTab.NOTIFICATIONS else ui.screen == CarScreen.App(NOTIFICATIONS_ID)
        if (!seen) ui.unseen++
    }

    /** The phone notification [source] was read or removed: drop its entries from the notification centre. */
    fun forget(source: String) {
        ui.unseen = unseenAfterForget(ui.history.map { it.source }, ui.unseen, source)
        ui.history.removeAll { it.source == source }
        // Its banner too, if still up.
        ui.notices.removeAll { it.source == source }
    }

    fun notice(title: String, text: String, icon: Bitmap? = null, durationMs: Long = 4_000, actions: List<NoticeAction> = emptyList(), message: Boolean = false, source: String? = null, open: (() -> Unit)? = null) {
        val n = CarNotice("n${++noticeSeq}", title, text, icon, actions, message = message, source = source, open = open)
        ui.notices.add(n)
        main.postDelayed({ ui.notices.remove(n) }, durationMs)
    }

    // ------------------------------------------------------------------ actions from the car UI

    /**
     * Puts [appId] on screen without it ever being in both panes: an app already beside the main
     * one (the phone during a call, say) just takes the focus there (see [openInPanes]).
     */
    private fun showApp(appId: String) {
        ui.panelOpen = false
        val panes = openInPanes(appId, (ui.screen as? CarScreen.App)?.appId, ui.secondaryAppId)
        ui.screen = CarScreen.App(panes.primary)
        ui.secondaryAppId = panes.secondary
        ui.focusedPane = panes.focused
    }

    private fun CarAppEntry.isNavigationLike() = kind == CarAppKind.NAVIGATION || (kind == CarAppKind.STANDALONE && isNavigation)

    /** Whether [appId] is on screen, alone or in one of the panes. */
    private fun shows(appId: String): Boolean =
        (ui.screen as? CarScreen.App)?.let { it.appId == appId || ui.secondaryAppId == appId } == true

    /**
     * Gets [app] ready to be shown: connected, or chosen as the active media or navigation app. A
     * navigation app opened [beside] another stays connected only: the dashboard and the cluster
     * keep following the active one.
     */
    private fun start(app: CarAppEntry, beside: Boolean = false) {
        if (beside && app.isNavigationLike()) { connection(app.id)?.connect(); return }
        when (app.kind) {
            CarAppKind.MEDIA -> {
                ui.activeMediaAppId = app.id
                settings.lastMediaApp = app.packageName
                media.apps.value.firstOrNull { it.packageName == app.packageName }?.let { media.select(it) }
            }
            CarAppKind.NAVIGATION -> {
                ui.activeNavAppId = app.id
                settings.lastNavApp = app.packageName
                connection(app.id)?.connect()
            }
            CarAppKind.STANDALONE -> if (app.isNavigation) {
                ui.activeNavAppId = app.id
                settings.lastNavApp = app.packageName
            } else if (ui.sharesScreen) ui.sharingAppId = app.id
            else -> connection(app.id)?.connect()
        }
    }

    val actions = object : CarActions {
        override fun openApp(app: CarAppEntry) {
            // No screen of its own and not a recent app: the projection stays as it is until the car takes focus.
            if (app.kind == CarAppKind.EXIT) { exitToCar?.invoke(); return }
            // From the app that shares the screen with the map, first to the map with that app on a card.
            val changesPlaces = app.isNavigationLike() && ui.secondaryAppId == null && ui.sharingApp?.let { ui.screen == CarScreen.App(it.id) } == true
            start(app)
            ui.choosingCarInfo = false
            if (changesPlaces) goHome() else showApp(app.id)
            ui.recentAppIds.remove(app.id)
            ui.recentAppIds.add(0, app.id)
            while (ui.recentAppIds.size > 6) ui.recentAppIds.removeAt(ui.recentAppIds.lastIndex)
        }

        override fun goHome() { ui.panelOpen = false; ui.secondaryAppId = null; ui.choosingCarInfo = false; ui.screen = CarScreen.Dashboard }
        override fun chooseCarInfo() { ui.apps.firstOrNull { it.kind == CarAppKind.SETTINGS }?.let { openApp(it); ui.choosingCarInfo = true } }
        override fun openLauncher() { ui.panelOpen = false; ui.secondaryAppId = null; ui.screen = CarScreen.Launcher }
        override fun togglePanel() { if (ui.panelOpen) ui.panelOpen = false else ui.openPanel() }
        override fun assistant() { this@CarRuntime.assistant() }
        override fun mediaPlayPause() = media.playPause()
        override fun mediaNext() = media.next()
        override fun mediaPrevious() = media.previous()
        override fun mediaRate(rating: SongRating) = media.rate(rating)
        override fun mediaSkipTo(track: QueueTrack) = media.skipTo(track.id)
        override fun openVisualizer(app: CarAppEntry) {
            openApp(app)
            // Leaving it (a tap, Back, the knob) lands in the player.
            media.enterFullScreen(ui.drivingRestricted)
        }
        override fun dismissNotice(notice: CarNotice) { ui.notices.remove(notice) }
        override fun answerCall() = Calls.answer(context)
        override fun endCall() = Calls.end(context)
        override fun navigateTo(place: String) {
            if (!this@CarRuntime.navigateTo(place)) noticeNoNavigation()
        }
        override fun saveDashLayouts(json: String) {
            ui.dashLayouts = DashLayoutStore.fromJson(json)
            settings.dashboardLayouts = json
        }

        override fun moveBarButton(x: Float, y: Float) {
            settings.barButtonPosition = x to y
            ui.barButtonPosition = settings.barButtonPosition
        }
        override fun setCardMinimized(id: String, minimized: Boolean) = setMinimizedCards(if (minimized) settings.minimizedCards + id else settings.minimizedCards - id)
        override fun setMinimizedCards(ids: Set<String>) {
            settings.minimizedBefore = settings.minimizedCards
            settings.minimizedCards = ids
            ui.minimizedBefore = settings.minimizedBefore
            ui.minimizedCards = settings.minimizedCards
        }
        override fun setSharesScreen(on: Boolean) {
            settings.appsShareScreen = on
            applyScreenSettings()
        }
        override fun closeSharingApp() { ui.sharingAppId = null }
        override fun switchDashLayout(layoutId: String?) {
            val key = ui.headUnitKey ?: return
            val store = ui.dashLayouts.selectLayout(key, layoutId)
            if (store !== ui.dashLayouts) saveDashLayouts(store.toJson())
            // A saved layout shows only with the dashboard set to Custom.
            if (layoutId != null && !ui.dashboardCustom) {
                settings.dashboardCustom = true
                ui.dashboardCustom = true
            }
        }

        override fun openBeside(app: CarAppEntry) {
            val primaryId = (ui.screen as? CarScreen.App)?.appId
            if (primaryId == null || app.id == primaryId || !ui.splitScreenSetting || !canOpenBeside(app.kind)) return
            start(app, beside = true)
            // The ratio isn't reset here: reopening a split during the same session resumes at the
            // width the driver last chose, rather than snapping back to an even half every time.
            ui.secondaryAppId = app.id
            ui.focusedPane = CarPane.SECONDARY
        }

        override fun closeSplit() {
            ui.secondaryAppId = null
            ui.focusedPane = CarPane.PRIMARY
        }

        override fun commitSplitRatio(raw: Float) {
            when (val snapped = snapSplitRatio(raw)) {
                // Dragged to the primary's edge: the secondary takes over as the single app.
                0f -> ui.secondaryAppId?.let { sec -> ui.screen = CarScreen.App(sec); ui.secondaryAppId = null; ui.focusedPane = CarPane.PRIMARY }
                // Dragged to the secondary's edge: it closes, the primary stays full screen.
                1f -> { ui.secondaryAppId = null; ui.focusedPane = CarPane.PRIMARY }
                else -> ui.splitRatio = snapped
            }
        }

        override fun focusPane(pane: CarPane) { ui.focusedPane = pane }
        override fun runHomeAction(id: String) {
            HomeHub.config.value.actions.firstOrNull { it.id == id }?.let(::runHome)
        }
    }

    /** The chosen assistant's package, or the phone's default assistant. */
    private fun assistantPackage(): String? = settings.assistantPackage ?: Assistants.phoneDefault(context)

    /**
     * Steering-wheel voice button or the rail's mic. An assistant with a car app (Lapin, for example)
     * opens on the car screen and is asked to listen with ACTION_VOICE_COMMAND. Any other assistant
     * opens on the phone, unless [Settings.assistantOnCarScreen] and the launcher are available: then,
     * while parked (or in passenger mode), its voice UI is shown on the car screen instead (see
     * [CarUiState.assistantStandalonePkg]), parked only like other launched phone apps.
     */
    fun assistant() {
        onAssistant?.invoke()
        // Before the assistant's bar or screen: one that isn't a message opens full screen, before the mic.
        makeWayForVoice()
        // A press while the assistant is on stops it, like Back (unless the chosen style is the red
        // stop with the voice button asking again): the assistant opened on the car screen closes, the
        // assistant bar closes and its app loses the car's microphone.
        val stops = settings.assistantStopStyle != Settings.ASSISTANT_STOP_RED_RESTART
        if (stops && ui.assistantStandalonePkg != null) { ui.assistantStandalonePkg = null; return }
        if (stops && ui.assistantAppId != null) { stopAssistant(); return }
        // A phone assistant's session: stopped the same way; with the voice button asking again, it opens again.
        if (stops && phoneAssistant.running) { phoneAssistant.stop(); return }
        val pkg = assistantPackage()
        if (pkg == null) {
            notice(context.getString(R.string.notif_assistant_title), context.getString(R.string.notif_assistant_choose_text))
            return
        }
        val entry = ui.apps.firstOrNull { it.packageName == pkg && it.kind != CarAppKind.MEDIA && it.kind != CarAppKind.NAVIGATION }
        val conn = entry?.let { connection(it.id) }
        // The assistant's own app open full screen and listening: the press stops the listening.
        if (stops && entry != null && conn != null && conn.listening && shows(entry.id)) {
            conn.stopMicrophone()
            return
        }
        if (entry != null && conn != null) {
            // Like Android Auto's assistant: a bar over whatever is on screen, not the app full screen. Set before
            // the intent goes out: the app may open the microphone before the bar is drawn (see openMicrophone).
            if (!shows(entry.id)) ui.assistantAppId = entry.id
            conn.connect(Intent(Intent.ACTION_VOICE_COMMAND).setComponent(conn.info.service))
            return
        }
        if (settings.assistantOnCarScreen && !ui.drivingRestricted && Privileged.now(context).appLauncher) {
            phoneAssistant.notOpened()
            ui.assistantStandalonePkg = pkg
            return
        }
        assistantOnPhone(pkg)
    }

    /** The assistant opened on the car screen through the launcher ([ui].assistantStandalonePkg) failed to start. */
    fun assistantStandaloneFailed(pkg: String) {
        if (ui.assistantStandalonePkg != pkg) return
        ui.assistantStandalonePkg = null
        assistantOnPhone(pkg)
    }

    /**
     * Opens the assistant [pkg] on the phone, for one with no car app, as a session
     * ([PhoneAssistantController]): the music pauses and the car's microphone is given before it
     * opens, and its bar on the car screen says it is on the phone. Through the launcher's helper
     * when Shizuku or root allows it, which opens it with AARE in the background too; else (or if
     * that fails) AARE opens it itself. If it can't be opened, the session ends and a notice says why.
     */
    private fun assistantOnPhone(pkg: String) {
        val label = Assistants.label(context, pkg) ?: pkg
        phoneAssistant.start(pkg, label)
        if (!Privileged.now(context).voiceSession) { assistantOpenedByAare(pkg, label); return }
        scope.launch {
            val shown = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { AppLauncher.showVoiceSession(context, pkg) }
            if (!shown) assistantOpenedByAare(pkg, label)
        }
    }

    /** [assistantOnPhone] without the helper: Android drops the start while AARE is in the background, and the notice says so. */
    private fun assistantOpenedByAare(pkg: String, label: String) {
        val text = when (Assistants.phoneNotice(Assistants.startOnPhone(context, pkg), Assistants.startBlocked(context))) {
            // The session's bar says it opened on the phone.
            Assistants.PhoneNotice.OPENED -> return
            Assistants.PhoneNotice.OPEN_AARE_ONCE -> R.string.notif_assistant_open_aare_once
            Assistants.PhoneNotice.CANT_OPEN -> R.string.notif_assistant_cant_open
        }
        phoneAssistant.notOpened()
        notice(context.getString(R.string.notif_assistant_title), context.getString(text, label))
    }

    /** The phone assistant's session runs (its bar shows). Main thread. */
    val phoneAssistantRunning: Boolean get() = phoneAssistant.running

    /**
     * Screens with their own back stack (a conversation open in messaging, a browser's page
     * history, a launched standalone app, the phone mirror's launcher), keyed by the app id that
     * installed the handler. With split screen, two such screens can be on-screen together, each
     * in its own pane: a single global hook (as before split screen) would have one stomp the
     * other's, so [back] looks the handler up by whichever app owns the focused pane.
     */
    private val screenBacks = HashMap<String, () -> Boolean>()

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

    fun registerScreenBack(appId: String, handler: () -> Boolean) { screenBacks[appId] = handler }

    fun unregisterScreenBack(appId: String, handler: () -> Boolean) {
        if (screenBacks[appId] === handler) screenBacks.remove(appId)
    }

    /**
     * The driver closed the assistant bar (its stop button, the back key, or the voice button again): the assistant gets
     * back, which Lapin takes as "stop" (it stops listening or speaking), then the bar closes.
     * Back goes first, while the app is still started: hiding the bar stops it.
     */
    fun stopAssistant() {
        val conn = ui.assistantAppId?.let { connections[it] }
        if (conn != null && conn.status == CarAppConnection.Status.READY) conn.back()
        // An app that doesn't take back as "stop" still loses the car's microphone.
        conn?.stopMicrophone()
        ui.assistantAppId = null
    }

    /**
     * A media view on the whole screen (the full-screen visualizer), over the rail too. Back and a
     * knob press leave it. It holds the focus and keeps the knob's turns and the D-pad, so they
     * can't move the focus on the screen hidden under it. Leaving the screen it was opened from closes it.
     */
    private val afterVoice = FullScreenAfterVoice<CarScreen>()
    /** A phone app records for a voice input (CarSession). */
    private var micVoice by mutableStateOf(false)

    /** A voice input starts: the full-screen visualizer makes way, and comes back after (see [FullScreenAfterVoice]). Main thread. */
    private fun makeWayForVoice() {
        afterVoice.begin(if (media.fullScreen) ui.screen else null, android.os.SystemClock.uptimeMillis())
        media.exitFullScreen()
    }

    /** A phone app started recording (the assistant, voice typing). Main thread. */
    fun voiceStarted() { makeWayForVoice(); micVoice = true }

    /** The recording is done. Main thread. */
    fun voiceEnded() { micVoice = false }

    /** A call took over from the voice input: the full screen stays closed. Main thread. */
    fun voiceCancelled() = afterVoice.cancel()

    @Composable
    private fun FullScreenAfterVoiceEffect() {
        val playing = media.playback.collectAsState().value?.playing == true
        // A phone app recording, a car app listening on the car's mic, or the assistant's bar up (car app, standalone, or phone session).
        val active = micVoice || ui.listening || ui.assistantAppId != null || ui.assistantStandalonePkg != null || ui.phoneAssistant != null
        LaunchedEffect(ui.screen, playing, active) {
            if (afterVoice.shouldReopen(ui.screen, playing, active, android.os.SystemClock.uptimeMillis())) media.enterFullScreen(ui.drivingRestricted)
        }
    }

    @Composable
    private fun MediaFullScreen(modifier: Modifier) {
        val openedOn = remember { ui.screen }
        // The car's Back reaches Compose's handlers first (CarSession.back), and the media screen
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

    /** Back key from the car: applies to the focused pane while split, the one app otherwise. */
    fun back() {
        if (ui.assistantStandalonePkg != null) { ui.assistantStandalonePkg = null; return }
        if (ui.assistantAppId != null) { stopAssistant(); return }
        if (phoneAssistant.running) { phoneAssistant.stop(); return }
        val secondaryId = ui.secondaryAppId
        if (secondaryId != null && ui.focusedPane == CarPane.SECONDARY) {
            // The secondary pane has no screen stack of the dashboard's own (it's not a CarScreen):
            // its own back stack (if any) first, otherwise back simply closes that pane.
            if (screenBacks[secondaryId]?.invoke() == true) return
            val conn = connections[secondaryId]
            // A car app goes back itself, as full screen; on its first screen, or still connecting,
            // Back closes the pane instead (with a knob, the way to close just that pane).
            if (conn == null || backClosesPane(conn.status == CarAppConnection.Status.READY, conn.screens)) actions.closeSplit() else conn.back()
            return
        }
        if (ui.editingLayout && ui.screen == CarScreen.Dashboard) {
            if (ui.layoutEditorBack?.invoke() != true) ui.editingLayout = false
            return
        }
        when (val s = ui.screen) {
            is CarScreen.App -> {
                if (screenBacks[s.appId]?.invoke() == true) return
                val conn = connections[s.appId]
                // An app still connecting or that failed has no screen to go back in: leave it.
                if (conn != null && conn.status == CarAppConnection.Status.READY) conn.back()
                else { ui.screen = CarScreen.Dashboard; ui.secondaryAppId = null }
            }
            CarScreen.Launcher -> { ui.screen = CarScreen.Dashboard; ui.secondaryAppId = null }
            CarScreen.Dashboard -> Unit
        }
    }

    // ------------------------------------------------------------------ UI

    /** The whole car screen. */
    @Composable
    fun Root(modifier: Modifier = Modifier) {
        val mediaApps by media.apps.collectAsState()
        // Ambient, not reset by a nested CarTheme (the dark-bar rail calls it again): see LocalCarControlScale.
        val baseDensity = LocalDensity.current
        // No bars while driving (the sound tap is let go too).
        val dashCardHooks = androidx.compose.runtime.remember {
            DashCardHooks(icon = icons::load, visualizer = { mod, channel, bars ->
                if (!ui.drivingRestricted) media.CardVisual(mod, ownCard = true, channel = channel, bars = bars)
            })
        }
        val cardBackdrop = remember<@Composable (Modifier) -> Unit> { { mod -> if (!ui.drivingRestricted) media.CardVisual(mod) } }
        CompositionLocalProvider(
            LocalDensity provides Density(baseDensity.density, baseDensity.fontScale * ui.textScale),
            LocalCarControlScale provides ui.controlScale,
            LocalDashCardHooks provides dashCardHooks,
            LocalMediaCardBackdrop provides cardBackdrop,
        ) {
            CarTheme(night = ui.night, theme = ui.theme) {
                CarShell(
                    state = ui,
                    actions = actions,
                    appContent = { app, mod ->
                        when (app.kind) {
                            CarAppKind.MEDIA -> {
                                val m = mediaApps.firstOrNull { it.packageName == app.packageName }
                                if (m != null) MediaVideoScreen(this, m, ui.drivingRestricted, mod)
                            }
                            CarAppKind.MESSAGING -> MessagingScreen(app, ui.drivingRestricted, this, mod)
                            CarAppKind.PHONE_SCREEN -> MirrorScreen(this, ui.drivingRestricted, mod)
                            CarAppKind.STANDALONE -> {
                                // isNavigation: a navigation app with the navigation rule, shown while driving.
                                val shown = display(app)
                                // Parked only also means its sound stops: see playbackGuard.
                                StandaloneAppScreen(this, shown != StandaloneDisplay.SHOWN, app.packageName, mod,
                                    audioOnly = shown == StandaloneDisplay.AUDIO_ONLY,
                                    // Back from its card, or from a drive, it goes on where it was.
                                    resumeAfterDrive = app.isNavigation || ui.sharesScreen,
                                    kept = if (ui.keeps(app)) launchedApp(app) else null, navigation = app.isNavigation)
                            }
                            CarAppKind.BROWSER -> BrowserScreen(this, ui.drivingRestricted, settings.browserUrl, mod)
                            CarAppKind.CAR_DATA -> CarDataScreen(mod)
                            CarAppKind.VIDEOS -> VideosScreen(this, ui.drivingRestricted, settings, mod)
                            CarAppKind.HOME -> HomeScreen(ui.home, actions, mod)
                            CarAppKind.OBD -> net.prototux.aare.ui.car.obd.ObdAppScreen(mod, ui.drivingRestricted, location = { carLocation })
                            CarAppKind.PHONE -> PhoneScreen(this, mod)
                            CarAppKind.SETTINGS -> CarSettingsScreen(settings, mod, layoutEditorAllowed = !ui.drivingRestricted && ui.headUnitKey != null && ui.layout != CarLayout.CLASSIC && !ui.layout.floats,
                                layoutEditorShown = ui.layout != CarLayout.CLASSIC && !ui.layout.floats,
                                carInfoFirst = ui.choosingCarInfo, onCarInfoDone = actions::goHome) {
                                // Personalizing means using the layouts: switch the dashboard to them.
                                if (!settings.dashboardCustom) settings.dashboardCustom = true
                                ui.dashboardCustom = true
                                ui.editingLayout = true
                                ui.screen = CarScreen.Dashboard
                            }
                            CarAppKind.NOTIFICATIONS -> NotificationsPage(ui, mod.background(MaterialTheme.colorScheme.background).fillMaxSize())
                            else -> shownConnection(app.id)?.let { CarAppScreen(it, this, mod) }
                        }
                    },
                    navMap = { app, mod ->
                        val info = carApps[app.id]
                        if (app.kind == CarAppKind.STANDALONE) {
                            StandaloneMapCard(this, launchedApp(app), app.packageName, mod) { actions.openApp(app) }
                        } else if (info != null && !AppQuirks.dashboardNavigationSupported(info.packageName, info.versionCode)) {
                            CarAppLauncherCard(info, mod) { actions.openApp(app) }
                        } else {
                            shownConnection(app.id)?.let { CarAppScreen(it, this, mod, compact = true, onOpen = { actions.openApp(app) }) }
                        }
                    },
                    appOnCard = { app, mod ->
                        StandaloneOnCard(this, launchedApp(app), app.packageName, app.isNavigation, display(app), mod)
                    },
                    // The assistant bar can sit over a navigation app's map: solid in a glass theme.
                    overlay = { mod ->
                        FullScreenAfterVoiceEffect()
                        if (media.fullScreen) MediaFullScreen(mod)
                        ControlPanel(ui, mod) { PanelPage(this, it) }
                        OverMap {
                        val entry = ui.app(ui.assistantAppId)
                        val conn = entry?.let { shownConnection(it.id) }
                        val standalonePkg = ui.assistantStandalonePkg
                        val onPhone = ui.phoneAssistant
                        if (entry != null && conn != null) {
                            AssistantBar(entry, conn, this, mod,
                                onClose = { ui.assistantAppId = null },
                                onStop = ::stopAssistant,
                                bigStop = ui.assistantStopStyle != Settings.ASSISTANT_STOP_VOICE_BUTTON,
                                onExpand = { ui.assistantAppId = null; showApp(entry.id) })
                        } else if (standalonePkg != null) {
                            StandaloneAssistantBar(standalonePkg, this, mod, onClose = { ui.assistantStandalonePkg = null })
                        } else if (onPhone != null) {
                            PhoneAssistantBar(onPhone, mod, onStop = phoneAssistant::stop,
                                bigStop = ui.assistantStopStyle != Settings.ASSISTANT_STOP_VOICE_BUTTON)
                        }
                    } },
                    modifier = modifier,
                )
            }
        }
    }

    companion object {
        private const val TAG = "AareRuntime"
        /** How long an app's alert shows as a notice when it gives no duration. */
        private const val ALERT_NOTICE_MS = 10_000L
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
         * app (`Settings.hiddenApps`, keyed by these fixed ids instead of a package). Only the grid:
         * they stay in [CarUiState.apps] for the bell, the call card and the call keys.
         * [SETTINGS_ID] is deliberately not here: hiding it would lock the user out of the car-side
         * settings from the car itself, with no way back in short of reconnecting and using the phone.
         */
        val HIDEABLE_BUILTIN_IDS = setOf(PHONE_ID, NOTIFICATIONS_ID)

        /** The built-ins of [hidden] (Settings.hiddenApps) the app grid leaves out; never Settings. */
        fun launcherHiddenIds(hidden: Set<String>): Set<String> = HIDEABLE_BUILTIN_IDS intersect hidden

        /**
         * Whether [pkg]'s entry of [kind] goes in the car's app list, with [hidden] the packages
         * hidden on the phone (Settings.hiddenApps). Hiding a package takes its native entries off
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
    }
}

/**
 * The bell's unseen count once [source]'s entries leave the notification centre (read, or gone on
 * the phone). [sources] is the centre's entries' sources, newest first: the unseen ones are the
 * newest [unseen], so only those of [source] among them come off the count.
 */
internal fun unseenAfterForget(sources: List<String?>, unseen: Int, source: String): Int {
    val newest = sources.take(unseen.coerceAtLeast(0))
    return (newest.size - newest.count { it == source }).coerceAtLeast(0)
}
