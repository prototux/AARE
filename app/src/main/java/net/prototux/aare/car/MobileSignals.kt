package net.prototux.aare.car

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.SignalStrength
import android.telephony.SubscriptionManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

/**
 * The mobile network the phone's data goes through, for whoever [watch]es it: the moment it changes on Android 12 and
 * later, every [POLL_MS] before. With two SIMs, the one that carries the data.
 */
@SuppressLint("MissingPermission") // every call is wrapped: without READ_PHONE_STATE there is no type before Android 12
object MobileSignals {
    private val _state = MutableStateFlow<MobileSignal?>(null)

    /** The last reading; null before the first one, and on a device without telephony. */
    val state: StateFlow<MobileSignal?> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Any()
    private var watchers = 0
    private var following: Job? = null

    /** Keeps [state] current until the returned handle is closed. All who watch share one registration. Any thread. */
    fun watch(context: Context): AutoCloseable {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        synchronized(lock) { if (watchers++ == 0 && telephony != null) following = scope.launch { follow(telephony) } }
        var closed = false
        return AutoCloseable {
            synchronized(lock) {
                if (closed) return@AutoCloseable
                closed = true
                if (--watchers == 0) { following?.cancel(); following = null }
            }
        }
    }

    /** What it is now, for who asks once. */
    fun now(context: Context): MobileSignal? =
        if (synchronized(lock) { following != null }) state.value else context.getSystemService(TelephonyManager::class.java)?.let(::polled)

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun follow(telephony: TelephonyManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dataSim(telephony).distinctUntilChanged().flatMapLatest { sim ->
                signals(if (sim == SubscriptionManager.INVALID_SUBSCRIPTION_ID) telephony else telephony.createForSubscriptionId(sim))
            }.collect { _state.value = it }
        } else while (true) {
            _state.value = polled(telephony)
            delay(POLL_MS)
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun dataSim(telephony: TelephonyManager): Flow<Int> = callbackFlow {
        trySend(SubscriptionManager.getActiveDataSubscriptionId())
        val callback = object : TelephonyCallback(), TelephonyCallback.ActiveDataSubscriptionIdListener {
            override fun onActiveDataSubscriptionIdChanged(subId: Int) { trySend(subId) }
        }
        runCatching { telephony.registerTelephonyCallback(direct, callback) }
        awaitClose { runCatching { telephony.unregisterTelephonyCallback(callback) } }
    }.conflate()

    @RequiresApi(Build.VERSION_CODES.S)
    private fun signals(sim: TelephonyManager): Flow<MobileSignal> = callbackFlow {
        val callback = object : TelephonyCallback(), TelephonyCallback.DisplayInfoListener, TelephonyCallback.SignalStrengthsListener {
            // Android calls both with what they are now, at once.
            private var now = MobileSignal(bars(sim, runCatching { sim.signalStrength }.getOrNull()), null)

            @Synchronized
            private fun change(to: MobileSignal.() -> MobileSignal) { now = now.to(); trySend(now) }

            override fun onDisplayInfoChanged(info: TelephonyDisplayInfo) = change { copy(network = MobileNetwork.of(info.networkType, info.overrideNetworkType)) }
            override fun onSignalStrengthsChanged(strength: SignalStrength) = change { copy(bars = bars(sim, strength)) }
        }
        runCatching { sim.registerTelephonyCallback(direct, callback) }.onFailure { trySend(polled(sim)) }
        awaitClose { runCatching { sim.unregisterTelephonyCallback(callback) } }
    }.conflate()

    private fun polled(sim: TelephonyManager) = MobileSignal(
        // TelephonyManager.signalStrength is Android 9+: no bars before.
        bars = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) bars(sim, runCatching { sim.signalStrength }.getOrNull()) else null,
        network = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) runCatching { MobileNetwork.of(sim.dataNetworkType) }.getOrNull() else null,
    )

    @RequiresApi(Build.VERSION_CODES.P)
    private fun bars(sim: TelephonyManager, strength: SignalStrength?): Int? = strength?.level?.takeIf { sim.simState == TelephonyManager.SIM_STATE_READY }

    /** The callbacks only pass on what they hear: on the thread it comes on, in the order it comes. */
    private val direct = Executor { it.run() }

    private const val POLL_MS = 15_000L
}
