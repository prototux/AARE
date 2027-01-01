package net.prototux.aare.audio

import net.prototux.aare.audio.CaptureMethod.AUDIO_POLICY
import net.prototux.aare.audio.CaptureMethod.PLAYBACK_CAPTURE
import net.prototux.aare.audio.CaptureMethod.ROOT_POLICY
import net.prototux.aare.audio.CaptureMethod.SHIZUKU
import net.prototux.aare.audio.CaptureMethod.SHIZUKU_POLICY
import net.prototux.aare.audio.CaptureRecovery.Action
import net.prototux.aare.audio.CaptureRecovery.Action.GiveUp
import net.prototux.aare.audio.CaptureRecovery.Action.NextMethod
import net.prototux.aare.audio.CaptureRecovery.Action.Restart
import net.prototux.aare.audio.CaptureRecovery.Action.Wait
import net.prototux.aare.audio.CaptureRecovery.Decision
import net.prototux.aare.audio.CaptureRestartLimiter.Attempt
import net.prototux.aare.audio.CarAudioOut.Ended
import net.prototux.aare.audio.CarAudioOut.Ended.DIED
import net.prototux.aare.audio.CarAudioOut.Ended.REFUSED_AT_START
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a capture's end leads to, for every case: the table to edit when the behaviour changes.
 * `restart` is whether the method's limiter still allows one; null where it changes nothing (both
 * are tried). No restart is pending in the table: that case has its own tests. The session never
 * asks about a DIED with hadWorked false (a capture that died had started): those rows only keep
 * the function total, and step down as every end did before restarts.
 */
class CaptureRecoveryTest {
    private data class Row(val method: CaptureMethod, val ended: Ended, val hadWorked: Boolean, val forced: Boolean,
        val restart: Boolean?, val action: Action, val remembered: Boolean)

    private val attempt = Attempt(2, 1_000)
    private val alone = NextMethod(moveOther = false)
    private val both = NextMethod(moveOther = true)
    private val again = Restart(attempt, both = false)
    private val againBoth = Restart(attempt, both = true)
    private val giveUp = GiveUp(moveOther = false)
    private val giveUpBoth = GiveUp(moveOther = true)

    private val table = listOf(
        //  method            ended             hadWorked forced restart  action     remembered
        Row(AUDIO_POLICY,     REFUSED_AT_START, false,    false, null,    alone,     true),
        Row(AUDIO_POLICY,     REFUSED_AT_START, true,     false, null,    alone,     true),
        Row(AUDIO_POLICY,     REFUSED_AT_START, false,    true,  null,    alone,     true),
        Row(AUDIO_POLICY,     REFUSED_AT_START, true,     true,  null,    alone,     true),
        Row(AUDIO_POLICY,     DIED,             false,    false, null,    alone,     true),
        Row(AUDIO_POLICY,     DIED,             false,    true,  null,    alone,     true),
        Row(AUDIO_POLICY,     DIED,             true,     false, true,    again,     false),
        Row(AUDIO_POLICY,     DIED,             true,     false, false,   alone,     true),
        Row(AUDIO_POLICY,     DIED,             true,     true,  true,    again,     false),
        Row(AUDIO_POLICY,     DIED,             true,     true,  false,   giveUp,    true),
        Row(ROOT_POLICY,      REFUSED_AT_START, false,    false, null,    both,      true),
        Row(ROOT_POLICY,      REFUSED_AT_START, true,     false, null,    both,      true),
        Row(ROOT_POLICY,      REFUSED_AT_START, false,    true,  null,    both,      true),
        Row(ROOT_POLICY,      REFUSED_AT_START, true,     true,  null,    both,      true),
        Row(ROOT_POLICY,      DIED,             false,    false, null,    both,      true),
        Row(ROOT_POLICY,      DIED,             false,    true,  null,    both,      true),
        Row(ROOT_POLICY,      DIED,             true,     false, true,    againBoth, false),
        Row(ROOT_POLICY,      DIED,             true,     false, false,   both,      true),
        Row(ROOT_POLICY,      DIED,             true,     true,  true,    againBoth, false),
        Row(ROOT_POLICY,      DIED,             true,     true,  false,   giveUpBoth, true),
        Row(SHIZUKU_POLICY,   REFUSED_AT_START, false,    false, null,    both,      true),
        Row(SHIZUKU_POLICY,   REFUSED_AT_START, true,     false, null,    both,      true),
        Row(SHIZUKU_POLICY,   REFUSED_AT_START, false,    true,  null,    both,      true),
        Row(SHIZUKU_POLICY,   REFUSED_AT_START, true,     true,  null,    both,      true),
        Row(SHIZUKU_POLICY,   DIED,             false,    false, null,    both,      true),
        Row(SHIZUKU_POLICY,   DIED,             false,    true,  null,    both,      true),
        Row(SHIZUKU_POLICY,   DIED,             true,     false, true,    againBoth, false),
        Row(SHIZUKU_POLICY,   DIED,             true,     false, false,   both,      true),
        Row(SHIZUKU_POLICY,   DIED,             true,     true,  true,    againBoth, false),
        Row(SHIZUKU_POLICY,   DIED,             true,     true,  false,   giveUpBoth, true),
        Row(SHIZUKU,          REFUSED_AT_START, false,    false, null,    alone,     true),
        Row(SHIZUKU,          REFUSED_AT_START, true,     false, null,    alone,     true),
        Row(SHIZUKU,          REFUSED_AT_START, false,    true,  null,    alone,     true),
        Row(SHIZUKU,          REFUSED_AT_START, true,     true,  null,    alone,     true),
        Row(SHIZUKU,          DIED,             false,    false, null,    alone,     true),
        Row(SHIZUKU,          DIED,             false,    true,  null,    alone,     true),
        Row(SHIZUKU,          DIED,             true,     false, true,    again,     false),
        Row(SHIZUKU,          DIED,             true,     false, false,   alone,     true),
        Row(SHIZUKU,          DIED,             true,     true,  true,    again,     false),
        Row(SHIZUKU,          DIED,             true,     true,  false,   giveUp,    true),
        Row(PLAYBACK_CAPTURE, REFUSED_AT_START, false,    false, null,    alone,     true),
        Row(PLAYBACK_CAPTURE, REFUSED_AT_START, true,     false, null,    alone,     true),
        Row(PLAYBACK_CAPTURE, REFUSED_AT_START, false,    true,  null,    alone,     true),
        Row(PLAYBACK_CAPTURE, REFUSED_AT_START, true,     true,  null,    alone,     true),
        Row(PLAYBACK_CAPTURE, DIED,             false,    false, null,    alone,     true),
        Row(PLAYBACK_CAPTURE, DIED,             false,    true,  null,    alone,     true),
        Row(PLAYBACK_CAPTURE, DIED,             true,     false, true,    again,     false),
        Row(PLAYBACK_CAPTURE, DIED,             true,     false, false,   alone,     true),
        Row(PLAYBACK_CAPTURE, DIED,             true,     true,  true,    again,     false),
        Row(PLAYBACK_CAPTURE, DIED,             true,     true,  false,   giveUp,    true),
    )

    private fun cases(row: Row) = (row.restart?.let { listOf(it) } ?: listOf(true, false))
        .map { listOf(row.method, row.ended, row.hadWorked, row.forced, it) }

    private fun decide(row: Row, restart: Boolean, pending: Boolean = false) = CaptureRecovery.decide(row.method, row.ended,
        row.hadWorked, row.forced, restart = attempt.takeIf { restart }, restartPending = pending)

    @Test fun theTableCoversEveryCaseOnce() {
        val cases = table.flatMap(::cases)
        assertEquals(CaptureMethod.entries.size * Ended.entries.size * 8, cases.toSet().size)
        assertEquals(cases.size, cases.toSet().size)
    }

    @Test fun everyEndLeadsToWhatTheTableSays() {
        for (row in table) for (restart in row.restart?.let { listOf(it) } ?: listOf(true, false)) {
            assertEquals("$row, restart=$restart", Decision(row.action, row.remembered), decide(row, restart))
        }
    }

    @Test fun aRefusalNeverRestartsAndIsAlwaysRemembered() {
        for (row in table.filter { it.ended == REFUSED_AT_START }) for (restart in listOf(true, false)) for (pending in listOf(true, false)) {
            assertEquals("$row", Decision(NextMethod(row.method in CaptureOrder.FAILURE_MOVES_BOTH), true), decide(row, restart, pending))
        }
    }

    @Test fun aSecondDeathWhileARestartWaitsDoesNothing() {
        for (row in table.filter { it.ended == DIED && it.hadWorked }) for (restart in listOf(true, false)) {
            assertEquals("$row", Decision(Wait, rememberRefusal = false), decide(row, restart, pending = true))
        }
    }

    @Test fun aForcedMethodIsNeverLeftForAnotherAfterItWorked() {
        for (row in table.filter { it.forced && it.ended == DIED && it.hadWorked }) for (restart in listOf(true, false)) for (pending in listOf(true, false)) {
            val action = decide(row, restart, pending).action
            assertTrue("$row, restart=$restart, pending=$pending: $action", action is Restart || action is Wait || action is GiveUp)
        }
    }

    @Test fun aWaitingRestartChangesNothingForADeathThatNeverWorked() {
        for (row in table.filter { it.ended == DIED && !it.hadWorked }) for (restart in listOf(true, false)) {
            assertEquals("$row", Decision(NextMethod(row.method in CaptureOrder.FAILURE_MOVES_BOTH), true), decide(row, restart, pending = true))
        }
    }

    // The table with the real limiter, as the session uses them: one limiter per method.

    private var now = 5_000_000L
    private val limiters = HashMap<CaptureMethod, CaptureRestartLimiter>()

    /** [method] died after it had worked; the restart it leads to is counted, as the session does. */
    private fun died(method: CaptureMethod, forced: Boolean = false, hadWorked: Boolean = true): Decision {
        val limiter = limiters.getOrPut(method) { CaptureRestartLimiter { now } }
        return CaptureRecovery.decide(method, DIED, hadWorked, forced, limiter.next(), restartPending = false)
            .also { if (it.action is Restart) limiter.record() }
    }

    private fun restartOf(decision: Decision): Attempt? = (decision.action as? Restart)?.attempt

    @Test fun aMethodThatDiedAfterWorkingRestartsThreeTimesThenStepsDown() {
        assertEquals(Decision(Restart(Attempt(1, 500), both = true), rememberRefusal = false), died(SHIZUKU_POLICY))
        now += 10_000
        assertEquals(Decision(Restart(Attempt(2, 1_000), both = true), rememberRefusal = false), died(SHIZUKU_POLICY))
        now += 10_000
        assertEquals(Decision(Restart(Attempt(3, 2_000), both = true), rememberRefusal = false), died(SHIZUKU_POLICY))
        now += 10_000
        assertEquals(Decision(both, rememberRefusal = true), died(SHIZUKU_POLICY))
    }

    @Test fun aMethodThatDiedWithoutEverStartingStepsDownAtOnce() {
        assertEquals(Decision(alone, rememberRefusal = true), died(SHIZUKU, hadWorked = false))
    }

    @Test fun aForcedMethodRestartsThenGivesUp() {
        repeat(3) { assertEquals(it + 1, restartOf(died(ROOT_POLICY, forced = true))?.number) }
        assertEquals(Decision(giveUpBoth, rememberRefusal = true), died(ROOT_POLICY, forced = true))
    }

    @Test fun eachMethodHasItsOwnLimit() {
        repeat(3) { died(ROOT_POLICY) }
        assertNull(restartOf(died(ROOT_POLICY)))
        assertEquals(Attempt(1, 500), restartOf(died(SHIZUKU_POLICY)))
    }

    @Test fun aQuietMinuteAllowsRestartsAgain() {
        repeat(3) { died(SHIZUKU) }
        now += CaptureRestartLimiter.WINDOW_MS
        assertEquals(Decision(Restart(Attempt(1, 500), both = false), rememberRefusal = false), died(SHIZUKU))
    }
}
