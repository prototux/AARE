package net.prototux.aare.launch

/**
 * What [ILaunchHost.start] and [ILaunchHost.startAssistant] return instead of a display's id (0 or
 * more) when the app isn't on a display. The helper and the app are the same build, so a code can
 * be added here without a new method.
 */
object LaunchCode {
    /** No display: the helper could not make one, may not launch the package, or did not answer. */
    const val NO_DISPLAY = -1
    /** The display was made, the app did not start on it, and the display was removed again. */
    const val NOT_STARTED = -2
    /** No helper to ask (neither Shizuku nor root connected). The app's side only: the helper never returns it (kept free in [ILaunchHost]). */
    const val NO_HELPER = -3
}

/** Why a launched app is not on the car screen. */
enum class LaunchFailure { NO_HELPER, NO_DISPLAY, NOT_STARTED }

/** How a start ended. */
sealed interface LaunchOutcome {
    data object Started : LaunchOutcome
    data class Failed(val reason: LaunchFailure) : LaunchOutcome
}

/** What [code] (a display's id, or a [LaunchCode]) says. A negative code not known here is no display either. */
fun launchOutcome(code: Int): LaunchOutcome = when {
    code >= 0 -> LaunchOutcome.Started
    code == LaunchCode.NOT_STARTED -> LaunchOutcome.Failed(LaunchFailure.NOT_STARTED)
    code == LaunchCode.NO_HELPER -> LaunchOutcome.Failed(LaunchFailure.NO_HELPER)
    else -> LaunchOutcome.Failed(LaunchFailure.NO_DISPLAY)
}
