package net.prototux.aare.transport.wireless

import net.prototux.aare.aap.wireless.WirelessBootstrapException
import net.prototux.aare.aap.wireless.WppCertificateRefusedException
import net.prototux.aare.service.WIRELESS_RETRIES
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
     * The waits before the retries, the last one for all that follow. The first is short, as a car
     * that hangs up once while it starts mostly takes the next try; the other two then come 10 and
     * 30 s on, for a car that needs that long.
     */
    val WAITS_MS = listOf(3_000L, 7_000L, 20_000L)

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
        /**
         * One step of the connection failed that may work a little later: nothing took the
         * Bluetooth connection, the phone didn't get onto the car's Wi-Fi, its server took no
         * connection, or the user was just asked to trust its setup certificate.
         */
        val linkFailed: Boolean,
        /** Nothing took the Bluetooth connection. */
        val unreachable: Boolean = false,
    ) {
        /** Another attempt, a little later, may go better. */
        val mayPass: Boolean get() = carNotReady || linkFailed
    }

    sealed interface Step {
        /** Dial again at once, not as one of the retries. */
        data object RedialNow : Step
        /** Dial again at once, as one of the [RESTART_REDIALS]. */
        data object RedialCountingRestart : Step
        /** Count a retry and dial again after [waitMs]; [budget] is how many retries there are in all. */
        data class RetryAfter(val waitMs: Long, val budget: Int) : Step
        /** Over; [vpnBlocked] says to tell the driver about the VPN instead of the raw reason. */
        data class GiveUp(val vpnBlocked: Boolean) : Step
    }

    /**
     * [quickTry] is read on [e] itself, as the connector throws it; the other flags anywhere in
     * its causes. [wifiDialog]: Android may have asked the driver about the car's Wi-Fi. Then a
     * failed join isn't tried again: the driver may have said no, and would be asked each time.
     */
    fun classify(e: Throwable, changingWifi: Boolean, wifiDialog: Boolean): Failure {
        val chain = generateSequence(e) { it.cause }
        return Failure(
            carNotReady = wirelessCarNotReady(e, changingWifi),
            quickTry = e is WirelessException && e.quickTry,
            setupRestarted = chain.any { it is WirelessBootstrapException && it.setupRestarted },
            vpnBlocked = chain.any { it is WirelessVpnBlockedException },
            linkFailed = chain.any {
                it is WirelessException && (it.serviceUnreachable || it.serverUnreachable) ||
                    it is WirelessBootstrapException && it.joinFailed && !wifiDialog ||
                    it is WppCertificateRefusedException
            },
            unreachable = chain.any { it is WirelessException && it.serviceUnreachable },
        )
    }

    /**
     * The step after [failure], with [retries] waits and [restartRedials] immediate redials done so
     * far in this series. [hasSession], [budget] and [carConnected] (over Bluetooth) are asked only
     * when a rule gets to them, and [budget] (a Bluetooth check for some cars) not before the
     * redials are ruled out. A failed link is waited for like a car that isn't ready, out of the
     * same [retries], but only while the car is there, and never longer than the usual retry count.
     */
    fun next(
        failure: Failure,
        retries: Int,
        restartRedials: Int,
        retryWhenNotReady: Boolean,
        hasSession: () -> Boolean,
        budget: () -> Int,
        carConnected: () -> Boolean,
    ): Step {
        if (failure.carNotReady && failure.quickTry && !hasSession()) return Step.RedialNow
        if (failure.setupRestarted && restartRedials < RESTART_REDIALS && !hasSession()) return Step.RedialCountingRestart
        val allowed = budget()
        if (failure.carNotReady && retryWhenNotReady && retries < allowed && !hasSession()) {
            return Step.RetryAfter(WAITS_MS[minOf(retries, WAITS_MS.lastIndex)], allowed)
        }
        if (failure.linkFailed && retryWhenNotReady && retries < WIRELESS_RETRIES && !hasSession() && carConnected()) {
            return Step.RetryAfter(WAITS_MS[retries], WIRELESS_RETRIES)
        }
        return Step.GiveUp(failure.vpnBlocked)
    }
}
