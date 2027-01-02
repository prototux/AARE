package net.prototux.aare.carplay.input

import kotlin.random.Random
import net.prototux.aare.carplay.accessory.hex
import net.prototux.aare.link.TouchAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InputDeviceTest {
    private fun device(descriptor: String, width: Int = 1280, height: Int = 480) = InputDevice(ReportDescriptor.parse(hex(descriptor))!!, width, height)

    /** As "DOWN0 0:100,50": the action, whose it is, and all fingers. */
    private fun InputDevice.says(report: String): List<String> = take(hex(report)).map { e ->
        when (e) {
            is InputEvent.Touch -> with(e.touch) { "$action$actionIndex " + points.joinToString(" ") { "${it.id}:${it.x},${it.y}" } }
            is InputEvent.Pad -> with(e.touch) { "pad $action " + points.joinToString(" ") { "${it.id}:${it.x},${it.y}" } }
            is InputEvent.Keys -> e.keys.joinToString(" ", "keys ") { (if (it.down) "+" else "-") + it.code }
            is InputEvent.Turn -> "turn ${e.steps}"
        }
    }

    // [down: 1 bit and 7 empty][X: 16 bits, to 1279][Y: 16 bits, to 479]
    private val oneFinger = "05 0D 09 04 A1 01 09 22 A1 02 09 42 15 00 25 01 75 01 95 01 81 02 75 07 81 03 05 01 09 30 26 FF 04 75 10 81 02 09 31 26 DF 01 81 02 C0 C0"
    private fun finger(x: String, y: String) = "05 0D 09 22 A1 02 09 51 15 00 25 0F 75 08 95 01 81 02 09 42 25 01 81 02 05 01 09 30 26 $x 75 10 81 02 09 31 26 $y 81 02 C0"
    private val twoFingers = "05 0D 09 04 A1 01 ${finger("FF 7F", "FF 7F")} ${finger("FF 7F", "FF 7F")} C0"

    @Test
    fun oneFingerDownAndUp() {
        val d = device(oneFinger)
        assertTrue(d.isTouchscreen); assertFalse(d.hasKnob); assertNull(d.touchpad)
        assertEquals(listOf("DOWN0 0:100,50"), d.says("01 64 00 32 00"))
        assertEquals("the same again is nothing new", emptyList<String>(), d.says("01 64 00 32 00"))
        assertEquals(listOf("MOVE0 0:1279,479"), d.says("01 FF 04 DF 01"))
        assertEquals("up where it was, whatever the report says", listOf("UP0 0:1279,479"), d.says("00 00 00 00 00"))
    }

    @Test
    fun twoFingersWithARangeOfTheirOwn() {
        val d = device(twoFingers)
        assertEquals(listOf("DOWN0 3:640,240"), d.says("03 01 00 40 00 40 00 00 00 00 00 00"))
        assertEquals(listOf("MOVE0 3:0,240", "POINTER_DOWN1 3:0,240 4:1279,479"), d.says("03 01 00 00 00 40 04 01 FF 7F FF 7F"))
        assertEquals("the other slot, the same finger", listOf("POINTER_UP0 3:0,240 4:1279,479"), d.says("04 01 FF 7F FF 7F 03 00 00 00 00 00"))
        assertEquals(listOf("UP0 4:1279,479"), d.says("00 00 00 00 00 00 00 00 00 00 00 00"))
    }

    /** It declares 32767 and sends pixels. */
    @Test
    fun aRangeThatIsNotTrue() {
        val d = device(twoFingers)
        assertEquals(listOf("DOWN0 1:1000,400"), d.says("01 01 E8 03 90 01 00 00 00 00 00 00"))
    }

    @Test
    fun aTouchpad() {
        val d = device(oneFinger.replace("05 0D 09 04 A1 01", "05 0D 09 05 A1 01"))
        assertFalse(d.isTouchscreen); assertEquals(1279, d.touchpad!!.width)
        assertEquals(listOf("pad DOWN 0:100,50"), d.says("01 64 00 32 00"))
    }

    // [select, home, back: 1 bit each, 5 empty][X][Y][wheel]: signed bytes
    private val knob = "05 01 09 08 A1 01 05 09 09 01 15 00 25 01 75 01 95 01 81 02 05 0C 0A 23 02 81 02 0A 24 02 81 02 75 05 81 03 " +
        "05 01 09 30 09 31 15 81 25 7F 75 08 95 02 81 02 09 38 95 01 81 06 C0"

    @Test
    fun aKnobThatTilts() {
        val d = device(knob)
        assertTrue(d.hasKnob); assertFalse(d.isTouchscreen)
        assertEquals(listOf("keys +23"), d.says("01 00 00 00")); assertEquals(listOf("keys -23"), d.says("00 00 00 00"))
        assertEquals(listOf("turn 2"), d.says("00 00 00 02")); assertEquals("each turn counts", listOf("turn 2"), d.says("00 00 00 02")); assertEquals(listOf("turn -1"), d.says("00 00 00 FF"))
        assertEquals(listOf("keys +21"), d.says("00 81 00 00")); assertEquals(listOf("keys -21 +20"), d.says("00 00 7F 00")); assertEquals("hardly moved", listOf("keys -20"), d.says("00 05 05 00"))
        assertEquals(listOf("keys +3 +4"), d.says("06 00 00 00"))
    }

    @Test
    fun aKnobThatSaysAllTheWayForOneStep() {
        val d = device("05 01 09 08 A1 01 05 09 09 01 15 00 25 01 75 01 95 01 81 02 75 07 81 03 05 01 09 37 15 81 25 7F 75 08 81 06 C0")
        assertEquals(listOf("turn 1"), d.says("00 7F")); assertEquals(listOf("turn -1"), d.says("00 81"))
    }

    @Test
    fun aHat() {
        val d = device("05 01 09 08 A1 01 09 39 15 00 25 07 75 04 95 01 81 42 81 03 C0")
        assertEquals(listOf("keys +19"), d.says("00")); assertEquals("between two", listOf("keys -19"), d.says("01")); assertEquals(listOf("keys +22"), d.says("02"))
        assertEquals("out of its range is nothing", listOf("keys -22"), d.says("0F"))
    }

    /** One byte that picks a button from a list. */
    @Test
    fun mediaButtons() {
        val d = device("05 0C 09 01 A1 01 15 00 25 03 09 00 09 CD 09 B5 09 B6 75 08 95 01 81 00 C0")
        assertEquals(listOf("keys +85"), d.says("01")); assertEquals(listOf("keys -85 +87"), d.says("02")); assertEquals(listOf("keys -87"), d.says("00")); assertEquals(emptyList<String>(), d.says("09"))
    }

    @Test
    fun twoKindsOfReportInOneDevice() {
        val d = device("05 0C 09 01 A1 01 85 01 15 00 25 01 09 CD 75 01 95 01 81 02 75 07 81 03 C0 05 01 09 08 A1 01 85 02 09 38 15 81 25 7F 75 08 95 01 81 06 C0")
        assertEquals(listOf("keys +85"), d.says("01 01"))
        assertEquals("turning doesn't let go of the button", listOf("turn 3"), d.says("02 03"))
        assertEquals(listOf("keys -85"), d.says("01 00")); assertEquals("unknown kind", emptyList<String>(), d.says("07 01"))
    }

    @Test
    fun tooShortAReport() {
        assertEquals(emptyList<String>(), device(oneFinger).says("")); assertEquals(emptyList<String>(), device(twoFingers).says("03 01"))
    }

    @Test
    fun descriptorsThatMakeNoSense() {
        for (d in listOf("", "05", "C0", "B4", "05 0D 29 05", "75 08 95 01 81 02")) assertNull(d, ReportDescriptor.parse(hex(d)))
        assertNull(ReportDescriptor.parse(ByteArray(5000)))
        val random = Random(2)
        for (good in listOf(oneFinger, twoFingers, knob)) repeat(20_000) {
            val b = hex(good); repeat(1 + random.nextInt(4)) { b[random.nextInt(b.size)] = random.nextInt().toByte() }
            ReportDescriptor.parse(b)?.let { d -> InputDevice(d, 1280, 480).let { dev -> repeat(3) { dev.take(random.nextBytes(random.nextInt(16))) } } }
        }
        assertNotNull(ReportDescriptor.parse(hex(knob)))
    }
}
