package net.prototux.aare.carplay.meeting

import net.prototux.aare.carplay.session.featuresFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiverTest {
    private fun of(vararg text: Pair<String, String>) = CarRecord(Receiver(emptyList(), 7000), mapOf(*text)).receiver

    @Test
    fun carsThatCantBePairedWith() {
        assertFalse(of("features" to "0x0,0x61", "srcvers" to "450.14").isOld)
        assertTrue(of("features" to "0x0,0x21", "srcvers" to "280.33").isOld)
        // Its own word counts for more than its age.
        assertFalse(of("features" to "0x0,0x61", "srcvers" to "210.81").isOld)
        assertTrue(of("srcvers" to "210.81").isOld); assertFalse(of().isOld)
        assertTrue("told over Bluetooth", Receiver(emptyList(), 7000, "210.81").isOld)
    }

    @Test
    fun whatThePhoneOffers() {
        assertTrue("viewAreas" in featuresFor("450.14")); assertTrue("viewAreas" in featuresFor(null))
        assertEquals(emptyList<String>(), featuresFor("475.8"))
    }
}
