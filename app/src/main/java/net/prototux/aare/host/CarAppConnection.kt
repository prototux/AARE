package net.prototux.aare.host

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Rect
import android.media.session.MediaSession
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.car.app.AppInfo
import androidx.car.app.FailureResponse
import androidx.car.app.HandshakeInfo
import androidx.car.app.ICarApp
import androidx.car.app.SessionInfo
import androidx.car.app.SessionInfoIntentEncoder
import androidx.car.app.model.Action
import androidx.car.app.model.Alert
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.Trip
import androidx.car.app.serialization.Bundleable
import androidx.car.app.versioning.CarAppApiLevels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.host.templates.AppThemeColors

/**
 * One hosted Car App Library app: binds its CarAppService and plays the part Android Auto plays.
 *
 * Sequence (what the library expects from a host): bind → getAppInfo → negotiate the API level →
 * onHandshakeCompleted (the app checks it trusts us here) → onAppCreate(our ICarHost) →
 * getManager("app") → getTemplate → onAppStart/onAppResume while visible.
 *
 * This is the connection's life: bound, started, shown, died, released. What goes on over it is in its parts
 * (the calls into the app, its templates, its map's surface, the microphone...), which each start and end with a session.
 *
 * All state is Compose state, mutated on the main thread; binder calls from the app arrive on
 * binder threads and are posted to the main thread ([CarAppHostBinders]).
 */
class CarAppConnection(
    private val context: Context,
    val info: CarAppInfo,
    private val env: HostEnvironment,
    /** The instrument cluster's session of a navigation app (FEATURE_CLUSTER), not its main one. */
    val cluster: Boolean = false,
) {
    enum class Status { IDLE, CONNECTING, READY, FAILED }

    var status by mutableStateOf(Status.IDLE)
        private set
    /** Human-readable reason when [status] is FAILED. */
    var error by mutableStateOf<String?>(null)
        private set
    /** Whether trying again can help when [status] is FAILED. Opening the app anew always tries ([setVisible]). */
    var mayRetry by mutableStateOf(true)
        private set
    val template: Template? get() = templates.template
    val templateId: String? get() = templates.templateId
    /** How many screens the app has stacked: 1 on its first, where its Back does nothing. */
    val screens: Int get() = templates.screens
    val alert: Alert? get() = alerts.alert
    val navigating: Boolean get() = guidance.navigating
    val trip: Trip? get() = guidance.trip
    /** The app wants a map surface (it called setSurfaceCallback). */
    val wantsSurface: Boolean get() = mapSurface.wantsSurface
    /** Whether the app has the car's microphone open right now. */
    val listening: Boolean get() = microphone.listening
    var apiLevel = 0
        private set
    /** The hosted app's session for MediaPlaybackTemplate. */
    var mediaSession by mutableStateOf<MediaSession.Token?>(null)
        private set
    var libraryVersion: String = ""
        private set
    /** The app's car theme colours, read once (main thread, on first draw). */
    val themeColors: AppThemeColors by lazy { CarAppTheme.load(context, info.service) }

    private val main = Handler(Looper.getMainLooper())
    private var carApp: ICarApp? = null
    private var bound = false
    @Volatile private var visible = false
    /** On screen, the dashboard's map card or the assistant bar ([setVisible]). Any thread. */
    val shown: Boolean get() = visible
    private var started = false
    private var pendingIntent: Intent? = null
    private var retries = 0
    /** When it last came up (onAppCreate done), on the elapsed-realtime clock. */
    private var readyAt = 0L
    /** Counts [connect] attempts, so a timeout only ends the attempt it was started for. */
    private var connectSeq = 0
    /** Set by [release]: this connection never binds again. */
    private var released = false
    /** Open from [connect] to [cleanup]: answers and deaths of an ended session are dropped. */
    private val replies = ReplyGate()
    /** The bound app's binder and its death recipient, to unlink in [cleanup]. */
    private var deathLink: Pair<IBinder, IBinder.DeathRecipient>? = null

    private val shared = CarAppShared(context, info, env, main, this)
    private val calls = CarAppCalls(shared, replies, ::callFailed)
    private val templates = CarAppTemplates(shared, calls, ::fail)
    private val mapSurface = CarAppMapSurface(shared, calls, ::restartIfResized)
    private val config = CarAppConfiguration(shared, calls)
    private val alerts = CarAppAlerts(shared)
    private val guidance = CarAppGuidance(shared, calls)
    private val microphone = CarAppMicrophone(shared)
    private val hardware = CarAppHardware(shared)
    private val host = CarAppHostBinders(shared, replies, templates, mapSurface, alerts, guidance, microphone, hardware) {
        mediaSession = it
    }

    // ------------------------------------------------------------------ public API (main thread)

    /** Binds the app. [intent] is delivered to its Session.onCreateScreen (e.g. a navigation request). */
    fun connect(intent: Intent? = null) {
        // Released (the car left, or the app was removed): nothing tracks this connection any more, so
        // a bind now would never be undone and keep the app running. A screen still holding it can ask.
        if (released) { DiagLog.add("car apps: ${info.packageName} asked for after it was released; not started"); return }
        if (status == Status.CONNECTING || status == Status.READY) {
            intent?.let { newIntent(it) }
            return
        }
        pendingIntent = intent
        status = Status.CONNECTING
        error = null
        hardware.sessionStarted()
        microphone.sessionStarted()
        replies.open()
        // An app that only accepts Google's host can bind and then never answer, rather than refuse:
        // without a limit it showed "Starting" forever, and the driver couldn't tell why.
        val seq = ++connectSeq
        main.postDelayed({
            if (connectSeq == seq && status == Status.CONNECTING) fail(context.getString(R.string.carapp_error_no_answer, info.label), "no answer in ${CONNECT_TIMEOUT_MS / 1000} s")
        }, CONNECT_TIMEOUT_MS)
        val bindIntent = Intent(CarAppInfo.SERVICE_ACTION).setComponent(info.service)
        // A second session of the same app, for the cluster display: the library tells them apart by SessionInfo.
        if (cluster) SessionInfoIntentEncoder.encode(SessionInfo(SessionInfo.DISPLAY_TYPE_CLUSTER, "aare-cluster"), bindIntent)
        // CarContext.requestPermissions makes the app start its own permission screen on the phone,
        // from its service: a background activity start, which Android blocks. Since Android 14 the
        // host's binding can allow it, as long as the host itself is in the foreground.
        val allowActivityStarts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) Context.BIND_ALLOW_ACTIVITY_STARTS else 0
        val ok = runCatching {
            context.bindService(bindIntent, serviceConnection,
                Context.BIND_AUTO_CREATE or Context.BIND_INCLUDE_CAPABILITIES or Context.BIND_IMPORTANT or allowActivityStarts)
        }.getOrElse { Log.w(TAG, "${info.packageName}: bind failed", it); false }
        bound = ok
        if (!ok) fail(context.getString(R.string.carapp_error_start, info.label), "its service couldn't be bound")
    }

    /** On screen (map on the dashboard counts) or not: drives the app's Screen lifecycle. */
    fun setVisible(v: Boolean) {
        if (visible == v) return
        visible = v
        if (status == Status.READY) applyVisibility()
        else if (v && (status == Status.IDLE || status == Status.FAILED)) {
            // Opened again: a fresh set of reconnects, not what was left from the last time it gave up.
            retries = 0
            connect()
        }
    }

    fun newIntent(intent: Intent) {
        val app = carApp
        if (status == Status.READY && app != null) { calls.call("onNewIntent") { app.onNewIntent(intent, it) }; return }
        // connect() without the intent would reset the pending one
        if (status == Status.CONNECTING || status == Status.READY) pendingIntent = intent else connect(intent)
    }

    fun back() = templates.back()

    /** The driver stopped navigation from the car UI. */
    fun stopNavigation() = guidance.stop()

    /** Ends the app's open microphone, if any, and tells the app so (the voice button pressed again). */
    fun stopMicrophone() = microphone.stopAndTell()

    fun dismissAlert() = alerts.dismiss()

    /** The driver picked [action] of alert [a] outside the app's screen (its heads-up notice). */
    fun alertAction(a: Alert, action: Action) = alerts.act(a, action)

    /** Alert [a] ran out of time outside the app's screen. */
    fun alertTimedOut(a: Alert) = alerts.timedOut(a)

    /** Pushes the car's GPS ([location]) and/or compass ([compass]), which just changed, to an app subscribed to them. */
    fun carSensorsChanged(location: Boolean, compass: Boolean) = hardware.carSensorsChanged(location, compass)

    fun release() {
        released = true
        visible = false
        if (status == Status.READY) applyVisibility()
        mapSurface.release()
        // cleanup() is what removes the CarData listener (and clears hardware subs); without it a
        // finished nav app leaks its listener and this whole connection for the process's life.
        cleanup()
        unbind()
        status = Status.IDLE
        // A next start counts its crashes afresh, not from this run's time up.
        readyAt = 0L
    }

    /**
     * The app is drawn in a slot of this size (px): full screen, a split pane, the dashboard's map
     * card. Comes with the slot's layout, so the app knows its room before the slot's surface is there.
     */
    fun setSlot(width: Int, height: Int) {
        config.setSlot(width, height)
        configurationChanged()
    }

    /** Gives a running app its new configuration, if it changed (night mode, its slot, the density). */
    fun configurationChanged() {
        carApp?.let { config.tell(it, status) }
    }

    // ------------------------------------------------------------------ surface (main thread)

    fun surfaceAvailable(owner: Any, s: Surface, width: Int, height: Int, dpi: Int) = mapSurface.available(owner, s, width, height, dpi)
    /** Returns once the app has let go of the surface, or has had its time to: it may be gone right after. */
    fun surfaceDestroyed(owner: Any) = mapSurface.destroyed(owner)
    fun setVisibleArea(r: Rect) = mapSurface.setVisibleArea(r)
    fun setStableArea(r: Rect) = mapSurface.setStableArea(r)
    fun scroll(dx: Float, dy: Float) = mapSurface.scroll(dx, dy)
    fun fling(vx: Float, vy: Float) = mapSurface.fling(vx, vy)
    fun scale(fx: Float, fy: Float, factor: Float) = mapSurface.scale(fx, fy, factor)
    fun click(x: Float, y: Float) { if (apiLevel >= CarAppApiLevels.LEVEL_5) mapSurface.click(x, y) }

    /**
     * An app that sizes its map once per session ([TemplateQuirks.mapSizedOnce]) got a surface of
     * another size ([now], after its session's [first]): a new session builds its map at the new size.
     * Its screens start over.
     */
    private fun restartIfResized(first: SurfaceSize, now: SurfaceSize) {
        if (!resizeRestart(status, first, now)) return
        if (!AppSessionCount.shared.mayRestart(info.packageName)) {
            DiagLog.add("car apps: ${info.packageName} keeps its map's size: restarted too often since it started")
            return
        }
        Log.i(TAG, "${info.packageName}: map surface now ${now.width}x${now.height}, was ${first.width}x${first.height}: restarting its session")
        DiagLog.add("car apps: ${info.packageName} restarted for a quirk (${TemplateQuirks.MAP_SIZED_ONCE_NAME})")
        guidance.endIfNavigating()
        mapSurface.sayGone()
        cleanup()
        unbind()
        status = Status.IDLE
        // The surface stays: the new session gets it as soon as it asks for one.
        connect()
    }

    // ------------------------------------------------------------------ handshake

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            linkDeath(binder)
            val app = ICarApp.Stub.asInterface(binder)
            carApp = app
            handshake(app)
        }

        override fun onServiceDisconnected(name: ComponentName) = onAppDied()
        override fun onBindingDied(name: ComponentName) = onAppDied()
        override fun onNullBinding(name: ComponentName) = fail(context.getString(R.string.carapp_error_refused, info.label), "it refused the binding", mayRetry = false)
    }

    /** Reports the death of [binder] to the session that is running now, and to no later one. */
    private fun linkDeath(binder: IBinder) {
        unlinkDeath()
        val session = replies.current
        val recipient = IBinder.DeathRecipient { main.post { if (replies.isCurrent(session)) onAppDied() } }
        if (runCatching { binder.linkToDeath(recipient, 0) }.isSuccess) deathLink = binder to recipient
    }

    private fun unlinkDeath() {
        // Throws when the binder is dead already.
        deathLink?.let { (binder, recipient) -> runCatching { binder.unlinkToDeath(recipient, 0) } }
        deathLink = null
    }

    private fun handshake(app: ICarApp) {
        calls.call("getAppInfo", onSuccess = { result ->
            val appInfo = result as? AppInfo
            val hostMax = CarAppApiLevels.getLatest()
            val appLatest = appInfo?.latestCarAppApiLevel ?: CarAppApiLevels.LEVEL_1
            val appMin = appInfo?.minCarAppApiLevel ?: CarAppApiLevels.LEVEL_1
            libraryVersion = appInfo?.libraryDisplayVersion ?: ""
            if (appMin > hostMax) {
                fail(context.getString(R.string.carapp_error_api_level, info.label, appMin, hostMax), "it needs car API level $appMin, the host has $hostMax", mayRetry = false)
                return@call
            }
            apiLevel = minOf(appLatest, hostMax)
            Log.i(TAG, "${info.packageName}: library $libraryVersion, API $appMin..$appLatest, negotiated $apiLevel")
            val handshake = Bundleable.create(HandshakeInfo(context.packageName, apiLevel))
            calls.call("onHandshakeCompleted", onSuccess = { create(app) }) { app.onHandshakeCompleted(handshake, it) }
        }) { app.getAppInfo(it) }
    }

    private fun create(app: ICarApp) {
        val intent = pendingIntent ?: Intent(CarAppInfo.SERVICE_ACTION).setComponent(info.service)
        pendingIntent = null
        calls.call("onAppCreate", onSuccess = {
            AppSessionCount.shared.started(info.packageName, app.asBinder())
            calls.call("getManager(app)", onSuccess = { m ->
                templates.sessionStarted(m)
                if (info.isNavigation) {
                    calls.call("getManager(navigation)", onSuccess = { n -> guidance.managerAnswered(n) }) { app.getManager("navigation", it) }
                    // It died right there: the call failed at once and ended the session ([callFailed]).
                    if (status != Status.CONNECTING) return@call
                }
                status = Status.READY
                readyAt = android.os.SystemClock.elapsedRealtime()
                configurationChanged()
                templates.fetch()
                applyVisibility()
                // An intent that came in after onAppCreate took the pending one (still CONNECTING then).
                if (status == Status.READY) pendingIntent?.let { pendingIntent = null; newIntent(it) }
            }) { app.getManager("app", it) }
        }) { app.onAppCreate(host.forSession(), intent, config.forNewSession(), it) }
    }

    private fun applyVisibility() {
        val app = carApp ?: return
        val show = visible
        val steps = visibilityCalls(
            show, started, mapSurface.hasSurface, mapSurface.hasCallback, mapSurface.surfaceGoneSent,
            goneWhenHidden = info.packageName in AppQuirks.SURFACE_GONE_WHEN_HIDDEN,
        )
        if (steps.isEmpty()) return
        started = show
        for (step in steps) when (step) {
            VisibilityCall.START -> calls.call("onAppStart") { app.onAppStart(it) }
            VisibilityCall.RESUME -> calls.call("onAppResume") { app.onAppResume(it) }
            VisibilityCall.SEND_SURFACE -> mapSurface.send()
            // Apps that tear down their renderer on stop ignore the same surface offered again and
            // stay blank: tell them it's gone before they stop, so it comes back as a new
            // onSurfaceAvailable when they start again. (The rule only gives this step with a surface and a callback.)
            VisibilityCall.SURFACE_GONE -> mapSurface.sayGoneUntilShown()
            VisibilityCall.PAUSE -> calls.call("onAppPause") { app.onAppPause(it) }
            VisibilityCall.STOP -> calls.call("onAppStop") { app.onAppStop(it) }
        }
    }

    private fun onAppDied() {
        // FAILED: this death was handled already (the death recipient and the disconnect both report one crash).
        val diedIn = status
        if (deathIgnored(diedIn)) return
        Log.w(TAG, "${info.packageName} died or unbound")
        DiagLog.add("car apps: ${info.packageName} stopped (it died or was unbound)")
        // It won't send navigationEnded any more: don't leave its trip on the dashboard and cluster.
        guidance.endIfNavigating()
        cleanup()
        // Unbind the dead/failed binding before any reconnect: rebinding a live ServiceConnection
        // (onBindingDied especially) leaks bindings and keeps the service alive.
        unbind()
        status = Status.FAILED
        mayRetry = true
        error = context.getString(R.string.carapp_error_stopped, info.label)
        // Reconnect while it's on screen, a few times: apps get killed and restarted by the OS. The count
        // starts afresh only after a while up: an app that crashes right after it starts (Blitzer.de with
        // the phone's location off) would otherwise come back forever.
        // Never up since the last crash: no time up at all.
        val next = afterDeath(diedIn, visible, retries, if (readyAt == 0L) 0L else android.os.SystemClock.elapsedRealtime() - readyAt)
        readyAt = 0L
        when (next) {
            // Can't happen here: deathIgnored returned above, before the teardown.
            AfterDeath.Ignored -> Unit
            is AfterDeath.StayStopped -> retries = next.retries
            is AfterDeath.Reconnect -> {
                retries = next.retries
                main.postDelayed({ if (visible && status == Status.FAILED) connect() }, next.delayMs)
            }
            // Given up: say so, so the driver knows the app is the trouble, not the car screen.
            is AfterDeath.GiveUp -> {
                retries = next.retries
                error = context.getString(R.string.carapp_error_stopped_repeatedly, info.label)
            }
        }
    }

    /**
     * [message] is shown on the car screen; [reason] goes to the log, without the app's own text. Without
     * [mayRetry] the screen has no "Try again": the app would only refuse again.
     */
    private fun fail(message: String, reason: String, mayRetry: Boolean = true) {
        Log.w(TAG, "${info.packageName}: $message")
        DiagLog.add("car apps: ${info.packageName} didn't start: $reason")
        cleanup()
        unbind()
        status = Status.FAILED
        this.mayRetry = mayRetry
        error = message
    }

    private fun cleanup() {
        // First: whatever answers from here on belongs to an ended session.
        replies.close()
        unlinkDeath()
        mapSurface.sessionEnded()
        carApp = null
        templates.sessionEnded()
        guidance.sessionEnded()
        started = false
        mediaSession = null
        alerts.sessionEnded()
        hardware.sessionEnded()
        microphone.sessionEnded()
    }

    private fun unbind() {
        if (!bound) return
        bound = false
        runCatching { context.unbindService(serviceConnection) }
    }

    /** A call of the running session failed: only while it starts is that the end of it. */
    private fun callFailed(call: String, message: String) {
        if (status == Status.CONNECTING) {
            val refused = refusesOtherHosts(message)
            fail(
                if (refused) context.getString(R.string.carapp_error_google_only, info.label)
                else context.getString(R.string.carapp_error_cant_start, info.label, message.lineSequence().first().take(120)),
                startFailureReason(call, message),
                mayRetry = !refused,
            )
        }
    }

    companion object {
        private const val TAG = "AareCarApp"
        /** How long an app may take from bind to its first answers before it counts as not starting. */
        private const val CONNECT_TIMEOUT_MS = 10_000L

        /** The OnDoneCallback handed to template delegates: logs failures. */
        val templateDone = object : androidx.car.app.OnDoneCallback {
            override fun onSuccess(response: Bundleable?) = Unit
            override fun onFailure(response: Bundleable) {
                Log.w(TAG, "template callback failed: ${runCatching { (response.get() as FailureResponse).stackTrace.lineSequence().first() }.getOrNull()}")
            }
        }
    }
}
