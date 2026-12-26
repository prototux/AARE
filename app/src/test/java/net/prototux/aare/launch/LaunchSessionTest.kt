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
import java.util.concurrent.atomic.AtomicReference
import net.prototux.aare.privileged.FakeService
import net.prototux.aare.privileged.FakeTransport
import net.prototux.aare.privileged.FakeUserServices
import net.prototux.aare.privileged.HelperBinding
import net.prototux.aare.privileged.HelperTransport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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
        private var abandoned = false
        var onDeath: () -> Unit = {}
        var connectTimeoutMs = 1_000L
        /** Run by a start and by a stop once noted, on their threads. */
        var duringStart: () -> Unit = {}
        var duringStop: () -> Unit = {}
        /** Reached when a start begins, which then waits for [startMayEnd]. */
        val startBegan = CountDownLatch(1)
        var startMayEnd: CountDownLatch? = null
        /** A stop waits for it: a helper that hangs. */
        var stopMayEnd: CountDownLatch? = null
        var startResult = 7
        /** What a resize finds: the app gone from its display. */
        var leftDisplay = false

        private fun note(call: String) { calls += "$name $call" }

        override fun connect(): Boolean {
            val b = synchronized(this) {
                if (abandoned) null
                else binding?.takeIf { it.currentState == HelperBinding.State.BINDING || it.currentState == HelperBinding.State.BOUND }
                    ?: HelperBinding(transport()) { note("died"); onDeath() }.also { binding?.release(); binding = it }
            }
            val service = b?.connect(connectTimeoutMs)
            note("connect ${service?.name}")
            return service != null
        }
        override val connected: Boolean get() = binding?.current != null
        override fun start(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String, keepDisplayAwake: Boolean): Int {
            note("start ${width}x$height")
            startBegan.countDown()
            duringStart()
            startMayEnd?.await()
            return startResult
        }
        override fun startAssistant(surface: Surface, width: Int, height: Int, dpi: Int, pkg: String): Int = start(surface, width, height, dpi, pkg, false)
        override fun keyboardInCar(inCar: Boolean) = note("keyboardInCar $inCar")
        override fun edgeMargin(px: Int) = note("edgeMargin $px")
        override fun resize(surface: Surface, width: Int, height: Int, dpi: Int): Boolean { note("resize ${width}x$height"); return leftDisplay }
        override fun touch(downTime: Long, eventTime: Long, action: Int, fingers: List<Finger>) = note("touch $action@$eventTime")
        override fun key(eventTime: Long, action: Int, keyCode: Int) = note("key $action")
        override fun view(uri: String, pkg: String): Boolean { note("view $uri"); return connected }
        override fun covered(right: Int, bottom: Int) = note("covered $right,$bottom")
        override fun night(on: Boolean) = note("night $on")
        override fun type(typing: Typing) = note("type $typing")
        override fun abandonConnect() {
            synchronized(this) {
                abandoned = true
                binding?.takeIf { it.currentState != HelperBinding.State.BOUND }?.also { binding = null }
            }?.release()
        }
        override fun stop() {
            if (!connected) return
            note("stop")
            duringStop()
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
        var died = 0
        val released = ArrayList<Surface>()
        val logged = ArrayList<String>()
        val session = LaunchSession(helper, "org.example", queue, inline, model::send, { lost++ }, { died++ }, { logged += it }, stopTimeoutMs, { released += it })

        init {
            helper.onDeath = session::helperDied
        }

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
            session.touch(at, at, MotionEvent.ACTION_DOWN, listOf(Finger(0, 1f, 1f)))
            session.touch(at, at + 1, MotionEvent.ACTION_UP, listOf(Finger(0, 1f, 1f)))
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

    /** The dashboard's card, then the full screen, of one running navigation app. */
    @Test
    fun aRunningAppGoesToItsNextScreenWithoutAStart() {
        val a = Screen("a")
        a.show(a.picture(622, 940), resumeAfterDrive = true)
        val card = 1
        calls.clear()
        a.show(a.picture(1042, 969), resumeAfterDrive = true)
        a.model.hide(card)
        assertEquals(listOf("a resize 1042x969"), calls)
        assertTrue(a.model.started)
        LaunchedApp(a.model, a.session, AppField()).run { release(); release() }
        assertEquals(listOf("a resize 1042x969", "a stop", "a unbind"), calls)
    }

    /** An Android Auto screen is told what covers it and of the night before there is anything to start, so it starts that way. */
    @Test
    fun whatAScreenIsToldBeforeItsStartComesBeforeIt() {
        val a = Screen("a")
        a.session.covered(320, 90)
        a.session.night(true)
        a.show()
        a.session.type(Typing.Text("q"))
        a.session.type(Typing.Backspace)
        a.session.covered(0, 90)
        assertEquals(listOf("a covered 320,90", "a night true", "a connect a", "a keyboardInCar true", "a start 800x480",
            "a type Text(text=q)", "a type Backspace", "a covered 0,90"), calls)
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
        a.session.touch(100, 100, MotionEvent.ACTION_DOWN, listOf(Finger(0, 0f, 0f)))
        for (t in 101L..105L) a.session.touch(100, t, MotionEvent.ACTION_MOVE, listOf(Finger(0, 0f, 0f)))
        a.session.key(106, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)
        a.session.touch(100, 107, MotionEvent.ACTION_MOVE, listOf(Finger(0, 0f, 0f)))
        a.session.touch(100, 108, MotionEvent.ACTION_UP, listOf(Finger(0, 0f, 0f)))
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
        for (t in 101L..103L) a.session.touch(100, t, MotionEvent.ACTION_MOVE, listOf(Finger(0, 0f, 0f)))
        assertEquals(listOf("a touch 2@101", "a touch 2@102", "a touch 2@103"), calls)
    }

    @Test(timeout = 10_000)
    fun aHungStartDoesNotBlockQueueingARelease() {
        val worker = Executors.newSingleThreadExecutor()
        val a = Screen("a", SerialQueue(worker))
        val startMayEnd = CountDownLatch(1).also { a.helper.startMayEnd = it }
        try {
            a.show()
            assertTrue(a.helper.startBegan.await(5, TimeUnit.SECONDS))
            // Returns while the start still hangs, and nothing is asked of the helper beside it.
            a.session.release()
            assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480"), calls.toList())
        } finally {
            startMayEnd.countDown()
        }
        worker.shutdown()
        assertTrue(worker.awaitTermination(5, TimeUnit.SECONDS))
        assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480", "a stop", "a unbind"), calls.toList())
    }

    @Test(timeout = 10_000)
    fun aHungStopIsCutOffAndTheHelperIsUnboundAllTheSame() {
        val transport = FakeTransport(answerOnBind = FakeService("a"))
        val a = Screen("a", stopTimeoutMs = 50, transport = { transport })
        val stopMayEnd = CountDownLatch(1).also { a.helper.stopMayEnd = it }
        try {
            a.show()
            a.session.release()
            assertEquals(listOf("a stop", "a unbind"), calls.takeLast(2))
            assertEquals(1, transport.unbinds.get())
        } finally {
            stopMayEnd.countDown()
        }
    }

    /** A drive took the surface while the app started: the helper goes in the start's own turn, and the next surface binds a new one. */
    @Test
    fun aSurfaceThatWentDuringItsStartHasItsHelperLetGoAndTheNextOneStartsAgain() {
        val a = Screen("a")
        a.helper.duringStart = { a.model.send(LaunchEvent.SurfaceGone) }
        a.show()
        assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480", "a stop", "a unbind"), calls)
        assertEquals(emptyList<Boolean>(), a.started)
        assertFalse(a.session.connected)

        calls.clear()
        a.helper.duringStart = {}
        a.show()
        assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480"), calls)
        assertEquals(listOf(true), a.started)
    }

    @Test(timeout = 10_000)
    fun aHelperBeingLetGoTakesNoTouchAndIsUnboundWhenItsStopHangs() {
        val a = Screen("a", stopTimeoutMs = 500)
        val stopMayEnd = CountDownLatch(1).also { a.helper.stopMayEnd = it }
        val connectedDuringStop = AtomicReference<Boolean>()
        val asked = CountDownLatch(1)
        a.helper.duringStart = { a.model.send(LaunchEvent.SurfaceGone) }
        a.helper.duringStop = {
            connectedDuringStop.set(a.session.connected)
            a.tap(10)
            asked.countDown()
        }
        try {
            a.show()
            assertTrue(asked.await(5, TimeUnit.SECONDS))
            assertEquals(false, connectedDuringStop.get())
            assertEquals(listOf("a connect a", "a keyboardInCar true", "a start 800x480", "a stop", "a unbind"), calls.toList())
        } finally {
            stopMayEnd.countDown()
        }
    }

    /**
     * Shizuku's one helper per tag: a release that ran after the reopen's bind would remove the
     * new helper. On real threads, with the old stop held: a queue per screen would let the new
     * one connect meanwhile.
     */
    @Test(timeout = 10_000)
    fun aReopenOnTheSameKeyConnectsOnlyAfterTheOldReleaseRan() {
        val shizuku = FakeUserServices()
        val pool = Executors.newCachedThreadPool()
        val queues = HelperQueues(pool)
        assertSame(queues.of(KEY), queues.of(KEY))
        val old = Screen("old", queues.of(KEY), stopTimeoutMs = 60_000) { shizuku.transport("launch") }
        val new = Screen("new", queues.of(KEY)) { shizuku.transport("launch") }
        val stopBegan = CountDownLatch(1)
        val stopMayEnd = CountDownLatch(1).also { old.helper.stopMayEnd = it }
        old.helper.duringStop = stopBegan::countDown
        val oldStart = listOf("old connect launch#1", "old keyboardInCar true", "old start 800x480")
        try {
            old.show()
            assertTrue(old.helper.startBegan.await(5, TimeUnit.SECONDS))
            old.session.release()
            new.show()
            assertTrue(stopBegan.await(5, TimeUnit.SECONDS))
            // The old screen's stop hangs: the new one's turn has not come.
            assertFalse(new.helper.startBegan.await(200, TimeUnit.MILLISECONDS))
            assertEquals(oldStart + "old stop", calls.toList())
        } finally {
            stopMayEnd.countDown()
        }
        assertTrue(new.helper.startBegan.await(5, TimeUnit.SECONDS))
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))

        assertEquals(
            oldStart + listOf("old stop", "old unbind", "new connect launch#2", "new keyboardInCar true", "new start 800x480"),
            calls.toList(),
        )
        assertTrue(new.session.connected)
        assertEquals(listOf(true), new.started)
    }

    /** A helper that never answers its bind: the screen closed on "Starting" does not keep the reopened one waiting for it. */
    @Test(timeout = 10_000)
    fun aReleaseGivesUpAConnectStillWaitingAndTheReopenConnectsAtOnce() {
        val pool = Executors.newCachedThreadPool()
        val queues = HelperQueues(pool)
        val silent = FakeTransport()
        val bound = CountDownLatch(1)
        silent.afterBind = bound::countDown
        val old = Screen("old", queues.of(KEY), transport = { silent })
        old.helper.connectTimeoutMs = 60_000
        old.show()
        assertTrue(bound.await(5, TimeUnit.SECONDS))

        old.model.send(LaunchEvent.Disposed)
        old.session.release()
        val new = Screen("new", queues.of(KEY))
        new.show()
        assertTrue(new.helper.startBegan.await(5, TimeUnit.SECONDS))
        pool.shutdown()
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))

        // The old screen's two unbinds find nothing left: the stale surface's, then the release's.
        assertEquals(
            listOf("old connect null", "old unbind", "old unbind", "new connect new", "new keyboardInCar true", "new start 800x480"),
            calls.toList(),
        )
        assertEquals(1, silent.unbinds.get())
        assertEquals(emptyList<Boolean>(), old.started)
    }

    @Test
    fun aReleaseLeavesABoundHelperForItsStop() {
        val queue = Held()
        val a = Screen("a", queue)
        a.show()
        queue.run()
        calls.clear()
        a.session.release()
        assertFalse(a.session.connected)
        assertTrue(a.helper.connected)
        queue.run()
        assertEquals(listOf("a stop", "a unbind"), calls)
    }

    @Test
    fun aHelperThatDiesIsToldUntilTheRelease() {
        val queue = Held()
        val transports = ArrayList<FakeTransport>()
        val a = Screen("a", queue) { FakeTransport(answerOnBind = FakeService("a")).also { transports += it } }
        a.show()
        queue.run()
        transports.last().death!!.invoke()
        assertEquals(1, a.died)

        a.show()
        queue.run()
        a.session.release()
        calls.clear()
        // The release has not had its turn, so the helper is still bound and its death still heard.
        transports.last().death!!.invoke()
        assertEquals(listOf("a died"), calls)
        assertEquals(1, a.died)
    }

    @Test(timeout = 10_000)
    fun twoKeysDoNotWaitForEachOther() {
        val pool = Executors.newCachedThreadPool()
        val queues = HelperQueues(pool)
        val a = Screen("a", queues.of("launch:a"))
        val b = Screen("b", queues.of("launch:b"))
        val startMayEnd = CountDownLatch(1).also { a.helper.startMayEnd = it }
        try {
            a.show()
            assertTrue(a.helper.startBegan.await(5, TimeUnit.SECONDS))
            b.show()
            assertTrue(b.helper.startBegan.await(5, TimeUnit.SECONDS))
        } finally {
            startMayEnd.countDown()
        }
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
    fun anAppThatHadLeftItsDisplayIsLogged() {
        val a = Screen("a")
        a.show(resumeAfterDrive = true)
        a.show(resumeAfterDrive = true)
        assertEquals(emptyList<String>(), a.logged)
        a.helper.leftDisplay = true
        a.show(resumeAfterDrive = true)
        assertEquals(listOf("launched app: org.example had left the car's screen, opened there again"), a.logged)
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
        const val KEY = "launch:org.example"
    }
}
