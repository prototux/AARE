package net.prototux.aare.launch

import android.graphics.SurfaceTexture
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import net.prototux.aare.privileged.FakeService
import net.prototux.aare.privileged.FakeTransport
import net.prototux.aare.privileged.FakeUserServices
import net.prototux.aare.privileged.HelperBinding
import net.prototux.aare.privileged.HelperTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A launched app's helper calls, off the caller's thread: their order, and what a release does to them. */
class LaunchSessionTest {
    private val calls: MutableList<String> = Collections.synchronizedList(ArrayList())
    private val inline = Executor { it.run() }

    /** Keeps what it is given until told to run it. */
    private class Held : Executor {
        private val tasks = ArrayDeque<Runnable>()
        override fun execute(task: Runnable) { tasks += task }
        fun run() { while (true) (tasks.removeFirstOrNull() ?: return).run() }
    }

    /** As [AppLauncher] over a fake transport: a binding per connect after an unbind, and each call noted. */
    private inner class FakeHelper(private val name: String, private val transport: () -> HelperTransport<FakeService>) : LaunchHelper {
        @Volatile private var binding: HelperBinding<FakeService>? = null
        /** Reached when a start begins, which then waits for [startMayEnd]. */
        val startBegan = CountDownLatch(1)
        var startMayEnd: CountDownLatch? = null
        /** A stop waits for it: a helper that hangs. */
        var stopMayEnd: CountDownLatch? = null
        var startResult = 7

        private fun note(call: String) { calls += "$name $call" }

        override fun connect(): Boolean {
            val b = binding ?: HelperBinding(transport()) { note("died") }.also { binding = it }
            val service = b.connect(1_000)
            note("connect ${service?.name}")
            return service != null
        }
        override val connected: Boolean get() = binding?.current != null
        override fun start(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String, keepDisplayAwake: Boolean): Int {
            note("start ${width}x$height")
            startBegan.countDown()
            startMayEnd?.await()
            return startResult
        }
        override fun startAssistant(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String): Int = start(surface, width, height, dpi, pkg, false)
        override fun keyboardInCar(inCar: Boolean) = note("keyboardInCar $inCar")
        override fun resize(surface: Surface, width: Int, height: Int, dpi: Int) = note("resize ${width}x$height")
        override fun touch(downTime: Long, eventTime: Long, action: Int, x: Float, y: Float, pointerId: Int) = note("touch $action@$eventTime")
        override fun key(eventTime: Long, action: Int, keyCode: Int) = note("key $action")
        override fun view(uri: String, pkg: String): Boolean { note("view $uri"); return connected }
        override fun stop() {
            if (!connected) return
            note("stop")
            stopMayEnd?.await()
        }
        override fun unbind() {
            binding?.release()
            binding = null
            note("unbind")
        }
    }

    /** A screen: its model, its session and what the session told it. */
    private inner class Screen(
        name: String,
        queue: Executor = inline,
        stopTimeoutMs: Long = 5_000,
        transport: () -> HelperTransport<FakeService> = { FakeTransport(answerOnBind = FakeService(name)) },
    ) {
        val helper = FakeHelper(name, transport)
        val model = LaunchModel()
        val started = ArrayList<Boolean>()
        var lost = 0
        val released = ArrayList<Surface>()
        val logged = ArrayList<String>()
        val session = LaunchSession(helper, "org.example", queue, inline, model::send, { lost++ }, { logged += it }, stopTimeoutMs, { released += it })

        fun picture(width: Int = 800, height: Int = 480) = Picture(Surface(SurfaceTexture(0)), width, height)

        /** A surface comes on screen with its picture. */
        fun show(picture: Picture = picture(), resumeAfterDrive: Boolean = false) {
            session.surfaceAvailable(
                LaunchEvent.SurfaceAvailable(model.show(), resumeAfterDrive), picture, DPI,
                start = { helper, p -> helper.keyboardInCar(true); helper.start(p.surface, p.width, p.height, DPI, "org.example", false) },
                onStarted = { started += it },
            )
        }

        fun tap(at: Long) {
            session.touch(at, at, MotionEvent.ACTION_DOWN, 1f, 1f, 0)
            session.touch(at, at + 1, MotionEvent.ACTION_UP, 1f, 1f, 0)
        }
    }

    @Test
    fun aStartConnectsThenStartsAndTellsTheScreen() {
        val a = Screen("a")
        a.show()
        assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480"), calls)
        assertEquals(listOf(true), a.started)
        assertTrue(a.model.started)
        assertEquals(LaunchPhase.STARTED, a.model.phase)
    }

    @Test
    fun callsAreMadeInTheOrderAsked() {
        val a = Screen("a")
        a.show()
        calls.clear()
        a.session.surfaceResized(a.picture(1024, 600), DPI)
        a.session.keyboardInCar(false)
        a.session.view("geo:1,2")
        a.session.key(1, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        a.tap(10)
        assertEquals(
            listOf("a resize 1024x600", "a keyboardInCar false", "a view geo:1,2", "a key 0", "a touch 0@10", "a touch 1@11"),
            calls,
        )
        assertEquals(0, a.lost)
    }

    @Test
    fun aStartThatFailsIsLoggedAndTold() {
        val a = Screen("a")
        a.helper.startResult = LaunchCode.NOT_STARTED
        a.show()
        assertEquals(listOf(false), a.started)
        assertEquals(listOf("launched app: org.example not started (not_started)"), a.logged)
        assertEquals(LaunchPhase.FAILED, a.model.phase)
    }

    @Test
    fun noHelperIsToldWithoutAStart() {
        val a = Screen("a", transport = { FakeTransport(throwOnBind = true) })
        a.show()
        assertEquals(listOf("a connect null"), calls)
        assertEquals(listOf(false), a.started)
        assertEquals(LaunchFailure.NO_HELPER, a.model.failure)
    }

    @Test
    fun releaseStopsBeforeItUnbinds() {
        val a = Screen("a")
        a.show()
        calls.clear()
        a.session.release()
        assertEquals(listOf("a stop", "a unbind"), calls)
        assertFalse(a.session.connected)
    }

    @Test
    fun whatWasAskedBeforeAReleaseIsDoneBeforeIt() {
        val queue = Held()
        val a = Screen("a", queue)
        a.show()
        queue.run()
        calls.clear()
        a.session.keyboardInCar(false)
        a.tap(10)
        a.session.release()
        a.session.release()
        assertEquals(emptyList<String>(), calls)
        queue.run()
        assertEquals(listOf("a keyboardInCar false", "a touch 0@10", "a touch 1@11", "a stop", "a unbind"), calls)
    }

    @Test
    fun callsAfterAReleaseAreDropped() {
        val queue = Held()
        val a = Screen("a", queue)
        a.show()
        queue.run()
        a.session.release()
        calls.clear()
        // Not run yet, so the helper is still bound: it is the release asked that drops these.
        a.tap(10)
        a.session.key(1, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        a.session.keyboardInCar(true)
        a.session.surfaceResized(a.picture(), DPI)
        a.show()
        a.session.view("geo:1,2")
        queue.run()
        assertEquals(listOf("a stop", "a unbind"), calls)
        // The place is lost all the same, and the driver is told.
        assertEquals(1, a.lost)
        // Surfaces no call took are let go at once.
        assertEquals(2, a.released.size)
    }

    @Test
    fun aTouchWithoutAHelperIsNotKeptForTheNextOne() {
        val queue = Held()
        val a = Screen("a", queue)
        a.show()
        a.tap(10)
        a.session.key(1, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        queue.run()
        assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480"), calls)
    }

    @Test
    fun aDragBehindASlowCallIsThinnedToItsLastPoint() {
        val queue = Held()
        val a = Screen("a", queue)
        a.show()
        queue.run()
        calls.clear()
        a.session.keyboardInCar(true)
        a.session.touch(100, 100, MotionEvent.ACTION_DOWN, 0f, 0f, 0)
        for (t in 101L..105L) a.session.touch(100, t, MotionEvent.ACTION_MOVE, 0f, 0f, 0)
        a.session.key(106, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        a.session.touch(100, 107, MotionEvent.ACTION_MOVE, 0f, 0f, 0)
        a.session.touch(100, 108, MotionEvent.ACTION_UP, 0f, 0f, 0)
        queue.run()
        assertEquals(
            listOf("a keyboardInCar true", "a touch 0@100", "a touch 2@105", "a key 0", "a touch 2@107", "a touch 1@108"),
            calls,
        )
    }

    @Test
    fun aHelperThatIsNotBusyGetsEveryPoint() {
        val a = Screen("a")
        a.show()
        calls.clear()
        for (t in 101L..103L) a.session.touch(100, t, MotionEvent.ACTION_MOVE, 0f, 0f, 0)
        assertEquals(listOf("a touch 2@101", "a touch 2@102", "a touch 2@103"), calls)
    }

    @Test
    fun aHungStartDoesNotBlockQueueingARelease() {
        val worker = Executors.newSingleThreadExecutor()
        val a = Screen("a", SerialQueue(worker))
        a.helper.startMayEnd = CountDownLatch(1)
        a.show()
        assertTrue(a.helper.startBegan.await(5, TimeUnit.SECONDS))
        // Returns while the start still hangs, and nothing is asked of the helper beside it.
        a.session.release()
        assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480"), calls.toList())
        a.helper.startMayEnd!!.countDown()
        worker.shutdown()
        assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
        assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480", "a stop", "a unbind"), calls.toList())
    }

    @Test
    fun aHungStopIsCutOffAndTheHelperIsUnboundAllTheSame() {
        val transport = FakeTransport(answerOnBind = FakeService("a"))
        val a = Screen("a", stopTimeoutMs = 50, transport = { transport })
        a.helper.stopMayEnd = CountDownLatch(1)
        a.show()
        a.session.release()
        assertEquals(listOf("a stop", "a unbind"), calls.takeLast(2))
        assertEquals(1, transport.unbinds.get())
        a.helper.stopMayEnd!!.countDown()
    }

    /** Shizuku's one helper per tag: a release that ran after the reopen's bind would remove the new helper. */
    @Test
    fun aReopenOnTheSameKeyConnectsOnlyAfterTheOldReleaseRan() {
        val shizuku = FakeUserServices()
        val worker = Held()
        val queues = HelperQueues(worker)
        val old = Screen("old", queues.of("launch:org.example")) { shizuku.transport("launch") }
        old.show()
        worker.run()
        calls.clear()

        old.session.release()
        val new = Screen("new", queues.of("launch:org.example")) { shizuku.transport("launch") }
        new.show()
        worker.run()

        assertEquals(listOf("old stop", "old unbind", "new connect launch#2", "new keyboardInCar true", "new start 800x480"), calls)
        assertTrue(new.session.connected)
        assertEquals(listOf(true), new.started)
    }

    @Test
    fun twoKeysDoNotWaitForEachOther() {
        val pool = Executors.newCachedThreadPool()
        val queues = HelperQueues(pool)
        val a = Screen("a", queues.of("launch:a"))
        val b = Screen("b", queues.of("launch:b"))
        a.helper.startMayEnd = CountDownLatch(1)
        a.show()
        assertTrue(a.helper.startBegan.await(5, TimeUnit.SECONDS))
        b.show()
        assertTrue(b.helper.startBegan.await(5, TimeUnit.SECONDS))
        a.helper.startMayEnd!!.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
    }

    @Test
    fun aSurfaceThatWentBeforeItsTurnBindsNothingAndTheNextOneStarts() {
        val queue = Held()
        val a = Screen("a", queue)
        a.show()
        a.model.send(LaunchEvent.SurfaceGone)
        queue.run()
        assertEquals(listOf("a unbind"), calls)
        assertEquals(emptyList<Boolean>(), a.started)

        calls.clear()
        a.show()
        queue.run()
        assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480"), calls)
    }

    @Test
    fun aSurfaceAfterADriveIsHandedToTheAppThatKeptRunning() {
        val a = Screen("a")
        a.show(resumeAfterDrive = true)
        a.model.send(LaunchEvent.SurfaceGone)
        calls.clear()
        a.show(a.picture(1024, 600), resumeAfterDrive = true)
        assertEquals(listOf("a resize 1024x600"), calls)
    }

    @Test
    fun aSurfaceIsReleasedWhenTheNextOneReplacesIt() {
        val a = Screen("a")
        val first = a.picture()
        val second = a.picture(1024, 600)
        val third = a.picture(1280, 720)
        a.show(first)
        assertEquals(emptyList<Surface>(), a.released)
        a.session.surfaceResized(second, DPI)
        assertEquals(listOf(first.surface), a.released)
        a.session.surfaceResized(third, DPI)
        assertEquals(listOf(first.surface, second.surface), a.released)
        // The last one stays the display's until the helper goes.
        a.session.release()
        assertEquals(listOf(first.surface, second.surface), a.released)
    }

    private companion object {
        const val DPI = 160
    }
}
