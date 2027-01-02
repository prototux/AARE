package net.prototux.aare.notify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneGuidanceArrowTest {
    private fun picture(share: Double, color: Int = -0x1) = IntArray(1000) { if (it < share * 1000) color else 0 }

    @Test fun `an arrow alone takes the screen's colour`() = assertTrue(PhoneGuidance.isBare(picture(0.3)))

    @Test fun `an arrow on a filled square or circle keeps its own`() {
        assertFalse(PhoneGuidance.isBare(picture(0.97)))
        assertFalse(PhoneGuidance.isBare(picture(0.78)))
    }

    @Test fun `a faint shadow around an arrow is no background`() = assertTrue(PhoneGuidance.isBare(picture(0.95, 0x30000000)))
}
