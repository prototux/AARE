package net.prototux.aare.transport

import net.prototux.aare.transport.UsbReattach.Step
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a head unit's accessory is opened again after its session ended. */
class UsbComebackTest {
    /** The session ended at this time of the clock: the waits count from there. */
    private val end = 50_000L

    private fun UsbComeback.at(ms: Long, present: Boolean = true, permitted: Boolean = present) = look(present, permitted, end + ms)

    private fun afterALostLink() = UsbComeback(end, leftover = true)

    /** A car's goodbye can be the driver's doing: only some cars are come back to after it. */
    @Test fun aGoodbyeEndsItUnlessTheCarIsOneToComeBackTo() {
        assertTrue(UsbComeback.wanted(untrusted = false, goodbye = false, afterGoodbye = false))
        assertFalse(UsbComeback.wanted(untrusted = false, goodbye = true, afterGoodbye = false))
        assertTrue(UsbComeback.wanted(untrusted = false, goodbye = true, afterGoodbye = true))
        assertFalse(UsbComeback.wanted(untrusted = true, goodbye = false, afterGoodbye = true))
        assertFalse(UsbComeback.wanted(untrusted = true, goodbye = true, afterGoodbye = true))
    }

    /** Android lists the accessory of a lost link for up to 3 s. */
    @Test fun whatIsStillListedAfterALostLinkIsLeftAlone() {
        val comeback = afterALostLink()
        for (ms in UsbReattach.FIRST_LOOK_MS until UsbComeback.LEFTOVER_MS step UsbReattach.LOOK_EVERY_MS) assertEquals("$ms ms", Step.WAIT, comeback.at(ms))
        assertTrue(comeback.leftover)
    }

    /** No car is known to come back unannounced, but one that does isn't lost. */
    @Test fun listedAllAlongIsTriedInTheEnd() {
        val comeback = afterALostLink()
        assertEquals(Step.WAIT, comeback.at(UsbComeback.LEFTOVER_MS - 1))
        assertEquals(Step.OPEN, comeback.at(UsbComeback.LEFTOVER_MS))
        assertTrue("still only a guess", comeback.leftover)
    }

    @Test fun backAfterItWasAwayIsANewLink() {
        val comeback = afterALostLink()
        assertEquals(Step.WAIT, comeback.at(1_500, present = false))
        assertEquals(Step.OPEN, comeback.at(2_000))
        assertFalse(comeback.leftover)
    }

    /** Away and back between two looks: only Android's word tells. */
    @Test fun unpluggedCountsAsAway() {
        val comeback = afterALostLink()
        comeback.unplugged()
        assertEquals(Step.OPEN, comeback.at(UsbReattach.FIRST_LOOK_MS))
    }

    /** The lost link had the permission: Android takes it back with the accessory. */
    @Test fun listedWithoutThePermissionIsANewLink() {
        val comeback = afterALostLink()
        assertEquals(Step.WAIT, comeback.at(1_500, permitted = false))
        assertEquals(Step.OPEN, comeback.at(2_000))
    }

    /** Samsung phones don't grant it: the dialog comes when it always did. */
    @Test fun thePermissionIsAskedForAsBefore() {
        val comeback = afterALostLink()
        assertEquals(Step.WAIT, comeback.at(UsbReattach.ASK_AFTER_MS - 1, permitted = false))
        assertEquals(Step.ASK, comeback.at(UsbReattach.ASK_AFTER_MS, permitted = false))
    }

    @Test fun aHeadUnitBackLateIsTakenAndOneThatStaysAwayIsGivenUp() {
        assertEquals(Step.OPEN, afterALostLink().apply { at(3_500, present = false) }.at(12_000))
        val gone = afterALostLink()
        assertEquals(Step.WAIT, gone.at(UsbReattach.GIVE_UP_MS - 1, present = false))
        assertEquals(Step.GIVE_UP, gone.at(UsbReattach.GIVE_UP_MS, present = false))
    }

    /** A refused certificate, a timeout: AARE closed that link itself, and the head unit is still on it. */
    @Test fun aLinkAareClosedIsOpenedAgainAtTheFirstLook() {
        assertFalse(UsbComeback.mayBeLeftover(linkLost = false, answered = true, sinceAnnouncedMs = 20_000))
        assertFalse(UsbComeback.mayBeLeftover(linkLost = false, answered = false, sinceAnnouncedMs = null))
        assertEquals(Step.OPEN, UsbComeback(end, leftover = false).at(UsbReattach.FIRST_LOOK_MS))
    }

    @Test fun aLostLinkMayLeaveItsAccessoryListed() {
        assertTrue(UsbComeback.mayBeLeftover(linkLost = true, answered = true, sinceAnnouncedMs = 90_000))
        assertTrue(UsbComeback.mayBeLeftover(linkLost = true, answered = false, sinceAnnouncedMs = 20_000))
        assertTrue("opened without an announcement", UsbComeback.mayBeLeftover(linkLost = true, answered = false, sinceAnnouncedMs = null))
        assertTrue("a car that said something and left", UsbComeback.mayBeLeftover(linkLost = true, answered = true, sinceAnnouncedMs = 500))
    }

    /** #330, #476: the first link fails within a second of its announcement, and the next one works. */
    @Test fun aLinkThatFailedOnArrivalIsOpenedAgainAtTheFirstLook() {
        assertFalse(UsbComeback.mayBeLeftover(linkLost = true, answered = false, sinceAnnouncedMs = 800))
    }
}
