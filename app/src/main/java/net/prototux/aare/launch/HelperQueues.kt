package net.prototux.aare.launch

import android.util.Log
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Runs what it is given one at a time, in the order given, on [executor]'s threads. */
internal class SerialQueue(private val executor: Executor) : Executor {
    private val tasks = ArrayDeque<Runnable>()
    /** Whether a [drain] is running or on its way: guarded by [tasks]. */
    private var draining = false

    override fun execute(task: Runnable) {
        synchronized(tasks) {
            tasks += task
            if (draining) return
            draining = true
        }
        executor.execute(::drain)
    }

    private fun drain() {
        while (true) {
            val task = synchronized(tasks) { tasks.removeFirstOrNull() ?: run { draining = false; return } }
            // One call that throws must not end the queue: its key would never get another.
            runCatching { task.run() }.onFailure { Log.w(TAG, "a queued call failed", it) }
        }
    }

    private companion object {
        const val TAG = "AareHelperQueue"
    }
}

/**
 * One [SerialQueue] per helper key. Every screen of one key shares its queue, so what a screen
 * that closed still has to do (stop its display, unbind) is done before the next screen of that
 * key binds: over Shizuku both name the same helper, and an unbind that came late would remove the
 * new screen's. Two keys never wait for each other.
 */
internal class HelperQueues(private val executor: Executor) {
    private val queues = HashMap<String, SerialQueue>()

    /** The queue of [key]'s helper: the same one at each call. Kept for good, as an app's key is. */
    @Synchronized
    fun of(key: String): SerialQueue = queues.getOrPut(key) { SerialQueue(executor) }

    companion object {
        /** The process's queues: a thread only while a helper has something to do. */
        val shared = HelperQueues(Executors.newCachedThreadPool { task -> Thread(task, "aare-launch").apply { isDaemon = true } })
    }
}
