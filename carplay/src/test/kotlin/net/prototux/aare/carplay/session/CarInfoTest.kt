package net.prototux.aare.carplay.session

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarInfoTest {
    private fun info(vararg values: Pair<String, Any>) = CarInfo.of(PropertyList.decode(PropertyList.encode(mapOf(*values)))!!)

    @Test
    fun aCarWithACluster() {
        val car = info(
            "name" to "Car", "manufacturer" to "Maker", "model" to "One", "sourceVersion" to "320.17", "firmwareRevision" to "5",
            "displays" to listOf(
                mapOf("uuid" to "b", "type" to 111, "widthPixels" to 800, "heightPixels" to 400),
                mapOf("uuid" to "a", "widthPixels" to 1920, "heightPixels" to 720, "widthPhysical" to 290, "heightPhysical" to 110, "maxFPS" to 60),
            ),
            "hidDevices" to listOf(mapOf("uuid" to "t", "displayUUID" to "a", "name" to "Touch", "hidDescriptor" to byteArrayOf(5, 13)), mapOf("uuid" to "no descriptor")),
            "nightMode" to true, "limitedUI" to false, "rightHandDrive" to 1, "hevcInfo" to emptyMap<String, Any>(), "keepAliveSendStatsAsBody" to true,
        )
        val screen = car.screen!!
        assertEquals(listOf<Any?>("a", 1920, 720, 290, 110, 60), listOf(screen.id, screen.width, screen.height, screen.widthMm, screen.heightMm, screen.fps))
        assertEquals("b", car.cluster!!.id); assertEquals(30, car.cluster!!.fps)
        assertEquals("t", car.inputs.single().id); assertArrayEquals(byteArrayOf(5, 13), car.inputs.single().descriptor)
        assertEquals("320.17", car.receiver)
        assertEquals(true, car.night); assertEquals(false, car.limited)
        assertTrue(car.rightHandDrive); assertTrue(car.hevc); assertTrue(car.wantsVideoStats)
    }

    @Test
    fun aCarThatSaysLittle() {
        // Numbers as text, a screen without a size, and nothing else.
        val car = info("displays" to listOf(mapOf("uuid" to 7), mapOf("uuid" to 0, "widthPixels" to "800", "heightPixels" to "480", "widthPhysical" to 0)))
        assertEquals(0L, car.screen!!.id); assertEquals(800, car.screen!!.width); assertNull(car.screen!!.widthMm)
        assertNull(car.cluster); assertNull(car.night); assertNull(car.limited)
        assertFalse(car.hevc); assertFalse(car.wantsVideoStats); assertEquals("", car.name)
        assertNull(info().screen)
    }
}
