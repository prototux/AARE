package net.prototux.aare.launch

/** What a launched app's screen shows over its picture. */
enum class LaunchPhase { STARTING, STARTED, FAILED, DIED }

/**
 * Where a launched phone app's screen is: the decisions of
 * [net.prototux.aare.ui.car.StandaloneAppScreen] and its surface, as a pure function. The screen
 * and its [LaunchSession], which has the worker and the helper calls, send each [LaunchEvent] to
 * [on] (through a [LaunchModel]) and do the [LaunchEffect]s that come back, in order.
 */
data class LaunchState(
    val started: Boolean = false,
    /** The helper died under the app. Only a start that works clears it. */
    val helperDied: Boolean = false,
    /** Why the last start didn't work, until the next surface comes to try again. */
    val failure: LaunchFailure? = null,
    /** Counts the surfaces put on screen: a connection belongs to the one it was made for. */
    val surface: Int = 0,
    /** Whether surface number [surface] is still on screen. */
    val shown: Boolean = false,
) {
    val phase: LaunchPhase
        get() = when {
            helperDied -> LaunchPhase.DIED
            failure != null -> LaunchPhase.FAILED
            !started -> LaunchPhase.STARTING
            else -> LaunchPhase.STARTED
        }

    fun on(event: LaunchEvent): Pair<LaunchState, List<LaunchEffect>> = when (event) {
        is LaunchEvent.SurfaceAvailable ->
            // The app kept running on its display through a drive: it gets the new surface rather
            // than a restart, which would end a video, or the sound of an "audio only" app. (Today
            // the screen's caller has "audio only" off again by the time the surface is back, so
            // such an app is restarted all the same: see the test.)
            if (started && (event.resumeAfterDrive || event.audioOnly)) effects(LaunchEffect.Resize)
            else retried(event.surface)
        LaunchEvent.SurfaceResized -> effects(LaunchEffect.Resize)
        LaunchEvent.SurfaceDestroyed -> effects()
        is LaunchEvent.WorkerStarted -> effects(if (shows(event.surface)) LaunchEffect.Connect(event.surface) else LaunchEffect.Release)
        is LaunchEvent.ConnectResult -> effects(
            when {
                // Gone meanwhile: its owner's release may have run before this connected.
                !shows(event.surface) -> LaunchEffect.Release
                event.connected -> LaunchEffect.Start(event.surface)
                else -> LaunchEffect.Report(event.surface, LaunchCode.NO_HELPER)
            },
        )
        is LaunchEvent.StartResult ->
            effects(if (shows(event.surface)) LaunchEffect.Report(event.surface, event.id) else LaunchEffect.Release)
        is LaunchEvent.StartReported -> reported(event)
        LaunchEvent.HelperDied -> copy(started = false, helperDied = true) to emptyList()
        // The last surface's failure goes with it: this one says "Starting" from its first frame.
        LaunchEvent.SurfaceShown -> copy(surface = surface + 1, shown = true, failure = null) to emptyList()
        // A drive takes the surface away and leaves the app on its display: no release.
        LaunchEvent.SurfaceGone -> copy(shown = false) to emptyList()
        is LaunchEvent.DrivingRestricted -> if (started) effects(LaunchEffect.KeyboardInCar(!event.on)) else effects()
        LaunchEvent.Disposed -> copy(shown = false) to listOf(LaunchEffect.Release)
        is LaunchEvent.PendingDestination ->
            if (started && event.uri != null) effects(LaunchEffect.View(event.uri)) else effects()
        // Told even when the screen has gone meanwhile: the place is lost all the same.
        is LaunchEvent.ViewResult -> if (event.opened) effects() else effects(LaunchEffect.DestinationLost)
    }

    /** A new try on [surface]: "Starting" again rather than the last one's failure, when the same surface gets its picture again. */
    private fun retried(surface: Int): Pair<LaunchState, List<LaunchEffect>> =
        (if (shows(surface)) copy(failure = null) else this) to listOf(LaunchEffect.SpawnWorker(surface))

    private fun reported(event: LaunchEvent.StartReported): Pair<LaunchState, List<LaunchEffect>> {
        if (!shows(event.surface)) return effects()
        return when (val outcome = launchOutcome(event.id)) {
            LaunchOutcome.Started -> copy(started = true, helperDied = false, failure = null) to listOf(LaunchEffect.Result(true))
            is LaunchOutcome.Failed ->
                copy(started = false, failure = outcome.reason) to listOf(LaunchEffect.Log(outcome.reason), LaunchEffect.Result(false))
        }
    }

    private fun shows(surface: Int) = shown && surface == this.surface

    private fun effects(vararg effects: LaunchEffect) = this to effects.toList()
}

/** What happened to a launched app's screen. Main thread, but for the three a worker sends. */
sealed interface LaunchEvent {
    /** Surface number [surface] has its picture to draw into, with the caller's wishes as they are now. */
    data class SurfaceAvailable(val surface: Int, val resumeAfterDrive: Boolean = false, val audioOnly: Boolean = false) : LaunchEvent
    data object SurfaceResized : LaunchEvent
    data object SurfaceDestroyed : LaunchEvent
    /** The worker of [LaunchEffect.SpawnWorker] runs (worker thread). */
    data class WorkerStarted(val surface: Int) : LaunchEvent
    /** Worker thread. */
    data class ConnectResult(val surface: Int, val connected: Boolean) : LaunchEvent
    /** The display's id, or a [LaunchCode] (worker thread). */
    data class StartResult(val surface: Int, val id: Int) : LaunchEvent
    /** [StartResult], back on the main thread ([LaunchEffect.Report]). */
    data class StartReported(val surface: Int, val id: Int) : LaunchEvent
    data object HelperDied : LaunchEvent
    /** A surface comes (back) to the screen: it is the next number. */
    data object SurfaceShown : LaunchEvent
    /** The surface leaves the screen: for a drive, or with the screen, and then [Disposed] follows. */
    data object SurfaceGone : LaunchEvent
    /** The driving restriction, which can be on with the app shown (a navigation app); sent again once started. */
    data class DrivingRestricted(val on: Boolean) : LaunchEvent
    data object Disposed : LaunchEvent
    /** A place waiting to be opened in the app, or none; sent again once started. */
    data class PendingDestination(val uri: String?) : LaunchEvent
    /** Whether the helper opened the place of a [LaunchEffect.View]. */
    data class ViewResult(val opened: Boolean) : LaunchEvent
}

/** What the screen does next. */
sealed interface LaunchEffect {
    /** Take a turn on the helper's worker ([LaunchSession]), which sends [LaunchEvent.WorkerStarted] when it comes. */
    data class SpawnWorker(val surface: Int) : LaunchEffect
    /** Connect the helper (it blocks, so on the worker) and send [LaunchEvent.ConnectResult]. */
    data class Connect(val surface: Int) : LaunchEffect
    /** Create the display and launch the app, on the worker; send [LaunchEvent.StartResult]. */
    data class Start(val surface: Int) : LaunchEffect
    /** Hand the surface to the display the app is on. */
    data object Resize : LaunchEffect
    /** Open the place in the app, and send [LaunchEvent.ViewResult]. */
    data class View(val uri: String) : LaunchEffect
    /** Tell the driver the place was not opened. */
    data object DestinationLost : LaunchEffect
    data class KeyboardInCar(val inCar: Boolean) : LaunchEffect
    data object Release : LaunchEffect
    /** Send [LaunchEvent.StartReported] from the main thread. */
    data class Report(val surface: Int, val id: Int) : LaunchEffect
    /** Note a start that failed in the diagnostic log. */
    data class Log(val reason: LaunchFailure) : LaunchEffect
    /** Tell the owner whether the app started. */
    data class Result(val started: Boolean) : LaunchEffect
}
