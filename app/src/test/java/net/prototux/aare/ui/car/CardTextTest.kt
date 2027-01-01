package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Test

class CardTextTest {
    @Test
    fun aNumberTakesTheRoomItMayNeed() {
        assertEquals("000 kW", widest("5 kW"))
        assertEquals("000 kW", widest("-54 kW"))
        assertEquals("0000 kW", widest("-120 kW"))
        assertEquals("000°", widest("\u22122°"))
        assertEquals("000,1 kWh", widest("59,1 kWh"))
        assertEquals("Charging", widest("Charging"))
    }
}
