package net.prototux.aare.service

import kotlinx.coroutines.withTimeoutOrNull
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.transport.wireless.DialTiming

/**
 * The first dial to a car of a connection. Some aren't ready for one as soon as their Bluetooth link is up
 * (#159, #421), and one then needs up to a minute to recover (#46). A car that didn't take its last first
 * dial gets some seconds to bring up hands-free or music before the next ones ([DialTiming]).
 */
internal class FirstDial(
    private val known: KnownHeadUnits,
    private val address: String,
    /** Which are up; null when Android doesn't say. */
    private val up: suspend () -> Set<CarProfile>?,
    /** Waits so many ms, or until one comes up. */
    private val arrives: suspend (Long) -> Boolean,
    private val note: (String) -> Unit,
) {
    /** Hands-free or music was up before AARE came to dial: the car wasn't dialled too early, however it went. */
    private var wasUp = false
    private var waited = false

    /** Returns once the car may be dialled: at once for most. */
    suspend fun whenReady() {
        if (known.drivesToWait(address) == 0) return
        withTimeoutOrNull(DialTiming.WAIT_MS) {
            wasUp = !up().isNullOrEmpty()
            if (wasUp) return@withTimeoutOrNull
            waited = true
            note("wireless: this car wasn't ready for a first dial lately: waiting up to ${DialTiming.WAIT_MS / 1000} s for its hands-free or music")
            arrives(DialTiming.WAIT_MS)
        }
    }

    /** What was [up] as the dial went out. */
    fun dialledWith(up: Set<CarProfile>?) {
        if (!waited) wasUp = !up.isNullOrEmpty()
    }

    /** The connection is over or has its session; [worked]: whether the car took the first dial, null when that isn't known. */
    fun went(worked: Boolean?) {
        val before = known.drivesToWait(address)
        val now = DialTiming.drivesToWait(before, early = !wasUp, worked)
        if (now == before) return
        known.setDrivesToWait(address, now)
        if (worked == false) note("wireless: the car didn't take the first dial: the next $now wait for its hands-free or music")
        else if (now == 0) note("wireless: the car took its last first dials: no longer waiting before the next ones")
    }
}
