package net.prototux.aare.carplay.session

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandsTest {
    private fun command(vararg values: Pair<String, Any>) =
        CarCommand.of(TextMessage("POST /command RTSP/1.0", body = PropertyList.encode(mapOf(*values))))

    @Test
    fun whatTheCarAsksFor() {
        val modes = command("type" to "changeModes", "params" to mapOf("resources" to listOf(mapOf("resourceID" to 1, "transferType" to 1)))) as CarCommand.ChangeModes
        assertEquals(1, modes.params.dicts("resources").single().int("transferType"))
        assertNull((command("type" to "forceKeyFrame") as CarCommand.KeyFrame).display)
        assertEquals("a", (command("type" to "forceKeyFrame", "params" to mapOf("uuid" to "a")) as CarCommand.KeyFrame).display)
        assertEquals("maps:", (command("type" to "requestUI", "params" to mapOf("url" to "maps:")) as CarCommand.ShowPhone).address)
        assertNull((command("type" to "requestUI") as CarCommand.ShowPhone).address)
        assertEquals(2, (command("type" to "requestSiri", "params" to mapOf("siriAction" to 2)) as CarCommand.Voice).action)
        assertTrue((command("type" to "setNightMode", "params" to mapOf("nightMode" to true)) as CarCommand.Night).on)
        assertTrue((command("type" to "setLimitedUI", "params" to mapOf("limitedUI" to 1)) as CarCommand.Limited).on)
        assertArrayEquals(byteArrayOf(1, 2), (command("type" to "iAPSendMessage", "params" to mapOf("data" to byteArrayOf(1, 2))) as CarCommand.Accessory).bytes)
    }

    @Test
    fun aTouchHasItsValuesBesideTheOthers() {
        val touch = command("type" to "hidSendReport", "uuid" to 3, "hidReport" to byteArrayOf(1, 0, 2)) as CarCommand.Input
        assertEquals("3", touch.device); assertArrayEquals(byteArrayOf(1, 0, 2), touch.report)
    }

    @Test
    fun theRestIsOnlyNamed() {
        assertEquals("performHapticFeedback", (command("type" to "performHapticFeedback") as CarCommand.Other).name)
        // Known, but without what it's about.
        assertEquals("setNightMode", (command("type" to "setNightMode") as CarCommand.Other).name)
        assertEquals("POST /command", (CarCommand.of(TextMessage("POST /command RTSP/1.0", body = byteArrayOf(1, 2, 3))) as CarCommand.Other).name)
    }

    @Test
    fun whatThePhoneSays() {
        fun sent(command: Map<String, Any>) = PropertyList.decode(PropertyList.encode(command))!!
        val modes = sent(PhoneCommand.modes(Ownership(), "start"))
        assertEquals("modesChanged", modes.string("type")); assertEquals(2, modes.dict("params")!!.dicts("resources").size); assertEquals("start", modes.dict("params")!!.string("reasonStr"))
        // Its name goes back as text, whatever it came as.
        val listen = sent(PhoneCommand.listenTo(CarInputDevice(4L, null, "", ByteArray(0)))).dict("params")!!
        assertEquals("4", listen.raw("uuid")); assertEquals(0, listen.int("hidInputMode"))
        assertEquals("requestUI", sent(PhoneCommand.showCar()).string("type"))
        assertArrayEquals(byteArrayOf(9), sent(PhoneCommand.accessory(byteArrayOf(9))).dict("params")!!.bytes("data"))
    }
}
