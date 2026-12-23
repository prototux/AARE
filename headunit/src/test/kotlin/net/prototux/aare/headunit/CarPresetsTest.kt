package net.prototux.aare.headunit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
}
