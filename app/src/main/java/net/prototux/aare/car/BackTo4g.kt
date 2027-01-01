package net.prototux.aare.car

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.SystemClock
import android.provider.Settings.Global
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings
import net.prototux.aare.launch.Allow2g
import net.prototux.aare.launch.AppLauncher
import net.prototux.aare.privileged.Privileged

/**
 * "Back to 4G": a phone that loses 4G for a moment (a garage, a tunnel) goes to 2G, and can stay there for a whole drive
 * through streets where 4G works (docs/decisions.md): it looks for a better network only now and then. Turning its 2G off
 * makes it look at once; then 2G is allowed again. Only if chosen (Settings.backTo4g), with Shizuku or root, never during a
 * call. The connection log gets what network the drive has either way.
 *
 * One per car session. Everything runs on one thread, which every session shares: a search always ends with 2G back on,
 * also when its session is over by then. AARE killed in the middle: the SIM is noted (Settings.simWithout2g) and gets it
 * back when AARE starts or a car connects again ([recover]).
 */
class BackTo4g(private val context: Context, private val moving: () -> Boolean) {
    private val settings = Settings(context)
    private val times = SearchTimes()
    private var watch: AutoCloseable? = null
    private var ticks: ScheduledFuture<*>? = null
    private var logged: String? = null

    fun start() {
        if (ticks != null) return
        // The start of AARE may have come before Shizuku's.
        recover(context)
        watch = MobileSignals.watch(context)
        ticks = worker.scheduleWithFixedDelay({ runCatching(::tick) }, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS)
    }

    fun stop() {
        ticks?.cancel(false)
        ticks = null
        // After a search that still runs: it needs to hear of the network it finds.
        watch?.let { w -> worker.execute { w.close() } }
        watch = null
    }

    private fun tick() {
        val signal = MobileSignals.state.value ?: return
        val network = signal.network?.generation ?: if (signal.bars == null) "no SIM" else "no service"
        if (network != logged) DiagLog.add("mobile network: $network" + (signal.network?.let { " (${it.label}, ${signal.bars ?: 0} of 4 bars)" } ?: ""))
        logged = network
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val now = SystemClock.elapsedRealtime()
        if (!times.due(stuck = signal.stuck, moving = moving(), now)) return
        if (!settings.backTo4g || !possible(context)) return
        val sim = SubscriptionManager.getActiveDataSubscriptionId().takeIf { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID } ?: return
        SimPhone(context, settings, sim).use {
            if (it.ready()) NetworkSearch(it, { MobileSignals.state.value }, { Calls.state(context) != TelephonyManager.CALL_STATE_IDLE }).run()
        }
        times.searched(SystemClock.elapsedRealtime())
    }

    /** Whether a search could help now, and harms nothing: the phone's internet is the mobile one, and nobody is on the phone. */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun possible(context: Context): Boolean {
        if (!Privileged.now(context).networkSwitch) return false
        if (Global.getInt(context.contentResolver, Global.AIRPLANE_MODE_ON, 0) != 0) return false
        if (Calls.state(context) != TelephonyManager.CALL_STATE_IDLE) return false
        if (context.getSystemService(AudioManager::class.java)?.mode != AudioManager.MODE_NORMAL) return false
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        if (cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == false) return false
        return runCatching { context.getSystemService(TelephonyManager::class.java).isDataEnabled }.getOrDefault(true)
    }

    /** One SIM of the phone, through the helper. */
    private class SimPhone(context: Context, private val settings: Settings, private val sim: Int) : NetworkSearch.Phone, AutoCloseable {
        private val launcher = AppLauncher(context, AppLauncher.KEY_NETWORK)

        fun ready(): Boolean = launcher.connect()
        override fun allow2g(allow: Boolean): Int? = if (launcher.connect()) launcher.allow2g(sim, allow) else null
        override fun note(without2g: Boolean) { settings.simWithout2g = if (without2g) sim else SubscriptionManager.INVALID_SUBSCRIPTION_ID }
        override fun close() = launcher.release()
    }

    companion object {
        /** Shared by every session, so a search and what follows it keep their order. */
        private val worker = Executors.newSingleThreadScheduledExecutor { Thread(it, "AARE-network").apply { isDaemon = true } }

        private const val TICK_MS = 5_000L

        /** Allows 2G again on the SIM a search that never ended (AARE killed) left without. Off the main thread by itself. */
        fun recover(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
            worker.execute {
                val settings = Settings(context)
                val sim = settings.simWithout2g
                if (sim == SubscriptionManager.INVALID_SUBSCRIPTION_ID) return@execute
                DiagLog.add("mobile network: an earlier search left 2G off, turning it on again")
                if (Privileged.now(context).networkSwitch) SimPhone(context, settings, sim).use { NetworkSearch(it, { null }, { false }).allowAgain() }
                else DiagLog.add(NetworkSearch.STILL_OFF)
            }
        }
    }
}

/** On 2G, or with a SIM and no service at all. */
internal val MobileSignal.stuck: Boolean get() = bars != null && network?.slow != false

/** One search for a better network: 2G off, until there is one or [LONGEST_MS] have passed, and on again. Blocks for as long. */
internal class NetworkSearch(
    private val phone: Phone,
    private val signal: () -> MobileSignal?,
    private val inCall: () -> Boolean,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val sleep: (Long) -> Unit = Thread::sleep,
    private val log: (String) -> Unit = DiagLog::add,
) {
    interface Phone {
        /** Switches the phone's 2G: an [Allow2g] result, or null if the helper is gone and nobody knows. */
        fun allow2g(allow: Boolean): Int?
        /** Remembers, also over AARE's end, that this SIM's 2G is off on AARE's account, or not any more. */
        fun note(without2g: Boolean)
    }

    fun run() {
        val before = signal()?.network
        // Before it is off: AARE may be killed at any moment after.
        phone.note(true)
        var off: Int? = null
        try {
            off = phone.allow2g(false)
            if (off == Allow2g.SWITCHED) {
                val started = clock()
                while (clock() - started < LONGEST_MS && signal()?.stuck != false && !inCall()) sleep(LOOK_MS)
                val found = signal()?.takeIf { !it.stuck }?.network
                val took = "%.1f s".format(java.util.Locale.ROOT, (clock() - started) / 1000f)
                log("mobile network: looked for a better one than ${before?.label ?: "none"}, " + if (found != null) "${found.label} after $took" else "none in $took")
                // The phone settles on the new one before it may choose 2G again.
                if (found != null && !inCall()) sleep(SETTLE_MS)
            } else log("mobile network: stuck on ${before?.label ?: "none"}, and " + if (off == Allow2g.ALREADY) "2G is off in the phone's settings" else "2G can't be turned off here")
        } finally {
            // The user has it off, or it was never touched: not AARE's to turn on.
            if (off == Allow2g.ALREADY || off == Allow2g.FAILED) phone.note(false) else allowAgain()
        }
    }

    fun allowAgain() {
        repeat(TRIES) {
            when (phone.allow2g(true)) {
                Allow2g.SWITCHED, Allow2g.ALREADY -> { phone.note(false); return }
            }
            sleep(AGAIN_MS)
        }
        log(STILL_OFF)
    }

    companion object {
        const val LONGEST_MS = 15_000L
        const val LOOK_MS = 250L
        const val SETTLE_MS = 1_000L
        const val TRIES = 3
        const val AGAIN_MS = 1_000L
        const val STILL_OFF = "mobile network: 2G is still off, AARE can't turn it on again now (the phone's settings can: SIMs, Allow 2G)"
    }
}

/**
 * When to search: [WAITS] after the network went bad, then ever more rarely, as somewhere there is nothing better. Anew once
 * it was good for [GOOD_MS]. A car that stands still gets one search: where it stands nothing changes. One thread.
 */
internal class SearchTimes {
    private var since: Long? = null
    private var goodSince: Long? = null
    private var searches = 0

    fun due(stuck: Boolean, moving: Boolean, now: Long): Boolean {
        if (!stuck) {
            since = null
            val good = goodSince ?: now.also { goodSince = it }
            if (now - good >= GOOD_MS) searches = 0
            return false
        }
        goodSince = null
        val from = since ?: now.also { since = it }
        return now - from >= WAITS[searches.coerceAtMost(WAITS.lastIndex)] && (moving || searches == 0)
    }

    /** A search ended at [now], whatever it found. */
    fun searched(now: Long) {
        searches++
        since = now
    }

    companion object {
        val WAITS = longArrayOf(20_000, 60_000, 120_000, 300_000)
        const val GOOD_MS = 60_000L
    }
}
