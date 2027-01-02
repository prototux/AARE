package net.prototux.aare.car.calibration

import net.prototux.aare.car.ProjectionLayout
import net.prototux.aare.car.TouchMapper
import net.prototux.aare.link.CarTouch
import net.prototux.aare.link.TouchAction
import net.prototux.aare.link.TouchPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchCalibrationTest {
    private val frameW = 1280
    private val frameH = 720
    private val noMargins = intArrayOf(0, 0, 0, 0)
    private val targets = CalibrationMath.targets(frameW, frameH, noMargins)

    /** The raw points a panel reporting through [toRaw] (frame fraction -> raw) gives for the targets. */
    private fun taps(toRaw: (Double, Double) -> Pair<Double, Double>) = targets.map { toRaw(it.first, it.second) }

    private fun ok(f: Fit) = f as? Fit.Ok ?: throw AssertionError("expected a fit, got $f")

    private fun assertMaps(f: Fit.Ok, raw: Pair<Double, Double>, x: Double, y: Double) {
        assertEquals(x, f.ax * raw.first + f.bx * raw.second + f.cx, 1e-6)
        assertEquals(y, f.ay * raw.first + f.by * raw.second + f.cy, 1e-6)
    }

    @Test
    fun targetsAreInsetClockwiseInsideTheVisibleArea() {
        val t = CalibrationMath.targets(1000, 500, intArrayOf(100, 50, 100, 50))
        // Visible 800x400 from (100, 50); 12% in from each corner.
        assertEquals(196.0 / 1000, t[0].first, 1e-9); assertEquals(98.0 / 500, t[0].second, 1e-9)
        assertEquals(804.0 / 1000, t[1].first, 1e-9); assertEquals(98.0 / 500, t[1].second, 1e-9)
        assertEquals(804.0 / 1000, t[2].first, 1e-9); assertEquals(402.0 / 500, t[2].second, 1e-9)
        assertEquals(196.0 / 1000, t[3].first, 1e-9); assertEquals(402.0 / 500, t[3].second, 1e-9)
        assertEquals(0.5, CalibrationMath.centre(1000, 500, intArrayOf(100, 50, 100, 50)).first, 1e-9)
    }

    @Test
    fun panelReportingAMuchLargerRangeIsScaledDown() {
        // The reported bug: the car sends 0..32767 on both axes but AARE assumed the video size.
        val f = ok(CalibrationMath.fit(taps { x, y -> x * 32767 to y * 32767 }, targets))
        assertMaps(f, 0.0 to 0.0, 0.0, 0.0)
        assertMaps(f, 32767.0 to 32767.0, 1.0, 1.0)
        assertMaps(f, 16383.5 to 8191.75, 0.5, 0.25)
        assertTrue(f.maxError < 1e-9)
    }

    @Test
    fun offsetSwappedAndMirroredAxesAreFitted() {
        // Raw x follows the screen's y, raw y the screen's x mirrored, with an offset.
        val f = ok(CalibrationMath.fit(taps { x, y -> 200 + y * 4000 to 100 + (1 - x) * 6000 }, targets))
        assertMaps(f, 200.0 to 6100.0, 0.0, 0.0)
        assertMaps(f, 4200.0 to 100.0, 1.0, 1.0)
    }

    @Test
    fun hugeRawValuesStayPrecise() {
        // uint32 panels: up to 2^32.
        val f = ok(CalibrationMath.fit(taps { x, y -> 1e9 + x * 3e9 to 5e8 + y * 3.5e9 }, targets))
        assertMaps(f, 1e9 + 0.3 * 3e9 to 5e8 + 0.7 * 3.5e9, 0.3, 0.7)
    }

    @Test
    fun oneBadTapIsSingledOut() {
        val raw = taps { x, y -> x * 32767 to y * 32767 }.toMutableList()
        raw[2] = 1000.0 to 1000.0 // target 3 (bottom right) tapped near the top left
        val f = CalibrationMath.fit(raw, targets)
        assertTrue("$f", f is Fit.Inconsistent && f.worst == 2)
    }

    @Test
    fun tapsAtOnePlaceOrOnALineCantBeFitted() {
        assertEquals(Fit.Degenerate, CalibrationMath.fit(List(4) { 500.0 to 500.0 }, targets))
        assertEquals(Fit.Degenerate, CalibrationMath.fit(List(4) { 100.0 * it to 100.0 * it }, targets))
    }

    @Test
    fun encodesAndDecodes() {
        val c = TouchCalibration(1.0 / 32767, 1e-7, 0.001, -2e-7, 1.0 / 32767, -0.002, 0.01, 0.02, 0.03, 0.04)
        assertEquals(c, TouchCalibration.decode(c.encode()))
        val sized = c.copy(width = 1920, height = 1080)
        assertEquals(sized, TouchCalibration.decode(sized.encode()))
        assertNull(TouchCalibration.decode("2;1;2"))
        assertNull(TouchCalibration.decode(sized.encode().replaceFirst("2;", "1;")))
        assertNull(TouchCalibration.decode("1;a;0;0;0;0;0;0;0;0;0"))
        assertNull(TouchCalibration.decode(null))
    }

    @Test
    fun mapperUsesTheCalibrationAndKeepsTheDefaultWithout() {
        val layout = ProjectionLayout.of(frameW, frameH, 0, 0, null, null)
        val c = TouchCalibration(1.0 / 32767, 0.0, 0.0, 0.0, 1.0 / 32767, 0.0, 0.0, 0.0, 0.0, 0.0)
        fun ev(x: Int, y: Int) = CarTouch(TouchAction.DOWN, 0, listOf(TouchPoint(0, x, y)))
        // MotionEvent is a stub in unit tests: check the mapping through mapX/mapY and the calibration itself.
        val plain = TouchMapper(1280, 720, layout)
        assertEquals(640f, plain.mapX(640), 0.001f)
        assertEquals(0.5, c.x(16383.5, 0.0), 1e-9)
        TouchMapper(1280, 720, layout, calibration = c).map(ev(16383, 16383)) // must not throw
    }

    /** A calibration says by itself where a touch lands: how the touches of a car without one are used changes nothing for it. */
    @Test
    fun aCalibrationReplacesTheScalingToo() {
        val layout = ProjectionLayout.of(1920, 1080, 0, 440, null, null)
        // A car that counts in the pixels it shows, 1920x640, as saved before the picture's size was.
        val c = TouchCalibration.decode("1;${1.0 / 1920};0.0;0.0;0.0;${1.0 / 1080};${220.0 / 1080};0.0;${220.0 / 1080};0.0;${220.0 / 1080}")!!
        val lands = listOf(false, true).map { scaled -> TouchMapper(800, 480, layout, calibration = c.forPicture(1920, 1080), scaled = scaled).land(961, 313) }
        assertEquals(961.0, lands[0].first.toDouble(), 0.01)
        assertEquals(533.0, lands[0].second.toDouble(), 0.01)
        assertEquals(lands[0], lands[1])
    }

    /** Where the touches of a car that counts in pixels land at another resolution than the one it was calibrated at. */
    @Test
    fun aCalibrationInPixelsFollowsThePicture() {
        val fullHd = TouchCalibration(1.02 / 1920, 0.0, 0.01, 0.0, 0.99 / 1080, 0.0, 0.0, 0.0, 0.0, 0.0, 1920, 1080)
        val hd = fullHd.forPicture(1280, 720)
        assertEquals(fullHd.x(960.0, 540.0), hd.x(640.0, 360.0), 1e-9)
        assertEquals(fullHd.y(960.0, 540.0), hd.y(640.0, 360.0), 1e-9)
        assertEquals(fullHd, fullHd.forPicture(1920, 1080))
        // Without the size it was made at, or for a panel with units of its own, the numbers mean the same at any resolution.
        val unsized = fullHd.copy(width = 0, height = 0)
        assertEquals(unsized, unsized.forPicture(1280, 720))
        val panel = TouchCalibration(1.0 / 32767, 0.0, 0.0, 0.0, 1.0 / 32767, 0.0, 0.0, 0.0, 0.0, 0.0, 1920, 1080)
        assertEquals(panel, panel.forPicture(1280, 720))
        val smaller = TouchCalibration(1.0 / 1024, 0.0, 0.0, 0.0, 1.0 / 600, 0.0, 0.0, 0.0, 0.0, 0.0, 1280, 720)
        assertEquals(smaller, smaller.forPicture(1920, 1080))
    }

    @Test
    fun layoutTakesTheSavedMargins() {
        val car = ProjectionLayout.of(1280, 720, 0, 80, null, null)
        val l = car.withMargins(10, 20, 30, 40)
        assertEquals(listOf(10, 20, 30, 40), listOf(l.marginLeft, l.marginTop, l.marginRight, l.marginBottom))
        assertEquals(1240, l.visibleWidth); assertEquals(660, l.visibleHeight)
        val c = TouchCalibration(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 10.0 / 1280, 20.0 / 720, 30.0 / 1280, 40.0 / 720)
        assertEquals(listOf(20, 40, 60, 80), c.margins(2560, 1440).toList())
    }

    @Test
    fun citroenMarelliTapsFromARealCar() {
        // Citroën, Marelli IVI2020: declares an 800x480 panel, a 1920x1080 frame with 220 px
        // margins above and below, and reports touches in pixels of the visible 1920x640 area.
        val margins = intArrayOf(0, 220, 0, 220)
        val t = CalibrationMath.targets(1920, 1080, margins)
        val f = ok(CalibrationMath.fit(listOf(246.0 to 78.0, 1688.0 to 95.0, 1686.0 to 534.0, 241.0 to 555.0), t))
        assertTrue(f.maxError < 0.01)
        // The check tap, on the centre target.
        val c = CalibrationMath.centre(1920, 1080, margins)
        assertEquals(c.first, f.ax * 961 + f.bx * 313 + f.cx, 0.005)
        assertEquals(c.second, f.ay * 961 + f.by * 313 + f.cy, 0.005)
    }
}
