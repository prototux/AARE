package net.prototux.aare.carplay.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnershipTest {
    private val ownership = Ownership()

    /** As it arrives at the other side. */
    private fun sent(values: Map<String, Any>) = PropertyList.decode(PropertyList.encode(values))!!

    private fun carAsks(transfer: Int, resource: Resource = Resource.SCREEN, loan: Any = "") =
        ownership.carAsks(sent(mapOf("resources" to listOf(mapOf("resourceID" to resource.code, "transferType" to transfer, "borrowID" to loan)))))

    /** Who has it now and who has it for good, as the car reads it. */
    private fun told(resource: Resource): Pair<Int?, Int?> = sent(ownership.state()).dicts("resources")
        .first { it.int("resourceID") == resource.code }.let { it.int("entity") to it.int("permanentEntity") }

    private fun told(activity: Activity) = sent(ownership.state()).dicts("appStates").first { it.int("appStateID") == activity.code }

    @Test
    fun thePhoneBeginsWithBoth() {
        assertEquals(1 to 1, told(Resource.SCREEN)); assertEquals(1 to 1, told(Resource.SOUND))
        for (a in Activity.entries) { assertEquals(0, told(a).int("entity")); assertEquals(-1, told(a).int("speechMode")) }
    }

    @Test
    fun theReversingCamera() {
        carAsks(3, loan = "backupCamera")
        assertEquals(2 to 1, told(Resource.SCREEN)); assertEquals(1 to 1, told(Resource.SOUND))
        assertTrue(ownership.borrowed(Resource.SCREEN))
        carAsks(4, loan = "backupCamera")
        assertEquals(1 to 1, told(Resource.SCREEN))
    }

    @Test
    fun itComesBackAfterTheLastLoan() {
        carAsks(3, loan = "backupCamera"); carAsks(3, loan = 5); carAsks(3, loan = 5)
        carAsks(4, loan = 5)
        assertEquals(Owner.CAR, ownership.owner(Resource.SCREEN))
        // Ended under another name than it began with.
        carAsks(4)
        assertEquals(Owner.PHONE, ownership.owner(Resource.SCREEN))
        carAsks(4)
        assertEquals(Owner.PHONE, ownership.owner(Resource.SCREEN))
    }

    @Test
    fun theRadio() {
        carAsks(1); carAsks(1, Resource.SOUND)
        assertEquals(2 to 2, told(Resource.SCREEN)); assertEquals(2 to 2, told(Resource.SOUND))
        // The camera meanwhile changes nothing about whose it is.
        carAsks(3, loan = "backupCamera"); carAsks(4, loan = "backupCamera")
        assertEquals(2 to 2, told(Resource.SCREEN))
        carAsks(2)
        assertEquals(1 to 1, told(Resource.SCREEN)); assertEquals(2 to 2, told(Resource.SOUND))
    }

    @Test
    fun theDriverWantsThePhoneWhileTheCarHasTheScreen() {
        carAsks(1); carAsks(3, loan = "x")
        ownership.backToPhone(Resource.SCREEN)
        assertEquals(1 to 1, told(Resource.SCREEN)); assertFalse(ownership.borrowed(Resource.SCREEN))
        ownership.allToCar()
        assertEquals(2 to 2, told(Resource.SCREEN)); assertEquals(2 to 2, told(Resource.SOUND))
    }

    @Test
    fun whoIsSpeaking() {
        fun car(active: Boolean) = ownership.carAsks(sent(mapOf("appStates" to listOf(mapOf("appStateID" to 1, "state" to active, "speechMode" to 2)))))
        car(true)
        assertEquals(2, told(Activity.SPEECH).int("entity")); assertEquals(2, told(Activity.SPEECH).int("speechMode"))
        car(false)
        assertEquals(0, told(Activity.SPEECH).int("entity")); assertEquals(-1, told(Activity.SPEECH).int("speechMode"))
        assertTrue(ownership.phoneDoes(Activity.GUIDANCE, true)); assertFalse(ownership.phoneDoes(Activity.GUIDANCE, true))
        // The car ends its own guidance, not the phone's.
        ownership.carAsks(sent(mapOf("appStates" to listOf(mapOf("appStateID" to 3, "state" to false)))))
        assertEquals(Owner.PHONE, ownership.owner(Activity.GUIDANCE))
        assertTrue(ownership.phoneDoes(Activity.GUIDANCE, false)); assertEquals(Owner.NOBODY, ownership.owner(Activity.GUIDANCE))
    }

    @Test
    fun whatMakesNoSenseChangesNothing() {
        carAsks(9); ownership.carAsks(sent(mapOf("resources" to listOf(mapOf("resourceID" to 8, "transferType" to 1), mapOf("x" to 1)), "appStates" to listOf(mapOf("appStateID" to 1)))))
        assertEquals(1 to 1, told(Resource.SCREEN)); assertEquals(1 to 1, told(Resource.SOUND))
    }
}
