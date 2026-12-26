package net.prototux.aare.launch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which launched apps would keep the car's layout on the phone, by the changes their manifests name. */
class SeesToDensityTest {
    @Test fun youTubeAndYouTubeMusicSeeToItThemselves() {
        assertTrue(seesToDensity(0x1ff0))
        assertTrue(seesToDensity(0x1fb8))
    }

    @Test fun wazeIsBuiltAnew() = assertFalse(seesToDensity(0xfa0))
}
