package net.prototux.aare.video

import android.view.Display
import net.prototux.aare.video.PhoneBeats.Beats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneBeatsTest {
    private val real = "app: state=VSync VSyncState={displayId=4619827555876906240, count=44318237}\nmWorkDuration=16.60\n"
    private val madeUp = "app: state=SyntheticVSync VSyncState={displayId=4619827555876906240, count=44270482, synthetic}\nmWorkDuration=16.60\n"
    private val asked = mutableListOf<Int>()
    private var slept = 0L
    /** Whether the beats are made up now. */
    private var bad = false
    private val latest get() = slept >= PhoneBeats.LOOKS_MS.sum()

    /** A phone that makes the beats up from [atMs] on, until the app's display is turned on again; [cures] false: for ever. */
    private fun phone(screen: Int = Display.STATE_OFF, atMs: Long? = 0, can: Boolean = true, cures: Boolean = true) = PhoneBeats(
        { screen }, { if (bad) madeUp else real },
        request = {
            asked += it
            if (it == Display.STATE_UNKNOWN && can && cures) bad = false
            can
        },
        sleep = { ms -> if (atMs != null && slept <= atMs && atMs < slept + ms) bad = true; slept += ms },
    )

    @Test fun readsAndroidsWords() {
        assertTrue(PhoneBeats.areMadeUp(madeUp))
        assertTrue(PhoneBeats.areMadeUp("app: state=Idle VSyncState={displayId=1, count=0, synthetic}\r\n"))
        assertFalse(PhoneBeats.areMadeUp(real))
        assertFalse(PhoneBeats.areMadeUp("app: state=Idle VSyncState=\n  synthetic"))
        assertFalse(PhoneBeats.areMadeUp(""))
    }

    @Test fun nothingIsDoneWhileThePhonesScreenIsOn() {
        assertEquals(Beats.REAL, phone(Display.STATE_ON).settle())
        assertEquals(0L, slept)
        assertEquals(emptyList<Int>(), asked)
    }

    @Test fun realBeatsAndUnreadableOnesAreLeftAlone() {
        assertEquals(Beats.REAL, phone(atMs = null).settle())
        assertEquals(Beats.REAL, PhoneBeats({ Display.STATE_OFF }, { null }, { asked += it; true }, {}).settle())
        assertEquals(emptyList<Int>(), asked)
    }

    @Test fun theDisplayDozesOnce() {
        assertEquals(Beats.SETTLED, phone().settle())
        assertEquals(listOf(Display.STATE_DOZE, Display.STATE_UNKNOWN), asked)
    }

    @Test fun beatsThatChangeLaterAreSeenToo() {
        assertEquals(Beats.SETTLED, phone(atMs = 500).settle())
        assertEquals(listOf(Display.STATE_DOZE, Display.STATE_UNKNOWN), asked)
        assertTrue(latest)
    }

    @Test fun aPhoneThatCantIsAskedOnce() {
        assertEquals(Beats.MADE_UP, phone(can = false).settle())
        assertEquals(listOf(Display.STATE_DOZE, Display.STATE_UNKNOWN), asked)
    }

    @Test fun beatsThatStayMadeUpAreReported() {
        assertEquals(Beats.MADE_UP, phone(cures = false).settle())
        assertEquals(PhoneBeats.LOOKS_MS.size * 2, asked.size)
    }

    @Test fun aNewerCallTakesOver() {
        phone().settle(wanted = { false })
        assertEquals(emptyList<Int>(), asked)
    }

    @Test fun theDisplayIsTurnedOnAgainAfterAFailureToo() {
        val failing = PhoneBeats({ Display.STATE_OFF }, { madeUp }, { asked += it; if (it == Display.STATE_DOZE) error("gone") else true }, {})
        runCatching { failing.settle() }
        assertEquals(listOf(Display.STATE_DOZE, Display.STATE_UNKNOWN), asked)
    }
}
