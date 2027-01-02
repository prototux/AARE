package net.prototux.aare.transport.wireless

import java.io.IOException
import net.prototux.aare.aap.wireless.WirelessBootstrapException
import net.prototux.aare.aap.wireless.WppCertificateRefusedException
import net.prototux.aare.link.UntrustedCar
import net.prototux.aare.transport.wireless.WirelessRetry.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What follows a failed wireless attempt: which ones are redialled at once, which wait, which end the series. */
class WirelessRetryStepsTest {
    private val hungUp = WirelessException("bootstrap failed", WirelessBootstrapException("hung up", whileNegotiating = true))
    private val quickTry = WirelessException("quick try", WirelessBootstrapException("silent", whileNegotiating = true), quickTry = true)
    private val restarted = WirelessException("server gone", WirelessBootstrapException("setup restarted", setupRestarted = true))
    private val restartedNotReady = WirelessException("server gone",
        WirelessBootstrapException("setup restarted", whileNegotiating = true, setupRestarted = true))
    private val quickTryRestarted = WirelessException("quick try",
        WirelessBootstrapException("setup restarted", whileNegotiating = true, setupRestarted = true), quickTry = true)
    private val vpnNotReady = WirelessException("bootstrap failed",
        WirelessBootstrapException("hung up", whileNegotiating = true, cause = WirelessVpnBlockedException(IOException("EPERM"))))
    private val vpn = WirelessException("can't reach the car", WirelessVpnBlockedException(IOException("EPERM")))
    private val other = WirelessException("lost the head unit's network")
    private val noBluetooth = WirelessException("nothing took the Bluetooth connection", IOException("refused"), serviceUnreachable = true)
    private val noServer = WirelessException("nothing took the TCP connection", IOException("timed out"), serverUnreachable = true)
    private val noWifi = WirelessBootstrapException("could not join the network", joinFailed = true)

    private fun classify(e: Throwable) = WirelessRetry.classify(e, changingWifi = false, wifiDialog = true)

    private val allRetries = listOf(Step.RetryAfter(3_000, 3), Step.RetryAfter(7_000, 3), Step.RetryAfter(20_000, 3), Step.GiveUp(vpnBlocked = false))

    private val notAsked: () -> Boolean = { error("only a failed link asks whether the car is connected") }

    /** The steps of a whole series failing with [e] each time, counting as the service does. */
    private fun series(
        e: Throwable, retryWhenNotReady: Boolean = true, budget: Int = 3, hasSession: Boolean = false,
        carConnected: Boolean = true, wifiDialog: Boolean = true,
    ): List<Step> {
        val steps = mutableListOf<Step>()
        var retries = 0
        var restartRedials = 0
        while (steps.size < 20) {
            val step = WirelessRetry.next(WirelessRetry.classify(e, changingWifi = false, wifiDialog), retries, restartRedials, retryWhenNotReady,
                { hasSession }, { budget }, { carConnected })
            steps += step
            when (step) {
                Step.RedialNow -> Unit
                Step.RedialCountingRestart -> restartRedials++
                is Step.RetryAfter -> retries++
                is Step.GiveUp -> return steps
            }
        }
        return steps
    }

    @Test fun whichFailuresMayPass() {
        assertEquals(listOf(true, true, true, false, false), listOf(hungUp, noBluetooth, noServer, other, vpn).map { classify(it).mayPass })
        assertFalse("the driver may have said no", classify(noWifi).mayPass)
        assertTrue(WirelessRetry.classify(noWifi, changingWifi = false, wifiDialog = false).mayPass)
        assertEquals(listOf(true, false, false), listOf(noBluetooth, hungUp, noServer).map { classify(it).unreachable })
    }

    @Test fun aQuickTryIsRedialledAtOnceWithoutSpendingABudget() {
        val step = WirelessRetry.next(classify(quickTry), retries = 2, restartRedials = 2, retryWhenNotReady = false,
            hasSession = { false }, budget = { error("not asked for a redial") }, carConnected = notAsked)
        assertEquals(Step.RedialNow, step)
        assertTrue(series(quickTry).all { it == Step.RedialNow })
    }

    @Test fun aQuickTryThatAlsoRestartedItsSetupDoesNotSpendARestartRedial() {
        val step = WirelessRetry.next(classify(quickTryRestarted), retries = 0, restartRedials = 0, retryWhenNotReady = true,
            hasSession = { false }, budget = { 2 }, carConnected = notAsked)
        assertEquals(Step.RedialNow, step)
    }

    @Test fun aQuickTryOfACarThatWasReadyIsNotRedialled() {
        assertEquals(listOf(Step.GiveUp(vpnBlocked = false)), series(WirelessException("refused", quickTry = true)))
    }

    @Test fun aSetupRestartIsRedialledTwiceThenFallsThroughToTheNextRule() {
        assertEquals(listOf(Step.RedialCountingRestart, Step.RedialCountingRestart, Step.GiveUp(vpnBlocked = false)), series(restarted))
        assertEquals(
            listOf(Step.RedialCountingRestart, Step.RedialCountingRestart) + allRetries,
            series(restartedNotReady))
    }

    /** One soon, as most cars that hang up once take the next try, then 10 and 30 s on. */
    @Test fun aCarNotReadyIsAskedAgainSoonThenLessOften() {
        assertEquals(allRetries, series(hungUp))
        assertEquals(listOf(3_000L, 10_000L, 30_000L), series(hungUp).filterIsInstance<Step.RetryAfter>().runningFold(0L) { at, s -> at + s.waitMs }.drop(1))
    }

    @Test fun aLongerBudgetKeepsWaitingTwentySeconds() {
        val steps = series(hungUp, budget = 10)
        assertEquals(listOf(3_000L, 7_000L) + List(8) { 20_000L }, steps.filterIsInstance<Step.RetryAfter>().map { it.waitMs })
        assertEquals(Step.GiveUp(vpnBlocked = false), steps.last())
    }

    @Test fun withoutRetryWhenNotReadyACarNotReadyGivesUpAtOnce() {
        assertEquals(listOf(Step.GiveUp(vpnBlocked = false)), series(hungUp, retryWhenNotReady = false))
    }

    @Test fun withoutRetryWhenNotReadyTheImmediateRedialsStay() {
        assertEquals(Step.RedialNow, series(quickTry, retryWhenNotReady = false).first())
        assertEquals(listOf(Step.RedialCountingRestart, Step.RedialCountingRestart, Step.GiveUp(vpnBlocked = false)),
            series(restartedNotReady, retryWhenNotReady = false))
    }

    @Test fun withASessionNothingIsRetried() {
        for (e in listOf(quickTry, restarted, restartedNotReady, hungUp)) {
            assertEquals(listOf(Step.GiveUp(vpnBlocked = false)), series(e, hasSession = true))
        }
    }

    @Test fun withASessionTheBudgetIsStillAsked() {
        var asked = 0
        val step = WirelessRetry.next(classify(hungUp), 0, 0, true, { true }, { asked++; 2 }, notAsked)
        assertEquals(Step.GiveUp(vpnBlocked = false), step)
        assertEquals(1, asked)
    }

    @Test fun theSessionIsNotLookedAtWhenNoRuleGetsToIt() {
        val noSessionRead = { error("no rule reads the session here") }
        assertEquals(Step.GiveUp(vpnBlocked = false), WirelessRetry.next(classify(other), 0, 0, true, noSessionRead, { 2 }, notAsked))
        // Out of restart redials and out of retries: both rules stop before the session.
        assertEquals(Step.GiveUp(vpnBlocked = false),
            WirelessRetry.next(classify(restartedNotReady), retries = 3, restartRedials = 2, retryWhenNotReady = true, noSessionRead, { 3 }, notAsked))
    }

    @Test fun theBudgetIsAskedOnceTheRedialsAreRuledOutEvenToGiveUp() {
        var asked = 0
        fun next(e: Throwable, restartRedials: Int = 0) =
            WirelessRetry.next(classify(e), 0, restartRedials, true, { false }, { asked++; 2 }, notAsked)
        next(quickTry); next(restarted)
        assertEquals(0, asked)
        next(restarted, restartRedials = 2); next(hungUp); next(other)
        assertEquals(3, asked)
    }

    @Test fun aVpnInTheWayGivesUpSayingSo() {
        assertEquals(listOf(Step.GiveUp(vpnBlocked = true)), series(vpn))
        assertEquals(listOf(Step.GiveUp(vpnBlocked = false)), series(other))
    }

    @Test fun aVpnOnACarNotReadyIsRetriedFirstAndSaidAtTheEnd() {
        assertEquals(allRetries.dropLast(1) + Step.GiveUp(vpnBlocked = true), series(vpnNotReady))
    }

    @Test fun flagsAreFoundOnNestedCauses() {
        val deep = IOException("outer", WirelessException("middle", RuntimeException("wrapped",
            WirelessBootstrapException("inner", whileNegotiating = true, setupRestarted = true,
                cause = WirelessVpnBlockedException(IOException("EPERM"))))))
        assertEquals(WirelessRetry.Failure(carNotReady = true, quickTry = false, setupRestarted = true, vpnBlocked = true, linkFailed = false), classify(deep))
        assertEquals(WirelessRetry.Failure(carNotReady = false, quickTry = false, setupRestarted = false, vpnBlocked = false, linkFailed = false), classify(other))
    }

    @Test fun quickTryIsOnlyReadOnTheOuterException() {
        assertTrue(classify(quickTry).quickTry)
        val wrapped = classify(IOException("wrapped", quickTry))
        assertFalse(wrapped.quickTry)
        assertTrue(wrapped.carNotReady)
    }

    @Test fun nothingTakingTheBluetoothConnectionIsNotReadyOnlyForAChangingWifiScreen() {
        assertFalse(WirelessRetry.classify(noBluetooth, changingWifi = false, wifiDialog = false).carNotReady)
        assertTrue(WirelessRetry.classify(noBluetooth, changingWifi = true, wifiDialog = false).carNotReady)
    }

    private val gaveUp = listOf(Step.GiveUp(vpnBlocked = false))

    @Test fun aFailedLinkIsTriedAgainWhileTheCarIsConnected() {
        assertEquals(allRetries, series(noBluetooth))
        assertEquals(allRetries, series(noServer))
        for (e in listOf(noBluetooth, noServer)) {
            assertEquals("the car is gone", gaveUp, series(e, carConnected = false))
            assertEquals("a reconnect has its own attempts", gaveUp, series(e, retryWhenNotReady = false))
            assertEquals("connected another way", gaveUp, series(e, hasSession = true))
        }
    }

    @Test fun aFailedJoinIsOnlyTriedAgainWhereAndroidAsksNothing() {
        assertEquals(allRetries, series(noWifi, wifiDialog = false))
        assertEquals(gaveUp, series(noWifi, wifiDialog = true))
        assertEquals("waiting doesn't turn the phone's Wi-Fi on", gaveUp, series(WirelessBootstrapException("Wi-Fi is off"), wifiDialog = false))
    }

    /** Each retry is a chance for the driver to have tapped Trust meanwhile. */
    @Test fun aSetupCertificateNotTrustedYetIsTriedAgainWhileTheCarIsConnected() {
        val untrusted = WppCertificateRefusedException(UntrustedCar("wpp:00:11:22:33:44:55", "ab", issuer = "", changed = false), IOException("handshake"))
        assertEquals(allRetries, series(untrusted))
        assertEquals("the car is gone", gaveUp, series(untrusted, carConnected = false))
    }

    /** Both kinds of wait come out of one count: a car that fails in both ways isn't tried twice as often. */
    @Test fun failedLinksAndACarNotReadyShareTheirRetries() {
        assertEquals(gaveUp.single(), WirelessRetry.next(classify(noServer), retries = 3, restartRedials = 0, retryWhenNotReady = true,
            hasSession = { false }, budget = { 3 }, carConnected = { true }))
        // Nor does the longer budget of a changingWifi screen count for a failed link.
        assertEquals(allRetries, series(noServer, budget = 10))
    }
}
