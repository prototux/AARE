package net.prototux.aare.ui.car

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationFitTest {
    private fun fit(h: Int) = notificationFit(h.dp, 24.dp, 24.dp, 20.dp)

    @Test fun tallCardShowsEverything() = assertEquals(NotificationFit(true, 3), fit(200))

    @Test fun bodyGetsOnlyWholeLines() {
        // header 24 + gap 6 + title 24 = 54; 54 + 2 lines = 94, one short of a third.
        assertEquals(NotificationFit(true, 2), fit(113))
        assertEquals(NotificationFit(true, 3), fit(114))
    }

    @Test fun headerMakesWayForTheFirstLine() {
        assertEquals(NotificationFit(true, 1), fit(74))
        assertEquals(NotificationFit(false, 2), fit(73)) // 73 - 24 = 49: two lines without the header
        assertEquals(NotificationFit(false, 1), fit(44))
    }

    @Test fun noRoomForAnyLine() = assertEquals(NotificationFit(false, 0), fit(30))

    @Test fun aTallerHeaderLabelCounts() {
        // Largest text: the label's 36 dp line, not the 24 dp bell, sets the header row.
        assertEquals(NotificationFit(true, 1), notificationFit(86.dp, 36.dp, 24.dp, 20.dp))
        assertEquals(NotificationFit(false, 3), notificationFit(85.dp, 36.dp, 24.dp, 20.dp))
    }
}
