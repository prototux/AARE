package net.prototux.aare.launch

import net.prototux.aare.launch.LaunchEffect.Connect
import net.prototux.aare.launch.LaunchEffect.KeyboardInCar
import net.prototux.aare.launch.LaunchEffect.Release
import net.prototux.aare.launch.LaunchEffect.Report
import net.prototux.aare.launch.LaunchEffect.Resize
import net.prototux.aare.launch.LaunchEffect.Result
import net.prototux.aare.launch.LaunchEffect.Start
import net.prototux.aare.launch.LaunchEffect.View
import net.prototux.aare.launch.LaunchEvent.ConnectResult
import net.prototux.aare.launch.LaunchEvent.Disposed
import net.prototux.aare.launch.LaunchEvent.Driving
import net.prototux.aare.launch.LaunchEvent.DrivingRestricted
import net.prototux.aare.launch.LaunchEvent.HelperDied
import net.prototux.aare.launch.LaunchEvent.PendingDestination
import net.prototux.aare.launch.LaunchEvent.StartReported
import net.prototux.aare.launch.LaunchEvent.StartResult
import net.prototux.aare.launch.LaunchEvent.SurfaceAvailable
import net.prototux.aare.launch.LaunchEvent.SurfaceDestroyed
import net.prototux.aare.launch.LaunchEvent.SurfaceResized
import net.prototux.aare.launch.LaunchEvent.WorkerStarted
import org.junit.Assert.assertEquals
import org.junit.Test

/** The launched app's screen as it behaves today, quirks included: later steps change these on purpose. */
class LaunchStateTest {
    /** Sends events one after the other, keeping every effect that came back. */
    private class Run(var state: LaunchState = LaunchState()) {
        val effects = mutableListOf<LaunchEffect>()

        fun send(vararg events: LaunchEvent): List<LaunchEffect> = events.flatMap { event ->
            val (next, out) = state.on(event)
            state = next
            out
        }.also { effects += it }
    }

    /** A screen whose first surface (number 1) is on screen. */
    private fun parked() = Run().apply { send(Driving(false)) }

    /** A screen whose app runs on surface 1. */
    private fun started() = parked().apply {
        send(SurfaceAvailable(), WorkerStarted(1), ConnectResult(1, true), StartResult(1, 7), StartReported(1, 7))
        effects.clear()
    }

    @Test
    fun aSurfaceForAnAppNotStartedConnectsThenStarts() {
        val run = parked()
        assertEquals(listOf(Connect(1)), run.send(SurfaceAvailable()))
        assertEquals(listOf(Connect(1)), run.send(WorkerStarted(1)))
        assertEquals(listOf(Start(1)), run.send(ConnectResult(1, connected = true)))
        assertEquals(listOf(Report(1, 7)), run.send(StartResult(1, 7)))
        assertEquals(LaunchPhase.STARTING, run.state.phase)
        assertEquals(listOf(Result(true)), run.send(StartReported(1, 7)))
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    @Test
    fun aNewSurfaceForAStartedAppThatKeepsRunningOnlyResizes() {
        for (event in listOf(SurfaceAvailable(resumeAfterDrive = true), SurfaceAvailable(audioOnly = true))) {
            val run = started().apply { send(Driving(true), Driving(false)) }
            assertEquals("$event", listOf(Resize), run.send(event))
            assertEquals(LaunchPhase.STARTED, run.state.phase)
        }
    }

    @Test
    fun aNewSurfaceForAnyOtherStartedAppStartsItAgain() {
        val run = started().apply { send(Driving(true), Driving(false)) }
        assertEquals(listOf(Connect(2)), run.send(SurfaceAvailable()))
        // Still "started" meanwhile: no "Starting" over the relaunch.
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    @Test
    fun keepingAnAppRunningNeedsItStarted() {
        val run = parked()
        assertEquals(listOf(Connect(1)), run.send(SurfaceAvailable(resumeAfterDrive = true, audioOnly = true)))
    }

    @Test
    fun aResizedSurfaceIsHandedOverWhateverTheState() {
        assertEquals(listOf(Resize), Run().send(SurfaceResized))
        assertEquals(listOf(Resize), started().send(SurfaceResized))
    }

    @Test
    fun aDestroyedSurfaceChangesNothing() {
        val run = started()
        val before = run.state
        assertEquals(emptyList<LaunchEffect>(), run.send(SurfaceDestroyed))
        assertEquals(before, run.state)
    }

    @Test
    fun disposedDuringConnectReleasesAgainAndNeverStarts() {
        val run = parked()
        run.send(SurfaceAvailable(), WorkerStarted(1))
        assertEquals(listOf(Release), run.send(Driving(true), Disposed))
        // The connection comes back to a screen that is gone: released once more, nothing started.
        assertEquals(listOf(Release), run.send(ConnectResult(1, connected = true)))
        assertEquals(LaunchPhase.STARTING, run.state.phase)
    }

    @Test
    fun disposedBeforeTheWorkerRunsReleasesWithoutConnecting() {
        val run = parked()
        run.send(SurfaceAvailable(), Driving(true), Disposed)
        assertEquals(listOf(Release), run.send(WorkerStarted(1)))
    }

    @Test
    fun disposedDuringStartReleasesWhatWasStarted() {
        val run = parked()
        run.send(SurfaceAvailable(), WorkerStarted(1), ConnectResult(1, true), Driving(true), Disposed)
        assertEquals(listOf(Release), run.send(StartResult(1, 7)))
    }

    @Test
    fun disposedBeforeTheReportIsHeardStartsNothing() {
        val run = parked()
        run.send(SurfaceAvailable(), WorkerStarted(1), ConnectResult(1, true), StartResult(1, 7), Driving(true), Disposed)
        assertEquals(emptyList<LaunchEffect>(), run.send(StartReported(1, 7)))
        assertEquals(false, run.state.started)
    }

    /** Today's bug: a start that fails looks like one still under way, for ever. */
    @Test
    fun aStartThatReturnsMinusOneStaysStarting() {
        val run = parked()
        run.send(SurfaceAvailable(), WorkerStarted(1), ConnectResult(1, true))
        assertEquals(listOf(Report(1, -1)), run.send(StartResult(1, -1)))
        assertEquals(listOf(Result(false)), run.send(StartReported(1, -1)))
        assertEquals(LaunchPhase.STARTING, run.state.phase)
    }

    @Test
    fun aHelperThatCannotConnectStaysStartingToo() {
        val run = parked()
        run.send(SurfaceAvailable(), WorkerStarted(1))
        assertEquals(listOf(Report(1, -1)), run.send(ConnectResult(1, connected = false)))
        assertEquals(listOf(Result(false)), run.send(StartReported(1, -1)))
        assertEquals(LaunchPhase.STARTING, run.state.phase)
    }

    @Test
    fun aDeadHelperShowsUntilANewSurfaceStartsTheApp() {
        val run = started()
        assertEquals(emptyList<LaunchEffect>(), run.send(HelperDied))
        assertEquals(LaunchPhase.DIED, run.state.phase)
        // Not started any more, so even an app that keeps running is started again.
        run.send(Driving(true), Driving(false))
        assertEquals(listOf(Connect(2)), run.send(SurfaceAvailable(resumeAfterDrive = true)))
        assertEquals(LaunchPhase.DIED, run.state.phase)
        run.send(WorkerStarted(2), ConnectResult(2, true), StartResult(2, 8), StartReported(2, 8))
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    /** Only a start that works clears it: one that fails leaves the app "stopped". */
    @Test
    fun aDeadHelperStaysShownWhenTheNewStartFails() {
        val run = started().apply { send(HelperDied, Driving(true), Driving(false)) }
        run.send(SurfaceAvailable(), WorkerStarted(2), ConnectResult(2, true), StartResult(2, -1), StartReported(2, -1))
        assertEquals(LaunchPhase.DIED, run.state.phase)
    }

    @Test
    fun aPendingDestinationIsSentOnceAndOnlyWhenStarted() {
        val run = parked()
        assertEquals(emptyList<LaunchEffect>(), run.send(PendingDestination("geo:1,2")))
        run.send(SurfaceAvailable(), WorkerStarted(1), ConnectResult(1, true), StartResult(1, 7), StartReported(1, 7))
        // The screen asks again once started, and again (with none) once it took the place off the list.
        assertEquals(listOf(View("geo:1,2")), run.send(PendingDestination("geo:1,2")))
        assertEquals(emptyList<LaunchEffect>(), run.send(PendingDestination(null)))
        assertEquals(1, run.effects.count { it is View })
    }

    @Test
    fun theKeyboardFollowsTheRestrictionOnlyWhenStarted() {
        assertEquals(emptyList<LaunchEffect>(), parked().send(DrivingRestricted(true)))
        assertEquals(listOf(KeyboardInCar(false)), started().send(DrivingRestricted(true)))
        assertEquals(listOf(KeyboardInCar(true)), started().send(DrivingRestricted(false)))
    }

    @Test
    fun drivingDropsTheSurfaceAndReleasesNothing() {
        val run = started()
        assertEquals(emptyList<LaunchEffect>(), run.send(Driving(true)))
        assertEquals(false, run.state.shown)
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    /** Each surface has its own worker: one left over from before a drive releases, new surface or not. */
    @Test
    fun aWorkerOfASurfaceGoneReleasesEvenWithANewSurfaceShown() {
        val run = parked()
        run.send(SurfaceAvailable(), WorkerStarted(1), Driving(true), Driving(false))
        assertEquals(listOf(Connect(2)), run.send(SurfaceAvailable()))
        assertEquals(listOf(Release), run.send(ConnectResult(1, connected = true)))
        assertEquals(listOf(Start(2)), run.send(WorkerStarted(2), ConnectResult(2, connected = true)).takeLast(1))
    }

    @Test
    fun disposingReleases() {
        assertEquals(listOf(Release), started().send(Disposed))
        assertEquals(listOf(Release), Run().send(Disposed))
    }
}
