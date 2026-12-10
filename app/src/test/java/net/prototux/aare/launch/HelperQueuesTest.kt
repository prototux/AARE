package net.prototux.aare.launch

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** A helper key's queue: one call at a time, in the order asked, whatever the threads under it. */
class HelperQueuesTest {
    private val inline = Executor { it.run() }

    @Test
    fun aKeyHasOneQueueAndTwoKeysHaveTwo() {
        val queues = HelperQueues(inline)
        assertSame(queues.of("launch:a"), queues.of("launch:a"))
        assertNotSame(queues.of("launch:a"), queues.of("launch:b"))
    }

    @Test(timeout = 10_000)
    fun callsFromSeveralThreadsRunOneAtATimeEachThreadsInItsOrder() {
        val pool = Executors.newCachedThreadPool()
        val queue = SerialQueue(pool)
        val ran = Collections.synchronizedList(ArrayList<Pair<Int, Int>>())
        val running = AtomicInteger()
        val most = AtomicInteger()
        val done = CountDownLatch(ASKERS * CALLS)
        val askers = (0 until ASKERS).map { asker ->
            Thread {
                for (call in 0 until CALLS) queue.execute {
                    most.accumulateAndGet(running.incrementAndGet(), ::maxOf)
                    ran += asker to call
                    running.decrementAndGet()
                    done.countDown()
                }
            }.apply { start() }
        }
        askers.forEach { it.join() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        pool.shutdown()

        assertEquals(1, most.get())
        for (asker in 0 until ASKERS) {
            assertEquals((0 until CALLS).toList(), ran.filter { it.first == asker }.map { it.second })
        }
    }

    @Test
    fun aCallAskedFromACallRunsAfterIt() {
        val queue = SerialQueue(inline)
        val ran = ArrayList<String>()
        queue.execute {
            queue.execute { ran += "second" }
            ran += "first"
        }
        assertEquals(listOf("first", "second"), ran)
    }

    @Test
    fun aCallThatThrowsDoesNotStopTheNext() {
        val queue = SerialQueue(inline)
        val ran = ArrayList<String>()
        queue.execute { throw IllegalStateException("a helper call that failed") }
        queue.execute { ran += "next" }
        assertEquals(listOf("next"), ran)
    }

    private companion object {
        const val ASKERS = 4
        const val CALLS = 250
    }
}
