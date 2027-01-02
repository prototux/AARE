package net.prototux.aare.service

import net.prototux.aare.aap.wireless.WppStartReason.AUTOMATIC_RESTART
import net.prototux.aare.aap.wireless.WppStartReason.AUTO_LAUNCH
import net.prototux.aare.aap.wireless.WppStartReason.USER_REQUEST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Which of the car's requests to start are taken: during a session, and after a Disconnect on the phone. */
class CarStartTest {
    private fun inSession(ageMs: Long = 60_000, pictureShown: Boolean = false, sinceTakenMs: Long? = null) =
        CarStart.refusedInSession(ageMs, pictureShown, sinceTakenMs)

    private fun afterDisconnect(reason: Int?, sinceMs: Long = 60_000, sinceTakenMs: Long? = null) =
        CarStart.refusedAfterDisconnect(reason, sinceMs, sinceTakenMs)

    @Test fun aSessionWhosePictureIsNotShownStartsAfresh() {
        assertNull(inSession())
        assertNull(inSession(ageMs = CarStart.SETTLED_MS))
    }

    @Test fun aSessionTheCarShowsGoesOn() {
        assertNotNull(inSession(pictureShown = true))
    }

    @Test fun aSessionThatJustStartedGoesOn() {
        assertNotNull(inSession(ageMs = 0))
        assertNotNull(inSession(ageMs = CarStart.SETTLED_MS - 1))
    }

    @Test fun onlyThePersonUndoesADisconnect() {
        assertNull(afterDisconnect(USER_REQUEST))
        for (reason in listOf(AUTO_LAUNCH, AUTOMATIC_RESTART, null, 7)) assertNotNull("$reason", afterDisconnect(reason))
    }

    /** A car that gives each request the person's reason must not undo every Disconnect at once. */
    @Test fun aRequestRightAfterTheDisconnectIsTheCarsOwn() {
        assertNotNull(afterDisconnect(USER_REQUEST, sinceMs = CarStart.REACTION_MS - 1))
        assertNull(afterDisconnect(USER_REQUEST, sinceMs = CarStart.REACTION_MS))
    }

    /** A car that asks every 5 s and never shows the picture: one new session in 30 s, not one each time. */
    @Test fun aCarThatKeepsAskingIsTakenOnceInAWhile() {
        var takenAt: Long? = null
        val taken = (60_000L..150_000L step 5_000L).filter { now ->
            (inSession(sinceTakenMs = takenAt?.let { now - it }) == null).also { if (it) takenAt = now }
        }
        assertEquals(listOf(60_000L, 90_000L, 120_000L, 150_000L), taken)
        assertNotNull(afterDisconnect(USER_REQUEST, sinceTakenMs = CarStart.BETWEEN_MS - 1))
        assertNull(afterDisconnect(USER_REQUEST, sinceTakenMs = CarStart.BETWEEN_MS))
    }
}
