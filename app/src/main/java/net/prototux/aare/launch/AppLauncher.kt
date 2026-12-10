package net.prototux.aare.launch

import android.content.Context
import android.util.Log
import android.view.Surface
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
 * One helper per [key]: Shizuku tells user services apart by their tag only, so two launchers with
 * the same key would share one helper, its display, and its end when one releases it. Hence
 * [KEY_ASSISTANT] for the assistant bar, which can open over a launched app, and [KEY_COMMAND] for
 * the one-off fixed commands ([command]).
 *
 * [onDeath] is called (on a binder thread) when the helper dies while connected, not after
 * [release]: the display is gone and every call fails. [connect] again starts a new one.
 *
 * [connect] blocks and must run off the main thread.
 */
class AppLauncher(private val context: Context, private val key: String = KEY_APP, private val onDeath: () -> Unit = {}) {
    private val lock = Any()
    /** The current binding; a new one for each connect after a release or a death. */
    @Volatile private var binding: HelperBinding<ILaunchHost>? = null
    private val host: ILaunchHost? get() = binding?.current

    /**
     * Connects via Shizuku if available, else root. Blocks up to a few seconds; false if neither
     * works. Already connected: true at once.
     */
    fun connect(): Boolean {
        val b = synchronized(lock) {
            binding?.takeIf { it.currentState.let { s -> s == HelperBinding.State.BINDING || s == HelperBinding.State.BOUND } }
                ?: run {
                    // Released, dead or never made: a new helper (the old one is let go first, as it shares the tag).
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
            ShizukuHelper(ShizukuHelper.args(context, LaunchHostService::class.java, helperName(key), tag = key), ILaunchHost.Stub::asInterface, remove = true)
        } else {
            RootHelper(context, LaunchMain::class.java.name, LaunchMain.ACTION_HOST, listOf(context.packageName), ILaunchHost.Stub::asInterface)
        }
        return HelperBinding(transport) {
            Log.w(TAG, "the $key helper died")
            onDeath()
        }
    }

    val connected: Boolean get() = host != null

    /** Turn the phone's location on or off through the helper; false if it can't. */
    fun setLocationEnabled(on: Boolean): Boolean =
        runCatching { host?.setLocationEnabled(on) ?: false }.onFailure { Log.w(TAG, "setLocationEnabled", it) }.getOrDefault(false)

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
    fun start(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String, keepDisplayAwake: Boolean): Int =
        runCatching { host?.start(surface, width, height, dpi, pkg, keepDisplayAwake) ?: LaunchCode.NO_DISPLAY }
            .onFailure { Log.w(TAG, "start", it) }.getOrDefault(LaunchCode.NO_DISPLAY)

    /** Like [start], but opens [pkg]'s voice UI (see [ILaunchHost.startAssistant]). */
    fun startAssistant(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String): Int =
        runCatching { host?.startAssistant(surface, width, height, dpi, pkg) ?: LaunchCode.NO_DISPLAY }
            .onFailure { Log.w(TAG, "startAssistant", it) }.getOrDefault(LaunchCode.NO_DISPLAY)

    /** Keyboard on the car screen (parked) or on the phone (driving): see [ILaunchHost.keyboardInCar]. */
    fun keyboardInCar(inCar: Boolean) { runCatching { host?.keyboardInCar(inCar) } }

    fun resize(surface: Surface, width: Int, height: Int, dpi: Int) { runCatching { host?.resize(surface, width, height, dpi) } }
    fun touch(downTime: Long, eventTime: Long, action: Int, x: Float, y: Float, pointerId: Int) {
        runCatching { host?.touch(downTime, eventTime, action, x, y, pointerId) }
    }
    fun key(eventTime: Long, action: Int, keyCode: Int) { runCatching { host?.key(eventTime, action, keyCode) } }

    /** Open [uri] in [pkg] on the launched app's display (see [ILaunchHost.view]). False if it couldn't. */
    fun view(uri: String, pkg: String): Boolean =
        runCatching { host?.view(uri, pkg) == true }.onFailure { Log.w(TAG, "view", it) }.getOrDefault(false)

    /** Stops the display and lets the helper go; a late answer is then ignored. Idempotent, any thread. */
    fun release() {
        val b = synchronized(lock) { binding.also { binding = null } } ?: return
        b.current?.let { h -> runCatching { h.stop() } }
        b.release()
    }

    companion object {
        private const val TAG = "AareAppLauncher"
        /** The launched apps' helper. */
        const val KEY_APP = "launch"
        /** The assistant bar's: it opens over a launched app, whose display a shared helper would close. */
        const val KEY_ASSISTANT = "assistant"
        /** The phone location switch's. */
        const val KEY_LOCATION = "location"
        /** The one-off fixed commands' ([command]): never a helper that hosts a display. */
        const val KEY_COMMAND = "command"

        /** One fixed command at a time: two would share the [KEY_COMMAND] helper, and the first release would end it. */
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
        /** A process name suffix for the helper of [key]: letters, digits and underscores only. */
        internal fun helperName(key: String) = key.map { if (it.isLetterOrDigit()) it else '_' }.joinToString("")
    }
}
