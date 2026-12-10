package net.prototux.aare.launch

import org.junit.Assert.assertEquals
import org.junit.Test

class LaunchModelTest {
    @Test
    fun surfacesAreNumberedAsTheyCome() {
        val model = LaunchModel()
        assertEquals(1, model.show())
        model.send(LaunchEvent.SurfaceGone)
        assertEquals(2, model.show())
    }

    /** A worker only asks: what the composition reads changes with the main thread's report. */
    @Test
    fun aWorkersEventsLeaveWhatTheCompositionReads() {
        val model = LaunchModel()
        val surface = model.show()
        model.send(LaunchEvent.SurfaceAvailable(surface))
        model.send(LaunchEvent.WorkerStarted(surface))
        model.send(LaunchEvent.ConnectResult(surface, connected = true))
        assertEquals(listOf(LaunchEffect.Report(surface, 7)), model.send(LaunchEvent.StartResult(surface, 7)))
        assertEquals(false, model.started)
        assertEquals(LaunchPhase.STARTING, model.phase)

        model.send(LaunchEvent.StartReported(surface, 7))
        assertEquals(true, model.started)
        assertEquals(LaunchPhase.STARTED, model.phase)

        model.send(LaunchEvent.HelperDied)
        assertEquals(false, model.started)
        assertEquals(LaunchPhase.DIED, model.phase)
    }

    @Test
    fun aFailureIsReadUntilTheNextSurfaceTriesAgain() {
        val model = LaunchModel()
        val first = model.show()
        model.send(LaunchEvent.SurfaceAvailable(first))
        model.send(LaunchEvent.StartReported(first, LaunchCode.NOT_STARTED))
        assertEquals(LaunchPhase.FAILED, model.phase)
        assertEquals(LaunchFailure.NOT_STARTED, model.failure)

        model.send(LaunchEvent.SurfaceGone)
        val second = model.show()
        assertEquals(LaunchPhase.FAILED, model.phase)
        model.send(LaunchEvent.SurfaceAvailable(second))
        assertEquals(LaunchPhase.STARTING, model.phase)
        assertEquals(null, model.failure)
    }
}
