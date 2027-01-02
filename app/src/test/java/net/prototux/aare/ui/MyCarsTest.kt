package net.prototux.aare.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Which cars *My cars* lists, which page a car has, and the trusted head units that belong to none. */
class MyCarsTest {
    private val golf = "00:14:09:A6:C1:A7"
    private val yaris = "AA:BB:CC:DD:EE:FF"
    private val clio = "11:22:33:44:55:66"
    private val names = mapOf(golf to "Golf")
    private val known = mapOf("Golf" to 100L, "XC40" to 300L)

    @Test fun `the cars that connected come first, the last one on top, then the paired ones that never did`() {
        val paired = listOf(yaris to "TOYOTA Yaris", golf to "VW BT 1234", clio to "Clio")
        assertEquals(
            listOf(ListedCar("XC40", "XC40", 300L), ListedCar("Golf", "Golf", 100L), ListedCar(clio, "Clio", null), ListedCar(yaris, "TOYOTA Yaris", null)),
            listedCars(known, paired, names::get),
        )
    }

    @Test fun `a car whose name is no longer on the list counts as never connected`() {
        assertEquals(listOf(ListedCar(golf, "VW BT 1234", null)), listedCars(emptyMap(), listOf(golf to "VW BT 1234"), names::get))
    }

    @Test fun `no car at all`() {
        assertEquals(emptyList<ListedCar>(), listedCars(emptyMap(), emptyList(), names::get))
    }

    @Test fun `a page opened by address becomes the car's own once it connected`() {
        assertEquals("Golf", carOpened(golf, known, names::get))
        assertEquals(yaris, carOpened(yaris, known, names::get))
        assertEquals("XC40", carOpened("XC40", known, names::get))
    }

    @Test fun `only head units of no listed car are left over`() {
        val sha = setOf("ab12")
        val pins = mapOf(golf to sha, "wpp:$golf" to sha, yaris to sha, "tcp" to sha, "usb:Maker|Model|1" to sha)
        assertEquals(setOf(yaris, "tcp", "usb:Maker|Model|1"), pinsOfNoCar(pins, listOf(golf.lowercase())).keys)
        // The car list keeps every key in upper case.
        assertEquals(setOf("tcp"), pinsOfNoCar(pins, listOf(golf, yaris, "USB:MAKER|MODEL|1")).keys)
        assertEquals(pins, pinsOfNoCar(pins, emptyList()))
    }
}
