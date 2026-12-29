package net.prototux.aare.launch

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.PowerManager
import android.util.Log
import android.view.Display
import android.view.InputEvent
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import net.prototux.aare.host.projected.ProjectionRelay
import net.prototux.aare.privileged.HelperCaller
import net.prototux.aare.privileged.HelperInput
import net.prototux.aare.privileged.runFixed
import net.prototux.aare.privileged.PrivilegedCommand
import net.prototux.aare.privileged.HiddenApi
import net.prototux.aare.BuildConfig
import net.prototux.aare.video.CAR_FPS
import net.prototux.aare.video.PhoneBeats
import net.prototux.aare.video.createAppDisplay
import net.prototux.aare.audio.SHELL_PACKAGE
import net.prototux.aare.audio.ShellContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * Puts an ordinary phone app on the car screen, from a process with adb-level (Shizuku) or root
 * rights. It creates a virtual display that renders into the car screen's [Surface], launches the
 * chosen app there, and injects the car's touches and keys into that display.
 *
 * DEVICE-TESTED, NOT verified here: creating a display an arbitrary app can run on
 * (VIRTUAL_DISPLAY_FLAG_TRUSTED and friends) and injecting input into it use hidden framework APIs
 * whose exact shape and permission requirements vary by Android version and by whether this runs as
 * root (su) or shell (Shizuku). Everything is wrapped so a failure logs and degrades rather than
 * crashing, but the privileged path WILL need on-device iteration. This is the scrcpy approach,
 * adapted to feed AARE's car screen.
 */
class LaunchHostService : ILaunchHost.Stub {
    private val injectedContext: Context?
    /** The only uid served ([HelperCaller]). */
    private val appUid: Int
    @Volatile private var display: VirtualDisplay? = null
    @Volatile private var displayId: Int = -1
    /** The display's size, which touches are kept within. */
    @Volatile private var width = 0
    @Volatile private var height = 0
    private var dpi = 0
    /** Input with no display to take it was logged, once until the next display. */
    @Volatile private var droppedLogged = false
    @Volatile private var keyboardInCar = false
    @Volatile private var edgeMargin = 0
    /** Which [settleBeats] is the latest. */
    private val settling = AtomicInteger()
    private val margins = EdgeMargins()
    private val moves = TaskMoves(::taskMoved, ::sendToPhone)
    @Volatile private var displayWakeLock: PowerManager.WakeLock? = null
    /** The app [start] opened on the display. Null for an assistant, which closes when it is done. */
    @Volatile private var launched: String? = null
    private var screenOffReceiver: BroadcastReceiver? = null
    private var receiverContext: Context? = null

    constructor() : this(null)

    /** Shizuku passes a Context (made for AARE's package) when the service has this constructor. */
    constructor(context: Context?) : this(context, HelperCaller.ofShizuku(context))

    /** The su helper ([LaunchMain]) passes no context, and [appUid], which it looks up from AARE's package. */
    constructor(context: Context?, appUid: Int) {
        this.injectedContext = context
        this.appUid = appUid
        exemptHiddenApis()
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        HelperCaller.enforce(code, appUid, TAG)
        return super.onTransact(code, data, reply, flags)
    }

    override fun start(
        surface: Surface,
        width: Int,
        height: Int,
        dpi: Int,
        packageName: String,
        keepDisplayAwake: Boolean,
    ): Int {
        stop()
        val ctx = callerContext() ?: return LaunchCode.NO_DISPLAY
        if (!mayLaunch(ctx, packageName)) return LaunchCode.NO_DISPLAY
        val vd = createDisplay(ctx, surface, width, height, dpi, keepsLayout(ctx, packageName)) ?: return LaunchCode.NO_DISPLAY
        shown(vd, width, height, dpi)
        settleBeats(ctx, vd)
        keyboard(displayId, keyboardInCar)
        holdAwake(ctx, displayId)
        if (keepDisplayAwake) wakePhoneWithDisplay(ctx, displayId)
        if (!launch(ctx, packageName, displayId)) {
            // No empty display, which the car would show as a black screen: the caller says why instead.
            Log.w(TAG, "created display ${displayId} but could not launch $packageName on it")
            stop()
            return LaunchCode.NOT_STARTED
        }
        launched = packageName
        margins.apply(tasksOn(displayId), edgeMargin)
        moves.start()
        return displayId
    }

    override fun startAssistant(surface: Surface, width: Int, height: Int, dpi: Int, packageName: String): Int {
        stop()
        val ctx = callerContext() ?: return LaunchCode.NO_DISPLAY
        if (!mayLaunch(ctx, packageName)) return LaunchCode.NO_DISPLAY
        val vd = createDisplay(ctx, surface, width, height, dpi, keepsLayout(ctx, packageName)) ?: return LaunchCode.NO_DISPLAY
        shown(vd, width, height, dpi)
        settleBeats(ctx, vd)
        keyboard(displayId, keyboardInCar)
        holdAwake(ctx, displayId)
        if (!launchAssistant(ctx, packageName, displayId)) {
            // No empty display: the caller opens the assistant on the phone instead.
            Log.w(TAG, "created display $displayId but could not open $packageName's assistant on it")
            stop()
            return LaunchCode.NOT_STARTED
        }
        return displayId
    }

    override fun resize(surface: Surface, width: Int, height: Int, dpi: Int): Boolean {
        val vd = display ?: run { dropped("resize"); return false }
        // The driver looks at it: on, should it be off in spite of [holdAwake], or the app draws nothing.
        if (runCatching { vd.display.state }.getOrNull() == Display.STATE_OFF) Log.w(TAG, "display $displayId was off: turned on")
        callerContext()?.let { holdAwake(it, displayId) }
        // A display given a new surface but no new size gets no picture (seen on Android 17) until its
        // app draws one, which a map that stands still does not: the car's screen would stay black
        // until a touch. So it is another size for a moment, too little to see.
        val same = width == this.width && height == this.height && dpi == this.dpi
        runCatching { vd.resize(width, if (same) height - NUDGE_PX else height, dpi) }
        runCatching { vd.surface = surface }
        callerContext()?.let { settleBeats(it, vd) }
        this.width = width
        this.height = height
        this.dpi = dpi
        val reopened = relaunchIfGone()
        margins.apply(tasksOn(displayId), edgeMargin)
        if (same) {
            // Long enough for the window manager to take the first size in, rather than see no change at all.
            runCatching { Thread.sleep(NUDGE_MS) }
            runCatching { vd.resize(width, height, dpi) }
        }
        return reopened
    }

    /**
     * The app is no longer on its display (its own Back closed it, or it was opened on the phone,
     * which moves it there): a screen that shows the display again would stay black, so it is
     * opened again there. Whether it was gone.
     */
    private fun relaunchIfGone(): Boolean {
        val pkg = launched ?: return false
        val id = displayId.takeIf { it >= 0 } ?: return false
        if (tasksOn(id)?.isEmpty() != true) return false
        val ctx = callerContext() ?: return false
        Log.i(TAG, "$pkg had left display $id: opened again (${launch(ctx, pkg, id)})")
        return true
    }

    /**
     * Whether [pkg] keeps the layout it was started with when it comes to a display of another
     * density: it says it sees to that itself, so Android doesn't build its screen anew, and then it
     * doesn't all the way. YouTube and YouTube Music do, and were on the phone with the car's tiny
     * player and cut-off buttons after a drive. Such an app is closed with the car's display
     * ([createDisplay]), and opened anew when it goes to the phone earlier ([taskMoved]). Its
     * service, and so what it plays, goes on. The others (Waze) move to the phone as they are.
     */
    private fun keepsLayout(ctx: Context, pkg: String): Boolean = runCatching {
        val main = ctx.packageManager.getLaunchIntentForPackage(pkg)?.component ?: return false
        seesToDensity(ctx.packageManager.getActivityInfo(main, 0).configChanges)
    }.getOrDefault(false)

    /** Task [task] is on [display] now: the launched app's, opened on the phone during the drive, may need the phone's layout. */
    private fun taskMoved(task: Int, display: Int) {
        val pkg = launched ?: return
        if (display != Display.DEFAULT_DISPLAY || this.display == null) return
        runCatching {
            val info = rootTasks().firstOrNull { it.javaClass.getField("taskId").getInt(it) == task } ?: return
            if ((info.javaClass.getField("topActivity").get(info) as? ComponentName)?.packageName != pkg) return
            val ctx = callerContext() ?: return
            if (keepsLayout(ctx, pkg)) Log.i(TAG, "$pkg went to the phone: opened anew there, for the phone's layout (${launch(ctx, pkg, display)})")
        }.onFailure { Log.w(TAG, "task $task moved to the phone: ${(it.cause ?: it).message}") }
    }

    /**
     * A call's screen or an alarm that came up on the app's display goes to the phone's screen, where
     * it belongs. Android opens what opens by itself on the display touched last, which in a drive is
     * the car's: Waze lay under the phone's call screen. What the driver opened from the app itself
     * (a link, a number to call) stays with it.
     */
    private fun sendToPhone() {
        val pkg = launched ?: return
        val id = displayId.takeIf { display != null && it >= 0 } ?: return
        val ctx = callerContext() ?: return
        for (info in tasksOn(id).orEmpty()) runCatching {
            val top = info.javaClass.getField("topActivity").get(info) as? ComponentName ?: return@runCatching
            if (top.packageName == pkg || !opensByItself(ctx.packageManager.getActivityInfo(top, 0).flags)) return@runCatching
            val int = Int::class.javaPrimitiveType
            val atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
            atm.javaClass.getMethod("moveRootTaskToDisplay", int, int).invoke(atm, info.javaClass.getField("taskId").getInt(info), Display.DEFAULT_DISPLAY)
            Log.i(TAG, "${top.packageName} came up over $pkg: sent to the phone's screen")
        }.onFailure { Log.w(TAG, "a screen over $pkg not sent to the phone: ${(it.cause ?: it).message}") }
    }

    /** The root tasks with an app on display [id]; null when the system doesn't say. */
    private fun tasksOn(id: Int): List<Any>? = runCatching {
        rootTasks().filter { it.javaClass.getField("displayId").getInt(it) == id && it.javaClass.getField("topActivity").get(it) != null }
    }.onFailure { Log.w(TAG, "tasks on display $id: ${(it.cause ?: it).message}") }.getOrNull()

    /** Every root task, from top to bottom, across displays (ActivityTaskManager.RootTaskInfo). */
    private fun rootTasks(): List<Any> {
        val atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        return (atm.javaClass.getMethod("getAllRootTaskInfos").invoke(atm) as List<*>).filterNotNull()
    }

    override fun touch(downTime: Long, eventTime: Long, action: Int, ids: IntArray?, xs: FloatArray?, ys: FloatArray?) {
        // No display of ours: an event without one would reach the phone's own screen.
        val target = displayId.takeIf { display != null && it >= 0 } ?: return dropped("touch")
        if (ids == null || xs == null || ys == null || !HelperInput.touch(action, ids, xs, ys)) { Log.w(TAG, "refused touch $action of ${ids?.size} fingers"); return }
        // Fingers, as the phone's own screen reports them: Compose apps ignore a tap of unknown tool type.
        val props = Array(ids.size) { i -> MotionEvent.PointerProperties().apply { id = ids[i]; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(ids.size) { i ->
            MotionEvent.PointerCoords().apply { x = HelperInput.onDisplay(xs[i], width); y = HelperInput.onDisplay(ys[i], height); pressure = 1f; size = 1f }
        }
        val ev = MotionEvent.obtain(downTime, eventTime, action, ids.size, props, coords, 0, 0, 1f, 1f, 0, 0, SOURCE_TOUCHSCREEN, 0)
        if (setDisplayId(ev, target)) inject(ev) else dropped("touch, as it can't be sent to display $target")
        ev.recycle()
    }

    override fun key(eventTime: Long, action: Int, keyCode: Int) {
        val target = displayId.takeIf { display != null && it >= 0 } ?: return dropped("key")
        if (!HelperInput.key(action, keyCode, KeyEvent.getMaxKeyCode())) { Log.w(TAG, "refused key $keyCode ($action)"); return }
        val ev = KeyEvent(eventTime, eventTime, action, keyCode, 0, 0, -1, 0, 0, SOURCE_KEYBOARD)
        if (setDisplayId(ev, target)) inject(ev) else dropped("key, as it can't be sent to display $target")
    }

    /** Input that came with no display to take it: dropped, and logged once until the next display. */
    private fun dropped(what: String) {
        if (droppedLogged) return
        droppedLogged = true
        Log.w(TAG, "no display: $what dropped (and any more until the next display)")
    }

    /** [vd] now takes the app and its input, at [w] x [h]. */
    private fun shown(vd: VirtualDisplay, w: Int, h: Int, dpi: Int) {
        display = vd
        displayId = vd.display.displayId
        width = w
        height = h
        this.dpi = dpi
        droppedLogged = false
    }

    /** Whether [pkg] looks like a package name and is installed: what start and view may open. */
    private fun mayLaunch(ctx: Context, pkg: String): Boolean {
        val ok = HelperInput.packageName(pkg) && runCatching { ctx.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        if (!ok) Log.w(TAG, "refused to open package $pkg: not an installed package")
        return ok
    }

    override fun view(uri: String, packageName: String): Boolean {
        val id = displayId
        if (id < 0 || !launcherMayView(uri)) return false
        val ctx = callerContext() ?: return false
        if (!mayLaunch(ctx, packageName)) return false
        return runCatching {
            // No CLEAR_TASK, unlike launch(): the app keeps its task and gets the place as a new intent.
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startOn(ctx, intent, onDisplay(id))
        }.onFailure { Log.w(TAG, "view on display $id failed: ${it.message}") }.getOrDefault(false)
    }

    /**
     * Before display [id] goes, hands the phone's focus to the display next in line, as a touch
     * there would: another app hosted in the car, else the phone's own screen. A display removed
     * while focused leaves Android 17's launcher on it, and Recents does nothing until a reboot; in
     * the car no touch moves the focus first. Nothing happens when another display already leads.
     */
    private fun focusPhone(id: Int) = runCatching {
        val atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        val next = nextFocus(rootTasks().map { it.javaClass.getField("displayId").getInt(it) }, id)
        // The task manager's call where it has one, else the window manager's (gone in Android 17).
        runCatching { atm.javaClass.getMethod("focusTopTask", Int::class.javaPrimitiveType).invoke(atm, next) }.getOrElse { first ->
            Log.i(TAG, "focusTopTask: ${(first.cause ?: first).message}")
            val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "window") as IBinder
            val wm = Class.forName("android.view.IWindowManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            wm.javaClass.getMethod("moveDisplayToTopIfAllowed", Int::class.javaPrimitiveType).invoke(wm, next)
        }
        Log.i(TAG, "focus on display $next before display $id goes")
    }.onFailure { Log.w(TAG, "focus hand-back failed: ${(it.cause ?: it).message}") }

    override fun projection(service: IBinder?): IBinder? = service?.let { ProjectionRelay.of(it, appUid) }

    override fun keyboardInCar(inCar: Boolean) {
        keyboardInCar = inCar
        displayId.takeIf { display != null && it >= 0 }?.let { keyboard(it, inCar) }
    }

    override fun inputMethod(id: String?, before: String?): Boolean {
        if (!HelperInput.carInputMethod(id) || before != null && !HelperInput.component(before)) { Log.w(TAG, "refused the keyboard $id, $before"); return false }
        fun ime(vararg args: String) = runFixed(listOf("cmd", "input_method", "ime") + args, IME_TIMEOUT_MS).also { if (!it.ok) Log.w(TAG, "${args[0]} keyboard ${args[1]}: ${it.outcome} ${it.output}") }.ok
        if (before == null) return ime("enable", id!!) && ime("set", id)
        return ime("set", before).also { ime("disable", id!!) }
    }

    override fun edgeMargin(px: Int) {
        if (!HelperInput.edgeMargin(px)) { Log.w(TAG, "refused an edge margin of $px"); return }
        edgeMargin = px
        if (display != null) margins.apply(tasksOn(displayId), px)
    }

    override fun stop() {
        screenOffReceiver?.let { receiver ->
            receiverContext?.let { context -> runCatching { context.unregisterReceiver(receiver) } }
        }
        screenOffReceiver = null
        receiverContext = null
        moves.stop()
        margins.clear()
        display?.let { focusPhone(displayId); runCatching { it.release() } }
        // After the display: before it, one long untouched would go to sleep first, and its app with it.
        displayWakeLock?.let { lock -> runCatching { if (lock.isHeld) lock.release() } }
        displayWakeLock = null
        display = null
        displayId = -1
        launched = null
    }

    override fun destroy() {
        stop()
        exitProcess(0)
    }

    // ---------------------------------------------------------------- privileged plumbing (reflection)

    /**
     * Keeps display [id] on for as long as it is there. It is a screen of its own to Android, which
     * turns it off after the phone's screen timeout without a touch. An app that asks for a screen that
     * stays on (Waze) prevents that only while it is in front: a call's screen came up over it in a
     * drive, the display went off ten seconds later, and nothing in the car turned it on again: black
     * for the rest of the drive, whatever was opened. The phone's own screen is let be.
     *
     * Once more for the same display turns it on, if it is off.
     */
    // BlockedPrivateApi: this runs in the privileged helper, which exempts PowerManager from the
    // hidden API checks when it starts (exemptHiddenApis); lint only sees the app's target SDK.
    @SuppressLint("BlockedPrivateApi")
    @Suppress("DEPRECATION")
    private fun holdAwake(ctx: Context, id: Int) {
        displayWakeLock?.let { lock ->
            runCatching { lock.acquire() }.onFailure { Log.w(TAG, "display $id not woken: ${it.message}") }
            return
        }
        runCatching {
            val pm = ctx.getSystemService(PowerManager::class.java)
            val method = PowerManager::class.java.getDeclaredMethod(
                "newWakeLock",
                Int::class.javaPrimitiveType,
                String::class.java,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            val lock = method.invoke(pm, PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "aare:launched-app", id)
                as PowerManager.WakeLock
            lock.setReferenceCounted(false)
            lock.acquire()
            displayWakeLock = lock
            Log.i(TAG, "holding display wake lock for display $id")
        }.onFailure { Log.w(TAG, "display wake lock failed for display $id", it) }
    }

    /**
     * Some Android 17 devices still suspend display [id] with the phone's own, so wake the phone
     * after a power-off event, or when starting while it is already off.
     */
    private fun wakePhoneWithDisplay(ctx: Context, id: Int) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_OFF) wakePhysicalDisplay(id)
            }
        }
        runCatching {
            val filter = IntentFilter(Intent.ACTION_SCREEN_OFF)
            if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            else @Suppress("UnspecifiedRegisterReceiverFlag") ctx.registerReceiver(receiver, filter)
            screenOffReceiver = receiver
            receiverContext = ctx
        }.onFailure { Log.w(TAG, "could not watch physical screen state", it) }

        val phoneIsAwake = runCatching {
            ctx.getSystemService(PowerManager::class.java).isInteractive
        }.getOrDefault(true)
        if (!phoneIsAwake) wakePhysicalDisplay(id)
    }

    private fun wakePhysicalDisplay(virtualDisplayId: Int) {
        Thread {
            runCatching {
                Thread.sleep(500)
                val r = PrivilegedCommand.Wakeup.run()
                if (PrivilegedCommand.Wakeup.succeeded(r)) Log.i(TAG, "woke phone to keep display $virtualDisplayId active")
                else Log.w(TAG, "phone wake failed for display $virtualDisplayId (${r.outcome}): ${r.output}")
            }.onFailure { Log.w(TAG, "phone wake failed for display $virtualDisplayId", it) }
        }.apply { name = "AARE-display-wakeup"; isDaemon = true }.start()
    }

    /**
     * Build the virtual display. Trusted + its own display group lets an arbitrary app run and focus on it.
     * With [closeApps], the apps on it are closed when it goes; else they go to the phone's screen, behind what is there.
     */
    private fun createDisplay(ctx: Context, surface: Surface, w: Int, h: Int, dpi: Int, closeApps: Boolean): VirtualDisplay? {
        val dm = displayManager(ctx) ?: return null
        val fps = appFps(dm)
        // Preferred flags for hosting a foreign app interactively; fall back to the plain public ones
        // if the framework rejects the hidden bits for this uid/version.
        for (flags in intArrayOf(FULL_FLAGS, FLAG_PUBLIC or FLAG_PRESENTATION or FLAG_OWN_CONTENT_ONLY)) {
            val all = if (closeApps) flags or FLAG_DESTROY_CONTENT_ON_REMOVAL else flags
            val vd = runCatching { dm.createAppDisplay("AARE app", w, h, dpi.coerceAtLeast(120), surface, all, fps) }
                .onFailure { Log.w(TAG, "createVirtualDisplay(flags=$flags) failed: ${it.message}") }
                .getOrNull()
            if (vd != null) return vd
        }
        return null
    }

    /**
     * The rate of an app's display: the car's. For a phone that can't put its beats right ([PhoneBeats], before Android 16)
     * its fastest: then Android holds back no app that asks for its display's rate.
     */
    private fun appFps(dm: DisplayManager): Float =
        if (displayPower != null) CAR_FPS.toFloat()
        else dm.getDisplay(Display.DEFAULT_DISPLAY)?.supportedModes?.maxOf { it.refreshRate } ?: CAR_FPS.toFloat()

    /** Has the phone use real beats for the app on [vd], which is new or has a new surface ([PhoneBeats]). */
    private fun settleBeats(ctx: Context, vd: VirtualDisplay) {
        val phone = displayManager(ctx)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        val request = displayPower ?: return
        val number = settling.incrementAndGet()
        thread(name = "AARE-beats", isDaemon = true) {
            runCatching {
                val id = vd.display.displayId
                PhoneBeats({ phone.state }, { PrivilegedCommand.DrawSignals.run().takeIf(PrivilegedCommand.DrawSignals::succeeded)?.output }, { request(id, it) })
                    .settle { settling.get() == number && display === vd }
            }.onSuccess { if (it != PhoneBeats.Beats.REAL) Log.i(TAG, "the phone's screen is off, and its beats were made up: $it") }
                .onFailure { Log.w(TAG, "could not see to the phone's beats", it) }
        }
    }

    /** Gives a display a state, or with [Display.STATE_UNKNOWN] the one it should have (`cmd display power-reset`). Null before Android 16. */
    @get:SuppressLint("PrivateApi")
    private val displayPower: ((id: Int, state: Int) -> Boolean)? by lazy {
        runCatching {
            val global = Class.forName("android.hardware.display.DisplayManagerGlobal")
            val int = Int::class.javaPrimitiveType
            val method = global.getMethod("requestDisplayPower", int, int)
            val instance = global.getMethod("getInstance").invoke(null)
            return@runCatching { id: Int, state: Int -> method.invoke(instance, id, state) == true }
        }.onFailure { Log.i(TAG, "displays can't be told to doze here: ${it.message}") }.getOrNull()
    }

    override fun setLocationEnabled(on: Boolean): Boolean {
        // Bounded: a hanging command would hold every later switch, which wait on one thread.
        val command = PrivilegedCommand.LocationEnabled(on)
        val r = command.run()
        val ok = command.succeeded(r)
        if (!ok) Log.w(TAG, "location not switched (${r.outcome}): ${r.output}")
        return ok
    }

    override fun allow2g(sim: Int, allow: Boolean): Int {
        val ctx = callerContext()
        if (ctx == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return Allow2g.FAILED
        return runCatching { Allow2g.set(ctx, sim, allow) }
            .onSuccess { Log.i(TAG, "2G ${if (allow) "allowed" else "off"}: $it") }
            .onFailure { Log.w(TAG, "2G not switched", it) }.getOrDefault(Allow2g.FAILED)
    }

    override fun startLocationBridge(): Boolean {
        // AARE's own service only: the package is the one this helper was built with, never the caller's word.
        val command = PrivilegedCommand.StartLocationBridge(BuildConfig.APPLICATION_ID)
        val r = command.run()
        val ok = command.succeeded(r)
        if (ok) Log.i(TAG, "location bridge started") else Log.w(TAG, "location bridge not started (${r.outcome}): ${r.output}")
        return ok
    }

    override fun showVoiceSession(packageName: String): Boolean {
        val ctx = callerContext() ?: return false
        if (!mayLaunch(ctx, packageName)) return false
        // Many assistants (ChatGPT) answer the assist intent only.
        val assist = !handles(ctx, packageName, Intent.ACTION_VOICE_COMMAND)
        if (assist && !handles(ctx, packageName, Intent.ACTION_ASSIST)) {
            Log.w(TAG, "refused the voice session of $packageName: it has no voice command or assist activity")
            return false
        }
        // The active voice interaction service's own session, as its assistant gesture shows it; its
        // voice command (or assist) activity when it isn't the active one, or the session didn't show.
        val active = PrivilegedCommand.ActiveVoiceService.run()
        if (active.ok && PrivilegedCommand.voicePackage(active.output) == packageName) {
            val r = PrivilegedCommand.ShowVoiceSession.run()
            if (PrivilegedCommand.ShowVoiceSession.succeeded(r)) return true
            Log.w(TAG, "voice session of $packageName not shown (${r.outcome}): ${r.output}")
        }
        val command = PrivilegedCommand.VoiceCommand(packageName, assist)
        val r = command.run()
        val ok = command.succeeded(r)
        if (!ok) Log.w(TAG, "voice command of $packageName not opened (${r.outcome}): ${r.output}")
        return ok
    }

    override fun hideVoiceSession(packageName: String): Boolean {
        val ctx = callerContext() ?: return false
        if (!mayLaunch(ctx, packageName)) return false
        // Only the session of the assistant AARE opened: hide acts on the active service, whoever it is.
        val active = PrivilegedCommand.ActiveVoiceService.run()
        if (!active.ok || PrivilegedCommand.voicePackage(active.output) != packageName) return false
        val r = PrivilegedCommand.HideVoiceSession.run()
        val ok = PrivilegedCommand.HideVoiceSession.succeeded(r)
        if (!ok) Log.w(TAG, "voice session of $packageName not hidden (${r.outcome}): ${r.output}")
        return ok
    }

    /** Whether [pkg] has an activity for [action]: what showVoiceSession may open. */
    @SuppressLint("QueryPermissionsNeeded")
    private fun handles(ctx: Context, pkg: String, action: String): Boolean = runCatching {
        ctx.packageManager.resolveActivity(Intent(action).setPackage(pkg), 0) != null
    }.getOrDefault(false)

    @SuppressLint("NewApi") // Android 8; this helper only runs from Android 12 on (PrivilegedState).
    private fun onDisplay(id: Int): Bundle = ActivityOptions.makeBasic().setLaunchDisplayId(id).toBundle()

    /** Launch [pkg]'s main activity onto [onDisplay]. */
    @SuppressLint("QueryPermissionsNeeded")
    private fun launch(ctx: Context, pkg: String, onDisplay: Int): Boolean = runCatching {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) ?: return false
        startOn(ctx, intent, onDisplay(onDisplay))
    }.onFailure { Log.w(TAG, "startActivity($pkg) failed: ${it.message}") }.getOrDefault(false)

    /**
     * Open [pkg]'s voice UI onto [onDisplay] (what the voice button asks of an assistant, as
     * Assistants.startOnPhone does on the phone), or its main activity if it has none.
     */
    @SuppressLint("QueryPermissionsNeeded")
    private fun launchAssistant(ctx: Context, pkg: String, onDisplay: Int): Boolean {
        val opts = onDisplay(onDisplay)
        for (action in listOf(Intent.ACTION_VOICE_COMMAND, Intent.ACTION_ASSIST)) {
            val intent = Intent(action).setPackage(pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            if (ctx.packageManager.resolveActivity(intent, 0) == null) continue
            val opened = runCatching { startOn(ctx, intent, opts) }
                .onFailure { Log.w(TAG, "startActivity($action, $pkg) failed: ${it.message}") }.getOrDefault(false)
            if (opened) return true
        }
        return launch(ctx, pkg, onDisplay)
    }

    /**
     * Starts [intent] with [opts]; false if Android refuses. Straight at the activity manager with
     * [ctx]'s package as the caller: Context.startActivity sends AARE's package, which the shell uid
     * doesn't own, and is refused. Like scrcpy. The plain call where the hidden one is gone or changed.
     */
    private fun startOn(ctx: Context, intent: Intent, opts: Bundle): Boolean {
        val am = runCatching { Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null) }.getOrNull()
        val int = Int::class.javaPrimitiveType
        val thread = runCatching { Class.forName("android.app.IApplicationThread") }.getOrNull()
        val profiler = runCatching { Class.forName("android.app.ProfilerInfo") }.getOrNull()
        // Android 11 and later: startActivityAsUserWithFeature (a feature id after the package);
        // before, and where a vendor kept only the older one, startActivityAsUser.
        val result = runCatching {
            am!!.javaClass.getMethod(
                "startActivityAsUserWithFeature", thread, String::class.java, String::class.java, Intent::class.java,
                String::class.java, IBinder::class.java, String::class.java, int, int, profiler, Bundle::class.java, int,
            ).invoke(am, null, ctx.packageName, null, intent, null, null, null, 0, 0, null, opts, USER_CURRENT) as Int
        }.recoverCatching {
            am!!.javaClass.getMethod(
                "startActivityAsUser", thread, String::class.java, Intent::class.java,
                String::class.java, IBinder::class.java, String::class.java, int, int, profiler, Bundle::class.java, int,
            ).invoke(am, null, ctx.packageName, intent, null, null, null, 0, 0, null, opts, USER_CURRENT) as Int
        }.onFailure { Log.w(TAG, "startActivityAsUser unavailable: ${(it.cause ?: it).message}") }.getOrNull()
        if (result == null) ctx.startActivity(intent, opts)
        else if (result < 0) Log.w(TAG, "start of ${intent.`package` ?: intent.component} refused: $result")
        return result == null || result >= 0
    }

    /**
     * The keyboard of an app on display [id] shows there, in the car ([inCar]), or on the phone's
     * screen, where Android keeps it for a display of this kind. Like scrcpy's --display-ime-policy=local.
     */
    private fun keyboard(id: Int, inCar: Boolean) = runCatching {
        // Straight from the service manager: WindowManagerGlobal fails in this process on Android 17,
        // as no app was ever set up in it.
        val binder = Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, "window")
        val wm = Class.forName("android.view.IWindowManager\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            wm.javaClass.getMethod("setDisplayImePolicy", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).invoke(wm, id,
                if (inCar) DISPLAY_IME_POLICY_LOCAL else DISPLAY_IME_POLICY_FALLBACK_DISPLAY)
        } else {
            wm.javaClass.getMethod("setShouldShowIme", Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).invoke(wm, id, inCar)
        }
    }.onFailure { Log.w(TAG, "keyboard on display $id: ${(it.cause ?: it).message}") }

    /** Inject one event into the launched app's display via InputManager's hidden injectInputEvent. */
    private fun inject(event: InputEvent) {
        runCatching {
            val im = inputManager ?: return
            val method = im.javaClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            method.invoke(im, event, INJECT_INPUT_EVENT_MODE_ASYNC)
        }.onFailure { Log.w(TAG, "injectInputEvent failed: ${it.message}") }
    }

    /**
     * The hidden handle that exposes injectInputEvent: InputManagerGlobal from Android 14 (Android 17
     * dropped InputManager.getInstance()), InputManager before.
     */
    private val inputManager: Any? by lazy {
        listOf("android.hardware.input.InputManagerGlobal", "android.hardware.input.InputManager").firstNotNullOfOrNull { name ->
            runCatching { Class.forName(name).getMethod("getInstance").invoke(null) }
                .onFailure { Log.w(TAG, "$name.getInstance failed: ${it.message}") }.getOrNull()
        }
    }

    /** Sends [event] to display [id]; false if it can't (it would then go to the phone's own screen). */
    private fun setDisplayId(event: InputEvent, id: Int): Boolean {
        if (id < 0) return false
        return runCatching { event.javaClass.getMethod("setDisplayId", Int::class.javaPrimitiveType).invoke(event, id) }.isSuccess
    }

    /** Whom this process acts as: the shell's own package through Shizuku, as its uid doesn't own AARE's. */
    private fun callerContext(): Context? {
        val ctx = injectedContext ?: systemContext() ?: return null
        val identity = callerIdentity(android.os.Process.myUid(), Build.VERSION.SDK_INT)
        if (identity == CallerIdentity.OWN) return ctx
        return runCatching {
            val shell = ctx.createPackageContext(SHELL_PACKAGE, 0)
            // A package context keeps the op package and attribution of the context it was made from
            // (AARE's, as Shizuku injects it); from Android 17 the display service refuses those for
            // the shell uid, so every name it checks must say the shell.
            if (identity == CallerIdentity.SHELL_EVERYWHERE) ShellContext(shell) else shell
        }.onFailure { Log.w(TAG, "no shell context: ${it.message}") }.getOrDefault(ctx)
    }

    /**
     * The display service for [ctx]. getSystemService on a [ShellContext] answers with its base's
     * manager, which sends the base's op package ("packageName must match the owner uid" from Android
     * 17), so that one gets a manager of its own. Every other context keeps getSystemService.
     */
    private fun displayManager(ctx: Context): DisplayManager? {
        if (ctx is ShellContext) {
            runCatching { DisplayManager::class.java.getDeclaredConstructor(Context::class.java).newInstance(ctx) }
                .onFailure { Log.w(TAG, "DisplayManager(context) unavailable: ${(it.cause ?: it).message}") }
                .getOrNull()?.let { return it }
        }
        return ctx.getSystemService(DisplayManager::class.java)
    }

    /** The system context of this (app_process) process, when Shizuku did not inject one. */
    @SuppressLint("PrivateApi")
    private fun systemContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getMethod("currentActivityThread").invoke(null) ?: at.getMethod("systemMain").invoke(null)
        at.getMethod("getSystemContext").invoke(thread) as Context
    }.onFailure { Log.w(TAG, "no system context: ${it.message}") }.getOrNull()

    private fun exemptHiddenApis() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        runCatching {
            HiddenApi.exempt(
                "Landroid/app/ActivityThread;", "Landroid/app/ActivityManager;", "Landroid/app/IActivityManager", "Landroid/app/IApplicationThread;",
                "Landroid/app/ProfilerInfo;", "Landroid/hardware/input/InputManager;", "Landroid/hardware/input/InputManagerGlobal;",
                "Landroid/hardware/display/DisplayManager;", "Landroid/hardware/display/DisplayManagerGlobal;", "Landroid/os/PowerManager;",
                "Landroid/view/MotionEvent;", "Landroid/view/KeyEvent;",
                "Landroid/os/ServiceManager;", "Landroid/view/IWindowManager", "Landroid/app/ActivityTaskManager", "Landroid/app/IActivityTaskManager", "Landroid/app/TaskInfo;", "Landroid/app/ITaskStackListener",
            )
        }
    }

    private companion object {
        const val TAG = "AareLaunchHost"
        /** How much shorter the display is for [NUDGE_MS], to have a picture drawn into a new surface of the same size. */
        const val NUDGE_PX = 2
        const val NUDGE_MS = 100L
        const val SOURCE_TOUCHSCREEN = 0x00001002 // InputDevice.SOURCE_TOUCHSCREEN
        const val IME_TIMEOUT_MS = 3_000L
        const val SOURCE_KEYBOARD = 0x00000101 // InputDevice.SOURCE_KEYBOARD
        const val INJECT_INPUT_EVENT_MODE_ASYNC = 0
        const val DISPLAY_IME_POLICY_LOCAL = 0 // WindowManager.DISPLAY_IME_POLICY_LOCAL, hidden
        const val DISPLAY_IME_POLICY_FALLBACK_DISPLAY = 1 // WindowManager.DISPLAY_IME_POLICY_FALLBACK_DISPLAY, hidden
        const val USER_CURRENT = -2

        // VirtualDisplay flags (public + hidden bits). Hidden ones let a foreign app run and take focus.
        const val FLAG_PUBLIC = 1 shl 0
        const val FLAG_PRESENTATION = 1 shl 1
        const val FLAG_OWN_CONTENT_ONLY = 1 shl 3 // without it an empty public display mirrors the phone's screen
        const val FLAG_DESTROY_CONTENT_ON_REMOVAL = 1 shl 8 // hidden, API 28+
        const val FLAG_TRUSTED = 1 shl 10 // hidden, API 29+
        const val FLAG_OWN_DISPLAY_GROUP = 1 shl 11 // hidden, API 31+
        const val FLAG_ALWAYS_UNLOCKED = 1 shl 12 // hidden, API 30+
        const val FULL_FLAGS = FLAG_PUBLIC or FLAG_PRESENTATION or FLAG_OWN_CONTENT_ONLY or FLAG_TRUSTED or FLAG_OWN_DISPLAY_GROUP or FLAG_ALWAYS_UNLOCKED
    }
}

/** Whether an activity that handles [configChanges] itself is not built anew by Android on a display of another density. */
internal fun seesToDensity(configChanges: Int): Boolean = configChanges and ActivityInfo.CONFIG_DENSITY != 0

/**
 * Whether an activity with these [flags] (ActivityInfo) is made to come up by itself: it shows over
 * the lock screen or turns the screen on, as a call's screen and an alarm do.
 */
internal fun opensByItself(flags: Int): Boolean = flags and (FLAG_SHOW_WHEN_LOCKED or FLAG_TURN_SCREEN_ON) != 0

private const val FLAG_SHOW_WHEN_LOCKED = 0x800000 // ActivityInfo.FLAG_SHOW_WHEN_LOCKED, hidden
private const val FLAG_TURN_SCREEN_ON = 0x1000000 // ActivityInfo.FLAG_TURN_SCREEN_ON, hidden

/** How the launch helper names itself to system services. */
internal enum class CallerIdentity {
    /** Root, or anything not the shell: the context as it came. */
    OWN,
    /** The shell before Android 17: the shell's package context, as it has always been. */
    SHELL,
    /** The shell from Android 17: package, op package and attribution all say the shell. */
    SHELL_EVERYWHERE,
}

/** Which [CallerIdentity] a helper running as [uid] on SDK level [sdk] uses; 37 is Android 17. */
internal fun callerIdentity(uid: Int, sdk: Int): CallerIdentity = when {
    uid != android.os.Process.SHELL_UID -> CallerIdentity.OWN
    sdk >= 37 -> CallerIdentity.SHELL_EVERYWHERE
    else -> CallerIdentity.SHELL
}

/** The display to focus before display [gone] goes: the top one of [displays] (top to bottom, repeats allowed) other than it, else the phone's. */
internal fun nextFocus(displays: List<Int>, gone: Int): Int = displays.firstOrNull { it != gone } ?: android.view.Display.DEFAULT_DISPLAY
