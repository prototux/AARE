package net.prototux.aare.car

/**
 * CallToCar's decisions, with no Android in them so they are unit-tested: which device is the
 * car's hands-free link, when to ask Android to put the call there, when to stop asking, and the
 * timing lines for the diagnostics log.
 *
 * One call at a time: [offHook] starts it, [devices] is told every change of the available
 * communication devices or of the current one, [retry] runs once a moment after the first
 * request, and [end] closes it. Times are milliseconds on one clock (elapsedRealtime); the log
 * gives them relative to the call going off-hook, or to the session start for a call already
 * going on then.
 *
 * Never fights the user: it asks once when the car's device first shows up, plus once more after
 * [SETTLE_MS] if the call hasn't reached the car by then, and stops for good once the call has
 * been on the car and moved away (the user, or the car, picked another route).
 */
internal class CallToCarPlan(private val route: Boolean) {
    /** A communication device: AudioDeviceInfo's id, type and address, and a name for the log. */
    data class Device(val id: Int, val type: Int, val address: String, val name: String)

    sealed interface Step {
        data class Log(val line: String) : Step
        /** Ask for [device] as the communication device; [again] for the retry. */
        data class Request(val device: Device, val again: Boolean) : Step
        /** Run [retry] in [SETTLE_MS]. */
        data object ScheduleRetry : Step
        /** Give the route back to Android (this app asked for one). */
        data object Clear : Step
    }

    private var start: Long? = null
    private var carSeen = false
    private var requests = 0
    private var onCar = false
    private var leftCar = false
    private var current: Device? = null
    private var currentKnown = false

    val inCall: Boolean get() = start != null

    /** A call went off-hook at [now], or was already off-hook when the session started ([atSessionStart]). */
    fun offHook(now: Long, atSessionStart: Boolean): List<Step> {
        if (start != null) return emptyList()
        reset()
        start = now
        return listOf(Step.Log(if (atSessionStart) "call to car: call already off-hook at session start" else "call to car: call off-hook"))
    }

    /**
     * The available communication devices or the current one changed (or might have): [carAddress]
     * is the Bluetooth address the car announced, if any, to tell it from another headset.
     */
    fun devices(now: Long, available: List<Device>, current: Device?, carAddress: String?): List<Step> {
        if (start == null) return emptyList()
        val out = ArrayList<Step>()
        val car = pickCar(available, carAddress)
        if (!currentKnown || current?.id != this.current?.id) {
            currentKnown = true
            this.current = current
            out += Step.Log("call to car: call device now ${current?.name ?: "none"} +${ms(now)} ms")
            // The car's own device only: a watch or headset is hands-free too, and not the car.
            if (current != null && current.id == car?.id) {
                if (!onCar) {
                    onCar = true
                    out += Step.Log("call to car: on the car's hands-free +${ms(now)} ms" + if (requests == 0) " (Android did it)" else "")
                }
            } else if (onCar) {
                // Moved off the car after being there: the user's (or the car's) choice; leave it.
                leftCar = true
            }
        }
        if (car == null) return out
        if (!carSeen) {
            carSeen = true
            out += Step.Log("call to car: car hands-free available +${ms(now)} ms (${car.name})")
        }
        if (shouldRequest(current, car) && requests == 0) {
            requests = 1
            out += Step.Request(car, again = false)
            out += Step.ScheduleRetry
        }
        return out
    }

    /** [SETTLE_MS] after the first request: asks once more if the call still isn't on the car. */
    fun retry(available: List<Device>, current: Device?, carAddress: String?): List<Step> {
        if (start == null || requests != 1) return emptyList()
        val car = pickCar(available, carAddress) ?: return emptyList()
        if (!shouldRequest(current, car)) return emptyList()
        requests = 2
        return listOf(Step.Request(car, again = true))
    }

    /** The call ended, or the session did ([sessionEnded]). */
    fun end(now: Long, sessionEnded: Boolean): List<Step> {
        if (start == null) return emptyList()
        val out = ArrayList<Step>()
        out += Step.Log("call to car: ${if (sessionEnded) "session ended during the call" else "call ended"} +${ms(now)} ms" +
            if (requests > 0) ", route given back to Android" else "")
        if (requests > 0) out += Step.Clear
        reset()
        return out
    }

    /** Relative ms since the call started, for a caller's own log line. */
    fun ms(now: Long): Long = now - (start ?: now)

    private fun shouldRequest(current: Device?, car: Device) =
        route && !onCar && !leftCar && current?.id != car.id

    private fun reset() {
        start = null; carSeen = false; requests = 0; onCar = false; leftCar = false; current = null; currentKnown = false
    }

    companion object {
        /** AudioDeviceInfo.TYPE_BLUETOOTH_SCO. */
        const val TYPE_BLUETOOTH_SCO = 7
        /** How long after the first request it asks once more, once Bluetooth has settled (as CallSpeaker). */
        const val SETTLE_MS = 1_500L

        private val MAC = Regex("[0-9A-F]{2}(:[0-9A-F]{2}){5}")
        /** What Android or a head unit reports when it won't give the real address. */
        private val PLACEHOLDERS = setOf("00:00:00:00:00:00", "02:00:00:00:00:00")
        /** How Android shows an address it hides all but the last two bytes of. */
        private const val MASKED = "XX:XX:XX:XX:"

        /**
         * The car's hands-free device among [available]: the Bluetooth SCO one with [carAddress].
         * Android may hide all but the last two bytes of the address ("XX:XX:XX:XX:AB:CD"), so those
         * are matched too, but only on an address Android masked. No usable address or no match: none. A watch or headset stays connected as a
         * hands-free device too, and "the first one" sent a call to a watch.
         */
        fun pickCar(available: List<Device>, carAddress: String?): Device? {
            val want = carAddress?.trim()?.uppercase()?.takeIf { MAC.matches(it) && it !in PLACEHOLDERS } ?: return null
            val sco = available.filter { it.type == TYPE_BLUETOOTH_SCO }
            return sco.firstOrNull { it.address.equals(want, ignoreCase = true) }
                ?: sco.firstOrNull { it.address.startsWith(MASKED, ignoreCase = true) && it.address.length == 17 &&
                    it.address.takeLast(5).equals(want.takeLast(5), ignoreCase = true) }
        }
    }
}
