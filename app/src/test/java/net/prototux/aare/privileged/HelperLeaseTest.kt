package net.prototux.aare.privileged

import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** The lease's sharing rule with fake transports: one bind per helper, and a dead helper is replaced. */
class HelperLeaseTest {
    private val transports = mutableListOf<FakeTransport>()
    private val failed = Collections.synchronizedList(mutableListOf<HelperBinding<FakeService>>())

    /** A lease whose n-th bind uses the n-th of [made] (the last one again after that). */
    private fun lease(vararg made: () -> FakeTransport, timeoutMs: Long = 1_000, available: () -> Boolean = { true }) =
        HelperLease<Unit, FakeService>(
            newBinding = {
                val t = made[minOf(transports.size, made.size - 1)]()
                synchronized(transports) { transports += t }
                HelperBinding(t)
            },
            timeoutMs = timeoutMs,
            available = { available() },
            onFailed = { failed += it },
        )

    private fun answering(name: String): () -> FakeTransport = { FakeTransport(answerOnBind = FakeService(name)) }

    private fun awaitSink(): HelperTransport.Sink<FakeService> {
        while (synchronized(transports) { transports.firstOrNull()?.sink } == null) Thread.sleep(1)
        return transports[0].sink!!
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

    @Test fun aReplacementThatTimesOutLeavesNoUser() {
        val l = lease(answering("a"), { FakeTransport() }, timeoutMs = 50)
        val old = l.acquire(Unit)!!
        transports[0].death!!()
        assertNull(l.acquire(Unit))
        l.release(old)
        assertEquals(0, l.userCount)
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
        val l = lease({ FakeTransport().also { t -> Thread { while (t.sink == null) Thread.sleep(1); t.sink!!.connected(null) }.start() } }, answering("b"))
        assertNull(l.acquire(Unit))
        assertEquals(0, l.userCount)
        assertEquals("b", l.acquire(Unit)!!.name)
    }

    @Test fun concurrentAcquiresDuringABindGetTheSameService() {
        val l = lease({ FakeTransport() }, timeoutMs = 5_000)
        val pool = Executors.newFixedThreadPool(3)
        val results = (1..3).map { pool.submit<FakeService?> { l.acquire(Unit) } }
        val sink = awaitSink()
        while (l.userCount < 3) Thread.sleep(1)
        val helper = FakeService("a")
        sink.connected(helper)
        results.forEach { assertSame(helper, it.get(5, TimeUnit.SECONDS)) }
        assertEquals(1, transports.size)
        assertEquals(1, transports[0].binds.get())
        assertEquals(3, l.userCount)
        pool.shutdown()
    }

    @Test fun concurrentAcquiresThatTimeOutUnbindOnce() {
        val l = lease({ FakeTransport() }, timeoutMs = 100)
        val pool = Executors.newFixedThreadPool(2)
        val results = (1..2).map { pool.submit<FakeService?> { l.acquire(Unit) } }
        results.forEach { assertNull(it.get(5, TimeUnit.SECONDS)) }
        assertEquals(0, l.userCount)
        // One bind when they overlapped, two when the first had gone already: each is unbound once.
        transports.forEach { assertEquals(1, it.unbinds.get()) }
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
