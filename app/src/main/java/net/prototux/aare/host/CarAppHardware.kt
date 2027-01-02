package net.prototux.aare.host

import android.Manifest
import android.util.Log
import androidx.car.app.FailureResponse
import androidx.car.app.IOnDoneCallback
import androidx.car.app.hardware.ICarHardwareHost
import androidx.car.app.hardware.ICarHardwareResult
import androidx.car.app.serialization.Bundleable
import net.prototux.aare.car.CarData

/**
 * Car hardware for apps: CarInfo (model, energy, speed, mileage, toll card) and CarSensors
 * (compass, GPS, accelerometer, gyroscope) from what the head unit reports (see
 * CarHardwareResults). CoMaps and Organic Maps subscribe to the compass and the car's GPS and
 * crash if there is no hardware host at all.
 *
 * The app subscribes on binder threads and the car's news comes on the session's reader thread, so
 * the subscriptions are only touched under their own lock.
 */
internal class CarAppHardware(shared: CarAppShared) : CarAppPart(shared) {
    private val hardwareSubscriptions = HashMap<Int, ICarHardwareResult>()
    /** Set by [sessionEnded], so a subscribeCarHardwareResult racing in on a binder thread doesn't re-add a listener nothing will remove. */
    @Volatile private var ended = false
    /** Result types waiting to be pushed: bursts of sensor batches (accelerometer...) collapse into one push. */
    private val pendingHardware = HashSet<Int>()

    /** A session starts: it may subscribe (main thread). */
    fun sessionStarted() { ended = false }

    /** The session is over, and so are its subscriptions (main thread). */
    fun sessionEnded() {
        // The listener changes under the same lock as the subscriptions: a binder thread subscribing at the same
        // time can't add it back after this removal (CarData's add/remove don't lock, so no lock order issue).
        synchronized(hardwareSubscriptions) { ended = true; hardwareSubscriptions.clear(); CarData.removeListener(carDataListener) }
    }

    /** What the app calls, on binder threads. */
    val host = object : ICarHardwareHost.Stub() {
        override fun getInterfaceVersion(): Int = ICarHardwareHost.VERSION

        override fun getCarHardwareResult(resultType: Int, params: Bundleable?, callback: ICarHardwareResult) {
            deliverHardware(resultType, callback)
        }

        override fun subscribeCarHardwareResult(resultType: Int, params: Bundleable?, callback: ICarHardwareResult) {
            // Refuse an unpermitted location subscription up front instead of failing on every GPS fix.
            if (resultType == CarHardwareResults.CAR_LOCATION && !hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
                deliverHardware(resultType, callback)
                return
            }
            // Binder thread: sessionEnded() may already have torn this session down.
            synchronized(hardwareSubscriptions) {
                if (ended) return
                hardwareSubscriptions[resultType] = callback
                CarData.addListener(carDataListener)
            }
            // Outside the lock: a call back into the app.
            deliverHardware(resultType, callback)
        }

        override fun unsubscribeCarHardwareResult(resultType: Int, params: Bundleable?) {
            synchronized(hardwareSubscriptions) {
                hardwareSubscriptions.remove(resultType)
                if (hardwareSubscriptions.isEmpty()) CarData.removeListener(carDataListener)
            }
        }
    }

    /**
     * New car data (reader thread). GPS and compass keep their own path ([carSensorsChanged], after
     * the runtime has stored them); everything else is pushed from here.
     */
    private val carDataListener = CarData.Listener { _, changed ->
        val types = CarHardwareResults.typesFor(changed) - CarHardwareResults.COMPASS - CarHardwareResults.CAR_LOCATION
        if (types.isEmpty()) return@Listener
        val wanted = synchronized(hardwareSubscriptions) { types.filter { it in hardwareSubscriptions } }
        if (wanted.isEmpty()) return@Listener
        val first = synchronized(pendingHardware) { pendingHardware.isEmpty().also { pendingHardware += wanted } }
        if (first) main.post {
            val due = synchronized(pendingHardware) { pendingHardware.toList().also { pendingHardware.clear() } }
            val subs = synchronized(hardwareSubscriptions) { hardwareSubscriptions.toMap() }
            for (type in due) subs[type]?.let { deliverHardware(type, it) }
        }
    }

    /**
     * Pushes fresh car GPS and/or compass values to subscribed apps (called by the runtime on
     * sensor updates). Only what changed: re-sending the last position on every compass update
     * makes apps that compare providers (CoMaps) count a stale fix again.
     */
    fun carSensorsChanged(location: Boolean, compass: Boolean) {
        val subs = synchronized(hardwareSubscriptions) { hardwareSubscriptions.toMap() }
        for ((type, cb) in subs) {
            if ((location && type == CarHardwareResults.CAR_LOCATION) || (compass && type == CarHardwareResults.COMPASS)) deliverHardware(type, cb)
        }
    }

    private fun deliverHardware(type: Int, cb: ICarHardwareResult) {
        // The car's position is location data: only hand it to an app that holds the permission itself.
        val result = if (type == CarHardwareResults.CAR_LOCATION && !hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)) {
            log("car location refused: ACCESS_FINE_LOCATION not granted")
            null
        } else runCatching { CarHardwareResults.build(type, CarData.state.value, env.carLocation, env.carHeading, env.carLocationShared) }
            .onFailure { Log.w(TAG, "hardware result $type: $it") }.getOrNull()
        runCatching {
            if (result != null) cb.onCarHardwareResult(type, true, Bundleable.create(result), LoggingDone.asBinder())
            else cb.onCarHardwareResult(type, false, null, LoggingDone.asBinder())
        }.onFailure { Log.w(TAG, "hardware result $type to ${info.packageName} failed: $it") }
    }

    private object LoggingDone : IOnDoneCallback.Stub() {
        override fun getInterfaceVersion(): Int = IOnDoneCallback.VERSION

        override fun onSuccess(response: Bundleable?) = Unit
        override fun onFailure(response: Bundleable) {
            Log.w(TAG, "callback failed: ${runCatching { (response.get() as FailureResponse).stackTrace.lineSequence().first() }.getOrNull()}")
        }
    }
}
