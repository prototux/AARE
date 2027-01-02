package net.prototux.aare.ui.car

import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MonthCardTest {
    private fun page(year: Int, month: Int, day: Int, firstDay: Int) = monthPage(GregorianCalendar(year, month, day), firstDay)

    @Test fun theFirstFallsOnItsWeekday() {
        // 1 December 2026 is a Tuesday.
        val monday = page(2026, Calendar.DECEMBER, 16, Calendar.MONDAY)
        assertEquals(MonthPage(blanks = 1, days = 31), monday)
        assertNull(monday.day(0, 0))
        assertEquals(1, monday.day(0, 1))
        assertEquals(16, monday.day(2, 2))
        assertEquals(31, monday.day(4, 3))
        assertNull(monday.day(4, 4))
        assertEquals(2, page(2026, Calendar.DECEMBER, 16, Calendar.SUNDAY).blanks)
        assertEquals(3, page(2026, Calendar.DECEMBER, 16, Calendar.SATURDAY).blanks)
    }

    @Test fun aMonthTakesFourToSixWeeks() {
        // February 2027 starts on a Monday.
        assertEquals(4, page(2027, Calendar.FEBRUARY, 28, Calendar.MONDAY).weeks)
        assertEquals(5, page(2026, Calendar.DECEMBER, 1, Calendar.MONDAY).weeks)
        // August 2026 starts on a Saturday.
        assertEquals(6, page(2026, Calendar.AUGUST, 31, Calendar.MONDAY).weeks)
    }

    @Test fun leapYears() {
        assertEquals(29, page(2028, Calendar.FEBRUARY, 10, Calendar.MONDAY).days)
        assertEquals(28, page(2026, Calendar.FEBRUARY, 10, Calendar.MONDAY).days)
    }
}
