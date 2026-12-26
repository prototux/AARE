package net.prototux.aare.headunit

import aap_protobuf.service.sensorsource.message.FuelTypeOuterClass.FuelType
import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CarPresetsTest {
    @Test
    fun noCarChangesNothing() = assertEquals(mapOf("res" to "800x480"), CarPresets.apply(mapOf("res" to "800x480")))

    @Test
    fun theCommandLineWinsOverThePreset() {
        val o = CarPresets.apply(mapOf("car" to "ford-15.5", "dpi" to "240"))
        assertEquals("240", o["dpi"])
        assertEquals("878x0", o["margins"])
    }

    @Test
    fun badValuesAreRefused() {
        assertThrows(IllegalArgumentException::class.java) { CarPresets.apply(mapOf("car" to "nope")) }
        assertThrows(IllegalArgumentException::class.java) { CarPresets.apply(mapOf("margins" to "1280x0")) }
        assertThrows(IllegalArgumentException::class.java) { CarPresets.apply(mapOf("touch-panel" to "big")) }
    }

    /** What the Mach-E sent (#85, #105): 1042x1080 visible, centred, and a 1200x1244 panel. */
    @Test
    fun marginsAndPanelReachTheDiscovery() {
        val d = DiscoveryGoldenTest.headUnit(HeadUnit.Options(
            width = 1920, height = 1080, dpi = 185, widthMargin = 878, touchPanel = 1200 to 1244)).discovery()
        val video = d.channelsList.first { it.hasMediaSinkService() && it.mediaSinkService.videoConfigsCount > 0 }.mediaSinkService.getVideoConfigs(0)
        assertEquals(878, video.widthMargin)
        assertEquals(185, video.density)
        assertEquals(439, video.uiConfig.margins.left)
        assertEquals(439, video.uiConfig.margins.right)
        val panel = d.channelsList.first { it.hasInputSourceService() }.inputSourceService.getTouchscreen(0)
        assertEquals(1200, panel.width)
        assertEquals(1244, panel.height)
    }

    /** What a 2024 F-150 Lightning lists: few sensors, its battery among them. */
    @Test
    fun theFordIsElectric() {
        assertTrue("electric" in CarPresets.apply(mapOf("car" to "ford-15.5")))
        val sensors = DiscoveryGoldenTest.headUnit(HeadUnit.Options(electric = true)).discovery()
            .channelsList.first { it.hasSensorSourceService() }.sensorSourceService
        assertEquals(listOf(FuelType.FUEL_TYPE_ELECTRIC), sensors.supportedFuelTypesList)
        assertEquals(setOf(SensorType.SENSOR_LOCATION, SensorType.SENSOR_SPEED, SensorType.SENSOR_FUEL, SensorType.SENSOR_PARKING_BRAKE,
            SensorType.SENSOR_GEAR, SensorType.SENSOR_NIGHT_MODE, SensorType.SENSOR_DRIVING_STATUS_DATA, SensorType.SENSOR_GPS_SATELLITE_DATA,
            SensorType.SENSOR_VEHICLE_ENERGY_MODEL_DATA, SensorType.SENSOR_TRAILER_DATA), sensors.sensorsList.map { it.sensorType }.toSet())
    }
}
