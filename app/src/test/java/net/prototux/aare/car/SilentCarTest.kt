package net.prototux.aare.car

import net.prototux.aare.link.SoundStream
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SilentCarTest {
    /** #620: a car with only SYSTEM_AUDIO got no sound, and the log didn't say why. */
    @Test fun aCarWithoutAMusicSinkIsSaidToStaySilent() {
        assertNull(SilentCar.says(listOf(SoundStream.MEDIA, SoundStream.GUIDANCE)))
        assertTrue(SilentCar.says(listOf(SoundStream.GUIDANCE))!!.contains("no music"))
        val system = SilentCar.says(listOf(SoundStream.SYSTEM_AUDIO))!!
        assertTrue(system, system.contains("no sound at all") && system.contains("SYSTEM_AUDIO"))
        assertTrue(SilentCar.says(emptyList())!!.contains("none"))
    }
}
