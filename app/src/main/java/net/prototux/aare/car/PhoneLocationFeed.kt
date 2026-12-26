package net.prototux.aare.car

import android.annotation.SuppressLint
import android.content.Context
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import net.prototux.aare.permissions.Capability

/**
 * Feeds the car's GPS to the phone's own location providers while connected, so every app
 * (CoMaps, Google Maps…) sees one position. Otherwise a navigation app mixes the car's position,
 * which AARE gives car apps, with the phone's own fix, and the map jumps between the two.
 *
 * Android only allows it for the app chosen as "mock location app" in Developer options
 * ([Capability.MOCK_LOCATION]), checked before the providers are added.
 *
 * Which providers are on, and which session's feed may remove them, is [PhoneLocationOwner]'s:
 * one for the process, so a session that ends after a newer one started leaves them on.
 */
class PhoneLocationFeed(context: Context) {
    private val context = context.applicationContext
    private val feed = owner.feed(
        LocationManagerProviders(context.getSystemService(LocationManager::class.java)),
        PROVIDERS,
        mayMock = { Capability.MOCK_LOCATION.granted(this.context) },
        warn = { message, cause -> Log.w(TAG, message, cause) },
    )

    /**
     * The fixes come on the thread that reads from the car, and Android can take its time with one:
     * the car's pings would wait meanwhile. So they are given to it from here, the newest only.
     */
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "aare-location").apply { isDaemon = true } }
    private val next = AtomicReference<(() -> Unit)?>()

    private fun later(what: () -> Unit) {
        // Refused once closed: a fix on the session's way out.
        if (next.getAndSet(what) != null) return
        runCatching {
            worker.execute { runCatching { next.getAndSet(null)?.invoke() }.onFailure { Log.w(TAG, "the car's position", it) } }
        }
    }

    /** A new car fix (any thread). */
    fun push(car: Location) = later { feed.push(car) }

    fun stop() = later { feed.stop() }

    /** The session is over: [stop], and later fixes are ignored. */
    fun close() {
        worker.shutdown()
        feed.close()
    }

    companion object {
        private const val TAG = "AareLocation"

        /** The providers are the phone's: every session's feed goes through this one. */
        private val owner = PhoneLocationOwner()

        /**
         * Removes the car's position left on the phone's providers by a session that crashed: a test
         * provider outlives AARE, and every app would see the car's last position until a reboot.
         * Only when no session runs.
         */
        fun recover(context: Context) {
            if (!Capability.MOCK_LOCATION.granted(context)) return
            val lm = context.getSystemService(LocationManager::class.java) ?: return
            PhoneLocationOwner.recover(LocationManagerProviders(lm), PROVIDERS)
        }

        private val PROVIDERS = buildList {
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
        }
    }
}

/**
 * The phone's location service as [PhoneLocationOwner] uses it. Only the calls themselves: it
 * runs on a device only, so nothing here is covered by the JVM tests.
 */
private class LocationManagerProviders(private val service: LocationManager?) : TestProviders<Location> {
    // A phone without the service: each call fails where the feed already expects a refusal.
    private val lm get() = checkNotNull(service) { "no location service" }

    // The boolean form works on every Android version; Criteria's POWER_LOW and ACCURACY_FINE have
    // the same values as the ProviderProperties constants lint expects.
    @Suppress("DEPRECATION")
    @SuppressLint("WrongConstant")
    override fun add(provider: String) {
        lm.addTestProvider(provider, false, false, false, false, true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        lm.setTestProviderEnabled(provider, true)
    }

    override fun setLocation(provider: String, fix: Location) {
        val l = Location(fix).apply {
            this.provider = provider
            if (!hasAccuracy()) accuracy = 5f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        }
        lm.setTestProviderLocation(provider, l)
    }

    override fun remove(provider: String) = lm.removeTestProvider(provider)
}
