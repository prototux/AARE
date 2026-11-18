package net.prototux.aare.transport.wireless

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A car rule and what its Bluetooth drops mean. A radio and an Android Auto adapter are usually
 * two devices, and the adapter hangs up on purpose after handing over to Wi-Fi, so only the
 * radio's own drop may be read as "the car left".
 */
class CarConnectionTest {
    @Test fun targetWinsWhenSet() {
        val c = CarConnection("Corsa", trigger = "EC:D9:09:6F:4C:C3", target = "00:02:5B:BF:E9:78")
        assertEquals("00:02:5B:BF:E9:78", c.address)
    }

    @Test fun blankTargetFallsBackToTheTrigger() {
        val c = CarConnection("Built-in", trigger = "EC:D9:09:6F:4C:C3")
        assertEquals("EC:D9:09:6F:4C:C3", c.address)
        assertFalse(c.separateTrigger)
    }

    @Test fun sameTargetAsTriggerIsNotSeparate() {
        val c = CarConnection("Built-in", trigger = "EC:D9:09:6F:4C:C3", target = "ec:d9:09:6f:4c:c3")
        assertFalse(c.separateTrigger)
    }

    @Test fun adapterIsASeparateTrigger() {
        val c = CarConnection("Corsa", trigger = "EC:D9:09:6F:4C:C3", target = "00:02:5B:BF:E9:78")
        assertTrue(c.separateTrigger)
    }

    @Test fun matchesBothEnds() {
        val c = CarConnection("Corsa", trigger = "EC:D9:09:6F:4C:C3", target = "00:02:5B:BF:E9:78")
        assertTrue(c.matches("ec:d9:09:6f:4c:c3"))
        assertTrue(c.matches("00:02:5B:BF:E9:78"))
        assertFalse(c.matches("C8:09:A8:F2:72:D5"))
    }

    @Test fun roundTripsThroughJson() {
        val list = listOf(
            CarConnection("Corsa", "EC:D9:09:6F:4C:C3", "00:02:5B:BF:E9:78", enabled = false),
            CarConnection("Built-in", "C8:09:A8:F2:72:D5"),
        )
        val back = CarConnection.decodeAll(CarConnection.encodeAll(list))
        assertEquals(list, back)
    }

    @Test fun aRuleWithoutATriggerIsDropped() {
        assertTrue(CarConnection.decodeAll("""[{"name":"x","trigger":""}]""").isEmpty())
        assertTrue(CarConnection.decodeAll("not json").isEmpty())
    }
}
