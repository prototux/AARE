package net.prototux.aare.audio

import net.prototux.aare.audio.CaptureMethod.AUDIO_POLICY
import net.prototux.aare.audio.CaptureMethod.PLAYBACK_CAPTURE
import net.prototux.aare.audio.CaptureMethod.ROOT_POLICY
import net.prototux.aare.audio.CaptureMethod.SHIZUKU
import net.prototux.aare.audio.CaptureMethod.SHIZUKU_POLICY
import net.prototux.aare.audio.CaptureRecovery.Action
import net.prototux.aare.audio.CaptureRecovery.Action.NextMethod
import net.prototux.aare.audio.CaptureRecovery.Decision
import net.prototux.aare.audio.CarAudioOut.Ended
import net.prototux.aare.audio.CarAudioOut.Ended.DIED
import net.prototux.aare.audio.CarAudioOut.Ended.REFUSED_AT_START
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * What a capture's end leads to, for every case: the table to edit when the behaviour changes.
 * `restartsAllowed` changes nothing yet, so both values are tried for each row; it becomes a column
 * with the first Restart. The session never asks about a DIED with hadWorked false (a capture that
 * died had started): those rows only keep the function total.
 */
class CaptureRecoveryTest {
    private data class Row(val method: CaptureMethod, val ended: Ended, val hadWorked: Boolean, val forced: Boolean,
        val action: Action, val remembered: Boolean)

    private val alone = NextMethod(moveOther = false)
    private val both = NextMethod(moveOther = true)

    private val table = listOf(
        //  method            ended             hadWorked forced action remembered
        Row(AUDIO_POLICY,     REFUSED_AT_START, false,    false, alone, true),
        Row(AUDIO_POLICY,     REFUSED_AT_START, false,    true,  alone, true),
        Row(AUDIO_POLICY,     REFUSED_AT_START, true,     false, alone, true),
        Row(AUDIO_POLICY,     REFUSED_AT_START, true,     true,  alone, true),
        Row(AUDIO_POLICY,     DIED,             false,    false, alone, true),
        Row(AUDIO_POLICY,     DIED,             false,    true,  alone, true),
        Row(AUDIO_POLICY,     DIED,             true,     false, alone, true),
        Row(AUDIO_POLICY,     DIED,             true,     true,  alone, true),
        Row(ROOT_POLICY,      REFUSED_AT_START, false,    false, both,  true),
        Row(ROOT_POLICY,      REFUSED_AT_START, false,    true,  both,  true),
        Row(ROOT_POLICY,      REFUSED_AT_START, true,     false, both,  true),
        Row(ROOT_POLICY,      REFUSED_AT_START, true,     true,  both,  true),
        Row(ROOT_POLICY,      DIED,             false,    false, both,  true),
        Row(ROOT_POLICY,      DIED,             false,    true,  both,  true),
        Row(ROOT_POLICY,      DIED,             true,     false, both,  true),
        Row(ROOT_POLICY,      DIED,             true,     true,  both,  true),
        Row(SHIZUKU_POLICY,   REFUSED_AT_START, false,    false, both,  true),
        Row(SHIZUKU_POLICY,   REFUSED_AT_START, false,    true,  both,  true),
        Row(SHIZUKU_POLICY,   REFUSED_AT_START, true,     false, both,  true),
        Row(SHIZUKU_POLICY,   REFUSED_AT_START, true,     true,  both,  true),
        Row(SHIZUKU_POLICY,   DIED,             false,    false, both,  true),
        Row(SHIZUKU_POLICY,   DIED,             false,    true,  both,  true),
        Row(SHIZUKU_POLICY,   DIED,             true,     false, both,  true),
        Row(SHIZUKU_POLICY,   DIED,             true,     true,  both,  true),
        Row(SHIZUKU,          REFUSED_AT_START, false,    false, alone, true),
        Row(SHIZUKU,          REFUSED_AT_START, false,    true,  alone, true),
        Row(SHIZUKU,          REFUSED_AT_START, true,     false, alone, true),
        Row(SHIZUKU,          REFUSED_AT_START, true,     true,  alone, true),
        Row(SHIZUKU,          DIED,             false,    false, alone, true),
        Row(SHIZUKU,          DIED,             false,    true,  alone, true),
        Row(SHIZUKU,          DIED,             true,     false, alone, true),
        Row(SHIZUKU,          DIED,             true,     true,  alone, true),
        Row(PLAYBACK_CAPTURE, REFUSED_AT_START, false,    false, alone, true),
        Row(PLAYBACK_CAPTURE, REFUSED_AT_START, false,    true,  alone, true),
        Row(PLAYBACK_CAPTURE, REFUSED_AT_START, true,     false, alone, true),
        Row(PLAYBACK_CAPTURE, REFUSED_AT_START, true,     true,  alone, true),
        Row(PLAYBACK_CAPTURE, DIED,             false,    false, alone, true),
        Row(PLAYBACK_CAPTURE, DIED,             false,    true,  alone, true),
        Row(PLAYBACK_CAPTURE, DIED,             true,     false, alone, true),
        Row(PLAYBACK_CAPTURE, DIED,             true,     true,  alone, true),
    )

    @Test fun theTableCoversEveryCaseOnce() {
        val cases = table.map { listOf(it.method, it.ended, it.hadWorked, it.forced) }
        assertEquals(CaptureMethod.entries.size * Ended.entries.size * 4, cases.toSet().size)
        assertEquals(cases.size, cases.toSet().size)
    }

    @Test fun everyEndLeadsToWhatTheTableSays() {
        for (row in table) for (restartsAllowed in listOf(true, false)) {
            assertEquals("$row, restartsAllowed=$restartsAllowed", Decision(row.action, row.remembered),
                CaptureRecovery.decide(row.method, row.ended, row.hadWorked, row.forced, restartsAllowed))
        }
    }
}
