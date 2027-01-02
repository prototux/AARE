package net.prototux.aare.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MicMeterTest {
    private val meter = MicMeter()

    private fun sound(vararg samples: Int) =
        ByteArray(samples.size * 2) { (samples[it / 2] shr (8 * (it % 2))).toByte() }

    private fun MicMeter.take(data: ByteArray) = take(data, 0, data.size)

    private fun line(messages: Int, silent: Int, loudest: Int) =
        "car microphone: closed, $messages messages from the car, $silent of them silent, loudest level $loudest of 32767"

    @Test fun countsMessagesAndTheLoudestSample() {
        meter.start()
        meter.take(sound(0, 300, -1200, 40))
        meter.take(sound(3, -8, 0))
        assertEquals(line(2, 1, 1200), meter.stop())
        assertNull("once", meter.stop())
    }

    @Test fun readsOnlyItsPartOfTheMessage() {
        meter.start()
        meter.take(sound(9000, 100, 9000), 2, 2)
        meter.take(sound(-32768))
        assertEquals(line(2, 0, 32767), meter.stop())
    }

    @Test fun aCarThatSendsNothingIsToldToo() {
        meter.start()
        assertEquals(line(0, 0, 0), meter.stop())
    }

    @Test fun askedAgainWhileOpenItCountsOn() {
        meter.start()
        meter.take(sound(500))
        meter.start()
        assertEquals(line(1, 0, 500), meter.stop())
        meter.start()
        assertEquals("from zero the next time", line(0, 0, 0), meter.stop())
    }

    @Test fun nothingCountsWhileClosed() {
        meter.take(sound(500))
        assertNull(meter.stop())
    }

    @Test fun aRefusalIsOnlyToldAfterSound() {
        meter.start()
        assertNull(meter.refused())
        assertNull("closed by it", meter.stop())
        meter.start()
        meter.take(sound(500))
        assertEquals(line(1, 0, 500), meter.refused())
    }
}
