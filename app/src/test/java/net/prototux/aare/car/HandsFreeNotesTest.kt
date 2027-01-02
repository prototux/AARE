package net.prototux.aare.car

import net.prototux.aare.car.HandsFreeNotes.Moment
import net.prototux.aare.car.HandsFreeNotes.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HandsFreeNotesTest {
    private val notes = HandsFreeNotes()

    @Test fun eachMomentGetsItsFirstLine() {
        assertEquals("car bluetooth: hands-free not connected as the session starts", notes.line(Moment.START, State.NOT_CONNECTED))
        assertEquals("car bluetooth: hands-free not connected as AARE asks the car for its screen", notes.line(Moment.ASKED, State.NOT_CONNECTED))
        assertEquals("car bluetooth: hands-free connected as the car gives its screen", notes.line(Moment.GIVEN, State.CONNECTED))
    }

    /** AARE asks every few seconds, and the reverse camera gives the screen back many times a drive. */
    @Test fun afterThatOnlyAChangeDoes() {
        notes.line(Moment.ASKED, State.NOT_CONNECTED)
        assertNull(notes.line(Moment.ASKED, State.NOT_CONNECTED))
        assertEquals("car bluetooth: hands-free connecting as AARE asks the car for its screen", notes.line(Moment.ASKED, State.CONNECTING))
        assertNull(notes.line(Moment.ASKED, State.CONNECTING))
    }

    @Test fun whatCannotBeReadIsSaidOnce() {
        assertEquals("car bluetooth: hands-free unknown as the session starts", notes.line(Moment.START, State.UNKNOWN))
        assertNull(notes.line(Moment.START, State.UNKNOWN))
    }
}
