package net.prototux.aare.host.templates

import net.prototux.aare.ui.theme.TurnColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrivalUiTest {
    @Test fun appColorOnlyWhenAskedAndAllowed() {
        assertTrue(turnCardUsesApp(TurnColor.APP, appAsks = true))
        assertFalse(turnCardUsesApp(TurnColor.APP, appAsks = false))
        assertFalse(turnCardUsesApp(TurnColor.THEME, appAsks = true))
    }

    @Test fun largeTurnNeedsRoom() {
        assertTrue(largeTurnFits(480f, 680f, 1f))
        assertFalse(largeTurnFits(320f, 480f, 1f))
        assertFalse(largeTurnFits(400f, 680f, 1.3f))
        assertFalse(largeTurnFits(480f, 300f, 1f))
        assertTrue(largeTurnFits(340f, 400f, 0.7f))
    }

    @Test fun numbersAreCutFromUnits() {
        assertEquals(listOf(NumberRun("4.8", true), NumberRun(" km", false)), numberRuns("4,8 km"))
        assertEquals(listOf(NumberRun("< ", false), NumberRun("1", true), NumberRun(" min", false)), numberRuns("< 1 min"))
        assertEquals(listOf("1", " h ", "5", " min"), numberRuns("1 h 5 min").map { it.text })
        assertEquals(listOf(NumberRun("14:32", true)), numberRuns("14:32"))
        assertEquals(emptyList<NumberRun>(), numberRuns(""))
    }

    @Test fun valueAndName() {
        assertEquals("4.8" to "km", splitValue("4.8 km", "Arrival"))
        assertEquals("1 h 5" to "min", splitValue("1 h 5 min", ""))
        assertEquals("14:32" to "Arrival", splitValue("14:32", "Arrival"))
        assertEquals("2:32" to "PM", splitValue("2:32 PM", "Arrival"))
        assertEquals("300" to "m", splitValue("300 m", ""))
    }

    @Test fun titlesInCapitals() {
        assertEquals("Station Road", titleText("Station Road", false))
        assertEquals("STATION ROAD", titleText("Station Road", true))
    }
}
