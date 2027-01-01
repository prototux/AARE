package net.prototux.aare.host

import androidx.car.app.model.Template
import androidx.car.app.model.TemplateWrapper
import net.prototux.aare.host.CarAppConnection.Status
import net.prototux.aare.host.SurfaceCall.DESTROY_OLD
import net.prototux.aare.host.SurfaceCall.HOLD_UNTIL_SHOWN
import net.prototux.aare.host.SurfaceCall.KEEP_NEW
import net.prototux.aare.host.SurfaceCall.RELEASE_OTHER_OWNER
import net.prototux.aare.host.SurfaceCall.RESIZE_CHECK
import net.prototux.aare.host.SurfaceCall.SEND_NEW
import net.prototux.aare.host.VisibilityCall.PAUSE
import net.prototux.aare.host.VisibilityCall.RESUME
import net.prototux.aare.host.VisibilityCall.SEND_SURFACE
import net.prototux.aare.host.VisibilityCall.START
import net.prototux.aare.host.VisibilityCall.STOP
import net.prototux.aare.host.VisibilityCall.SURFACE_GONE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a hosted app is told, and in which order: the connection's behaviour, written down before it moved here. */
class CarAppSessionRulesTest {
    private val card = SurfaceSize(715, 696, 160)
    private val full = SurfaceSize(1184, 720, 160)

    private fun shown(
        started: Boolean = false,
        hasSurface: Boolean = true,
        hasSurfaceCallback: Boolean = true,
        surfaceGoneSent: Boolean = false,
        goneWhenHidden: Boolean = false,
    ) = visibilityCalls(true, started, hasSurface, hasSurfaceCallback, surfaceGoneSent, goneWhenHidden)

    private fun hidden(
        started: Boolean = true,
        hasSurface: Boolean = true,
        hasSurfaceCallback: Boolean = true,
        surfaceGoneSent: Boolean = false,
        goneWhenHidden: Boolean = false,
    ) = visibilityCalls(false, started, hasSurface, hasSurfaceCallback, surfaceGoneSent, goneWhenHidden)

    private fun surface(
        holder: SurfaceHolder,
        previous: SurfaceSize?,
        new: SurfaceSize,
        surfaceGoneSent: Boolean = false,
        sizedOnce: Boolean = false,
    ) = surfaceCalls(holder, previous, new, surfaceGoneSent, sizedOnce)

    // ---- shown and hidden

    @Test
    fun shownWithAKeptSurfaceStartsResumesAndSendsIt() {
        assertEquals(listOf(START, RESUME, SEND_SURFACE), shown())
    }

    @Test
    fun shownWithoutASurfaceOnlyStartsAndResumes() {
        assertEquals(listOf(START, RESUME), shown(hasSurface = false))
    }

    /** The surface is offered whether or not the app asked for one yet: sending it is what checks that. */
    @Test
    fun shownOffersTheSurfaceBeforeTheAppAskedForOne() {
        assertEquals(listOf(START, RESUME, SEND_SURFACE), shown(hasSurfaceCallback = false))
    }

    @Test
    fun shownAfterItsSurfaceWasTakenGetsItTheSameWay() {
        assertEquals(listOf(START, RESUME, SEND_SURFACE), shown(surfaceGoneSent = true, goneWhenHidden = true))
    }

    @Test
    fun hiddenPausesAndStops() {
        assertEquals(listOf(PAUSE, STOP), hidden())
    }

    @Test
    fun hiddenTakesTheSurfaceFirstFromAnAppThatDropsItsRendererOnStop() {
        assertEquals(listOf(SURFACE_GONE, PAUSE, STOP), hidden(goneWhenHidden = true))
    }

    @Test
    fun theSurfaceIsOnlyTakenWhenTheAppHoldsOneAndWasntToldYet() {
        assertEquals(listOf(PAUSE, STOP), hidden(goneWhenHidden = true, hasSurface = false))
        assertEquals(listOf(PAUSE, STOP), hidden(goneWhenHidden = true, hasSurfaceCallback = false))
        assertEquals(listOf(PAUSE, STOP), hidden(goneWhenHidden = true, surfaceGoneSent = true))
    }

    @Test
    fun nothingWhenAlreadyInThatState() {
        assertEquals(emptyList<VisibilityCall>(), shown(started = true))
        assertEquals(emptyList<VisibilityCall>(), hidden(started = false, goneWhenHidden = true))
    }

    // ---- a surface arrives

    @Test
    fun aFirstSurfaceIsKeptAndSent() {
        assertEquals(listOf(KEEP_NEW, SEND_NEW), surface(SurfaceHolder.NONE, null, card))
    }

    @Test
    fun theSameOwnerAtTheSameSizeIsSentAgain() {
        assertEquals(listOf(KEEP_NEW, SEND_NEW), surface(SurfaceHolder.SAME_OWNER, card, card.copy()))
    }

    @Test
    fun theSameOwnerAtANewSizeDestroysTheOldThenSendsTheNew() {
        assertEquals(listOf(DESTROY_OLD, KEEP_NEW, SEND_NEW), surface(SurfaceHolder.SAME_OWNER, card, full))
        assertEquals(listOf(DESTROY_OLD, KEEP_NEW, SEND_NEW), surface(SurfaceHolder.SAME_OWNER, card, card.copy(dpi = 240)))
    }

    /** States the connection shouldn't be in, and tolerates: the old surface is only destroyed for its own owner, and only when there is one. */
    @Test
    fun nothingIsDestroyedWithoutAPreviousSurfaceOfTheSameOwner() {
        assertEquals(listOf(KEEP_NEW, SEND_NEW), surface(SurfaceHolder.SAME_OWNER, null, card))
        assertEquals(listOf(KEEP_NEW, SEND_NEW), surface(SurfaceHolder.NONE, card, full))
    }

    @Test
    fun theResizeCheckIsOnlyForAppsThatSizeTheirMapOnce() {
        assertFalse(RESIZE_CHECK in surface(SurfaceHolder.SAME_OWNER, card, full))
        assertEquals(listOf(DESTROY_OLD, KEEP_NEW, SEND_NEW, RESIZE_CHECK), surface(SurfaceHolder.SAME_OWNER, card, full, sizedOnce = true))
        // At every surface, a first one or one of the same size too: the check itself compares the sizes.
        assertEquals(listOf(KEEP_NEW, SEND_NEW, RESIZE_CHECK), surface(SurfaceHolder.NONE, null, card, sizedOnce = true))
        assertEquals(listOf(KEEP_NEW, SEND_NEW, RESIZE_CHECK), surface(SurfaceHolder.SAME_OWNER, card, card, sizedOnce = true))
    }

    @Test
    fun anotherOwnersSurfaceIsDestroyedFirst() {
        assertEquals(listOf(RELEASE_OTHER_OWNER, KEEP_NEW, SEND_NEW), surface(SurfaceHolder.OTHER_OWNER, card, full))
        assertEquals(listOf(RELEASE_OTHER_OWNER, KEEP_NEW, SEND_NEW, RESIZE_CHECK), surface(SurfaceHolder.OTHER_OWNER, card, full, sizedOnce = true))
    }

    /** Held on "told its surface is gone" alone, not on being hidden: the rule has no visible to ask, as the connection never asked. */
    @Test
    fun aHiddenAppToldItsSurfaceIsGoneKeepsTheNewOneForWhenItIsShown() {
        assertEquals(listOf(KEEP_NEW, HOLD_UNTIL_SHOWN), surface(SurfaceHolder.SAME_OWNER, card, full, surfaceGoneSent = true))
        assertEquals(listOf(KEEP_NEW, HOLD_UNTIL_SHOWN), surface(SurfaceHolder.SAME_OWNER, card, card, surfaceGoneSent = true))
        assertEquals(listOf(RELEASE_OTHER_OWNER, KEEP_NEW, HOLD_UNTIL_SHOWN), surface(SurfaceHolder.OTHER_OWNER, card, full, surfaceGoneSent = true))
        assertEquals(listOf(KEEP_NEW, HOLD_UNTIL_SHOWN, RESIZE_CHECK), surface(SurfaceHolder.SAME_OWNER, card, full, surfaceGoneSent = true, sizedOnce = true))
    }

    // ---- a new session for a new map size

    @Test
    fun restartOnlyWhenReadyAndTheSizeDiffers() {
        assertTrue(resizeRestart(Status.READY, card, full))
        assertTrue(resizeRestart(Status.READY, card, card.copy(dpi = 240)))
        assertFalse(resizeRestart(Status.READY, card, card.copy()))
        for (status in Status.entries - Status.READY) assertFalse("$status", resizeRestart(status, card, full))
    }

    @Test
    fun noRestartBeforeTheSessionGotASurfaceOrWithoutOne() {
        assertFalse(resizeRestart(Status.READY, null, full))
        assertFalse(resizeRestart(Status.READY, card, null))
    }

    @Test
    fun noRestartForTheSizesOfLayoutsOnlyTried() {
        // Each check, 400 ms apart: three with the shelf open, then closed.
        var waited = false
        val waits = listOf(true, true, true, false, false).map { trying -> resizeWaits(trying, waited).also { waited = trying } }
        // One more wait after it closed: the map's old place may not be back yet at the first check.
        assertEquals(listOf(true, true, true, true, false), waits)
        assertFalse(resizeWaits(trying = false, waited = false)) // no shelf: at once, as before
    }

    // ---- its configuration

    private val day = AppConfig(SlotRoom(800, 480), 160, night = false)

    @Test
    fun aRunningAppIsToldOnlyWhatChanged() {
        assertTrue(configurationDue(Status.READY, day, day.copy(night = true)))
        assertTrue(configurationDue(Status.READY, day, day.copy(dpi = 200)))
        assertTrue(configurationDue(Status.READY, day, day.copy(room = SlotRoom(416, 456))))
        assertFalse(configurationDue(Status.READY, day, day.copy()))
    }

    @Test
    fun theRoomIsTheSlotsNotTheWholeScreens() {
        val whole = SlotRoom(800, 480)
        // The dashboard's map card on an 800x480 screen, and the full screen beside a 96 dp bar.
        assertEquals(SlotRoom(416, 456), slotRoom(416, 456, 160, whole))
        assertEquals(SlotRoom(704, 480), slotRoom(704, 480, 160, whole))
        // In dp, as the configuration wants it, whatever the density.
        assertEquals(SlotRoom(416, 456), slotRoom(624, 684, 240, whole))
    }

    @Test
    fun anAppNotLaidOutYetHasTheWholeScreen() {
        val whole = SlotRoom(800, 480)
        assertEquals(whole, slotRoom(0, 0, 160, whole))
        assertEquals(whole, slotRoom(416, 0, 160, whole))
        assertEquals(whole, slotRoom(416, 456, 0, whole))
    }

    @Test
    fun aTallSlotIsPortraitOnALandscapeScreen() {
        assertFalse(SlotRoom(416, 456).landscape)
        assertEquals(416, SlotRoom(416, 456).smallestDp)
        assertTrue(SlotRoom(704, 480).landscape)
        assertEquals(480, SlotRoom(704, 480).smallestDp)
        assertTrue(SlotRoom(480, 480).landscape)
    }

    @Test
    fun anAppThatIsStartingOrStoppedIsNotTold() {
        for (status in listOf(Status.IDLE, Status.CONNECTING, Status.FAILED)) {
            assertFalse(configurationDue(status, day, day.copy(night = true)))
            assertFalse(configurationDue(status, null, day))
        }
    }

    // ---- the app died

    @Test
    fun aDeathWhileIdleOrFailedIsIgnored() {
        assertEquals(AfterDeath.Ignored, afterDeath(Status.IDLE, visible = true, retries = 0, upMs = 0))
        assertEquals(AfterDeath.Ignored, afterDeath(Status.FAILED, visible = true, retries = 1, upMs = 90_000))
    }

    @Test
    fun aDeathWhileConnectingCountsLikeOneWhileReady() {
        assertEquals(AfterDeath.Reconnect(1, 1_000), afterDeath(Status.CONNECTING, visible = true, retries = 0, upMs = 0))
        assertEquals(AfterDeath.Reconnect(1, 1_000), afterDeath(Status.READY, visible = true, retries = 0, upMs = 5_000))
    }

    @Test
    fun reconnectsWaitASecondMoreEachTime() {
        assertEquals(AfterDeath.Reconnect(1, 1_000), afterDeath(Status.READY, true, 0, 2_000))
        assertEquals(AfterDeath.Reconnect(2, 2_000), afterDeath(Status.READY, true, 1, 2_000))
        assertEquals(AfterDeath.Reconnect(3, 3_000), afterDeath(Status.READY, true, 2, 2_000))
    }

    /** The count still moves on when it gives up, as it did. */
    @Test
    fun afterThreeReconnectsItGivesUp() {
        assertEquals(AfterDeath.GiveUp(4), afterDeath(Status.READY, true, 3, 2_000))
        assertEquals(AfterDeath.GiveUp(5), afterDeath(Status.READY, true, 4, 2_000))
    }

    @Test
    fun theCountResetsAfterAMinuteUp() {
        assertEquals(AfterDeath.Reconnect(1, 1_000), afterDeath(Status.READY, true, 3, 60_000))
        assertEquals(AfterDeath.Reconnect(1, 1_000), afterDeath(Status.READY, true, 7, 3_600_000))
        assertEquals(AfterDeath.GiveUp(4), afterDeath(Status.READY, true, 3, 59_999))
    }

    @Test
    fun offScreenItStaysStoppedAndNothingIsCounted() {
        assertEquals(AfterDeath.StayStopped(2), afterDeath(Status.READY, false, 2, 2_000))
        assertEquals(AfterDeath.StayStopped(3), afterDeath(Status.READY, false, 3, 2_000))
        assertEquals(AfterDeath.StayStopped(0), afterDeath(Status.READY, false, 3, 60_000))
    }

    @Test
    fun anAnswerWithoutItsTemplateOrIdIsNoAnswer() {
        val template = object : Template {}
        assertEquals(template to "7", contentOf(TemplateWrapper.wrap(template, "7")))
        // What the app's own process can send: the fields as its (buggy or hostile) code left them.
        fun without(field: String) = TemplateWrapper.wrap(template, "7").also { w ->
            TemplateWrapper::class.java.getDeclaredField(field).apply { isAccessible = true }.set(w, null)
        }
        assertNull(contentOf(without("mTemplate")))
        assertNull(contentOf(without("mId")))
    }
}
