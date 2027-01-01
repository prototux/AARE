package net.prototux.aare.host.projected

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Rect
import android.net.Uri
import android.os.IBinder
import android.os.Parcel
import android.text.TextUtils
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.inputmethod.EditorInfo
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import net.prototux.aare.DiagLog
import net.prototux.aare.host.googleNavigationOf
import net.prototux.aare.host.projected.ProjectedProtocol.App
import net.prototux.aare.host.projected.ProjectedProtocol.Input
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.launch.FieldKeys
import net.prototux.aare.launch.Finger
import net.prototux.aare.launch.LaunchCode
import net.prototux.aare.launch.LaunchHelper
import net.prototux.aare.launch.Typing

/**
 * An app's own Android Auto screen, that of Google Maps, for the car's screen to show and touch as it does a
 * phone app's: the app draws into the surface itself, through a service of its own that AARE binds. No display
 * is made for it, and nothing is on the phone's screen. Maps takes that from a privileged caller only, so every call to it goes by way
 * of the [helper] ([ProjectionRelay]); what it asks back comes to AARE itself ([ProjectedCar]).
 *
 * Bound with AARE's own capabilities, as a car app is: the app gets the phone's location while it is locked.
 *
 * [onDeath]: the app, or the helper, died while connected. Calls come from one worker ([net.prototux.aare.launch.LaunchSession]).
 */
internal class ProjectedLauncher(
    private val context: Context,
    private val app: ProjectedApp,
    private val car: ProjectedCarInfo,
    /** On a thread of the app's. */
    private val onKeyboard: (FieldKeys?) -> Unit,
    /** The app wants something opened that isn't its own. On a thread of the app's. */
    private val onOpen: (Intent) -> Unit,
    key: String,
    private val onDeath: () -> Unit,
) : LaunchHelper {
    private val helper = AppLauncher(context, key, onDeath = { died("the helper") })
    @Volatile private var binding: Binding? = null
    /** The app's service by way of the helper. */
    @Volatile private var relay: IBinder? = null
    @Volatile private var screen = ProjectedScreen(0, 0, 160)
    @Volatile private var abandoned = false
    /** The app's side of the present start. */
    @Volatile private var session: ProjectedCar? = null
    private var surface: Surface? = null
    @Volatile private var field: Field? = null

    /** The text field a keyboard is for, and what its Enter does. */
    private class Field(val input: IBinder, val action: Int)

    private inner class Binding : ServiceConnection {
        private val answered = CountDownLatch(1)
        @Volatile var service: IBinder? = null
            private set

        fun await(): IBinder? { answered.await(BIND_MS, TimeUnit.MILLISECONDS); return service }
        fun giveUp() = answered.countDown()

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            // Android has started the app's service again after it died: that one was never set up.
            if (answered.count == 0L) return
            service = binder
            answered.countDown()
        }

        override fun onServiceDisconnected(name: ComponentName) { if (binding === this) died(app.label) }
        override fun onBindingDied(name: ComponentName) = onServiceDisconnected(name)
        override fun onNullBinding(name: ComponentName) = answered.countDown()
    }

    override val connected: Boolean get() = relay != null && helper.connected

    override fun connect(): Boolean {
        if (connected) return true
        if (!helper.connect()) return false
        return bind()
    }

    private fun bind(): Boolean {
        unbindApp()
        val b = Binding()
        binding = b
        if (abandoned) return false
        val asked = runCatching {
            context.bindService(Intent().setComponent(app.service), b, Context.BIND_AUTO_CREATE or Context.BIND_INCLUDE_CAPABILITIES or Context.BIND_IMPORTANT)
        }.onFailure { Log.w(TAG, "bind", it) }.getOrDefault(false)
        val service = if (asked) b.await() else null
        if (service == null) { if (!abandoned) note("doesn't answer"); return false }
        relay = helper.projection(service)
        if (relay == null) note("not reached through the helper")
        return relay != null
    }

    private fun died(who: String) {
        if (relay == null) return
        relay = null
        field = null
        note("$who died")
        onKeyboard(null)
        onDeath()
    }

    override fun start(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String, keepDisplayAwake: Boolean): Int {
        // One that was started before is not set up twice: its service is made anew.
        if (session != null) stop()
        if (relay == null && !bind()) return LaunchCode.NO_DISPLAY
        screen = screen.copy(width = width, height = height, dpi = dpi)
        this.surface = surface
        val fromApp = FromApp()
        val session = ProjectedCar(car, { screen }, fromApp)
        fromApp.session = session
        this.session = session
        val ok = call("setup", App.SETUP) { writeStrongBinder(session.callback); writeStrongBinder(session.car) } &&
            call("start", App.START) {
                // The display and its region.
                writeInt(0)
                writeInt(0)
                present { ProjectedProtocol.drawingSpec(this, screen, surface) }
                present { Intent().setComponent(app.service).writeToParcel(this, 0) }
                present { ProjectedProtocol.configuration(context.resources.configuration, screen).writeToParcel(this, 0) }
                writeInt(0)
            } && call("resume", App.RESUME) { writeInt(0) } && call("focus", App.FOCUS) { present { ProjectedProtocol.focus(this, true) } }
        if (ok && session.awaitStarted(START_MS)) {
            note("its Android Auto screen started, ${width}x$height at $dpi dpi")
            return STARTED
        }
        if (ok) note("not started after ${START_MS / 1000} s")
        stop()
        return LaunchCode.NOT_STARTED
    }

    private inner class FromApp : ProjectedCar.Listener {
        /** The start this belongs to: what one before it still says is not about the app any more. */
        @Volatile var session: ProjectedCar? = null
        private val current get() = session === this@ProjectedLauncher.session

        override fun keyboard(input: IBinder?, field: EditorInfo?) {
            if (!current) return
            this@ProjectedLauncher.field = input?.let { Field(it, (field?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION) }
            onKeyboard(if (input == null) null else FieldKeys.of(field?.inputType ?: 0, field?.imeOptions ?: 0))
        }
        override fun open(intent: Intent) = onOpen(intent)
        override fun ended() { if (current) died("its screen") }
    }

    /** It has no voice screen of its own to open. */
    override fun startAssistant(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String): Int = LaunchCode.NOT_STARTED

    /** Its keyboard is always AARE's own, in the car: the car's screen decides whether to show it. */
    override fun keyboardInCar(inCar: Boolean) = Unit

    /** An Android Auto screen has such margins itself. */
    override fun edgeMargin(px: Int) = Unit

    override fun resize(surface: Surface, width: Int, height: Int, dpi: Int): Boolean {
        val same = screen.width == width && screen.height == height && screen.dpi == dpi
        screen = screen.copy(width = width, height = height, dpi = dpi)
        this.surface = surface
        // Never the first for another size: Maps crashes.
        if (same) call("surface", App.SURFACE) { present { ProjectedProtocol.drawingSpec(this, screen, surface) } }
        else configure(ProjectedProtocol.SIZE_CHANGED)
        return false
    }

    override fun covered(right: Int, bottom: Int) {
        val covered = Rect(0, 0, right, bottom)
        if (covered == screen.covered) return
        screen = screen.copy(covered = covered)
        if (session != null) call("covered", App.COVERED) { present { covered.writeToParcel(this, 0) } }
    }

    override fun night(on: Boolean) {
        if (on == screen.night) return
        screen = screen.copy(night = on)
        if (session != null) configure(ProjectedProtocol.NIGHT_CHANGED)
    }

    private fun configure(changed: Int) {
        val surface = surface ?: return
        call("configuration", App.CONFIGURATION) {
            writeInt(0)
            writeInt(changed)
            present { ProjectedProtocol.drawingSpec(this, screen, surface) }
            present { ProjectedProtocol.configuration(context.resources.configuration, screen).writeToParcel(this, 0) }
        }
    }

    override fun touch(downTime: Long, eventTime: Long, action: Int, fingers: List<Finger>) {
        val props = Array(fingers.size) { i -> MotionEvent.PointerProperties().apply { id = fingers[i].id; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(fingers.size) { i -> MotionEvent.PointerCoords().apply { x = fingers[i].x; y = fingers[i].y; pressure = 1f; size = 1f } }
        val event = MotionEvent.obtain(downTime, eventTime, action, fingers.size, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        call("touch", App.TOUCH) { writeInt(0); present { event.writeToParcel(this, 0) } }
        event.recycle()
    }

    override fun key(eventTime: Long, action: Int, keyCode: Int) {
        call("key", App.KEY) { writeInt(0); present { KeyEvent(eventTime, eventTime, action, keyCode, 0).writeToParcel(this, 0) } }
    }

    override fun view(uri: String, pkg: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(googleNavigationOf(uri))).setPackage(app.packageName)
        return call("view", App.INTENT) { present { intent.writeToParcel(this, 0) } }
    }

    override fun type(typing: Typing) {
        val field = field ?: return
        when (typing) {
            is Typing.Text -> typeInto(field, Input.COMMIT_TEXT) { present { TextUtils.writeToParcel(typing.text, this, 0) }; writeInt(1) }
            Typing.Backspace -> typeInto(field, Input.DELETE_AROUND) { writeInt(1); writeInt(0) }
            Typing.Enter -> typeInto(field, Input.EDITOR_ACTION) { writeInt(field.action) }
            Typing.Stop -> { this.field = null; call("keyboard closed", App.INPUT_STOPPED) { } }
        }
    }

    private fun typeInto(field: Field, code: Int, write: Parcel.() -> Unit) { transact("typing", field.input, ProjectedProtocol.INPUT, code, write) }

    override fun abandonConnect() {
        abandoned = true
        helper.abandonConnect()
        binding?.giveUp()
    }

    override fun stop() {
        val session = session ?: return
        this.session = null
        surface = null
        field = null
        if (relay != null) {
            call("focus", App.FOCUS) { present { ProjectedProtocol.focus(this, false) } }
            call("pause", App.PAUSE) { writeInt(0) }
            call("stop", App.STOP) { writeInt(0) }
        }
        session.disconnect()
        onKeyboard(null)
        // A stopped one is never started again: the next start, also after one that failed, binds anew.
        unbindApp()
    }

    override fun unbind() {
        unbindApp()
        helper.unbind()
    }

    private fun unbindApp() {
        relay = null
        session = null
        val b = binding ?: return
        binding = null
        runCatching { context.unbindService(b) }
    }

    /** Calls the app; false when it is gone or refuses. */
    private fun call(what: String, code: Int, write: Parcel.() -> Unit): Boolean =
        transact(what, relay ?: return false, ProjectedProtocol.PROJECTION, code, write)

    private fun transact(what: String, to: IBinder, name: String, code: Int, write: Parcel.() -> Unit): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(name)
            data.write()
            val taken = to.transact(code, data, reply, 0)
            reply.readException()
            if (!taken) note("doesn't know \"$what\"")
            taken
        } catch (e: Exception) {
            Log.w(TAG, what, e)
            if (what != lastFailed) note("\"$what\" failed: ${e.javaClass.simpleName} ${e.message.orEmpty()}")
            lastFailed = what
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** What failed last: said once, not for every touch. */
    private var lastFailed: String? = null

    private fun note(text: String) {
        Log.i(TAG, "${app.packageName}: $text")
        DiagLog.add("projected app: ${app.packageName}: $text")
    }

    companion object {
        private const val TAG = "AareProjected"
        /** In place of a display's number, which it has none of. */
        private const val STARTED = 0
        private const val BIND_MS = 8_000L
        private const val START_MS = 10_000L

        private fun Parcel.present(write: Parcel.() -> Unit) { writeInt(1); write() }
    }
}
