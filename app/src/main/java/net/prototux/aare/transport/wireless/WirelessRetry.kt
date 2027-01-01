package net.prototux.aare.transport.wireless

import net.prototux.aare.aap.wireless.WirelessBootstrapException
import net.prototux.aare.service.wirelessCarNotReady

/**
 * What to do after a failed wireless attempt of the initial connect: redial at once, wait and try
 * again, or give up. The rules only; the service runs the returned [Step] and keeps the counters.
 * Apart from [WirelessReconnect], which has its own budget for a link that dropped mid-drive.
 */
internal object WirelessRetry {
    /** Immediate redials after a head unit restarted its wireless setup mid-attempt, per connection. */
    const val RESTART_REDIALS = 2
    /**
     * The waits before the retries, the last one for all that follow. The second try is soon, as a car that hung up
     * at first mostly took the next one; the ones after it come when the two that were made before did, 10 and 30 s on.
     */
    private val WAITS_MS = listOf(3_000L, 7_000L, 20_000L)

    /** What a failed attempt was, as far as the rules of [next] care. */
    data class Failure(
        /** A car that isn't ready yet, see [wirelessCarNotReady]. */
        val carNotReady: Boolean,
        /** An adapter's quick first try, which is there to be redialled. */
        val quickTry: Boolean,
        /** The head unit started its setup over while we dialled the server it had announced. */
        val setupRestarted: Boolean,
        /** A VPN kept the socket off the car's Wi-Fi. */
        val vpnBlocked: Boolean,
        /** The car said where its Wi-Fi and server are, but one of them wasn't there for the phone yet. */
        val linkNotUp: Boolean = false,
        /** The phone's Wi-Fi is off. */
        val phoneWifiOff: Boolean = false,
    )

    sealed interface Step {
        /** Dial again at once, not as one of the retries. */
        data object RedialNow : Step
        /** Dial again at once, as one of the [RESTART_REDIALS]. */
        data object RedialCountingRestart : Step
        /** Count a retry and dial again after [waitMs]; [budget] is how many retries there are in all. */
        data class RetryAfter(val waitMs: Long, val budget: Int) : Step
        /** Dial again once the phone's Wi-Fi is on, and not before; over when the car is gone by then. */
        data object AwaitWifi : Step
        /** Over; [vpnBlocked] says to tell the driver about the VPN instead of the raw reason. */
        data class GiveUp(val vpnBlocked: Boolean) : Step
    }

    /**
     * [quickTry] is read on [e] itself, as the connector throws it; the other flags anywhere in
     * its causes. [workedBefore]: a wireless session with this car was up once. Only then can its
     * Wi-Fi be asked for again by itself: Android remembers the user's yes to it, where another
     * car's would bring the dialog back that the user may just have declined. It asks anew each
     * time for a [changingWifi] screen.
     */
    fun classify(e: Throwable, changingWifi: Boolean, workedBefore: Boolean = false): Failure {
        val chain = generateSequence(e) { it.cause }
        return Failure(
            carNotReady = wirelessCarNotReady(e, changingWifi),
            quickTry = e is WirelessException && e.quickTry,
            setupRestarted = chain.any { it is WirelessBootstrapException && it.setupRestarted },
            vpnBlocked = chain.any { it is WirelessVpnBlockedException },
            linkNotUp = workedBefore && !changingWifi && chain.any {
                (it is WirelessBootstrapException && it.notJoined) || (it is WirelessException && it.serverRefused)
            },
            phoneWifiOff = chain.any { it is WirelessBootstrapException && it.phoneWifiOff },
        )
    }

    /**
     * The step after [failure], with [retries] waits and [restartRedials] immediate redials done so
     * far in this series. [hasSession] and [budget] are asked only when a rule gets to them, and
     * [budget] (a Bluetooth check for some cars) not before the redials are ruled out.
     */
    fun next(
        failure: Failure,
        retries: Int,
        restartRedials: Int,
        retryWhenNotReady: Boolean,
        hasSession: () -> Boolean,
        budget: () -> Int,
    ): Step {
        if (failure.carNotReady && failure.quickTry && !hasSession()) return Step.RedialNow
        if (failure.setupRestarted && restartRedials < RESTART_REDIALS && !hasSession()) return Step.RedialCountingRestart
        if (failure.phoneWifiOff && !hasSession()) return Step.AwaitWifi
        val allowed = budget()
        if ((failure.carNotReady || failure.linkNotUp) && retryWhenNotReady && retries < allowed && !hasSession()) {
            return Step.RetryAfter(WAITS_MS[minOf(retries, WAITS_MS.lastIndex)], allowed)
        }
        return Step.GiveUp(failure.vpnBlocked)
    }
}
