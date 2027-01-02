package net.prototux.aare.knob

import android.view.KeyEvent
import net.prototux.aare.link.CarKeyCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KnobProtocolTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    @Test fun keysComeDownAndUpWithTheirCodeLittleEndian() {
        assertEquals(KnobEvent.Key(KeyEvent.KEYCODE_DPAD_CENTER, true), KnobProtocol.parse(bytes(0x01, 23, 0, 0)))
        assertEquals(KnobEvent.Key(KeyEvent.KEYCODE_BACK, false), KnobProtocol.parse(bytes(0x03, 4, 0, 0)))
        assertEquals(KnobEvent.Key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, true), KnobProtocol.parse(bytes(0x01, 85, 0, 0)))
        // A button with no key of its own: BUTTON_1 to BUTTON_16 (188-203).
        assertEquals(KnobEvent.Key(KeyEvent.KEYCODE_BUTTON_1, true), KnobProtocol.parse(bytes(0x01, 188, 0, 0)))
        assertEquals(KnobEvent.Key(KeyEvent.KEYCODE_BUTTON_16, false), KnobProtocol.parse(bytes(0x03, 203, 0, 0)))
        // The car's own keys, past 65535: NAVIGATION is 65538, 0x010002.
        assertEquals(KnobEvent.Key(CarKeyCodes.KEYCODE_NAVIGATION, true), KnobProtocol.parse(bytes(0x01, 0x02, 0x00, 0x01)))
    }

    @Test fun turnsAreSigned() {
        assertEquals(KnobEvent.Rotate(1), KnobProtocol.parse(bytes(0x02, 1, 0, 0)))
        assertEquals(KnobEvent.Rotate(-1), KnobProtocol.parse(bytes(0x02, 0xff, 0, 0)))
        assertEquals(KnobEvent.Rotate(-3), KnobProtocol.parse(bytes(0x02, 0xfd, 0, 0)))
        assertNull(KnobProtocol.parse(bytes(0x02, 0, 0, 0)))
    }

    @Test fun aTurnMovesAtMostMaxSteps() {
        assertEquals(KnobEvent.Rotate(KnobProtocol.MAX_STEPS), KnobProtocol.parse(bytes(0x02, 127, 0, 0)))
        assertEquals(KnobEvent.Rotate(-KnobProtocol.MAX_STEPS), KnobProtocol.parse(bytes(0x02, 0x80, 0, 0)))
    }

    @Test fun keysStillDownAreReleasedOnce() {
        val held = HeldKeys()
        held.track(KnobEvent.Key(KeyEvent.KEYCODE_HOME, true))
        held.track(KnobEvent.Key(KeyEvent.KEYCODE_BACK, true))
        held.track(KnobEvent.Key(KeyEvent.KEYCODE_BACK, false))
        held.track(KnobEvent.Rotate(2))
        assertEquals(listOf(KnobEvent.Key(KeyEvent.KEYCODE_HOME, false)), held.releaseAll())
        assertEquals(emptyList<KnobEvent.Key>(), held.releaseAll())
    }

    @Test fun anythingElseIsDropped() {
        assertNull(KnobProtocol.parse(null))
        assertNull(KnobProtocol.parse(bytes(0x01, 23, 0)))
        assertNull(KnobProtocol.parse(bytes(0x03, 23, 0)))
        assertNull(KnobProtocol.parse(bytes(0x07, 1, 0, 0)))
        // A key no knob has: the power key, a letter, or a code past 255.
        assertNull(KnobProtocol.parse(bytes(0x01, KeyEvent.KEYCODE_POWER, 0, 0)))
        assertNull(KnobProtocol.parse(bytes(0x01, KeyEvent.KEYCODE_A, 0, 0)))
        assertNull(KnobProtocol.parse(bytes(0x01, 23, 1, 0)))
        assertNull(KnobProtocol.parse(bytes(0x01, 23, 0, 1)))
    }
}
