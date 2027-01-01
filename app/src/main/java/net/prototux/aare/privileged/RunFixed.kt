package net.prototux.aare.privileged

import android.annotation.SuppressLint
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * How a fixed command ended ([runFixed]).
 */
data class FixedRun(
    /** Its exit code; null if it timed out (and was killed) or never started. */
    val exit: Int?,
    /** What it printed, stdout and stderr together, cut to the cap and trimmed. */
    val output: String,
    /** It was still running at the timeout, so it was killed. */
    val timedOut: Boolean = false,
    /** Why it couldn't start (no such program, not executable); null if it started. */
    val startFailure: IOException? = null,
) {
    /** It ran to the end and exited with 0. */
    val ok: Boolean get() = exit == 0

    /** One line for a log: the exit code, or why there is none. */
    val outcome: String get() = when {
        startFailure != null -> "not started (${startFailure.message})"
        timedOut -> "timed out"
        else -> "exit $exit"
    }
}

/**
 * Runs [argv] (no shell in between: each element is one argument, nothing is expanded) and waits
 * at most [timeoutMs] for it. Its output is read on a thread of its own while it runs, so a chatty
 * command can't fill the pipe and stall, and a silent hung one can't keep the wait from timing
 * out; only the first [maxOutput] bytes are kept. At the timeout it is asked to end, then killed.
 * Its stdin is closed at once: these commands take no input.
 *
 * Plain JVM, nothing of Android's called: the app and the Shizuku and root helper processes use it alike. Blocks
 * for up to [timeoutMs] plus a second; not on the main thread.
 */
fun runFixed(argv: List<String>, timeoutMs: Long, maxOutput: Int = 4096): FixedRun {
    require(argv.isNotEmpty()) { "no command" }
    val process = try {
        ProcessBuilder(argv).redirectErrorStream(true).start()
    } catch (e: IOException) {
        return FixedRun(exit = null, output = "", startFailure = e)
    }
    runCatching { process.outputStream.close() }
    val drain = OutputDrain(process.inputStream, maxOutput, "run-${argv[0].substringAfterLast('/')}")
    val ended = try {
        process.endedWithin(timeoutMs)
    } catch (e: InterruptedException) {
        // Whoever waits wants to stop: end the command as at a timeout, and keep the interrupt.
        Thread.currentThread().interrupt()
        false
    }
    if (!ended) stop(process)
    // The pipe closes with the command; a child it left behind may hold it open, so don't wait long.
    val output = drain.text(if (ended) DRAIN_AFTER_EXIT_MS else DRAIN_AFTER_KILL_MS)
    return if (ended) FixedRun(process.exitValue(), output) else FixedRun(exit = null, output = output, timedOut = true)
}

/** Asks [process] to end (SIGTERM), and kills it (SIGKILL) if it hasn't shortly after. */
private fun stop(process: Process) {
    process.destroy()
    val gone = runCatching { process.endedWithin(STOP_GRACE_MS) }.getOrDefault(false)
    if (!gone) kill(process)
}

@SuppressLint("NewApi") // Android 8+; before it, destroy() above is all there is.
private fun kill(process: Process) {
    try { process.destroyForcibly() } catch (_: NoSuchMethodError) { }
}

/**
 * Waits up to [timeoutMs] for the process to end; true once it has. Process.waitFor with a timeout,
 * which Android has from version 8 on only (and does by looking again and again, like this).
 */
internal fun Process.endedWithin(timeoutMs: Long): Boolean {
    val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (true) {
        try {
            exitValue()
            return true
        } catch (_: IllegalThreadStateException) {
            // Still running.
        }
        val left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
        if (left <= 0) return false
        Thread.sleep(left.coerceAtMost(END_POLL_MS))
    }
}

private const val STOP_GRACE_MS = 500L
private const val END_POLL_MS = 20L
private const val DRAIN_AFTER_EXIT_MS = 1_000L
private const val DRAIN_AFTER_KILL_MS = 500L

/**
 * Reads [input] to its end on a daemon thread, keeping the first [max] bytes and dropping the
 * rest (reading on, so the writer never blocks).
 */
internal class OutputDrain(private val input: InputStream, private val max: Int, name: String) {
    private val kept = ByteArrayOutputStream()
    private val thread = Thread {
        val buf = ByteArray(BUFFER)
        runCatching {
            input.use {
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    synchronized(kept) {
                        val room = max - kept.size()
                        if (room > 0) kept.write(buf, 0, minOf(n, room))
                    }
                }
            }
        }
    }.apply { this.name = name; isDaemon = true; start() }

    /** What was kept, as text, after waiting up to [waitMs] for the end of the stream. */
    fun text(waitMs: Long): String {
        runCatching { thread.join(waitMs) }
        return synchronized(kept) { kept.toString(Charsets.UTF_8.name()) }.trim()
    }

    private companion object {
        const val BUFFER = 8192
    }
}
