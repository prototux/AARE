package net.prototux.aare.privileged

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import net.prototux.aare.launch.AppLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private typealias Service = FakeService

/** The binding's states with a fake transport: answers, timeouts, late answers, deaths and releases. */
class HelperBindingTest {
    private val helper = Service("helper")

    @Test fun answersAtOnceLikeRoot() {
        val t = FakeTransport(answerOnBind = helper)
        val b = HelperBinding(t)
        assertSame(helper, b.connect(1_000))
        assertEquals(HelperBinding.State.BOUND, b.currentState)
        assertSame(helper, b.current)
    }

    @Test fun answersLaterLikeShizuku() {
        val t = FakeTransport()
        val b = HelperBinding(t)
        val pool = Executors.newSingleThreadExecutor()
        val got = pool.submit<Service?> { b.connect(5_000) }
        while (t.sink == null) Thread.sleep(1)
        t.sink!!.connected(helper)
        assertSame(helper, got.get(5, TimeUnit.SECONDS))
        pool.shutdown()
    }

    @Test fun noAnswerInTimeIsNullAndReleaseStillUnbinds() {
        val t = FakeTransport()
        val b = HelperBinding(t)
        val start = System.nanoTime()
        assertNull(b.connect(50))
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start) >= 50)
        assertEquals(HelperBinding.State.BINDING, b.currentState)
        b.release()
        assertEquals(1, t.unbinds.get())
    }

    @Test fun anAnswerWithoutServiceIsNull() {
        val t = FakeTransport()
        val b = HelperBinding(t)
        Thread { while (t.sink == null) Thread.sleep(1); t.sink!!.connected(null) }.start()
        assertNull(b.connect(5_000))
        assertEquals(HelperBinding.State.DEAD, b.currentState)
    }

    @Test fun aBindThatThrowsIsNullAndNothingToUnbind() {
        val t = FakeTransport(throwOnBind = true)
        val b = HelperBinding(t)
        assertNull(b.connect(1_000))
        assertTrue(b.bindError is IllegalStateException)
        b.release()
        assertEquals(0, t.unbinds.get())
    }

    @Test fun lateAnswerAfterReleaseIsIgnoredAndEnded() {
        val t = FakeTransport()
        val b = HelperBinding(t)
        assertNull(b.connect(10))
        b.release()
        t.sink!!.connected(helper)
        assertNull(b.current)
        assertEquals(HelperBinding.State.RELEASED, b.currentState)
        // Once by release, once more for the late helper (a root one would still be running).
        assertEquals(2, t.unbinds.get())
        assertEquals(null, t.death)
    }

    @Test fun releaseWakesAWaitingConnect() {
        val t = FakeTransport()
        val b = HelperBinding(t)
        val waiting = CountDownLatch(1)
        val result = arrayOfNulls<Any>(1)
        val th = Thread { waiting.countDown(); result[0] = b.connect(10_000) ?: "none" }.apply { start() }
        waiting.await()
        while (t.sink == null) Thread.sleep(1)
        b.release()
        th.join(2_000)
        assertEquals("none", result[0])
    }

    @Test fun deathIsReportedOnceAndClearsTheHelper() {
        val t = FakeTransport(answerOnBind = helper)
        val deaths = AtomicInteger()
        val b = HelperBinding(t) { deaths.incrementAndGet() }
        b.connect(1_000)
        t.death!!()
        t.sink!!.disconnected()
        assertEquals(1, deaths.get())
        assertNull(b.current)
        assertEquals(HelperBinding.State.DEAD, b.currentState)
        assertNull(b.connect(1_000))
        b.release()
        assertEquals(1, t.unbinds.get())
    }

    @Test fun disconnectAloneCountsAsDeath() {
        val t = FakeTransport(answerOnBind = helper)
        val deaths = AtomicInteger()
        val b = HelperBinding(t) { deaths.incrementAndGet() }
        b.connect(1_000)
        t.sink!!.disconnected()
        assertEquals(1, deaths.get())
    }

    @Test fun alreadyDeadWhenWatched() {
        val t = FakeTransport(answerOnBind = helper).apply { deadAlready = true }
        val deaths = AtomicInteger()
        val b = HelperBinding(t) { deaths.incrementAndGet() }
        assertNull(b.connect(1_000))
        assertEquals(1, deaths.get())
    }

    @Test fun noDeathAfterRelease() {
        val t = FakeTransport(answerOnBind = helper)
        val deaths = AtomicInteger()
        val b = HelperBinding(t) { deaths.incrementAndGet() }
        b.connect(1_000)
        b.release()
        // Unbinding with remove ends the helper's process, which is no failure.
        t.death!!()
        t.sink!!.disconnected()
        assertEquals(0, deaths.get())
        assertEquals(1, t.unwatches.get())
    }

    @Test fun doubleReleaseUnbindsOnce() {
        val t = FakeTransport(answerOnBind = helper)
        val b = HelperBinding(t)
        b.connect(1_000)
        b.release()
        b.release()
        assertEquals(1, t.unbinds.get())
        assertEquals(1, t.unwatches.get())
    }

    @Test fun releaseBeforeConnectUnbindsNothing() {
        val t = FakeTransport(answerOnBind = helper)
        val b = HelperBinding(t)
        b.release()
        assertNull(b.connect(1_000))
        assertEquals(0, t.binds.get())
        assertEquals(0, t.unbinds.get())
    }

    @Test fun concurrentConnectsShareOneBind() {
        val t = FakeTransport()
        val b = HelperBinding(t)
        val pool = Executors.newFixedThreadPool(3)
        val results = (1..3).map { pool.submit<Service?> { b.connect(5_000) } }
        while (t.sink == null) Thread.sleep(1)
        t.sink!!.connected(helper)
        results.forEach { assertSame(helper, it.get(5, TimeUnit.SECONDS)) }
        assertEquals(1, t.binds.get())
        pool.shutdown()
    }

    @Test fun aSecondAnswerDoesNotReplaceTheFirst() {
        val t = FakeTransport(answerOnBind = helper)
        val b = HelperBinding(t)
        b.connect(1_000)
        t.sink!!.connected(Service("other"))
        assertSame(helper, b.current)
    }

    // What a launched app's screen met when another one, on the same tag, was released after it bound.
    // Pins the fake's one helper per tag and the binding's answer to its end, not which tag a launcher uses.
    @Test fun twoBindingsOfOneTagShareTheHelperAndItsEnd() {
        val services = FakeUserServices()
        val deaths = AtomicInteger()
        val first = HelperBinding(services.transport("launch"))
        val second = HelperBinding(services.transport("launch")) { deaths.incrementAndGet() }
        assertSame(first.connect(1_000), second.connect(1_000))
        first.release()
        assertNull(second.current)
        assertEquals(HelperBinding.State.DEAD, second.currentState)
        assertEquals(1, deaths.get())
    }

    @Test fun aLauncherReleasedLeavesAnotherAppsBound() {
        val services = FakeUserServices()
        val deaths = AtomicInteger()
        fun binding(key: String) = HelperBinding(services.transport(AppLauncher.helperName(key))) { deaths.incrementAndGet() }
        val first = binding(AppLauncher.appKey("a.b_c"))
        val second = binding(AppLauncher.appKey("a_b.c"))
        val video = binding(AppLauncher.videoKey("a.b_c"))
        val helpers = listOf(first, second, video).map { it.connect(1_000) }
        assertEquals(3, helpers.toSet().size)
        first.release()
        assertSame(helpers[1], second.current)
        assertEquals(HelperBinding.State.BOUND, second.currentState)
        assertSame(helpers[2], video.current)
        assertEquals(HelperBinding.State.BOUND, video.currentState)
        assertEquals(0, deaths.get())
    }
}
