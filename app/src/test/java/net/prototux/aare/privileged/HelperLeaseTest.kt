package net.prototux.aare.privileged

import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lease's sharing rule with fake transports: one bind per helper, and a dead helper is replaced. */
class HelperLeaseTest {
    private val transports = CopyOnWriteArrayList<FakeTransport>()
    private val failed = Collections.synchronizedList(mutableListOf<HelperBinding<FakeService>>())

    /** A lease whose n-th bind uses the n-th of [made] (the last one again after that). */
    private fun lease(vararg made: () -> FakeTransport, timeoutMs: Long = 1_000, available: () -> Boolean = { true }) =
        HelperLease<Unit, FakeService>(
            newBinding = {
                val t = made[minOf(transports.size, made.size - 1)]()
                transports += t
                HelperBinding(t)
            },
            timeoutMs = timeoutMs,
            available = { available() },
            onFailed = { failed += it },
        )

    private fun answering(name: String): () -> FakeTransport = { FakeTransport(answerOnBind = FakeService(name)) }

    /** A helper that answers its bind without a service. */
    private val answeringNull: () -> FakeTransport = {
        FakeTransport().also { t -> t.afterBind = { t.sink!!.connected(null) } }
    }

    /** The sink of the [n]-th bind, once that bind has started. */
    private fun awaitSink(n: Int = 0): HelperTransport.Sink<FakeService> {
        while (transports.getOrNull(n)?.sink == null) Thread.sleep(1)
        return transports[n].sink!!
    }

    /** Waits until [n] users hold or wait for [l]'s helper; fails if they never overlap. */
    private fun awaitUsers(l: HelperLease<Unit, FakeService>, n: Int) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (l.userCount != n) {
            assertTrue("never $n users at once", System.nanoTime() < deadline)
            Thread.sleep(1)
        }
    }

    @Test fun twoAcquiresShareOneBind() {
        val l = lease(answering("a"))
        val first = l.acquire(Unit)
        assertSame(first, l.acquire(Unit))
        assertEquals(1, transports.size)
        assertEquals(1, transports[0].binds.get())
        assertEquals(2, l.userCount)
    }

    @Test fun theLastReleaseUnbindsOnce() {
        val l = lease(answering("a"))
        val s = l.acquire(Unit)!!
        l.acquire(Unit)
        l.release(s)
        assertEquals(0, transports[0].unbinds.get())
        l.release(s)
        l.release(s)
        assertEquals(1, transports[0].unbinds.get())
        assertEquals(0, l.userCount)
    }

    /** A lease that keeps its helper for a while, and what it does when that is over, in [over]. */
    private fun lingering(over: MutableList<() -> Unit>, vararg made: () -> FakeTransport) = HelperLease<Unit, FakeService>(
        newBinding = { val t = made[minOf(transports.size, made.size - 1)](); transports += t; HelperBinding(t) },
        timeoutMs = 100, lingerMs = 5_000, later = { _, action -> over += action },
    )

    @Test fun aHelperKeptForAWhileIsThereForTheNextUser() {
        val over = mutableListOf<() -> Unit>()
        val l = lingering(over, answering("a"), answering("b"))
        val s = l.acquire(Unit)!!
        l.release(s)
        assertEquals("not yet", 0, transports[0].unbinds.get())
        assertSame("the same one", s, l.acquire(Unit))
        over.removeAt(0)()
        assertEquals("in use again", 0, transports[0].unbinds.get())
        l.release(s)
        l.acquire(Unit); l.release(s)
        over.removeAt(0)()
        assertEquals("a user came and went since", 0, transports[0].unbinds.get())
        over.removeAt(0)()
        assertEquals(1, transports[0].unbinds.get())
        assertEquals("b", l.acquire(Unit)!!.name)
    }

    @Test fun aHelperThatNeverCameIsNotKept() {
        val over = mutableListOf<() -> Unit>()
        val l = lingering(over, { FakeTransport() })
        assertNull(l.acquire(Unit))
        assertEquals(1, transports[0].unbinds.get())
        assertTrue(over.isEmpty())
    }

    @Test fun eachBindingHasATagOfItsOwn() {
        assertEquals(100, List(100) { ShizukuHelper.newTag() }.toSet().size)
    }

    @Test fun acquireAfterTheLastReleaseBindsAgain() {
        val l = lease(answering("a"), answering("b"))
        l.release(l.acquire(Unit)!!)
        assertEquals("b", l.acquire(Unit)!!.name)
        assertEquals(1, l.userCount)
    }

    @Test fun aDeadHelperIsReplacedWhileItsUsersStillHoldIt() {
        val l = lease(answering("a"), answering("b"))
        val old = l.acquire(Unit)!!
        l.acquire(Unit)
        transports[0].death!!()
        val new = l.acquire(Unit)
        assertEquals(2, transports.size)
        assertEquals("b", new!!.name)
        assertNotSame(old, new)
        // The dead helper's binding is let go as it is replaced.
        assertEquals(1, transports[0].unbinds.get())
        assertEquals(1, l.userCount)
    }

    @Test fun lateReleasesOfTheDeadHelperDoNotCountAgainstTheNewOne() {
        val l = lease(answering("a"), answering("b"))
        val old = l.acquire(Unit)!!
        l.acquire(Unit)
        transports[0].death!!()
        val new = l.acquire(Unit)!!
        l.release(old)
        l.release(old)
        assertEquals(1, l.userCount)
        assertEquals(0, transports[1].unbinds.get())
        assertSame(new, l.acquire(Unit))
    }

    @Test fun lateReleasesDuringTheNewBindDoNotCountAgainstIt() {
        val l = lease(answering("a"), { FakeTransport() }, timeoutMs = 5_000)
        val old = l.acquire(Unit)!!
        l.acquire(Unit)
        transports[0].death!!()
        val pool = Executors.newSingleThreadExecutor()
        val pending = pool.submit<FakeService?> { l.acquire(Unit) }
        val sink = awaitSink(1)
        l.release(old)
        l.release(old)
        assertEquals(1, l.userCount)
        assertEquals(0, transports[1].unbinds.get())
        val new = FakeService("b")
        sink.connected(new)
        assertSame(new, pending.get(5, TimeUnit.SECONDS))
        assertEquals(1, l.userCount)
        pool.shutdown()
    }

    @Test fun aHelperReplacedDuringAnAcquireLeavesTheNewCountAlone() {
        lateinit var l: HelperLease<Unit, FakeService>
        var inner: FakeService? = null
        // The helper answers, dies and is replaced by another user, all before the first acquire is back.
        val dying = {
            FakeTransport(answerOnBind = FakeService("a")).also { t ->
                t.afterBind = { t.death!!(); inner = l.acquire(Unit) }
            }
        }
        l = lease(dying, answering("b"))
        assertNull(l.acquire(Unit))
        assertEquals("b", inner!!.name)
        assertEquals(1, l.userCount)
        assertEquals(1, failed.size)
        assertEquals(1, transports[0].unbinds.get())
        assertEquals(0, transports[1].unbinds.get())
    }

    @Test fun usersOfAHelperThatDiesAsItAnswersEachDropOnce() {
        val l = lease({ FakeTransport().also { it.deadAlready = true } }, timeoutMs = 5_000)
        val pool = Executors.newFixedThreadPool(2)
        val results = (1..2).map { pool.submit<FakeService?> { l.acquire(Unit) } }
        val sink = awaitSink()
        awaitUsers(l, 2)
        sink.connected(FakeService("a"))
        results.forEach { assertNull(it.get(5, TimeUnit.SECONDS)) }
        assertEquals(0, l.userCount)
        assertEquals(1, transports.size)
        assertEquals(1, transports[0].unbinds.get())
        assertEquals(2, failed.size)
        pool.shutdown()
    }

    @Test fun aDeadHelperIsUnboundByItsLastReleaseWhenNobodyAskedAgain() {
        val l = lease(answering("a"))
        val s = l.acquire(Unit)!!
        l.acquire(Unit)
        transports[0].death!!()
        l.release(s)
        assertEquals(0, transports[0].unbinds.get())
        l.release(s)
        assertEquals(1, transports[0].unbinds.get())
        assertEquals(0, l.userCount)
    }

    @Test fun aBindTimeoutIsNullAndLeavesNoUser() {
        val l = lease({ FakeTransport() }, timeoutMs = 50)
        assertNull(l.acquire(Unit))
        assertEquals(0, l.userCount)
        assertEquals(1, transports[0].unbinds.get())
        assertEquals(1, failed.size)
    }

    @Test fun aReplacementThatTimesOutIsLetGoAndLeavesNoUser() {
        val l = lease(answering("a"), { FakeTransport() }, answering("c"), timeoutMs = 50)
        val old = l.acquire(Unit)!!
        transports[0].death!!()
        assertNull(l.acquire(Unit))
        l.release(old)
        assertEquals(0, l.userCount)
        // The rebind that never connected is unbound by the timeout, so the next one starts clean.
        assertEquals(1, transports[0].unbinds.get())
        assertEquals(1, transports[1].unbinds.get())
        assertEquals(1, failed.size)
        assertEquals("c", l.acquire(Unit)!!.name)
        assertEquals(3, transports.size)
    }

    @Test fun aBindThatThrowsIsNullAndTheNextAcquireBindsAgain() {
        val l = lease({ FakeTransport(throwOnBind = true) }, answering("b"))
        assertNull(l.acquire(Unit))
        assertEquals(0, l.userCount)
        assertEquals(0, transports[0].unbinds.get())
        assertEquals("b", l.acquire(Unit)!!.name)
        assertEquals(2, transports.size)
        assertEquals(1, l.userCount)
    }

    @Test fun anAnswerWithoutServiceIsNullAndTheNextAcquireBindsAgain() {
        val l = lease(answeringNull, answering("b"))
        assertNull(l.acquire(Unit))
        assertEquals(0, l.userCount)
        assertEquals("b", l.acquire(Unit)!!.name)
    }

    @Test fun concurrentAcquiresDuringABindGetTheSameService() {
        val l = lease({ FakeTransport() }, timeoutMs = 5_000)
        val pool = Executors.newFixedThreadPool(3)
        val results = (1..3).map { pool.submit<FakeService?> { l.acquire(Unit) } }
        val sink = awaitSink()
        awaitUsers(l, 3)
        val helper = FakeService("a")
        sink.connected(helper)
        results.forEach { assertSame(helper, it.get(5, TimeUnit.SECONDS)) }
        assertEquals(1, transports.size)
        assertEquals(1, transports[0].binds.get())
        assertEquals(3, l.userCount)
        pool.shutdown()
    }

    @Test fun concurrentAcquiresThatTimeOutUnbindOnce() {
        val l = lease({ FakeTransport() }, timeoutMs = 500)
        val pool = Executors.newFixedThreadPool(2)
        val results = (1..2).map { pool.submit<FakeService?> { l.acquire(Unit) } }
        awaitUsers(l, 2)
        results.forEach { assertNull(it.get(5, TimeUnit.SECONDS)) }
        assertEquals(0, l.userCount)
        assertEquals(1, transports.size)
        assertEquals(1, transports[0].unbinds.get())
        assertEquals(2, failed.size)
        pool.shutdown()
    }

    @Test fun notAvailableIsNullWithoutBinding() {
        val l = lease(answering("a"), available = { false })
        assertNull(l.acquire(Unit))
        assertEquals(0, transports.size)
        assertEquals(0, l.userCount)
        assertEquals(0, failed.size)
    }

    @Test fun aReleaseOfAnotherServiceIsIgnored() {
        val l = lease(answering("a"))
        l.acquire(Unit)
        l.release(FakeService("a"))
        assertEquals(1, l.userCount)
        assertEquals(0, transports[0].unbinds.get())
    }
}
