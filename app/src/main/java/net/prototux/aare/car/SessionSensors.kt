package net.prototux.aare.car

import android.location.Location
import android.os.SystemClock
import net.prototux.aare.DiagLog
import net.prototux.aare.link.CarReadings
import net.prototux.aare.link.CarReadingsListener

/** What the car measures in a [CarSession], and what the phone does with it: location, night, driving limits, Do Not Disturb. */
internal class SessionSensors(shared: SessionShared) : SessionPart(shared) {

    /** Do Not Disturb and auto-reply while connected. */
    val drivingMode = DrivingMode(context, settings)

    /** The car's GPS as the phone's location, so apps don't mix two positions. */
    private val locationFeed = PhoneLocationFeed(context)
    @Volatile private var firstFixLogged = false

    /** The phone's location on when connected and off afterwards, each if chosen. */
    private val locationSwitch = PhoneLocationSwitch(context)

    /** The driving limits by speed, for cars that don't say they're being driven. */
    private val moving = MovingWatch(context, wanted = { runtime.speedDecidesLimits }) { now ->
        if (now && runtime.speedDecidesLimits && !movingLogged) {
            movingLogged = true
            DiagLog.add("driving limits: on by speed, the car doesn't say it's being driven")
        }
        runtime.carMoving(now)
    }
    private var movingLogged = false

    val readingsListener = object : CarReadingsListener {
        override fun onReadings(readings: CarReadings) {
            CarData.update(readings) // every sensor, for car apps and the assistant
            // "Use the car's GPS" off: car apps keep the phone's GPS too. A change mid-drive is pushed below.
            val shared = settings.driving.carGpsForPhone
            val sharingChanged = shared != runtime.carLocationShared
            runtime.carLocationShared = shared
            var location = sharingChanged
            var compass = false
            readings.location?.let { l ->
                runtime.carLocation = Location("car").apply {
                    latitude = l.latitude
                    longitude = l.longitude
                    l.accuracyM?.let { accuracy = it }
                    l.altitudeM?.let { altitude = it }
                    l.speedMps?.let { speed = it }
                    l.bearingDeg?.let { bearing = it }
                    time = System.currentTimeMillis()
                    elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                }.also {
                    // Turned off mid-drive: give the phone its own GPS back now, not at the disconnect.
                    if (shared) locationFeed.push(it) else locationFeed.stop()
                    if (!firstFixLogged) {
                        firstFixLogged = true
                        DiagLog.add("car gps: first fix, accuracy ${l.accuracyM?.let { "$it m" } ?: "not given"}, ${if (shared) "shared with car apps" else "not shared (Use the car's GPS is off)"}")
                    }
                }
                // Not shared: apps were told once (sharingChanged); nothing to push on every fix.
                if (shared) location = true
            }
            readings.compass?.let { runtime.carHeading = it.bearingDeg; compass = true }
            if (location || compass) runtime.carSensorsChanged(location, compass)
            readings.nightMode?.let { night ->
                main.post { runtime.carNightMode(night) }
            }
            readings.drivingStatus?.let { status ->
                main.post { runtime.carDriving(status != 0) }
            }
            val wheels = readings.speed?.metersPerSecond
            val carGps = readings.location?.speedMps
            if (wheels != null || carGps != null) main.post {
                wheels?.let { moving.reading(MovingBySpeed.Source.WHEELS, it) }
                carGps?.let { moving.reading(MovingBySpeed.Source.CAR_GPS, it) }
            }
        }
    }

    fun start() {
        drivingMode.start()
        moving.start()
        locationSwitch.start(settings.driving.locationOnInCar)
    }

    fun stop() {
        locationFeed.close()
        if (settings.driving.locationOffAfterCar) locationSwitch.stop(always = settings.driving.locationOffAlways)
        drivingMode.stop()
        moving.stop()
    }
}
