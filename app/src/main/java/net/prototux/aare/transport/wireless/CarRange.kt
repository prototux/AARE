package net.prototux.aare.transport.wireless

/**
 * Whether the phone is still at the car, going by how strong the car's Wi-Fi reaches it, in dBm.
 *
 * In the F-150 Lightning that is -42 to -49, and it was -79 to -86 where its driver had gone while the truck stayed on
 * (31 December): the link came up and broke nine times there in eleven minutes, and nothing connected on the way back.
 * Compared with the strongest this car was heard at, so that one whose Wi-Fi is weak in its own seats isn't taken as left.
 */
internal object CarRange {
    /** A stronger signal is never "away": links broke from -79 down. */
    const val AWAY_DBM = -75
    /** How much weaker than at the car, at least. */
    const val AWAY_DROP_DB = 20
    /** So much stronger again before it counts as back: the signal swings by a few dB where nobody moves. */
    const val BACK_DB = 8

    fun away(dbm: Int, atCar: Int): Boolean = dbm <= limit(atCar)

    fun back(dbm: Int, atCar: Int): Boolean = dbm >= limit(atCar) + BACK_DB

    private fun limit(atCar: Int) = minOf(AWAY_DBM, atCar - AWAY_DROP_DB)
}

/** Whether [dbm] was measured: Android 17 gives 0 now and then for a network that is there at -63, and the lowest number for none. */
internal fun isSignal(dbm: Int): Boolean = dbm in -127..-1

/** What a look for the car's Wi-Fi found ([CarWifiScan]). */
internal sealed interface CarLook {
    data class Heard(val dbm: Int) : CarLook
    /** A scan that worked, without the car's Wi-Fi in it. */
    data object Silent : CarLook
    /** No scan to go by: no permission, Location or Wi-Fi off. */
    data object Blind : CarLook
}

/**
 * Holds the tries to get back to a car while the phone is away from it: they would only wake the car's screen, start the
 * map and take the phone's sound, to break again. [look] looks for the car's Wi-Fi, [over] says that nobody needs the
 * answer any more (somebody else connected).
 */
internal class CarReturn(
    private val look: suspend () -> CarLook,
    private val pause: suspend (Long) -> Unit,
    private val over: () -> Boolean,
    private val log: (String) -> Unit,
) {
    /**
     * Returns when a try is worth it. As long as there are [triesLeft] it only looks for [car] when that was already
     * weak at the end: a link that broke next to it is tried again without losing time to a scan. One that isn't heard
     * at all may only be starting again, and is tried too.
     * True: it waited, and the tries start afresh.
     */
    suspend fun await(car: CarWifi, triesLeft: Boolean, onWait: () -> Unit = {}): Boolean {
        val atCar = car.strongest
        if (triesLeft && !CarRange.away(car.last, atCar)) return false
        when (val found = look()) {
            CarLook.Blind -> return false
            CarLook.Silent -> if (triesLeft) return false
            is CarLook.Heard -> if (!CarRange.away(found.dbm, atCar)) return false
        }
        if (over()) return true
        log("wireless: the phone is away from the car; connecting again when it's back")
        onWait()
        var looks = 0
        var blind = 0
        while (true) {
            pause(if (looks++ < SOON_LOOKS) SOON_MS else LATER_MS)
            if (over()) return true
            when (val found = look()) {
                // Nothing to go by any more: the usual tries decide.
                CarLook.Blind -> if (++blind >= BLIND_LOOKS) {
                    log("wireless: can't look for the car's Wi-Fi any more; trying as usual")
                    return true
                }
                CarLook.Silent -> blind = 0
                is CarLook.Heard -> {
                    blind = 0
                    if (CarRange.back(found.dbm, atCar)) {
                        log("wireless: the phone is back at the car (${found.dbm} dBm)")
                        return true
                    }
                }
            }
        }
    }

    companion object {
        /** Android lets an app scan four times in two minutes. */
        const val SOON_MS = 30_000L
        const val LATER_MS = 60_000L
        /** For ten minutes. */
        const val SOON_LOOKS = 20
        const val BLIND_LOOKS = 3
    }
}

/**
 * A car's Wi-Fi as this process knows it from its links: what to look for, and in dBm the [strongest] it was heard at and
 * the [last] value, which the phone only renews when it moves to another level.
 */
internal data class CarWifi(val ssid: String, val bssid: String?, val strongest: Int, val last: Int) {
    companion object {
        /** What is known after [dbm] was heard of the network [ssid], with [before] known so far. */
        fun heard(before: CarWifi?, ssid: String, bssid: String?, dbm: Int): CarWifi =
            CarWifi(ssid, bssid, strongest = if (before?.ssid == ssid) maxOf(before.strongest, dbm) else dbm, last = dbm)
    }
}
