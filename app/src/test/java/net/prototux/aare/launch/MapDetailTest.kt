package net.prototux.aare.launch

import org.junit.Assert.assertEquals
import org.junit.Test

class MapDetailTest {
    private val pixel9ProXl = 1344L * 2992
    private val fullHdPhone = 1080L * 2400

    @Test fun twiceWhereThePhoneCanDrawIt() {
        assertEquals(2f, MapDetail.of(1042L * 1080, pixel9ProXl), 0f)
        assertEquals(2f, MapDetail.of(800L * 480, fullHdPhone), 0f)
    }

    @Test fun lessOnALargeScreenOrASmallPhone() {
        assertEquals(1.5f, MapDetail.of(1920L * 1080, pixel9ProXl), 0f)
        assertEquals(1.5f, MapDetail.of(1042L * 1080, fullHdPhone), 0f)
        assertEquals(1f, MapDetail.of(1920L * 1080, 720L * 1280), 0f)
    }

    @Test fun aSmallCardIsAveragedInTwoSteps() {
        assertEquals(1f, MapDetail.step(1f), 0f)
        assertEquals(1f, MapDetail.step(2f), 0f)
        assertEquals(1.8f, MapDetail.step(3.6f), 0f)
    }
}
