package net.prototux.aare.transport.wireless

import java.io.IOException
import net.prototux.aare.aap.wireless.WirelessBootstrapException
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

    private fun classify(e: Throwable) = WirelessRetry.classify(e, changingWifi = false)

    /** The steps of a whole series failing with [e] each time, counting as the service does. */
    private fun series(e: Throwable, retryWhenNotReady: Boolean = true, budget: Int = 2, hasSession: Boolean = false): List<Step> {
        val steps = mutableListOf<Step>()
        var retries = 0
        var restartRedials = 0
        while (steps.size < 20) {
            val step = WirelessRetry.next(classify(e), retries, restartRedials, retryWhenNotReady, { hasSession }, { budget })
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

    @Test fun aQuickTryIsRedialledAtOnceWithoutSpendingABudget() {
        val step = WirelessRetry.next(classify(quickTry), retries = 2, restartRedials = 2, retryWhenNotReady = false,
            hasSession = { false }, budget = { error("not asked for a redial") })
        assertEquals(Step.RedialNow, step)
        assertTrue(series(quickTry).all { it == Step.RedialNow })
    }

    @Test fun aQuickTryThatAlsoRestartedItsSetupDoesNotSpendARestartRedial() {
        val step = WirelessRetry.next(classify(quickTryRestarted), retries = 0, restartRedials = 0, retryWhenNotReady = true,
            hasSession = { false }, budget = { 2 })
        assertEquals(Step.RedialNow, step)
    }

    @Test fun aQuickTryOfACarThatWasReadyIsNotRedialled() {
        assertEquals(listOf(Step.GiveUp(vpnBlocked = false)), series(WirelessException("refused", quickTry = true)))
    }

    @Test fun aSetupRestartIsRedialledTwiceThenFallsThroughToTheNextRule() {
        assertEquals(listOf(Step.RedialCountingRestart, Step.RedialCountingRestart, Step.GiveUp(vpnBlocked = false)), series(restarted))
        assertEquals(
            listOf(Step.RedialCountingRestart, Step.RedialCountingRestart, Step.RetryAfter(10_000, 2), Step.RetryAfter(20_000, 2),
                Step.GiveUp(vpnBlocked = false)),
            series(restartedNotReady))
    }

    @Test fun aCarNotReadyWaitsTenThenTwentySecondsThenGivesUp() {
        assertEquals(listOf(Step.RetryAfter(10_000, 2), Step.RetryAfter(20_000, 2), Step.GiveUp(vpnBlocked = false)), series(hungUp))
    }

    @Test fun aLongerBudgetKeepsWaitingTwentySeconds() {
        val steps = series(hungUp, budget = 9)
        assertEquals(listOf(10_000L) + List(8) { 20_000L }, steps.filterIsInstance<Step.RetryAfter>().map { it.waitMs })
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
        val step = WirelessRetry.next(classify(hungUp), 0, 0, true, { true }, { asked++; 2 })
        assertEquals(Step.GiveUp(vpnBlocked = false), step)
        assertEquals(1, asked)
    }

    @Test fun theSessionIsNotLookedAtWhenNoRuleGetsToIt() {
        val noSessionRead = { error("no rule reads the session here") }
        assertEquals(Step.GiveUp(vpnBlocked = false), WirelessRetry.next(classify(other), 0, 0, true, noSessionRead, { 2 }))
        // Out of restart redials and out of retries: both rules stop before the session.
        assertEquals(Step.GiveUp(vpnBlocked = false),
            WirelessRetry.next(classify(restartedNotReady), retries = 2, restartRedials = 2, retryWhenNotReady = true, noSessionRead, { 2 }))
    }

    @Test fun theBudgetIsAskedOnceTheRedialsAreRuledOutEvenToGiveUp() {
        var asked = 0
        fun next(e: Throwable, restartRedials: Int = 0) =
            WirelessRetry.next(classify(e), 0, restartRedials, true, { false }, { asked++; 2 })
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
        assertEquals(listOf(Step.RetryAfter(10_000, 2), Step.RetryAfter(20_000, 2), Step.GiveUp(vpnBlocked = true)), series(vpnNotReady))
    }

    @Test fun flagsAreFoundOnNestedCauses() {
        val deep = IOException("outer", WirelessException("middle", RuntimeException("wrapped",
            WirelessBootstrapException("inner", whileNegotiating = true, setupRestarted = true,
                cause = WirelessVpnBlockedException(IOException("EPERM"))))))
        assertEquals(WirelessRetry.Failure(carNotReady = true, quickTry = false, setupRestarted = true, vpnBlocked = true), classify(deep))
        assertEquals(WirelessRetry.Failure(carNotReady = false, quickTry = false, setupRestarted = false, vpnBlocked = false), classify(other))
    }

    @Test fun quickTryIsOnlyReadOnTheOuterException() {
        assertTrue(classify(quickTry).quickTry)
        val wrapped = classify(IOException("wrapped", quickTry))
        assertFalse(wrapped.quickTry)
        assertTrue(wrapped.carNotReady)
    }

    @Test fun nothingTakingTheBluetoothConnectionIsNotReadyOnlyForAChangingWifiScreen() {
        val unreachable = WirelessException("nothing took the Bluetooth connection", IOException("refused"), serviceUnreachable = true)
        assertFalse(WirelessRetry.classify(unreachable, changingWifi = false).carNotReady)
        assertTrue(WirelessRetry.classify(unreachable, changingWifi = true).carNotReady)
    }
}
