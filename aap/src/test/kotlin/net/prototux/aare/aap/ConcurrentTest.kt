package net.prototux.aare.aap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread

class ConcurrentTest {
    @Test fun aPromiseWakesTheThreadWaitingForIt() {
        val p = Promise<String>()
        assertFalse(p.isDone)
        thread { Thread.sleep(50); p.complete("joined") }
        assertEquals("joined", p.get(5, TimeUnit.SECONDS))
        assertTrue(p.isDone)
    }

    @Test fun onlyTheFirstAnswerCounts() {
        val p = Promise<Int>()
        p.complete(1)
        p.complete(2)
        p.completeExceptionally(IOException("late"))
        assertEquals(1, p.get(1, TimeUnit.SECONDS))
    }

    @Test fun aFailureComesOutAsTheCause() {
        val why = IOException("link gone")
        val p = Promise<Int>().apply { completeExceptionally(why) }
        assertSame(why, assertThrows(ExecutionException::class.java) { p.get(1, TimeUnit.SECONDS) }.cause)
    }

    @Test fun waitingEnds() {
        assertThrows(TimeoutException::class.java) { Promise<Int>().get(20, TimeUnit.MILLISECONDS) }
    }

    @Test fun theSetTakesEachValueOnce() {
        val s = concurrentSet<String>()
        assertTrue(s.add("a")); assertFalse(s.add("a")); assertTrue(s.remove("a")); assertTrue(s.isEmpty())
    }
}
