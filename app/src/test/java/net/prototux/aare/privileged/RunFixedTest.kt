package net.prototux.aare.privileged

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fixed command run with real programs of the build host: its exit, its output, its timeout. */
class RunFixedTest {
    @Test fun printsAndExits() {
        val r = runFixed(listOf("echo", "hello", "car"), timeoutMs = 5_000)
        assertEquals(0, r.exit)
        assertTrue(r.ok)
        assertEquals("hello car", r.output)
        assertFalse(r.timedOut)
        assertNull(r.startFailure)
    }

    @Test fun noShellExpandsTheArguments() {
        val r = runFixed(listOf("echo", "\$HOME;", "*"), timeoutMs = 5_000)
        assertEquals("\$HOME; *", r.output)
    }

    @Test fun aFailureKeepsItsExitCodeAndStderr() {
        val r = runFixed(listOf("sh", "-c", "echo nope >&2; exit 3"), timeoutMs = 5_000)
        assertEquals(3, r.exit)
        assertFalse(r.ok)
        assertEquals("nope", r.output)
    }

    @Test fun aHungCommandIsKilledAtTheTimeout() {
        val started = System.nanoTime()
        val r = runFixed(listOf("sh", "-c", "echo before; sleep 5"), timeoutMs = 300)
        val tookMs = (System.nanoTime() - started) / 1_000_000
        assertTrue(r.timedOut)
        assertNull(r.exit)
        assertEquals("before", r.output)
        assertTrue("took $tookMs ms", tookMs < 3_000)
    }

    @Test fun aSilentHungCommandTimesOutToo() {
        val r = runFixed(listOf("sleep", "5"), timeoutMs = 200)
        assertTrue(r.timedOut)
        assertEquals("", r.output)
    }

    @Test fun aChattyCommandNeitherStallsNorFillsMemory() {
        // About 1 MB, far more than a pipe holds: without the drain it would never exit.
        val r = runFixed(listOf("sh", "-c", "i=0; while [ \$i -lt 20000 ]; do echo 0123456789012345678901234567890123456789012345678; i=\$((i+1)); done"),
            timeoutMs = 20_000, maxOutput = 100)
        assertEquals(0, r.exit)
        assertTrue(r.output.length <= 100)
        assertTrue(r.output.startsWith("0123456789"))
    }

    @Test fun stdinIsClosed() {
        // cat would wait forever on an open stdin.
        val r = runFixed(listOf("cat"), timeoutMs = 5_000)
        assertEquals(0, r.exit)
    }

    @Test fun aMissingProgramDoesNotStart() {
        val r = runFixed(listOf("/nonexistent/aare-no-such-command"), timeoutMs = 5_000)
        assertNull(r.exit)
        assertFalse(r.timedOut)
        assertNotNull(r.startFailure)
        assertTrue(r.outcome.startsWith("not started"))
    }
}
