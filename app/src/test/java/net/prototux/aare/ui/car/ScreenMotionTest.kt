package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.Motion
import net.prototux.aare.ui.theme.MotionLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenMotionTest {
    @Test
    fun byDefaultScreensFadeAsTheyAlwaysDid() {
        assertEquals(Motion.FADE, MotionLook().kind)
        assertEquals(MotionTimes(160, 120), motionTimes(MotionLook()))
    }

    @Test
    fun aThemeCanNotHoldTheScreenUp() {
        assertEquals(MotionTimes(400, 300), motionTimes(MotionLook(Motion.SLIDE, 5000)))
        assertNull(motionTimes(MotionLook(Motion.FADE, -1)))
        assertNull(motionTimes(MotionLook(Motion.NONE, 300)))
    }

    @Test
    fun appsAreFurtherInThanTheListAndTheListThanTheDashboard() {
        assertTrue(CarScreen.Dashboard.depth < CarScreen.Launcher.depth)
        assertTrue(CarScreen.Launcher.depth < CarScreen.App("x").depth)
    }
}
