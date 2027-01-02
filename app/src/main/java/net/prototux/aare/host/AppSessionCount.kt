package net.prototux.aare.host

import android.os.IBinder

/**
 * How many sessions each app's process was given. The car app library opens a display for every one and
 * never closes it, and Android refuses an app more than 50: it then crashes as its next session starts,
 * in the middle of a route if there is one. Only AARE's own restarts ([TemplateQuirks.mapSizedOnce]) come
 * in such numbers, so those stop at [limit], which leaves room for the sessions of later connections
 * and for those from before AARE itself started, which aren't counted. Main thread.
 */
internal class AppSessionCount(private val limit: Int = 40) {
    /** The sessions of the process [app] lives in. Held on to, or Android wouldn't say when it ends. */
    private class Count(private val app: IBinder) : IBinder.DeathRecipient {
        var sessions = 0
        /** The process ended, and its displays with it. */
        @Volatile var over = runCatching { app.linkToDeath(this, 0) }.isFailure
            private set

        override fun binderDied() { over = true }
    }
    private val counts = HashMap<String, Count>()

    /** [app], the package's car app service, started a session. */
    fun started(packageName: String, app: IBinder) {
        val count = running(packageName) ?: Count(app).also { counts[packageName] = it }
        count.sessions++
    }

    fun mayRestart(packageName: String): Boolean = (running(packageName)?.sessions ?: 0) < limit

    private fun running(packageName: String) = counts[packageName]?.takeUnless { it.over }

    companion object {
        /** Shared by all connections: the main screen's, the cluster's and the next drive's. */
        val shared = AppSessionCount()
    }
}
