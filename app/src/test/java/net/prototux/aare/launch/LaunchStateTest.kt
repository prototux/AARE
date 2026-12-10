package net.prototux.aare.launch

import net.prototux.aare.launch.LaunchEffect.Connect
import net.prototux.aare.launch.LaunchEffect.KeyboardInCar
import net.prototux.aare.launch.LaunchEffect.Release
import net.prototux.aare.launch.LaunchEffect.Report
import net.prototux.aare.launch.LaunchEffect.Resize
import net.prototux.aare.launch.LaunchEffect.Result
import net.prototux.aare.launch.LaunchEffect.SpawnWorker
import net.prototux.aare.launch.LaunchEffect.Start
import net.prototux.aare.launch.LaunchEffect.View
import net.prototux.aare.launch.LaunchEvent.ConnectResult
import net.prototux.aare.launch.LaunchEvent.Disposed
import net.prototux.aare.launch.LaunchEvent.DrivingRestricted
import net.prototux.aare.launch.LaunchEvent.HelperDied
import net.prototux.aare.launch.LaunchEvent.PendingDestination
import net.prototux.aare.launch.LaunchEvent.StartReported
import net.prototux.aare.launch.LaunchEvent.StartResult
import net.prototux.aare.launch.LaunchEvent.SurfaceAvailable
import net.prototux.aare.launch.LaunchEvent.SurfaceDestroyed
import net.prototux.aare.launch.LaunchEvent.SurfaceGone
import net.prototux.aare.launch.LaunchEvent.SurfaceResized
import net.prototux.aare.launch.LaunchEvent.SurfaceShown
import net.prototux.aare.launch.LaunchEvent.WorkerStarted
import org.junit.Assert.assertEquals
import org.junit.Test

/** The launched app's screen as it behaves today, quirks included: later steps change these on purpose. */
class LaunchStateTest {
    /** Sends events one after the other, giving every effect that came back. */
    private class Run(var state: LaunchState = LaunchState()) {
        fun send(vararg events: LaunchEvent): List<LaunchEffect> = events.flatMap { event ->
            val (next, out) = state.on(event)
            state = next
            out
        }
    }

    /** A screen whose first surface (number 1) is on screen. */
    private fun parked() = Run().apply { send(SurfaceShown) }

    /** A screen whose app runs on surface 1. */
    private fun started() = parked().apply {
        send(SurfaceAvailable(1), WorkerStarted(1), ConnectResult(1, true), StartResult(1, 7), StartReported(1, 7))
    }

    @Test
    fun aSurfaceForAnAppNotStartedConnectsThenStarts() {
        val run = parked()
        assertEquals(listOf(SpawnWorker(1)), run.send(SurfaceAvailable(1)))
        assertEquals(listOf(Connect(1)), run.send(WorkerStarted(1)))
        assertEquals(listOf(Start(1)), run.send(ConnectResult(1, connected = true)))
        assertEquals(listOf(Report(1, 7)), run.send(StartResult(1, 7)))
        assertEquals(LaunchPhase.STARTING, run.state.phase)
        assertEquals(listOf(Result(true)), run.send(StartReported(1, 7)))
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    @Test
    fun aNewSurfaceForAStartedAppThatKeepsRunningOnlyResizes() {
        for (event in listOf(SurfaceAvailable(2, resumeAfterDrive = true), SurfaceAvailable(2, audioOnly = true))) {
            val run = started().apply { send(SurfaceGone, SurfaceShown) }
            assertEquals("$event", listOf(Resize), run.send(event))
            assertEquals(LaunchPhase.STARTED, run.state.phase)
        }
    }

    /**
     * What an "audio only" app gets today: its screen's caller no longer says "audio only" once the
     * drive is over and the surface back, so the app is started again and its sound ends.
     */

    @Test
    fun aNewSurfaceForAnyOtherStartedAppStartsItAgain() {
        val run = started().apply { send(SurfaceGone, SurfaceShown) }
        assertEquals(listOf(SpawnWorker(2)), run.send(SurfaceAvailable(2)))
        // Still "started" meanwhile: no "Starting" over the relaunch.
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    @Test
    fun keepingAnAppRunningNeedsItStarted() {
        val run = parked()
        assertEquals(listOf(SpawnWorker(1)), run.send(SurfaceAvailable(1, resumeAfterDrive = true, audioOnly = true)))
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
        run.send(SurfaceAvailable(1), WorkerStarted(1))
        assertEquals(listOf(Release), run.send(SurfaceGone, Disposed))
        // The connection comes back to a screen that is gone: released once more, nothing started.
        assertEquals(listOf(Release), run.send(ConnectResult(1, connected = true)))
        assertEquals(LaunchPhase.STARTING, run.state.phase)
    }

    /** Released as well when the connection failed: gone comes first. */
    @Test
    fun disposedDuringAConnectThatFailsReleasesToo() {
        val run = parked()
        run.send(SurfaceAvailable(1), WorkerStarted(1), SurfaceGone, Disposed)
        assertEquals(listOf(Release), run.send(ConnectResult(1, connected = false)))
    }

    @Test
    fun disposedBeforeTheWorkerRunsReleasesWithoutConnecting() {
        val run = parked()
        run.send(SurfaceAvailable(1), SurfaceGone, Disposed)
        assertEquals(listOf(Release), run.send(WorkerStarted(1)))
    }

    @Test
    fun disposedDuringStartReleasesWhatWasStarted() {
        val run = parked()
        run.send(SurfaceAvailable(1), WorkerStarted(1), ConnectResult(1, true), SurfaceGone, Disposed)
        assertEquals(listOf(Release), run.send(StartResult(1, 7)))
    }

    @Test
    fun disposedBeforeTheReportIsHeardStartsNothing() {
        val run = parked()
        run.send(SurfaceAvailable(1), WorkerStarted(1), ConnectResult(1, true), StartResult(1, 7), SurfaceGone, Disposed)
        assertEquals(emptyList<LaunchEffect>(), run.send(StartReported(1, 7)))
        assertEquals(false, run.state.started)
    }

    /** Today's bug: a start that fails looks like one still under way, for ever. */
    @Test
    fun aStartThatReturnsMinusOneStaysStarting() {
        val run = parked()
        run.send(SurfaceAvailable(1), WorkerStarted(1), ConnectResult(1, true))
        assertEquals(listOf(Report(1, -1)), run.send(StartResult(1, -1)))
        assertEquals(listOf(Result(false)), run.send(StartReported(1, -1)))
        assertEquals(LaunchPhase.STARTING, run.state.phase)
    }

    @Test
    fun aHelperThatCannotConnectStaysStartingToo() {
        val run = parked()
        run.send(SurfaceAvailable(1), WorkerStarted(1))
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
        run.send(SurfaceGone, SurfaceShown)
        assertEquals(listOf(SpawnWorker(2)), run.send(SurfaceAvailable(2, resumeAfterDrive = true)))
        assertEquals(LaunchPhase.DIED, run.state.phase)
        run.send(WorkerStarted(2), ConnectResult(2, true), StartResult(2, 8), StartReported(2, 8))
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    /** Only a start that works clears it: one that fails leaves the app "stopped". */
    @Test
    fun aDeadHelperStaysShownWhenTheNewStartFails() {
        val run = started().apply { send(HelperDied, SurfaceGone, SurfaceShown) }
        run.send(SurfaceAvailable(2), WorkerStarted(2), ConnectResult(2, true), StartResult(2, -1), StartReported(2, -1))
        assertEquals(LaunchPhase.DIED, run.state.phase)
    }

    /** A helper that dies while its start is under way: the start's good news wins. */
    @Test
    fun aStartReportedAfterTheHelperDiedClearsIt() {
        val run = parked()
        run.send(SurfaceAvailable(1), WorkerStarted(1), ConnectResult(1, true), HelperDied)
        assertEquals(LaunchPhase.DIED, run.state.phase)
        assertEquals(listOf(Report(1, 7)), run.send(StartResult(1, 7)))
        assertEquals(listOf(Result(true)), run.send(StartReported(1, 7)))
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    @Test
    fun aPendingDestinationIsOnlySentWhenStarted() {
        val run = parked()
        assertEquals(emptyList<LaunchEffect>(), run.send(PendingDestination("geo:1,2")))
        run.send(SurfaceAvailable(1), WorkerStarted(1), ConnectResult(1, true), StartResult(1, 7), StartReported(1, 7))
        // The screen asks again once started, and again (with none) once it took the place off the list.
        assertEquals(listOf(View("geo:1,2")), run.send(PendingDestination("geo:1,2")))
        assertEquals(emptyList<LaunchEffect>(), run.send(PendingDestination(null)))
        // "Once" is the screen's doing, in taking it off the list: the model would send it again.
        assertEquals(listOf(View("geo:1,2")), run.send(PendingDestination("geo:1,2")))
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
        assertEquals(emptyList<LaunchEffect>(), run.send(SurfaceGone))
        assertEquals(false, run.state.shown)
        assertEquals(LaunchPhase.STARTED, run.state.phase)
    }

    /** Each surface has its own worker: one left over from before a drive releases, new surface or not. */
    @Test
    fun aWorkerOfASurfaceGoneReleasesEvenWithANewSurfaceShown() {
        val run = parked()
        run.send(SurfaceAvailable(1), WorkerStarted(1), SurfaceGone, SurfaceShown)
        assertEquals(listOf(SpawnWorker(2)), run.send(SurfaceAvailable(2)))
        assertEquals(listOf(Release), run.send(ConnectResult(1, connected = true)))
        assertEquals(listOf(Start(2)), run.send(WorkerStarted(2), ConnectResult(2, connected = true)).takeLast(1))
        // Nor is what it started, or its report, taken for the new surface's.
        assertEquals(listOf(Release), run.send(StartResult(1, 7)))
        assertEquals(emptyList<LaunchEffect>(), run.send(StartReported(1, 7)))
        assertEquals(false, run.state.started)
    }

    /** A view that outlived its surface: the worker is made, and releases as soon as it runs. */
    @Test
    fun aSurfaceOfAnEarlierNumberStartsNothing() {
        val run = parked().apply { send(SurfaceGone, SurfaceShown) }
        assertEquals(listOf(SpawnWorker(1)), run.send(SurfaceAvailable(1)))
        assertEquals(listOf(Release), run.send(WorkerStarted(1)))
    }

    @Test
    fun disposingReleases() {
        assertEquals(listOf(Release), started().send(Disposed))
        assertEquals(listOf(Release), Run().send(Disposed))
    }
}
