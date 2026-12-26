package net.prototux.aare.service

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Process
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import net.prototux.aare.DiagLog
import net.prototux.aare.setup.ShizukuSetupClient
import rikka.shizuku.Shizuku

/**
 * AARE was updated: has Android compile the new version's code at once, where Shizuku allows it. Android itself
 * does it some night on the charger, and until then every screen's first opening on a drive is slow
 * (docs/decisions.md, "Compiled right after an update").
 */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        val pending = goAsync()
        thread(name = "compile", isDaemon = true) {
            val compiled = try { shizukuComes() && ShizukuSetupClient(app).compile() } finally { pending.finish() }
            if (!compiled) return@thread
            // A running process keeps to the code it started with, and this one would stay for days: Android binds
            // the notification listener, and starts AARE again for it. So it ends, once nobody needs it.
            while (inUse()) Thread.sleep(IN_USE_MS)
            DiagLog.add("AARE's new version is compiled: starting again with it")
            Process.killProcess(Process.myPid())
        }
    }

    /** Shizuku answers a moment after AARE's process has started, if it runs at all. */
    private fun shizukuComes(): Boolean {
        val here = CountDownLatch(1)
        val listener = Shizuku.OnBinderReceivedListener { here.countDown() }
        Shizuku.addBinderReceivedListenerSticky(listener)
        return try { here.await(SHIZUKU_MS, TimeUnit.MILLISECONDS) } finally { Shizuku.removeBinderReceivedListener(listener) }
    }

    /** Whether the user has AARE open, or a car is connected or awaited. */
    private fun inUse(): Boolean {
        val me = RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        return me.importance <= RunningAppProcessInfo.IMPORTANCE_FOREGROUND || ProjectionService.state.value.running
    }

    private companion object {
        const val SHIZUKU_MS = 5_000L
        /** How long until the next look at whether AARE is still in use. */
        const val IN_USE_MS = 5 * 60_000L
    }
}
