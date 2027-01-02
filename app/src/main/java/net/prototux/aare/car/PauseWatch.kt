package net.prototux.aare.car

import android.os.SystemClock
import net.prototux.aare.DiagLog
import java.util.Locale

/**
 * Notes in the connection log when the phone stops AARE for a moment. Some phones freeze background
 * apps while they animate (Samsung: about a second at each unlock or app launch): no code of AARE's
 * runs, so a skip in the car's sound leaves nothing in the log. A thread that only sleeps
 * [TICK_MS] at a time sees it afterwards, by waking far too late. It also tells such a skip from
 * a stalled link to the car, on any make of phone.
 */
class PauseWatch(private val sounding: () -> Boolean) {
    private var thread: Thread? = null

    fun start() {
        if (thread != null) return
        thread = Thread({
            val pauses = Pauses()
            // uptimeMillis stands still while the phone sleeps, which isn't a freeze.
            var last = SystemClock.uptimeMillis()
            try {
                while (true) {
                    Thread.sleep(TICK_MS)
                    val now = SystemClock.uptimeMillis()
                    pauses.woke(now - last, sounding())?.let(DiagLog::add)
                    last = now
                }
            } catch (_: InterruptedException) {
                pauses.summary()?.let(DiagLog::add)
            }
        }, "aare-pause-watch").apply { isDaemon = true; start() }
    }

    fun stop() {
        thread?.interrupt()
        thread = null
    }

    /** One session's pauses: what to log about them. */
    internal class Pauses {
        private var count = 0
        private var withSound = 0
        private var longest = 0L

        /** The thread woke [afterMs] after the last time: the line to log, if that was a pause. */
        fun woke(afterMs: Long, sound: Boolean): String? {
            val paused = afterMs - TICK_MS
            if (paused < PAUSE_MS) return null
            count++
            if (sound) withSound++
            longest = maxOf(longest, paused)
            if (count > MAX_LOGGED) return null
            return "AARE stood still for about ${seconds(paused)} s (paused by the phone, or the phone very busy)" + if (sound) ", while the car had sound" else ""
        }

        /** The session's end, when there were pauses. */
        fun summary(): String? = if (count == 0) null
            else "AARE stood still $count times ($withSound while the car had sound), the longest about ${seconds(longest)} s"

        private fun seconds(ms: Long) = String.format(Locale.US, "%.1f", ms / 1000.0)
    }

    companion object {
        internal const val TICK_MS = 250L
        /** Shorter ones are a busy phone, and the car's buffer covers them. */
        internal const val PAUSE_MS = 500L
        /** Lines per session; the rest are only in the summary. */
        internal const val MAX_LOGGED = 20
    }
}
