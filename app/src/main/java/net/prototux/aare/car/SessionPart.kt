package net.prototux.aare.car

import android.content.Context
import android.media.projection.MediaProjection
import android.os.Handler
import kotlinx.coroutines.CoroutineScope
import net.prototux.aare.Settings
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.link.CarLink
import net.prototux.aare.link.HeadUnitIdentity
import net.prototux.aare.media.MediaHub

/** What the parts of one [CarSession] share: the car's identity, the app around it, and the thread they run on. */
internal class SessionShared(
    val context: Context,
    val settings: Settings,
    val media: MediaHub,
    val runtime: CarRuntime,
    val main: Handler,
    val scope: CoroutineScope,
    val wireless: Boolean,
    /** Screen-capture consent, if the user gave it: phone audio to the car, and the phone screen. */
    val projection: () -> MediaProjection?,
    /** Shows what the session is doing, on the phone. */
    val onStatus: (String) -> Unit,
) {
    lateinit var link: CarLink

    /** The session ended (main thread): work posted before that and run after must not start anything. */
    var closed = false
    /** Overrides for this specific head unit from vehicles.json (density, margins…), matched at discovery. */
    @Volatile var vehicleOverride: VehicleOverride? = null
    /** Who the head unit said it is, at discovery. */
    @Volatile var headUnit: HeadUnitIdentity? = null
    @Volatile var headUnitName = ""
    /** The head unit's key in KnownHeadUnits and the car list's name for it, set at discovery. */
    @Volatile var carKey = ""
    @Volatile var carName = ""
}

/** One part of a [CarSession]: what it shares with the others, at hand. */
internal abstract class SessionPart(private val shared: SessionShared) {
    protected val context get() = shared.context
    protected val settings get() = shared.settings
    protected val media get() = shared.media
    protected val runtime get() = shared.runtime
    protected val main get() = shared.main
    protected val scope get() = shared.scope
    protected val wireless get() = shared.wireless
    protected val projection get() = shared.projection
    protected val link get() = shared.link
    protected val closed get() = shared.closed
    protected val vehicleOverride get() = shared.vehicleOverride
    protected val headUnit get() = shared.headUnit
    protected val headUnitName get() = shared.headUnitName
    protected val carKey get() = shared.carKey
    protected val carName get() = shared.carName

    protected fun status(text: String) = shared.onStatus(text)

    protected companion object {
        const val TAG = "AareSession"
    }
}
