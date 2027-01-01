package net.prototux.aare.host

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Rect
import android.location.Location
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.IInterface
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import androidx.car.app.AppInfo
import androidx.car.app.FailureResponse
import androidx.car.app.HandshakeInfo
import androidx.car.app.IAppHost
import androidx.car.app.IAppManager
import androidx.car.app.ICarApp
import androidx.car.app.ICarHost
import androidx.car.app.IOnDoneCallback
import androidx.car.app.ISurfaceCallback
import androidx.car.app.SessionInfo
import androidx.car.app.SessionInfoIntentEncoder
import androidx.car.app.SurfaceContainer
import androidx.car.app.constraints.IConstraintHost
import androidx.car.app.hardware.ICarHardwareHost
import androidx.car.app.hardware.ICarHardwareResult
import androidx.car.app.media.CarAudioCallback
import androidx.car.app.media.OpenMicrophoneRequest
import androidx.car.app.media.OpenMicrophoneResponse
import androidx.car.app.model.Action
import androidx.car.app.model.Alert
import androidx.car.app.model.Header
import androidx.car.app.model.AlertCallback
import androidx.car.app.model.Template
import androidx.car.app.model.TemplateInfo
import androidx.car.app.model.TemplateWrapper
import androidx.car.app.navigation.INavigationHost
import androidx.car.app.navigation.INavigationManager
import androidx.car.app.navigation.model.MapTemplate
import androidx.car.app.navigation.model.Trip
import androidx.car.app.serialization.Bundleable
import androidx.car.app.versioning.CarAppApiLevels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.setValue
import androidx.core.content.pm.PackageInfoCompat
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.car.CarData
import net.prototux.aare.host.templates.AppThemeColors

/**
 * One hosted Car App Library app: binds its CarAppService and plays the part Android Auto plays.
 *
 * Sequence (what the library expects from a host): bind → getAppInfo → negotiate the API level →
 * onHandshakeCompleted (the app checks it trusts us here) → onAppCreate(our ICarHost) →
 * getManager("app") → getTemplate → onAppStart/onAppResume while visible.
 *
 * All state is Compose state, mutated on the main thread; binder calls from the app arrive on
 * binder threads and are posted to the main thread.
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
    /**
     * Every reply is applied, even one equal to the current template: CarIcon.equals finds all bitmaps equal (a new
     * maneuver arrow), and a refused toggle comes back unchanged but must still reset the optimistic UI state.
     */
    var template by mutableStateOf<Template?>(null, neverEqualPolicy())
        private set
    var templateId by mutableStateOf<String?>(null)
        private set
    private var alertState by mutableStateOf<Alert?>(null)
    var alert: Alert?
        get() = alertState
        private set(value) {
            if (value === alertState) return
            alertState = value
            env.alertChanged(this, value)
        }
    var navigating by mutableStateOf(false)
        private set
    var trip by mutableStateOf<Trip?>(null)
        private set
    /** The app wants a map surface (it called setSurfaceCallback). */
    var wantsSurface by mutableStateOf(false)
        private set
    var apiLevel = 0
        private set
    var libraryVersion: String = ""
        private set
    /** The app's car theme colours, read once (main thread, on first draw). */
    val themeColors: AppThemeColors by lazy { CarAppTheme.load(context, info.service) }
    /** A MapTemplate with a new header title is a new screen for this app ([TemplateQuirks.mapHeaderStartsScreen]). */
    private val mapHeaderStartsScreen: Boolean by lazy { TemplateQuirks.mapHeaderStartsScreen(info.packageName, installedVersion()) }

    private val main = Handler(Looper.getMainLooper())
    private var carApp: ICarApp? = null
    private var appManager: IAppManager? = null
    private var navManager: INavigationManager? = null
    @Volatile private var surfaceCallback: ISurfaceCallback? = null
    private var bound = false
    /** Set once [cleanup] has run, so a subscribeCarHardwareResult racing in on a binder thread doesn't re-add a listener nothing will remove. */
    @Volatile private var cleanedUp = false
    @Volatile private var visible = false
    /** On screen, the dashboard's map card or the assistant bar ([setVisible]). Any thread. */
    val shown: Boolean get() = visible
    private var started = false
    private var pendingIntent: Intent? = null
    private var retries = 0
    /** When it last came up (onAppCreate done), on the elapsed-realtime clock. */
    private var readyAt = 0L
    /** Screen stack of the last template applied, top first (as ScreenManager lists it). */
    private var screenStack: List<TemplateInfo> = emptyList()
    /** How many screens the app has stacked: 1 on its first, where its Back does nothing. */
    val screens: Int get() = screenStack.size
    /** getTemplate calls started / the newest one applied: replies can come back out of order. */
    private var fetchSeq = 0
    private var appliedSeq = 0

    private var surfaceOwner: Any? = null
    private var surface: SurfaceContainer? = null
    private var visibleArea: Rect? = null
    private var stableArea: Rect? = null
    /** The size of the first surface this session of the app got ([TemplateQuirks.mapSizedOnce]). */
    private var sessionSurfaceSize: SurfaceSize? = null
    private val restartForSize = Runnable { restartIfResized() }
    /** [restartForSize] found the driver trying layouts, the last time it ran ([resizeWaits]). */
    private var resizeWaited = false
    /** The slot the app is drawn in, in px; 0 until it has been laid out ([setSlot]). */
    private var slotWidth = 0
    private var slotHeight = 0
    /** The configuration this session of the app was last given. */
    private var toldConfig: AppConfig? = null

    private val hardwareSubscriptions = HashMap<Int, ICarHardwareResult>()
    /** The microphone the app has open, closed by [cleanup] so a released app doesn't keep the car's. */
    @Volatile private var mic: MicPipe? = null
    /** Counts [connect] attempts, so a timeout only ends the attempt it was started for. */
    private var connectSeq = 0
    /** Set by [release]: this connection never binds again. */
    private var released = false
    /** Open from [connect] to [cleanup]: answers and deaths of an ended session are dropped. */
    private val replies = ReplyGate()
    /** The bound app's binder and its death recipient, to unlink in [cleanup]. */
    private var deathLink: Pair<IBinder, IBinder.DeathRecipient>? = null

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
        cleanedUp = false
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
        }.getOrElse { log("bind failed", it); false }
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
        if (status == Status.READY && app != null) { call("onNewIntent") { app.onNewIntent(intent, it) }; return }
        // connect() without the intent would reset the pending one
        if (status == Status.CONNECTING || status == Status.READY) pendingIntent = intent else connect(intent)
    }

    fun back() {
        val m = appManager ?: return
        call("onBackPressed") { m.onBackPressed(it) }
    }

    /** The driver stopped navigation from the car UI. */
    fun stopNavigation() {
        val n = navManager ?: return
        call("onStopNavigation") { n.onStopNavigation(it) }
    }

    fun dismissAlert() {
        val a = alert ?: return
        alert = null
        runCatching { a.callbackDelegate?.sendDismiss(templateDone) }
    }

    /** The driver picked [action] of alert [a] outside the app's screen (its heads-up notice). */
    fun alertAction(a: Alert, action: Action) {
        if (alert !== a) return
        runCatching { action.onClickDelegate?.sendClick(templateDone) }
        dismissAlert()
    }

    /** Alert [a] ran out of time outside the app's screen. */
    fun alertTimedOut(a: Alert) {
        if (alert !== a) return
        runCatching { a.callbackDelegate?.sendCancel(AlertCallback.REASON_TIMEOUT, templateDone) }
        dismissAlert()
    }

    fun release() {
        released = true
        visible = false
        if (status == Status.READY) applyVisibility()
        surfaceOwner?.let { surfaceDestroyed(it) }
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
        slotWidth = width
        slotHeight = height
        configurationChanged()
    }

    /** Gives a running app its new configuration, if it changed (night mode, its slot, the density). */
    fun configurationChanged() {
        val app = carApp ?: return
        val now = AppConfig(slotRoom(slotWidth, slotHeight, env.densityDpi, wholeRoom()), env.densityDpi, env.night)
        if (!configurationDue(status, toldConfig, now)) return
        toldConfig = now
        call("onConfigurationChanged") { app.onConfigurationChanged(configuration(now), it) }
    }

    // ------------------------------------------------------------------ surface (main thread)

    /** onSurfaceDestroyed went out for the current surface when the app was hidden (main thread). */
    private var surfaceGoneSent = false

    fun surfaceAvailable(owner: Any, s: Surface, width: Int, height: Int, dpi: Int) {
        val previous = surface
        val holder = when {
            surfaceOwner == null -> SurfaceHolder.NONE
            surfaceOwner === owner -> SurfaceHolder.SAME_OWNER
            else -> SurfaceHolder.OTHER_OWNER
        }
        // The catalog's version, not a fresh read: this runs at every surface, and a stale one only restarts an updated app until the next scan.
        val sizedOnce = TemplateQuirks.mapSizedOnce(info.packageName, info.versionCode)
        for (step in surfaceCalls(holder, previous?.size(), SurfaceSize(width, height, dpi), surfaceGoneSent, sizedOnce)) when (step) {
            SurfaceCall.RELEASE_OTHER_OWNER -> surfaceOwner?.let { surfaceDestroyed(it) }
            // The same surface at a new size (the map area resized: a card opened, the dashboard's map
            // card going full screen): gone first, so an app that sizes its renderer once per surface builds it afresh.
            // (The rule only gives this step with a previous surface.)
            SurfaceCall.DESTROY_OLD -> if (previous != null) surfaceCallback?.let { cb -> call("onSurfaceDestroyed") { cb.onSurfaceDestroyed(Bundleable.create(previous), it) } }
            SurfaceCall.KEEP_NEW -> { surfaceOwner = owner; surface = SurfaceContainer(s, width, height, dpi) }
            SurfaceCall.SEND_NEW -> sendSurface()
            // Hidden and told its surface is gone: the new one is sent when it's shown (applyVisibility).
            SurfaceCall.HOLD_UNTIL_SHOWN -> surfaceGoneSent = true
            // Once the size settles (a divider dragged sends many): a split pane resized live would restart it at every step.
            SurfaceCall.RESIZE_CHECK -> {
                main.removeCallbacks(restartForSize)
                main.postDelayed(restartForSize, RESIZE_SETTLE_MS)
            }
        }
    }

    private fun SurfaceContainer.size() = SurfaceSize(width, height, dpi)

    /**
     * An app that sizes its map once per session ([TemplateQuirks.mapSizedOnce]) got a surface of
     * another size: a new session builds its map at the new size. Its screens start over.
     */
    private fun restartIfResized() {
        val wait = resizeWaits(env.tryingLayouts, resizeWaited)
        resizeWaited = env.tryingLayouts
        if (wait) { main.postDelayed(restartForSize, RESIZE_SETTLE_MS); return }
        val now = surface ?: return
        val first = sessionSurfaceSize ?: return
        if (!resizeRestart(status, first, now.size())) return
        if (!AppSessionCount.shared.mayRestart(info.packageName)) {
            DiagLog.add("car apps: ${info.packageName} keeps its map's size: restarted too often since it started")
            return
        }
        Log.i(TAG, "${info.packageName}: map surface now ${now.width}x${now.height}, was ${first.width}x${first.height}: restarting its session")
        DiagLog.add("car apps: ${info.packageName} restarted for a quirk (${TemplateQuirks.MAP_SIZED_ONCE_NAME})")
        if (navigating) { navigating = false; trip = null; env.navigationEnded(this) }
        surfaceCallback?.let { cb -> call("onSurfaceDestroyed") { cb.onSurfaceDestroyed(Bundleable.create(now), it) } }
        cleanup()
        unbind()
        status = Status.IDLE
        // The surface stays: the new session gets it as soon as it asks for one.
        connect()
    }

    fun surfaceDestroyed(owner: Any) {
        if (surfaceOwner !== owner) return
        val container = surface
        surfaceOwner = null
        surface = null
        val alreadyGone = surfaceGoneSent
        surfaceGoneSent = false
        val cb = surfaceCallback ?: return
        // The app was told when it was hidden: not a second time for the same surface.
        if (container == null || alreadyGone) return
        // The surface goes once this returns: wait for the app to have let go of it. An app still
        // drawing on it then (Blitzer.de, its render thread) aborts with "no surface".
        val answered = java.util.concurrent.CountDownLatch(1)
        call("onSurfaceDestroyed", answered = answered) { cb.onSurfaceDestroyed(Bundleable.create(container), it) }
        answered.await(SURFACE_RELEASE_WAIT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    fun setVisibleArea(r: Rect) {
        if (r == visibleArea) return
        visibleArea = Rect(r)
        val cb = surfaceCallback ?: return
        if (surface != null) call("onVisibleAreaChanged") { cb.onVisibleAreaChanged(r, it) }
    }

    fun setStableArea(r: Rect) {
        if (r == stableArea) return
        stableArea = Rect(r)
        val cb = surfaceCallback ?: return
        if (surface != null) call("onStableAreaChanged") { cb.onStableAreaChanged(r, it) }
    }

    fun scroll(dx: Float, dy: Float) = surfaceCallback?.let { runCatching { it.onScroll(dx, dy) } }
    fun fling(vx: Float, vy: Float) = surfaceCallback?.let { runCatching { it.onFling(vx, vy) } }
    fun scale(fx: Float, fy: Float, factor: Float) = surfaceCallback?.let { runCatching { it.onScale(fx, fy, factor) } }
    fun click(x: Float, y: Float) = surfaceCallback?.let { if (apiLevel >= CarAppApiLevels.LEVEL_5) runCatching { it.onClick(x, y) } }

    private fun sendSurface() {
        val cb = surfaceCallback ?: return
        val container = surface ?: return
        call("onSurfaceAvailable") { cb.onSurfaceAvailable(Bundleable.create(container), it) }
        surfaceGoneSent = false
        if (sessionSurfaceSize == null) sessionSurfaceSize = container.size()
        visibleArea?.let { r -> call("onVisibleAreaChanged") { cb.onVisibleAreaChanged(r, it) } }
        stableArea?.let { r -> call("onStableAreaChanged") { cb.onStableAreaChanged(r, it) } }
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
        override fun onNullBinding(name: ComponentName) = fail(context.getString(R.string.carapp_error_refused, info.label), "it refused the binding")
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
        call("getAppInfo", onSuccess = { result ->
            val appInfo = result as? AppInfo
            val hostMax = CarAppApiLevels.getLatest()
            val appLatest = appInfo?.latestCarAppApiLevel ?: CarAppApiLevels.LEVEL_1
            val appMin = appInfo?.minCarAppApiLevel ?: CarAppApiLevels.LEVEL_1
            libraryVersion = appInfo?.libraryDisplayVersion ?: ""
            if (appMin > hostMax) {
                fail(context.getString(R.string.carapp_error_api_level, info.label, appMin, hostMax), "it needs car API level $appMin, the host has $hostMax")
                return@call
            }
            apiLevel = minOf(appLatest, hostMax)
            Log.i(TAG, "${info.packageName}: library $libraryVersion, API $appMin..$appLatest, negotiated $apiLevel")
            val handshake = Bundleable.create(HandshakeInfo(context.packageName, apiLevel))
            call("onHandshakeCompleted", onSuccess = { create(app) }) { app.onHandshakeCompleted(handshake, it) }
        }) { app.getAppInfo(it) }
    }

    private fun create(app: ICarApp) {
        val intent = pendingIntent ?: Intent(CarAppInfo.SERVICE_ACTION).setComponent(info.service)
        pendingIntent = null
        // Created with the whole content area, not its slot: the library sizes the app's display
        // metrics from this one for the whole session, and the first slot is often the dashboard's
        // card. The slot follows as a change, as soon as the app is up.
        val whole = AppConfig(wholeRoom(), env.densityDpi, env.night)
        toldConfig = whole
        call("onAppCreate", onSuccess = {
            AppSessionCount.shared.started(info.packageName, app.asBinder())
            call("getManager(app)", onSuccess = { m ->
                appManager = (m as? IInterface)?.let { IAppManager.Stub.asInterface(it.asBinder()) }
                if (info.isNavigation) {
                    call("getManager(navigation)", onSuccess = { n ->
                        navManager = (n as? IInterface)?.let { INavigationManager.Stub.asInterface(it.asBinder()) }
                    }) { app.getManager("navigation", it) }
                }
                status = Status.READY
                readyAt = android.os.SystemClock.elapsedRealtime()
                screenStack = emptyList() // a new session: its first template is never a refresh
                configurationChanged()
                fetchTemplate()
                applyVisibility()
                // An intent that came in after onAppCreate took the pending one (still CONNECTING then).
                pendingIntent?.let { pendingIntent = null; newIntent(it) }
            }) { app.getManager("app", it) }
        }) { app.onAppCreate(carHost, intent, configuration(whole), it) }
    }

    private fun fetchTemplate() {
        val m = appManager ?: return
        val seq = ++fetchSeq
        call("getTemplate", onSuccess = { w ->
            val wrapper = w as? TemplateWrapper ?: return@call
            if (seq < appliedSeq) return@call
            appliedSeq = seq
            val (next, nextId) = contentOf(wrapper) ?: run {
                Log.w(TAG, "${info.packageName}: a template without its content")
                // The screen shown stays; with none yet it would wait for one for ever.
                if (template == null) fail(context.getString(R.string.carapp_error_start, info.label), "getTemplate: a template without its content")
                return@call
            }
            val stack = runCatching { wrapper.templateInfosForScreenStack }.getOrNull().orEmpty()
            val refresh = templateId != null && isRefresh(screenStack, stack) &&
                (!mapHeaderStartsScreen || keepsMapHeader(template, next))
            screenStack = stack
            template = next
            // A refresh of the same screen (search results while typing, a navigation update, a
            // toggled row) keeps the on-screen state: what's typed, pan mode, the scroll position.
            // For a few apps a MapTemplate with a new header title starts afresh too.
            if (!refresh) templateId = nextId
        }) { m.getTemplate(it) }
    }

    /**
     * The library never sets TemplateWrapper.isRefresh and wraps every template with a new id, so
     * decide like Android Auto from the screen stack: same depth, same screens below the top
     * (class and id: their ids are stable) and the same template class on top. The list is top first.
     */
    private fun isRefresh(old: List<TemplateInfo>, new: List<TemplateInfo>): Boolean =
        new.isNotEmpty() && new.size == old.size && new.drop(1) == old.drop(1) &&
            new[0].templateClass == old[0].templateClass

    private fun installedVersion(): Long? = runCatching {
        val pi = if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageInfo(info.packageName, PackageManager.PackageInfoFlags.of(0))
            else @Suppress("DEPRECATION") context.packageManager.getPackageInfo(info.packageName, 0)
        PackageInfoCompat.getLongVersionCode(pi)
    }.getOrNull()

    private fun applyVisibility() {
        val app = carApp ?: return
        val show = visible
        val container = surface
        val cb = surfaceCallback
        val calls = visibilityCalls(show, started, container != null, cb != null, surfaceGoneSent, info.packageName in AppQuirks.SURFACE_GONE_WHEN_HIDDEN)
        if (calls.isEmpty()) return
        started = show
        for (step in calls) when (step) {
            VisibilityCall.START -> call("onAppStart") { app.onAppStart(it) }
            VisibilityCall.RESUME -> call("onAppResume") { app.onAppResume(it) }
            VisibilityCall.SEND_SURFACE -> sendSurface()
            // Apps that tear down their renderer on stop ignore the same surface offered again and
            // stay blank: tell them it's gone before they stop, so it comes back as a new
            // onSurfaceAvailable when they start again. (The rule only gives this step with a surface and a callback.)
            VisibilityCall.SURFACE_GONE -> if (container != null && cb != null) {
                surfaceGoneSent = true
                call("onSurfaceDestroyed") { cb.onSurfaceDestroyed(Bundleable.create(container), it) }
            }
            VisibilityCall.PAUSE -> call("onAppPause") { app.onAppPause(it) }
            VisibilityCall.STOP -> call("onAppStop") { app.onAppStop(it) }
        }
    }

    /** The car screen's whole content area, whatever part of it the app has. */
    private fun wholeRoom() = SlotRoom(env.screenWidthDp, env.screenHeightDp)

    private fun configuration(c: AppConfig): Configuration = Configuration(context.resources.configuration).apply {
        screenWidthDp = c.room.widthDp
        screenHeightDp = c.room.heightDp
        smallestScreenWidthDp = c.room.smallestDp
        densityDpi = c.dpi
        orientation = if (c.room.landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (c.night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
    }

    private fun onAppDied() {
        // FAILED: this death was handled already (the death recipient and the disconnect both report one crash).
        val diedIn = status
        if (deathIgnored(diedIn)) return
        Log.w(TAG, "${info.packageName} died or unbound")
        DiagLog.add("car apps: ${info.packageName} stopped (it died or was unbound)")
        // It won't send navigationEnded any more: don't leave its trip on the dashboard and cluster.
        if (navigating) { navigating = false; trip = null; env.navigationEnded(this) }
        cleanup()
        // Unbind the dead/failed binding before any reconnect: rebinding a live ServiceConnection
        // (onBindingDied especially) leaks bindings and keeps the service alive.
        unbind()
        status = Status.FAILED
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

    /** [message] is shown on the car screen; [reason] goes to the log, without the app's own text. */
    private fun fail(message: String, reason: String) {
        Log.w(TAG, "${info.packageName}: $message")
        DiagLog.add("car apps: ${info.packageName} didn't start: $reason")
        cleanup()
        unbind()
        status = Status.FAILED
        error = message
    }

    private fun cleanup() {
        // First: whatever answers from here on belongs to an ended session.
        replies.close()
        unlinkDeath()
        main.removeCallbacks(restartForSize)
        sessionSurfaceSize = null
        carApp = null
        appManager = null
        navManager = null
        surfaceCallback = null
        wantsSurface = false
        started = false
        navigating = false
        alert = null
        // The listener changes under the same lock as the subscriptions: a binder thread subscribing at the same
        // time can't add it back after this removal (CarData's add/remove don't lock, so no lock order issue).
        synchronized(hardwareSubscriptions) { cleanedUp = true; hardwareSubscriptions.clear(); CarData.removeListener(carDataListener) }
        mic?.stop()
    }

    private fun unbind() {
        if (!bound) return
        bound = false
        runCatching { context.unbindService(serviceConnection) }
    }

    // ------------------------------------------------------------------ calls into the app

    /**
     * Calls a oneway app method with a done-callback. Results are unwrapped from their Bundleable
     * and delivered on the main thread; failures are logged and, during the handshake, end the
     * connection with an explanation. An answer that comes after its session ended is dropped (a
     * failure is still logged): by then it would be taken for the next session's. [answered] counts down for it all the same.
     */
    private fun call(name: String, onSuccess: ((Any?) -> Unit)? = null, answered: java.util.concurrent.CountDownLatch? = null, block: (IOnDoneCallback) -> Unit) {
        val session = replies.current
        val cb = object : IOnDoneCallback.Stub() {
        override fun getInterfaceVersion(): Int = IOnDoneCallback.VERSION

            override fun onSuccess(response: Bundleable?) {
                answered?.countDown()
                val value = runCatching { response?.get() }.getOrElse { e -> main.post { onFailure(name, e.toString(), replies.isCurrent(session)) }; return }
                main.post {
                    if (!replies.isCurrent(session)) return@post
                    // The answer is the app's data: one with a required field missing throws when it's
                    // read. That is this app's failure, not a reason for AARE to go down with it.
                    try {
                        onSuccess?.invoke(value)
                    } catch (e: Exception) {
                        Log.w(TAG, "${info.packageName}.$name: unusable answer", e)
                        onFailure(name, e.toString())
                    }
                }
            }

            override fun onFailure(response: Bundleable) {
                answered?.countDown()
                val msg = runCatching { (response.get() as FailureResponse).stackTrace }.getOrDefault("unknown error")
                main.post { onFailure(name, msg, replies.isCurrent(session)) }
            }
        }
        try {
            block(cb)
        } catch (e: Exception) {
            answered?.countDown()
            onFailure(name, e.toString())
        }
    }

    /** [ofRunningSession] false: a late answer of an ended session, logged and nothing more. */
    private fun onFailure(call: String, message: String, ofRunningSession: Boolean = true) {
        Log.w(TAG, "${info.packageName}.$call failed: ${message.lineSequence().firstOrNull()}")
        if (!ofRunningSession) return
        if (status == Status.CONNECTING) {
            fail(
                if (refusesOtherHosts(message)) context.getString(R.string.carapp_error_google_only, info.label)
                else context.getString(R.string.carapp_error_cant_start, info.label, message.lineSequence().first().take(120)),
                startFailureReason(call, message),
            )
        }
    }

    // ------------------------------------------------------------------ host binders (app → us)

    private val carHost = object : ICarHost.Stub() {
        override fun getInterfaceVersion(): Int = ICarHost.VERSION

        override fun startCarApp(intent: Intent) {
            main.post { env.startCarApp(this@CarAppConnection, intent) }
        }

        override fun getHost(type: String): IBinder = when (type) {
            "app" -> appHost.asBinder()
            "navigation" -> navigationHost.asBinder()
            "constraints" -> constraintHost.asBinder()
            "hardware" -> hardwareHost.asBinder()
            else -> throw IllegalArgumentException("Unknown host type: $type")
        }

        override fun finish() {
            main.post { env.finish(this@CarAppConnection) }
        }
    }

    private val appHost = object : IAppHost.Stub() {
        override fun getInterfaceVersion(): Int = IAppHost.VERSION

        override fun invalidate() {
            main.post { fetchTemplate() }
        }

        override fun showToast(text: CharSequence, duration: Int) {
            main.post { env.toast(this@CarAppConnection, text, duration == 1) }
        }

        override fun setSurfaceCallback(callback: ISurfaceCallback?) {
            main.post {
                surfaceCallback = callback
                wantsSurface = callback != null
                if (callback != null) sendSurface()
            }
        }

        override fun sendLocation(location: Location) = Unit

        override fun showAlert(alertBundle: Bundleable) {
            val a = runCatching { alertBundle.get() as Alert }.getOrNull() ?: return
            main.post { alert = a }
        }

        override fun dismissAlert(alertId: Int) {
            main.post { if (alert?.id == alertId) alert = null }
        }

        override fun openMicrophone(request: Bundleable): Bundleable? = openMic(request)
    }

    private val navigationHost = object : INavigationHost.Stub() {
        override fun getInterfaceVersion(): Int = INavigationHost.VERSION

        override fun navigationStarted() {
            main.post { navigating = true; env.navigationStarted(this@CarAppConnection) }
        }

        override fun navigationEnded() {
            main.post { navigating = false; trip = null; env.navigationEnded(this@CarAppConnection) }
        }

        override fun updateTrip(tripBundle: Bundleable) {
            val t = runCatching { tripBundle.get() as Trip }.getOrNull() ?: return
            main.post { trip = t; env.tripUpdated(this@CarAppConnection, t) }
        }
    }

    private val constraintHost = object : IConstraintHost.Stub() {
        override fun getInterfaceVersion(): Int = IConstraintHost.VERSION

        override fun getContentLimit(contentType: Int): Int = env.contentLimit(contentType)
        override fun isAppDrivenRefreshEnabled(): Boolean = false
    }

    /**
     * Car hardware for apps: CarInfo (model, energy, speed, mileage, toll card) and CarSensors
     * (compass, GPS, accelerometer, gyroscope) from what the head unit reports (see
     * CarHardwareResults). CoMaps and Organic Maps subscribe to the compass and the car's GPS and
     * crash if there is no hardware host at all.
     */
    private val hardwareHost = object : ICarHardwareHost.Stub() {
        override fun getInterfaceVersion(): Int = ICarHardwareHost.VERSION

        override fun getCarHardwareResult(resultType: Int, params: Bundleable?, callback: ICarHardwareResult) {
            deliverHardware(resultType, callback)
        }

        override fun subscribeCarHardwareResult(resultType: Int, params: Bundleable?, callback: ICarHardwareResult) {
            // Refuse an unpermitted location subscription up front instead of failing on every GPS fix.
            if (resultType == CarHardwareResults.CAR_LOCATION && !hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
                deliverHardware(resultType, callback)
                return
            }
            // Binder thread: cleanup() may already have torn this connection down.
            synchronized(hardwareSubscriptions) {
                if (cleanedUp) return
                hardwareSubscriptions[resultType] = callback
                CarData.addListener(carDataListener)
            }
            // Outside the lock: a call back into the app.
            deliverHardware(resultType, callback)
        }

        override fun unsubscribeCarHardwareResult(resultType: Int, params: Bundleable?) {
            synchronized(hardwareSubscriptions) {
                hardwareSubscriptions.remove(resultType)
                if (hardwareSubscriptions.isEmpty()) CarData.removeListener(carDataListener)
            }
        }
    }

    /** Result types waiting to be pushed: bursts of sensor batches (accelerometer...) collapse into one push. */
    private val pendingHardware = HashSet<Int>()

    /**
     * New car data (reader thread). GPS and compass keep their own path ([carSensorsChanged], after
     * the runtime has stored them); everything else is pushed from here.
     */
    private val carDataListener = CarData.Listener { _, changed ->
        val types = CarHardwareResults.typesFor(changed) - CarHardwareResults.COMPASS - CarHardwareResults.CAR_LOCATION
        if (types.isEmpty()) return@Listener
        val wanted = synchronized(hardwareSubscriptions) { types.filter { it in hardwareSubscriptions } }
        if (wanted.isEmpty()) return@Listener
        val first = synchronized(pendingHardware) { pendingHardware.isEmpty().also { pendingHardware += wanted } }
        if (first) main.post {
            val due = synchronized(pendingHardware) { pendingHardware.toList().also { pendingHardware.clear() } }
            val subs = synchronized(hardwareSubscriptions) { hardwareSubscriptions.toMap() }
            for (type in due) subs[type]?.let { deliverHardware(type, it) }
        }
    }

    /**
     * Pushes fresh car GPS and/or compass values to subscribed apps (called by the runtime on
     * sensor updates). Only what changed: re-sending the last position on every compass update
     * makes apps that compare providers (CoMaps) count a stale fix again.
     */
    fun carSensorsChanged(location: Boolean, compass: Boolean) {
        val subs = synchronized(hardwareSubscriptions) { hardwareSubscriptions.toMap() }
        for ((type, cb) in subs) {
            if ((location && type == CarHardwareResults.CAR_LOCATION) || (compass && type == CarHardwareResults.COMPASS)) deliverHardware(type, cb)
        }
    }

    private fun deliverHardware(type: Int, cb: ICarHardwareResult) {
        // The car's position is location data: like Android Auto, only hand it to an app that holds the permission itself.
        val result = if (type == CarHardwareResults.CAR_LOCATION && !hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            log("car location refused: ACCESS_FINE_LOCATION not granted")
            null
        } else runCatching { CarHardwareResults.build(type, CarData.state.value, env.carLocation, env.carHeading, env.carLocationShared) }
            .onFailure { Log.w(TAG, "hardware result $type: $it") }.getOrNull()
        runCatching {
            if (result != null) cb.onCarHardwareResult(type, true, Bundleable.create(result), LoggingDone.asBinder())
            else cb.onCarHardwareResult(type, false, null, LoggingDone.asBinder())
        }.onFailure { Log.w(TAG, "hardware result $type to ${info.packageName} failed: $it") }
    }

    // ------------------------------------------------------------------ microphone

    /**
     * IAppHost.openMicrophone is synchronous: we return a pipe whose read end the app reads
     * 16 kHz mono PCM from, and keep the write end fed with the car's microphone.
     */
    private fun openMic(requestBundle: Bundleable): Bundleable? {
        // The car's microphone is the cabin audio: only an app that holds RECORD_AUDIO itself may open it (null = refused, as when no mic is available).
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            log("microphone refused: RECORD_AUDIO not granted")
            return null
        }
        val request = runCatching { requestBundle.get() as OpenMicrophoneRequest }.getOrNull()
        val pipe = ParcelFileDescriptor.createReliablePipe()
        val p = MicPipe(ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]))
        val tellApp = { runCatching { request?.carAudioCallbackDelegate?.onStopRecording() }; Unit }
        p.onHostStop = tellApp
        val handle = env.openMicrophone(this, sink = p::write, onStopped = {
            tellApp()
            p.stop()
        })
        if (handle == null) {
            runCatching { pipe[0].close() }; p.stop()
            return null
        }
        mic = p
        p.attach(handle)
        // cleanup() ran meanwhile (binder thread): it couldn't see this one.
        if (cleanedUp) p.stop()
        val response = OpenMicrophoneResponse.Builder(object : CarAudioCallback {
            override fun onStopRecording() { main.post { p.stop() } }
        }).setCarMicrophoneDescriptor(pipe[0]).build()
        return Bundleable.create(response)
    }

    /**
     * One opened microphone: the PCM goes through a bounded queue to a thread of its own that writes the app's
     * pipe. The sink runs on the AAP reader thread, which must never block, and a pipe the app stops reading
     * fills up in about 2 s: when the app falls that far behind, chunks are dropped (whole, so samples stay aligned).
     */
    private inner class MicPipe(private val out: OutputStream) {
        private val queue = ArrayBlockingQueue<ByteArray>(MIC_QUEUE_CHUNKS)
        private val stopped = AtomicBoolean()
        @Volatile private var handle: MicHandle? = null
        /** Tells the app that AARE, not the app, ended the recording (see [stopMicrophone]). */
        @Volatile var onHostStop: (() -> Unit)? = null
        private val writer = Thread({
            try {
                while (true) out.write(queue.take())
            } catch (_: InterruptedException) {
            } catch (_: IOException) {
                main.post { stop() } // the app closed its end
            }
        }, "aare-mic-pipe").apply { isDaemon = true; start() }

        /** Any thread, never blocks. The caller may reuse [data]: it is copied. */
        fun write(data: ByteArray, off: Int, len: Int) {
            if (!stopped.get()) queue.offer(data.copyOfRange(off, off + len))
        }

        fun attach(h: MicHandle) {
            handle = h
            if (stopped.get()) h.close() // stopped before the runtime answered
        }

        /** Idempotent, any thread: the app, the router (another listener took over) or [cleanup]. */
        fun stop() {
            if (!stopped.compareAndSet(false, true)) return
            if (mic === this) mic = null
            handle?.close()
            writer.interrupt()
            runCatching { out.close() }
        }
    }

    /** Ends the app's open microphone, if any, and tells the app so (the voice button pressed again). */
    fun stopMicrophone() {
        val p = mic ?: return
        p.onHostStop?.invoke()
        p.stop()
    }

    /** Whether the app has the car's microphone open right now. */
    val listening: Boolean get() = mic != null

    private fun hasPermission(permission: String): Boolean =
        context.packageManager.checkPermission(permission, info.packageName) == PackageManager.PERMISSION_GRANTED

    private fun log(msg: String, t: Throwable? = null) = Log.w(TAG, "${info.packageName}: $msg", t)

    private object LoggingDone : IOnDoneCallback.Stub() {
        override fun getInterfaceVersion(): Int = IOnDoneCallback.VERSION

        override fun onSuccess(response: Bundleable?) = Unit
        override fun onFailure(response: Bundleable) {
            Log.w(TAG, "callback failed: ${runCatching { (response.get() as FailureResponse).stackTrace.lineSequence().first() }.getOrNull()}")
        }
    }

    companion object {
        private const val TAG = "AareCarApp"
        /** How long an app may take from bind to its first answers before it counts as not starting. */
        private const val CONNECT_TIMEOUT_MS = 10_000L
        /** How long a map surface waits for its app to let go of it before it goes anyway. */
        private const val SURFACE_RELEASE_WAIT_MS = 500L
        /** How long a new map size has to hold before an app that sizes its map once is restarted. */
        private const val RESIZE_SETTLE_MS = 400L
        /** Microphone chunks queued for an app that reads slowly: about a second of 20 ms chunks. */
        private const val MIC_QUEUE_CHUNKS = 50

        /** The OnDoneCallback handed to template delegates: logs failures. */
        val templateDone = object : androidx.car.app.OnDoneCallback {
            override fun onSuccess(response: Bundleable?) = Unit
            override fun onFailure(response: Bundleable) {
                Log.w(TAG, "template callback failed: ${runCatching { (response.get() as FailureResponse).stackTrace.lineSequence().first() }.getOrNull()}")
            }
        }
    }
}

/**
 * Whether [new] keeps [old]'s header title, for an app whose MapTemplate header title tells its
 * screens apart ([TemplateQuirks.mapHeaderStartsScreen]). Any other pair of templates does.
 */
@Suppress("DEPRECATION") // MapTemplate: deprecated, still used
internal fun keepsMapHeader(old: Template?, new: Template?): Boolean =
    old !is MapTemplate || new !is MapTemplate || sameHeaderTitle(old.header, new.header)

/** Same title, or both without a header (a header and none differ, whatever its title). */
internal fun sameHeaderTitle(a: Header?, b: Header?): Boolean =
    if (a == null || b == null) a == null && b == null else a.title == b.title

/**
 * Whether a failed start says the app only accepts Google's host: its host validator refused ours.
 * [message] is what the app's failure carried (a stack trace or an exception's text).
 */
internal fun refusesOtherHosts(message: String): Boolean =
    "Unknown host" in message || "not allowed" in message || "SecurityException" in message

/**
 * A failed start's line for the log: the call that failed and the exception's class when the
 * failure names one. Never the exception's own text, which is the app's and may hold anything.
 */
internal fun startFailureReason(call: String, message: String): String {
    if (refusesOtherHosts(message)) return "$call refused, it only accepts Google's host"
    val exception = message.lineSequence().firstOrNull().orEmpty().substringBefore(':').trim()
    return if (EXCEPTION_CLASS.matches(exception)) "$call failed ($exception)" else "$call failed"
}

/** A qualified class name that ends like a throwable's: other dotted text (a host name, a person's) is the app's. */
private val EXCEPTION_CLASS = Regex("""[A-Za-z_][\w$]*(\.[A-Za-z_][\w$]*)*\.([A-Z][\w$]*)?(Exception|Error|Throwable)""")
