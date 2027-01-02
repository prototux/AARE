package net.prototux.aare.host

import net.prototux.aare.car.NextEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class ContactNumbersTest {
    private fun number(name: String, number: String, label: String = "Mobile", kind: String? = "mobile", preferred: Boolean = false) =
        ContactNumber(name, number, label, kind, preferred)

    private val alice = listOf(number("Alice Martin", "+33 6 12 34 56 78", "Portable"), number("Alice Martin", "01 23 45 67 89", "Bureau", "work"))

    @Test
    fun theOnlyNumberIsCalled() {
        assertEquals(NumberPick.One("Hélène Roy", "+33612345678"), pickNumber(listOf(number("Hélène Roy", "+33 6 12 34 56 78")), "helene", ""))
    }

    @Test
    fun aFullNameWinsOverOnesThatContainIt() {
        val found = listOf(number("Alice", "0612345678"), number("Alice Martin", "0711111111"))
        assertEquals(NumberPick.One("Alice", "0612345678"), pickNumber(found, "alice", ""))
        assertEquals(NumberPick.WhichContact(listOf("Alice", "Alice Martin")), pickNumber(found, "ali", ""))
    }

    /** The phone also finds contacts by nickname, company or number: not someone the driver named. */
    @Test
    fun aContactWithoutTheNameIsNotCalled() {
        assertEquals(NumberPick.None, pickNumber(listOf(number("Bob", "0612345678")), "Alice", ""))
        assertEquals(NumberPick.None, pickNumber(listOf(number("", "0612345678")), "Alice", ""))
        assertEquals(NumberPick.None, pickNumber(listOf(number("Bob", "0612345678")), " ", ""))
    }

    @Test
    fun severalNumbersAreAskedAboutByTheirType() {
        assertEquals(NumberPick.WhichNumber("Alice Martin", listOf("Portable", "Bureau")), pickNumber(alice, "alice", ""))
        assertEquals(NumberPick.One("Alice Martin", "0123456789"), pickNumber(alice, "alice", "bureau"))
        // In English too, whatever the phone's language.
        assertEquals(NumberPick.One("Alice Martin", "+33612345678"), pickNumber(alice, "alice", "mobile"))
        assertEquals(NumberPick.WhichNumber("Alice Martin", listOf("Portable", "Bureau")), pickNumber(alice, "alice", "fax"))
    }

    @Test
    fun thePreferredNumberIsCalledUnlessAnotherIsNamed() {
        val found = listOf(alice[0], alice[1].copy(preferred = true))
        assertEquals(NumberPick.One("Alice Martin", "0123456789"), pickNumber(found, "alice", ""))
        assertEquals(NumberPick.One("Alice Martin", "+33612345678"), pickNumber(found, "alice", "portable"))
    }

    @Test
    fun theSameNumberFromTwoAccountsIsOne() {
        val found = listOf(number("Alice", "+33 6 12 34 56 78"), number("Alice", "06 12 34 56 78", "Home", "home"))
        assertEquals(NumberPick.One("Alice", "+33612345678"), pickNumber(found, "alice", ""))
    }

    @Test
    fun twoMobilesAreToldApartByTheirEnd() {
        val found = listOf(number("Alice", "0612345678"), number("Alice", "0712345699"))
        assertEquals(NumberPick.WhichNumber("Alice", listOf("Mobile …78", "Mobile …99")), pickNumber(found, "alice", "mobile"))
        assertEquals(NumberPick.One("Alice", "0712345699"), pickNumber(found, "alice", "Mobile …99"))
    }

    @Test
    fun codesForTheNetworkAreNoNumbers() {
        assertNull(dialable("**21*0612345678#"))
        assertNull(dialable("*#06#"))
        assertNull(dialable("1-800-FLOWERS"))
        assertNull(dialable(""))
        assertNull(dialable("+"))
        assertNull(dialable("1".repeat(21)))
        assertEquals("+33123456789", dialable(" +33 (1) 23-45.67 89"))
        assertEquals("0123456789", dialable("01 23 45 67 89,,12"))
    }

    @Test
    fun appointmentsStartByThePhonesClock() {
        val paris = TimeZone.getTimeZone("Europe/Paris")
        // 2027-01-04 08:30 UTC
        assertEquals("2027-01-04T09:30", startOf(NextEvent("Dentist", 1_799_051_400_000, false, ""), paris))
        // All day on the 4th is midnight UTC, still the 3rd in New York.
        assertEquals("2027-01-04", startOf(NextEvent("Holiday", 1_799_020_800_000, true, ""), TimeZone.getTimeZone("America/New_York")))
    }
}
