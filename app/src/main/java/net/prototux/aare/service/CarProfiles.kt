package net.prototux.aare.service

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

/** Which [CarProfile]s of [device] are up while AARE connects to it, and when one comes up; from [open] to [close]. */
@SuppressLint("MissingPermission") // a connection isn't tried without BLUETOOTH_CONNECT, and the calls are wrapped
internal class CarProfiles(shared: ServiceShared, private val device: BluetoothDevice) : ServicePart(shared) {
    private val proxies = ConcurrentHashMap<CarProfile, BluetoothProfile>()
    /** The profiles Android has answered for, with a proxy to ask or without. */
    private val answered = MutableStateFlow(emptySet<CarProfile>())
    /** The profiles that came up since [open]; one that comes and goes counts once. */
    private val arrived = MutableStateFlow(emptySet<CarProfile>())
    private var adapter: BluetoothAdapter? = null
    @Volatile private var closed = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val from = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            if (from?.address != device.address) return
            val profile = CarProfile.connected(intent.action, intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1)) ?: return
            arrived.update { it + profile }
        }
    }

    fun open(adapter: BluetoothAdapter) {
        this.adapter = adapter
        for (profile in CarProfile.entries) {
            val asked = runCatching { adapter.getProfileProxy(context, listener(profile), profile.id) }.getOrDefault(false)
            if (!asked) answered.update { it + profile }
        }
        // Sent by the Bluetooth stack, which is not our uid: exported.
        runCatching {
            ContextCompat.registerReceiver(context, receiver, IntentFilter().apply { CarProfile.entries.forEach { addAction(it.action) } },
                ContextCompat.RECEIVER_EXPORTED)
        }.onFailure { log("wireless: can't watch the car's hands-free and music: ${it.message}") }
    }

    private fun listener(profile: CarProfile) = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(id: Int, proxy: BluetoothProfile) {
            if (closed) { letGo(profile, proxy); return }
            proxies[profile] = proxy
            answered.update { it + profile }
        }

        override fun onServiceDisconnected(id: Int) {
            proxies.remove(profile)
        }
    }

    /** Those that are up now; null when Android doesn't say, which it gets a moment for. */
    suspend fun up(): Set<CarProfile>? {
        withTimeoutOrNull(ANSWER_MS) { answered.first { it.size == CarProfile.entries.size } }
        if (proxies.isEmpty()) return null
        return proxies.filterValues { proxy -> runCatching { proxy.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false) }
            .keys.toSet()
    }

    /** Waits [ms], or until one comes up that hadn't since [open]: whether one did. */
    suspend fun arrives(ms: Long): Boolean {
        val before = arrived.value
        return withTimeoutOrNull(ms) { arrived.first { it != before } } != null
    }

    fun close() {
        closed = true
        runCatching { context.unregisterReceiver(receiver) }
        proxies.forEach { (profile, proxy) -> letGo(profile, proxy) }
        proxies.clear()
    }

    private fun letGo(profile: CarProfile, proxy: BluetoothProfile) {
        runCatching { adapter?.closeProfileProxy(profile.id, proxy) }
    }

    private companion object {
        const val ANSWER_MS = 1_000L
    }
}
