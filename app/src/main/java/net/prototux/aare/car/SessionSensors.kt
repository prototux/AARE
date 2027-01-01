package net.prototux.aare.car

import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import android.location.Location
import android.os.SystemClock
import net.prototux.aare.DiagLog
import net.prototux.aare.aap.channels.SensorChannel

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

    val sensorListener = object : SensorChannel.Listener {
        override fun onSensors(batch: SensorBatch) {
            CarData.update(batch) // every sensor, for car apps and the assistant
            // "Use the car's GPS" off: car apps keep the phone's GPS too. A change mid-drive is pushed below.
            val shared = settings.carGpsForPhone
            val sharingChanged = shared != runtime.carLocationShared
            runtime.carLocationShared = shared
            var location = sharingChanged
            var compass = false
            batch.locationDataList.lastOrNull()?.let { l ->
                runtime.carLocation = Location("car").apply {
                    latitude = l.latitudeE7 / 1e7
                    longitude = l.longitudeE7 / 1e7
                    if (l.hasAccuracyE3()) accuracy = l.accuracyE3 / 1e3f
                    if (l.hasAltitudeE2()) altitude = l.altitudeE2 / 1e2
                    if (l.hasSpeedE3()) speed = l.speedE3 / 1e3f
                    if (l.hasBearingE6()) bearing = l.bearingE6 / 1e6f
                    time = System.currentTimeMillis()
                    elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                }.also {
                    // Turned off mid-drive: give the phone its own GPS back now, not at the disconnect.
                    if (shared) locationFeed.push(it) else locationFeed.stop()
                    if (!firstFixLogged) {
                        firstFixLogged = true
                        DiagLog.add("car gps: first fix, accuracy ${if (l.hasAccuracyE3()) "${l.accuracyE3 / 1e3f} m" else "not given"}, ${if (shared) "shared with car apps" else "not shared (Use the car's GPS is off)"}")
                    }
                }
                // Not shared: apps were told once (sharingChanged); nothing to push on every fix.
                if (shared) location = true
            }
            batch.compassDataList.lastOrNull()?.let { runtime.carHeading = it.bearingE6 / 1e6f; compass = true }
            if (location || compass) runtime.carSensorsChanged(location, compass)
            batch.nightModeDataList.lastOrNull()?.let { n ->
                main.post { runtime.carNightMode(n.nightMode) }
            }
            batch.drivingStatusDataList.lastOrNull()?.let { d ->
                main.post { runtime.carDriving(d.status != 0) }
            }
            val wheels = batch.speedDataList.lastOrNull()?.let { it.speedE3 / 1e3f }
            val carGps = batch.locationDataList.lastOrNull()?.takeIf { it.hasSpeedE3() }?.let { it.speedE3 / 1e3f }
            if (wheels != null || carGps != null) main.post {
                wheels?.let { moving.reading(MovingBySpeed.Source.WHEELS, it) }
                carGps?.let { moving.reading(MovingBySpeed.Source.CAR_GPS, it) }
            }
        }
    }

    fun start() {
        drivingMode.start()
        moving.start()
        locationSwitch.start(settings.locationOnInCar)
    }

    fun stop() {
        locationFeed.close()
        if (settings.locationOffAfterCar) locationSwitch.stop(always = settings.locationOffAlways)
        drivingMode.stop()
        moving.stop()
    }
}
