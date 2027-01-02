package net.prototux.aare.host

import android.content.Intent
import android.telephony.PhoneNumberUtils
import android.util.Log
import androidx.car.app.CarContext
import androidx.car.app.model.Alert
import androidx.car.app.navigation.model.Trip
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.input.key.key
import net.prototux.aare.R
import net.prototux.aare.car.Calls
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarNotice
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.StandaloneAppScreen

/** Navigation on the car screen: which app navigates, its trip, and the places other apps ask for. */
internal class CarNavigation(
    shared: RuntimeShared,
    private val hosted: HostedApps,
    private val panes: CarPanes,
    private val notices: CarNotices,
    private val icons: IconLoader,
) : RuntimePart(shared) {
    /** The projection session's hook: the trip, for the cluster. */
    var onTrip: ((CarAppConnection, Trip?) -> Unit)? = null

    /** The app whose trip the dashboard and the cluster show. */
    private var navigatingApp: CarAppConnection? = null

    fun navigationStarted(app: CarAppConnection) {
        if (app.cluster) return
        // One navigation at a time, as in Android Auto: the other app is told to stop.
        hosted.connections.values.filter { it !== app && it.navigating }.forEach { it.stopNavigation() }
        navigatingApp = app
        hosted.idOf(app)?.let { ui.activeNavAppId = it; settings.apps.lastNavApp = app.info.packageName }
    }

    fun navigationEnded(app: CarAppConnection) {
        // An app we stopped may end after the new one started: keep the new one's trip.
        if (app.cluster || navigatingApp !== app) return
        navigatingApp = null
        ui.trip = null
        ui.tripPackage = null
        onTrip?.invoke(app, null)
    }

    fun tripUpdated(app: CarAppConnection, trip: Trip) {
        if (app.cluster) return // the main session reports the same trip
        if (navigatingApp != null && navigatingApp !== app) return
        ui.trip = trip
        ui.tripPackage = app.info.packageName
        onTrip?.invoke(app, trip)
    }

    /** Heads-up notices standing in for apps' alerts while the app's screen isn't up. */
    private val alertNotices = HashMap<CarAppConnection, CarNotice>()

    fun alertChanged(app: CarAppConnection, alert: Alert?) {
        alertNotices.remove(app)?.let { ui.notices.remove(it) }
        if (alert == null || app.cluster) return
        if (!AppQuirks.NAVIGATION_ALERTS_AS_NOTIFICATIONS.matches(app.info.packageName, app.info.versionCode)) return
        // These apps' alerts ("Accept new route?") also reach a driver who
        // isn't looking at the app (its dashboard card, another app): on its screen, its own card shows it.
        val id = hosted.idOf(app) ?: return
        if (panes.shows(id)) return
        val duration = alert.durationMillis.takeIf { it > 0 } ?: ALERT_NOTICE_MS
        val actions = alert.actions.take(2).map { action ->
            (action.title?.toString() ?: context.getString(R.string.common_ok)) to { app.alertAction(alert, action) }
        }
        val n = CarNotice(notices.newKey(), alert.title.toString(), alert.subtitle?.toString().orEmpty(), app.info.icon, actions,
            actionIcons = alert.actions.take(2).map { a -> if (a.title != null) null else a.icon?.let { icons.load(it, 96, app.info.packageName) } })
        ui.notices.add(n)
        alertNotices[app] = n
        main.postDelayed({
            ui.notices.remove(n)
            if (alertNotices[app] === n) app.alertTimedOut(alert)
        }, duration)
    }

    /**
     * Calls [number] once the driver taps it: [by] wants it. [name] is the contact it belongs to; [said] is whose
     * it is according to [by], who may be wrong or misled, so the number stays in the question then.
     */
    fun askToCall(number: String, name: String?, by: String, durationMs: Long = 10_000, said: String? = null) {
        val about = listOfNotNull(number.takeIf { name != null }, said.takeIf { name == null }, context.getString(R.string.notif_asked_by, by))
        notices.notice(context.getString(R.string.notif_call_confirm_title, name ?: number), about.joinToString(" · "),
            durationMs = durationMs, actions = listOf(context.getString(R.string.common_call) to {
                Calls.place(context, number)
                panes.showApp(CarRuntime.PHONE_ID)
            }))
    }

    /** Ends the route of the car app that has one; false if none does. */
    fun stopNavigation(): Boolean {
        val active = hosted.connections.values.filter { it.navigating && !it.cluster }
        active.forEach { it.stopNavigation() }
        return active.isNotEmpty()
    }

    fun startCarApp(from: CarAppConnection, intent: Intent) {
        val action = intent.action
        // CarContext.startCarApp's documented phone call. Like Android Auto, the host places it for any car app
        // (they use ACTION_DIAL precisely because they don't hold CALL_PHONE). Vanity letters (1-800-FLOWERS) become
        // digits, then only ASCII digits and '+' are kept, so spacing doesn't count toward the length cap. A '*' or
        // '#' makes it a USSD/MMI code ("**21*...#" call forwarding), not a number: refused, as stripping them would
        // dial a different number.
        if ((action == Intent.ACTION_DIAL || action == Intent.ACTION_CALL) && intent.data?.scheme == "tel") {
            val raw = PhoneNumberUtils.convertKeypadLettersToDigits(
                intent.data?.schemeSpecificPart.orEmpty().substringBefore(',').substringBefore(';'),
            )
            // An unescaped '#' starts the URI's fragment, so it isn't in the scheme-specific part: check that too.
            val code = raw.any { it == '*' || it == '#' } || intent.data?.encodedFragment != null
            val number = if (code) "" else raw.filter { it in '0'..'9' || it == '+' }.take(20)
            val id = hosted.idOf(from)
            // Car apps stay connected in the background, and AARE hosts any car app (not only Play-approved
            // ones): only the app on screen, or in the assistant bar, calls straight away; any other is asked.
            val onScreen = id != null && (panes.shows(id) || ui.assistantAppId == id)
            when {
                code -> {
                    notices.notice(context.getString(R.string.notif_not_calling_title), context.getString(R.string.notif_not_calling_text, from.info.label))
                    if (onScreen) panes.showApp(CarRuntime.PHONE_ID)
                }
                number.isBlank() -> if (onScreen) panes.showApp(CarRuntime.PHONE_ID)
                onScreen -> {
                    Calls.place(context, number)
                    notices.notice(context.getString(R.string.notif_calling_title, number), context.getString(R.string.notif_asked_by, from.info.label))
                    panes.showApp(CarRuntime.PHONE_ID)
                }
                else -> askToCall(number, name = null, by = from.info.label)
            }
            return
        }
        val isNavigate = action == CarContext.ACTION_NAVIGATE || isNavigationData(intent.dataString)
        // As in CarContext.startCarApp's contract, an explicit component may only start the calling app itself:
        // otherwise any app could hand another a crafted intent and take over the screen. A navigation intent
        // naming another app goes to the driver's navigation app instead.
        val own = intent.component?.takeIf { it.packageName == from.info.packageName }
        // A phone navigation app on the car screen takes the place it understands, a geo: URI.
        val standaloneNav = ui.app(ui.activeNavAppId)?.takeIf { it.kind == CarAppKind.STANDALONE && it.isNavigation }
        if (own == null && isNavigate && standaloneNav != null && intent.data?.scheme == "geo") {
            viewStandalone(standaloneNav, intent.data.toString())
            return
        }
        val target = when {
            own != null -> hosted.connections.values.firstOrNull { it.info.service == own }
                ?: hosted.carApps.entries.firstOrNull { it.value.service == own && it.value.packageName !in settings.apps.hiddenApps }?.let { hosted.connection(it.key) }
            isNavigate -> hosted.navConnection()
            else -> null
        }
        if (target == null) {
            notices.notice(from.info.label, if (isNavigate) context.getString(R.string.notif_no_nav_app) else context.getString(R.string.notif_cant_open))
            return
        }
        target.connect(if (isNavigate) navigationIntent(intent, target, forNavigationApp = own == null) else intent)
        hosted.idOf(target)?.let(panes::showApp)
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

    /** Navigates to [place] in the car's navigation app (geo: query), or false without one. */
    fun navigateTo(place: String): Boolean {
        val nav = ui.app(ui.activeNavAppId) ?: ui.apps.firstOrNull { it.isNavigation } ?: return false
        val uri = geoQueryUri(place)
        if (nav.kind == CarAppKind.STANDALONE) {
            viewStandalone(nav, uri)
            return true
        }
        val conn = hosted.connection(nav.id) ?: return false
        conn.connect(Intent(CarContext.ACTION_NAVIGATE).setData(android.net.Uri.parse(uri)))
        ui.activeNavAppId = nav.id
        panes.showApp(nav.id)
        return true
    }

    /**
     * Tells the driver the place asked for was opened in no navigation app: there is none, or the
     * launched phone app that is the car's did not take it (see StandaloneAppScreen).
     */
    fun noticeNoNavigation() =
        notices.notice(context.getString(R.string.notif_navigation_title), context.getString(R.string.notif_navigation_no_app_text))

    /** A launched navigation app on screen didn't take the place it was sent. */
    fun noticeDestinationNotOpened() =
        notices.notice(context.getString(R.string.notif_navigation_title), context.getString(R.string.notif_navigation_not_opened_text))

    /**
     * URIs (geo: places) waiting for a launched phone app, by package: its screen opens them on the
     * app's display once it's up (see StandaloneAppScreen). Main thread.
     */
    val standaloneViews = mutableStateMapOf<String, String>()

    /** Opens the launched phone app [entry] full screen and has it open [uri] there. */
    private fun viewStandalone(entry: CarAppEntry, uri: String) {
        standaloneViews[entry.packageName] = uri
        ui.activeNavAppId = entry.id
        ui.screen = CarScreen.App(entry.id)
    }

    private companion object {
        /** How long an app's alert shows as a notice when it gives no duration. */
        const val ALERT_NOTICE_MS = 10_000L
    }
}
