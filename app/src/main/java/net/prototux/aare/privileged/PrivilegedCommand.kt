package net.prototux.aare.privileged

/**
 * The commands a privileged helper runs, each a fixed argv: no shell, nothing expanded, and the
 * only input a package name that [HelperInput] already accepted. Pure, so each argv is tested on
 * the JVM; the helper runs them with [run] ([runFixed]) and judges the result with [succeeded].
 */
sealed class PrivilegedCommand(
    /** The program and its arguments, one element each. */
    val argv: List<String>,
    /** How long it may take before it is killed. */
    val timeoutMs: Long,
) {
    /** Runs it (blocks up to [timeoutMs], not on the main thread). */
    fun run(): FixedRun = runFixed(argv, timeoutMs)

    /** Whether [run] did what was asked: by default, it exited with 0. */
    open fun succeeded(r: FixedRun): Boolean = r.ok

    /** Turns the phone's location on or off. */
    class LocationEnabled(on: Boolean) : PrivilegedCommand(listOf("cmd", "location", "set-location-enabled", on.toString()), 10_000)

    /** Wakes the phone's screen, which keeps a virtual display active. Answers at once. */
    data object Wakeup : PrivilegedCommand(listOf("/system/bin/cmd", "power", "wakeup"), 5_000)

    /**
     * Starts AARE's location bridge ([BRIDGE_CLASS] in [appPackage]): a foreground service started
     * by the shell or root gets the while-in-use location a start from the background doesn't.
     */
    class StartLocationBridge(appPackage: String) :
        PrivilegedCommand(listOf("am", "start-foreground-service", "-n", "$appPackage/$BRIDGE_CLASS"), 10_000) {
        override fun succeeded(r: FixedRun) = amSucceeded(r)
    }

    /** Reads the active voice interaction service ("package/class", or "null"): see [voicePackage]. */
    data object ActiveVoiceService : PrivilegedCommand(listOf("cmd", "settings", "get", "secure", "voice_interaction_service"), 5_000)

    /** Reads the phone's own Bluetooth address, which Android keeps from apps. */
    data object BluetoothAddress : PrivilegedCommand(listOf("cmd", "settings", "get", "secure", "bluetooth_address"), 5_000)

    /** Shows the active voice interaction service's session, as its assistant gesture would. */
    data object ShowVoiceSession : PrivilegedCommand(listOf("cmd", "voiceinteraction", "show"), 10_000) {
        // It may print its failure (a callback that failed or never came) rather than exit with it.
        override fun succeeded(r: FixedRun) = r.ok && FAILURE_WORDS.none { r.output.contains(it, ignoreCase = true) }
    }

    /** Hides the active voice interaction service's session: it stops listening or speaking. */
    data object HideVoiceSession : PrivilegedCommand(listOf("cmd", "voiceinteraction", "hide"), 10_000) {
        override fun succeeded(r: FixedRun) = ShowVoiceSession.succeeded(r)
    }

    /**
     * Opens [packageName]'s voice command activity in a new task, or with [assist] its assist activity. On the phone's
     * own screen: else Android takes the display used last, which may be the one a navigation app has in the car.
     */
    class VoiceCommand(packageName: String, assist: Boolean = false) : PrivilegedCommand(
        listOf("am", "start", "-a", if (assist) ACTION_ASSIST else ACTION_VOICE_COMMAND, "-p", packageName, "-f", FLAG_NEW_TASK, "--display", "0"), 10_000,
    ) {
        override fun succeeded(r: FixedRun) = amSucceeded(r)
    }

    companion object {
        /** The bridge service's class (LocationBridgeService), as `am -n` takes it after the package. */
        const val BRIDGE_CLASS = "net.prototux.aare.service.LocationBridgeService"
        /** Intent.ACTION_VOICE_COMMAND. */
        const val ACTION_VOICE_COMMAND = "android.intent.action.VOICE_COMMAND"
        /** Intent.ACTION_ASSIST. */
        const val ACTION_ASSIST = "android.intent.action.ASSIST"
        /** Intent.FLAG_ACTIVITY_NEW_TASK, as `am -f` takes it. */
        const val FLAG_NEW_TASK = "0x10000000"
        private val FAILURE_WORDS = listOf("fail", "false", "not called", "error", "exception")

        /** `am` reports a refused start ("Error: ...") on its output, with exit 0 on some versions. */
        internal fun amSucceeded(r: FixedRun) = r.ok && !r.output.contains("Error")

        /** The package of [ActiveVoiceService]'s answer, or null when there is none (or it isn't one). */
        fun voicePackage(output: String): String? {
            val component = output.trim()
            if ('/' !in component) return null
            return component.substringBefore('/').takeIf { HelperInput.packageName(it) }
        }
    }
}
