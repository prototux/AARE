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
    fun aFailureIsReadUntilTheNextSurfaceComes() {
        val model = LaunchModel()
        val first = model.show()
        model.send(LaunchEvent.SurfaceAvailable(first))
        model.send(LaunchEvent.StartReported(first, LaunchCode.NOT_STARTED))
        assertEquals(LaunchPhase.FAILED, model.phase)
        assertEquals(LaunchFailure.NOT_STARTED, model.failure)

        model.send(LaunchEvent.SurfaceGone)
        assertEquals(LaunchPhase.FAILED, model.phase)
        model.show()
        assertEquals(LaunchPhase.STARTING, model.phase)
        assertEquals(null, model.failure)
    }

    /** The car fades from the dashboard's card to the full screen: the next surface is there before the last one leaves. */
    @Test
    fun aSurfaceThatLeavesAfterTheNextCameChangesNothing() {
        val model = LaunchModel()
        val card = model.show()
        model.send(LaunchEvent.SurfaceAvailable(card))
        model.send(LaunchEvent.StartReported(card, 7))

        val full = model.show()
        assertEquals(false, model.isLatest(card))
        assertEquals(true, model.isLatest(full))
        model.hide(card)
        // Still on screen: a worker that takes its turn now goes on with it.
        assertEquals(listOf(LaunchEffect.Connect(full)), model.send(LaunchEvent.WorkerStarted(full)))
        model.hide(full)
        assertEquals(listOf(LaunchEffect.Release), model.send(LaunchEvent.WorkerStarted(full)))
    }

    /** The driver goes from the dashboard to the full screen and back before the fade is over: the dashboard never left. */
    @Test
    fun aSurfaceStillThereWhenTheNextOneLeavesTakesTheAppOver() {
        val model = LaunchModel()
        val back = ArrayList<Int>()
        val card = model.show { back += it }
        model.send(LaunchEvent.SurfaceAvailable(card))
        model.send(LaunchEvent.StartReported(card, 7))
        val full = model.show()
        model.hide(full)

        val again = back.single()
        assertEquals(true, model.isLatest(again))
        assertEquals(false, model.isLatest(card))
        assertEquals(false, model.isLatest(full))
        // Its surface goes to the app, which runs on.
        assertEquals(listOf(LaunchEffect.Resize), model.send(LaunchEvent.SurfaceAvailable(again, resumeAfterDrive = true)))
        model.hide(again)
        assertEquals(listOf(LaunchEffect.Release), model.send(LaunchEvent.WorkerStarted(again)))
        assertEquals(1, back.size)
    }

    @Test
    fun theLastOfSeveralStillThereTakesTheAppOver() {
        val model = LaunchModel()
        val back = ArrayList<String>()
        val first = model.show { back += "first" }
        model.show { back += "second" }
        val third = model.show { back += "third" }
        model.hide(first)
        model.hide(third)
        assertEquals(listOf("second"), back)
    }
}
