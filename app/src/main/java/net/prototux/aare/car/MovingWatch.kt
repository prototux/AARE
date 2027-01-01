package net.prototux.aare.car

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.location.LocationListenerCompat
import net.prototux.aare.permissions.Capability

/**
 * Tells [onChange] when the car starts and stops moving, by its speed ([MovingBySpeed]). The phone's
 * GPS is only used while [wanted] (the answer would change something) and the car gives no speed;
 * without AARE's location permission, or a fix, the car's own signals decide alone. Main thread.
 */
internal class MovingWatch(
    private val context: Context,
    private val wanted: () -> Boolean,
    private val onChange: (Boolean) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private val speed = MovingBySpeed()
    private var moving = false
    private var running = false
    private var gpsOn = false

    private val gps = LocationListenerCompat { l ->
        if (l.hasSpeed()) reading(MovingBySpeed.Source.PHONE_GPS, l.speed)
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            useGps(wanted() && speed.needsPhoneGps(SystemClock.elapsedRealtime()))
            update()
            main.postDelayed(this, TICK_MS)
        }
    }

    fun start() {
        if (running) return
        running = true
        // Not at once: the car's first readings may be on their way.
        main.postDelayed(tick, MovingBySpeed.FRESH_MS)
    }

    fun stop() {
        running = false
        main.removeCallbacks(tick)
        useGps(false)
    }

    fun reading(source: MovingBySpeed.Source, metresPerSecond: Float) {
        if (!running) return
        speed.reading(source, metresPerSecond, SystemClock.elapsedRealtime())
        update()
    }

    private fun update() {
        val now = speed.moving(SystemClock.elapsedRealtime())
        if (now == moving) return
        moving = now
        onChange(now)
    }

    @SuppressLint("MissingPermission") // checked
    private fun useGps(on: Boolean) {
        if (on == gpsOn) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        if (!on) {
            gpsOn = false
            runCatching { lm.removeUpdates(gps) }
            return
        }
        if (!Capability.hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)) return
        // Throws on a phone without a GPS.
        gpsOn = runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, gps, Looper.getMainLooper()) }
            .onFailure { Log.i(TAG, "no speed from the phone's GPS: $it") }.isSuccess
    }

    private companion object {
        const val TAG = "MovingWatch"
        const val TICK_MS = 1_000L
    }
}
