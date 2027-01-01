package net.prototux.aare.launch

import android.content.Context
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import java.security.MessageDigest
import net.prototux.aare.Settings
import net.prototux.aare.privileged.HelperBinding
import net.prototux.aare.privileged.HelperTransport
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.privileged.RootHelper
import net.prototux.aare.privileged.ShizukuHelper
import net.prototux.aare.root.RootHandover

/**
 * App-side connector to the privileged [LaunchHostService]: over Shizuku (a bound UserService) when
 * it's available, else root (the [LaunchMain] app_process helper, which hands its binder back by
 * a broadcast only this start's token opens, see [RootHandover]). One instance per launched app.
 *
 * Each launcher has a helper of its own. The [key] says whose: it names the helper's process, and
 * its calls wait for each other ([HelperQueues]). There is one per launched app ([appKey]) and per media
 * app's video ([videoKey]), as two of their screens are live at once when the car goes from one to
 * the other; [KEY_ASSISTANT] for the assistant bar, which can open over a launched app, and
 * [KEY_COMMAND] for the one-off fixed commands ([command]).
 *
 * [onDeath] is called (on a binder thread) when the helper dies while connected, not after
 * [release]: the display is gone and every call fails. [connect] again starts a new one.
 *
 * [connect] blocks and must run off the main thread. A launched app's screen reaches its launcher
 * through a [LaunchSession], which makes every call on a worker.
 */
internal class AppLauncher(
    private val context: Context,
    private val key: String,
    /** Hears of the text fields of the app on this one's display, which AARE's keyboard then types into. Null: none does. */
    private val field: AppField? = null,
    private val onDeath: () -> Unit = {},
) : LaunchHelper {
    private val lock = Any()
    /** The current binding; a new one for each connect after a release or a death. */
    @Volatile private var binding: HelperBinding<ILaunchHost>? = null
    /** [abandonConnect] was called: [connect] binds nothing more. Guarded by [lock]. */
    private var abandoned = false
    private val host: ILaunchHost? get() = binding?.current
    /** The app's display; -1 without one. */
    @Volatile private var displayId = -1
    /** Whether the app may be typed into from the car: parked, or in passenger mode. */
    @Volatile private var keyboardInCar = false
    /** AARE's keyboard was refused: not asked for again at every touch. */
    @Volatile private var noKeyboard = false

    /**
     * Connects via Shizuku if available, else root. Blocks up to a few seconds; false if neither
     * works. Already connected: true at once.
     */
    override fun connect(): Boolean {
        val b = synchronized(lock) {
            if (abandoned) return false
            binding?.takeIf { it.currentState.let { s -> s == HelperBinding.State.BINDING || s == HelperBinding.State.BOUND } }
                ?: run {
                    // Released, dead or never made: a new helper.
                    binding?.release()
                    newBinding().also { binding = it }
                }
        }
        val h = b.connect(8_000)
        b.bindError?.let { Log.w(TAG, "Shizuku bind failed", it) }
        return h != null
    }

    private fun newBinding(): HelperBinding<ILaunchHost> {
        val transport: HelperTransport<ILaunchHost> = if (Privileged.now(context).launcherShizuku) {
            ShizukuHelper(ShizukuHelper.args(context, LaunchHostService::class.java, helperName(key)), ILaunchHost.Stub::asInterface)
        } else {
            RootHelper(context, LaunchMain::class.java.name, LaunchMain.ACTION_HOST, listOf(context.packageName), ILaunchHost.Stub::asInterface)
        }
        return HelperBinding(transport) {
            Log.w(TAG, "the $key helper died")
            // Nobody is left to set the user's keyboard: AARE's gives way by itself, at the next field.
            notShown()
            onDeath()
        }
    }

    override val connected: Boolean get() = host != null

    /** An app's projection [service] as the helper may call it ([ILaunchHost.projection]); null if it can't. */
    internal fun projection(service: IBinder): IBinder? =
        runCatching { host?.projection(service) }.onFailure { Log.w(TAG, "projection", it) }.getOrNull()

    /** Turn the phone's location on or off through the helper; false if it can't. */
    fun setLocationEnabled(on: Boolean): Boolean =
        runCatching { host?.setLocationEnabled(on) ?: false }.onFailure { Log.w(TAG, "setLocationEnabled", it) }.getOrDefault(false)

    /** Switch the phone's 2G on or off for one SIM ([ILaunchHost.allow2g]): an [Allow2g] result, null when the helper is gone. */
    fun allow2g(sim: Int, allow: Boolean): Int? =
        runCatching { host?.allow2g(sim, allow) }.onFailure { Log.w(TAG, "allow2g", it) }.getOrNull()

    /** Start AARE's location bridge through the helper ([ILaunchHost.startLocationBridge]); false if it can't. */
    fun startLocationBridge(): Boolean =
        runCatching { host?.startLocationBridge() ?: false }.onFailure { Log.w(TAG, "startLocationBridge", it) }.getOrDefault(false)

    /** Open [pkg]'s voice session on the phone through the helper ([ILaunchHost.showVoiceSession]); false if it can't. */
    fun showVoiceSession(pkg: String): Boolean =
        runCatching { host?.showVoiceSession(pkg) ?: false }.onFailure { Log.w(TAG, "showVoiceSession", it) }.getOrDefault(false)

    /** Hide [pkg]'s voice session on the phone through the helper ([ILaunchHost.hideVoiceSession]); false if it can't. */
    fun hideVoiceSession(pkg: String): Boolean =
        runCatching { host?.hideVoiceSession(pkg) ?: false }.onFailure { Log.w(TAG, "hideVoiceSession", it) }.getOrDefault(false)

    /**
     * Create the display into [surface] and launch [pkg] on it. Returns the display id, or a
     * [LaunchCode]: no display too when the helper is gone or the call fails.
     */
    override fun start(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String, keepDisplayAwake: Boolean): Int =
        runCatching { host?.start(surface, width, height, dpi, pkg, keepDisplayAwake) ?: LaunchCode.NO_DISPLAY }
            .onFailure { Log.w(TAG, "start", it) }.getOrDefault(LaunchCode.NO_DISPLAY).also(::shown)

    /** Like [start], but opens [pkg]'s voice UI (see [ILaunchHost.startAssistant]). */
    override fun startAssistant(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String): Int =
        runCatching { host?.startAssistant(surface, width, height, dpi, pkg) ?: LaunchCode.NO_DISPLAY }
            .onFailure { Log.w(TAG, "startAssistant", it) }.getOrDefault(LaunchCode.NO_DISPLAY).also(::shown)

    /** The app's text fields are the car's from now on, on display [id]. */
    private fun shown(id: Int) {
        val last = notShown()
        if (field == null) return
        // A start that failed: the app has no display any more to type on.
        if (id < 0) { if (last) PhoneKeyboard.giveBack(context, setKeyboard); return }
        displayId = id
        CarInputMethod.apps[id] = field
    }

    /** False when another app is still on a display of the car's. */
    private fun notShown(): Boolean {
        CarInputMethod.apps.remove(displayId)
        displayId = -1
        return CarInputMethod.apps.isEmpty()
    }

    private val setKeyboard = { id: String, before: String? -> runCatching { host?.inputMethod(id, before) == true }.onFailure { Log.w(TAG, "inputMethod", it) }.getOrDefault(false) }

    /**
     * AARE's keyboard is the phone's while the app is used ([CarInputMethod]). At a touch, not from the app's start:
     * a map that only shows leaves the phone its own, and one that gave way to a field on the phone is back by this.
     */
    private fun takeKeyboard() {
        if (displayId < 0 || !keyboardInCar || noKeyboard || !Settings(context).carKeyboard) return
        noKeyboard = !PhoneKeyboard.take(context, setKeyboard)
    }

    /** Keyboard on the car screen (parked) or on the phone (driving): see [ILaunchHost.keyboardInCar]. */
    override fun keyboardInCar(inCar: Boolean) {
        keyboardInCar = inCar
        runCatching { host?.keyboardInCar(inCar) }
        if (!inCar) PhoneKeyboard.giveBack(context, setKeyboard)
    }

    override fun type(typing: Typing) { main.post { CarInputMethod.type(typing) } }

    /** Room the app leaves between its controls and the display's edges: see [ILaunchHost.edgeMargin]. */
    override fun edgeMargin(px: Int) { runCatching { host?.edgeMargin(px) }.onFailure { Log.w(TAG, "edgeMargin", it) } }

    /** Gives the display a new surface or size; whether the app had left it, see [ILaunchHost.resize]. */
    override fun resize(surface: Surface, width: Int, height: Int, dpi: Int): Boolean =
        runCatching { host?.resize(surface, width, height, dpi) == true }.onFailure { Log.w(TAG, "resize", it) }.getOrDefault(false)

    override fun touch(downTime: Long, eventTime: Long, action: Int, fingers: List<Finger>) {
        if (action == MotionEvent.ACTION_DOWN) takeKeyboard()
        val n = fingers.size
        runCatching { host?.touch(downTime, eventTime, action, IntArray(n) { fingers[it].id }, FloatArray(n) { fingers[it].x }, FloatArray(n) { fingers[it].y }) }
    }
    override fun key(eventTime: Long, action: Int, keyCode: Int) {
        if (action == KeyEvent.ACTION_DOWN) takeKeyboard()
        runCatching { host?.key(eventTime, action, keyCode) }
    }

    /** Open [uri] in [pkg] on the launched app's display (see [ILaunchHost.view]). False if it couldn't. */
    override fun view(uri: String, pkg: String): Boolean =
        runCatching { host?.view(uri, pkg) == true }.onFailure { Log.w(TAG, "view", it) }.getOrDefault(false)

    /**
     * Lets go of a helper that is not bound yet, so a [connect] waiting for it returns false now,
     * and those that follow at once. A bound helper is left for [stop] and [unbind]. Any thread.
     */
    override fun abandonConnect() {
        synchronized(lock) {
            abandoned = true
            binding?.takeIf { it.currentState != HelperBinding.State.BOUND }?.also { binding = null }
        }?.release()
    }

    /**
     * Stops the display and lets the helper go; a late answer is then ignored. Idempotent, any thread.
     *
     * For a caller that waits for it (the fixed commands, the location switch). It takes the
     * binding before it stops, so nothing else reaches the helper meanwhile; [stop] then [unbind]
     * are the same two calls for a [LaunchSession], which keeps the others away by its queue and
     * must still have the helper to give up on a stop that hangs.
     */
    fun release() {
        val b = synchronized(lock) { binding.also { binding = null } } ?: return
        b.current?.let { h -> runCatching { h.stop() } }
        b.release()
    }

    /** [release]'s first half alone, for a caller that bounds its wait ([LaunchSession]): a helper that hangs keeps this waiting. */
    override fun stop() {
        val last = field != null && notShown()
        // First, as who waits for this doesn't wait for ever: it gives the phone its focus back, and
        // nothing else does. The keyboard comes back by itself, at the next field on the phone.
        runCatching { host?.stop() }
        if (last) PhoneKeyboard.giveBack(context, setKeyboard)
    }

    /** [release]'s second half alone: lets the helper go, its display stopped or not. Idempotent, any thread. */
    override fun unbind() {
        synchronized(lock) { binding.also { binding = null } }?.release()
    }

    companion object {
        private const val TAG = "AareAppLauncher"
        private val main = Handler(Looper.getMainLooper())
        /** The assistant bar's: it opens over a launched app. */
        const val KEY_ASSISTANT = "assistant"
        /** The phone location switch's. */
        const val KEY_LOCATION = "location"
        /** The search for a better mobile network's (BackTo4g). */
        const val KEY_NETWORK = "network"
        /** The one-off fixed commands' ([command]). */
        const val KEY_COMMAND = "command"

        /** The key of the launched app [pkg]'s helper. */
        fun appKey(pkg: String) = "launch:$pkg"
        /** The key of the helper that shows the media app [pkg]'s video: not its launched screen's, which can be open beside it. */
        fun videoKey(pkg: String) = "video:$pkg"

        /** One fixed command at a time, in the order asked: each starts a process. */
        private val commandLock = Any()

        /**
         * Runs [call] on a helper of its own ([KEY_COMMAND]): binds, calls, releases. False if no
         * helper could be bound. Blocks up to the bind's wait plus the command's; off the main thread.
         */
        fun command(context: Context, call: (AppLauncher) -> Boolean): Boolean = synchronized(commandLock) {
            val launcher = AppLauncher(context, KEY_COMMAND)
            try {
                launcher.connect() && call(launcher)
            } finally {
                launcher.release()
            }
        }

        /** Starts the location bridge (LocationBridgeService) through [command]. */
        fun startLocationBridge(context: Context): Boolean = command(context) { it.startLocationBridge() }

        /** Opens [pkg]'s voice session on the phone through [command]: works with AARE in the background. */
        fun showVoiceSession(context: Context, pkg: String): Boolean = command(context) { it.showVoiceSession(pkg) }

        /** Hides [pkg]'s voice session (when it is the active voice service's) through [command]. */
        fun hideVoiceSession(context: Context, pkg: String): Boolean = command(context) { it.hideVoiceSession(pkg) }

        /** The longest part of a key kept readable in [helperName]; the hash tells longer ones apart. */
        internal const val NAME_LENGTH = 64
        /** The underscore and the hex digits [helperName] adds after a key that is not plain. */
        internal const val HASH_LENGTH = 9

        /**
         * The name of [key]'s helper, its process name's suffix: letters,
         * digits and underscores only. A key that is already one is its own name. Any other gets
         * a short hash of the whole key after it, as replacing alone would give a.b_c and a_b.c
         * one name. Distinct among the keys in use: the fixed plain ones and
         * those of [appKey] and [videoKey], not a plain key written to look like a hashed name.
         */
        internal fun helperName(key: String): String {
            require(key.isNotEmpty()) { "a helper needs a key" }
            val plain = key.map { if (it.isPlain()) it else '_' }.joinToString("")
            if (plain == key && key.length <= NAME_LENGTH) return key
            return plain.take(NAME_LENGTH) + "_" + shortHash(key)
        }

        // ASCII only: a process name takes no other letters.
        private fun Char.isPlain() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'

        /** The same at each run, so an app keeps its helper's name. */
        private fun shortHash(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).take(4).joinToString("") { "%02x".format(it) }
    }
}
