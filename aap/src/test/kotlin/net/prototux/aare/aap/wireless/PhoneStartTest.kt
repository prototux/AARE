package net.prototux.aare.aap.wireless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a head unit that sends no start request is asked for it, and until when its link is kept, on a clock of its own. */
class PhoneStartTest {
    private val answeredAt = 1_000_000L

    private fun at(seconds: Int) = answeredAt + seconds * 1_000

    private fun ours(patient: Boolean, delayMs: Long = 5_000) =
        PhoneStart(answeredAt, delayMs, retryMs = 2_000, limitMs = 50_000, unansweredMs = 10_000, patient = patient)

    @Test fun aHeadUnitGetsItsTimeToStartByItself() {
        val ours = ours(patient = true)
        assertEquals(at(5), ours.dueAt)
        assertFalse(ours.asked)
        assertEquals("nothing asked, nothing to wait for", 0, ours.worthUntil)
        ours.notNeeded()
        assertEquals(PhoneStart.NEVER, ours.dueAt)
    }

    @Test fun withoutADelayItIsNeverAsked() = assertEquals(PhoneStart.NEVER, ours(patient = true, delayMs = 0).dueAt)

    /** Ten seconds after the request are the same fifteen after the version exchange as ever. */
    @Test fun silenceEndsTheLinkTenSecondsAfterTheRequest() {
        val ours = ours(patient = true)
        ours.sent(at(5))
        assertEquals(PhoneStart.NEVER, ours.dueAt)
        assertEquals(at(15), ours.worthUntil)
    }

    @Test fun notYetIsAskedAgainAndWaitedOut() {
        val ours = ours(patient = true)
        ours.sent(at(5))
        assertTrue(ours.notYet(at(6)))
        assertEquals(at(8), ours.dueAt)
        assertEquals(at(55), ours.worthUntil)
        // it no longer answers: as good as gone
        ours.sent(at(8))
        assertEquals(at(18), ours.worthUntil)
        assertTrue(ours.notYet(at(9)))
        assertEquals(at(55), ours.worthUntil)
    }

    @Test fun notYetEndsAfterFiftySeconds() {
        val ours = ours(patient = true)
        ours.sent(at(5))
        ours.notYet(at(5))
        ours.sent(at(54))
        assertFalse(ours.notYet(at(56)))
        assertEquals(PhoneStart.NEVER, ours.dueAt)
        assertEquals("over already", at(55), ours.worthUntil)
    }

    /** The first dial: no answer, whatever it is, may make a link last longer that a redial would have helped. */
    @Test fun theFirstDialIsKeptNoLongerThanWithoutAsking() {
        val ours = ours(patient = false)
        ours.sent(at(5))
        assertEquals(0, ours.worthUntil)
        assertTrue("still asked again meanwhile", ours.notYet(at(6)))
        assertEquals(at(8), ours.dueAt)
        assertEquals(0, ours.worthUntil)
    }
}
