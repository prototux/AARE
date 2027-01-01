package net.prototux.aare.headunit

import aap_protobuf.service.inputsource.message.InputReportOuterClass.InputReport
import aap_protobuf.service.inputsource.message.TouchEventOuterClass.TouchEvent
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CarRecordingTest {
    @get:Rule val folder = TemporaryFolder()

    private fun line(at: String, x: Int) = InputReport.newBuilder().setTimestamp(1)
        .setTouchEvent(TouchEvent.newBuilder().addPointerData(TouchEvent.Pointer.newBuilder().setX(x).setY(20).setPointerId(0)).setActionIndex(0))
        .build().toByteArray().joinToString("") { "%02x".format(it) }.let { "$at rx input#2 INPUT_REPORT 0x8001 ${it.length / 2} bytes: $it" }

    private fun recording(vararg lines: String, cutOff: Int = 0): File {
        val bytes = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).bufferedWriter().use { w -> lines.forEach { w.write(it + "\n") } } }.toByteArray()
        return folder.newFile("car.txt.gz").apply { writeBytes(bytes.copyOf(bytes.size - cutOff)) }
    }

    @Test fun touchesBetweenTwoTimesWithTheirMoments() {
        val file = recording(
            line("11:25:48.900", 1), line("11:25:49.007", 2), "11:25:49.010 rx sensor#1 SENSOR_BATCH 0x8003 2 bytes: 0a00",
            line("11:25:49.014", 3), line("11:25:51.000", 4),
        )
        val touches = CarRecording.touches(file, "11:25:49", "11:25:50")
        assertEquals(listOf(2, 3), touches.map { it.second.touchEvent.getPointerData(0).x })
        assertEquals(7L, touches[1].first - touches[0].first)
        assertEquals(((11 * 60 + 25) * 60 + 49) * 1000L + 7, touches[0].first)
    }

    @Test fun aRecordingWithoutAnEndIsReadAsFarAsItGoes() {
        // Without the last eight bytes, the checksum and the length, as when the car went away.
        assertEquals(1, CarRecording.touches(recording(line("11:25:49.007", 2), cutOff = 8), "11:25:49", "11:25:49").size)
    }
}
