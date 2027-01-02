package net.prototux.aare.car

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.MemoryPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who may connect to a car wirelessly: AARE by itself, or only the user. */
class WirelessUseTest {
    private val prefs = MemoryPrefs()
    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    }
    private val known = KnownHeadUnits(context)
    private val mine = "00:14:09:A6:C1:A7"
    private val family = "AA:BB:CC:DD:EE:FF"

    @Test fun `a car that waits for the user is left alone until the tap`() {
        assertFalse(WirelessUse.WHEN_ASKED.allows(asked = false))
        assertTrue(WirelessUse.WHEN_ASKED.allows(asked = true))
    }

    @Test fun `the tap counts until the end of the drive`() {
        assertTrue(WirelessUse.WHEN_ASKED.allows(asked = false, sameDrive = true))
    }

    @Test fun `never is never, by itself is always`() {
        for (asked in listOf(true, false)) {
            assertFalse(WirelessUse.NEVER.allows(asked))
            assertFalse(WirelessUse.NEVER.allows(asked, sameDrive = true))
            assertTrue(WirelessUse.BY_ITSELF.allows(asked))
            assertTrue(WirelessUse.BY_ITSELF_ANYWAY.allows(asked))
        }
    }

    @Test fun `every car connects by itself until the user says otherwise`() {
        assertEquals(WirelessUse.BY_ITSELF, known.wirelessUse(mine))
        known.setWirelessUse(family, WirelessUse.WHEN_ASKED)
        assertEquals(WirelessUse.WHEN_ASKED, known.wirelessUse(family.lowercase()))
        assertEquals(WirelessUse.BY_ITSELF, known.wirelessUse(mine))
        assertEquals(listOf(family), known.whenAsked())
    }

    @Test fun `what was chosen before still counts`() {
        known.setQuirks(mine, QuirkSettings(wireless = QuirkChoice.OFF))
        known.setQuirks(family, QuirkSettings(wireless = QuirkChoice.ON))
        assertEquals(WirelessUse.NEVER, known.wirelessUse(mine))
        assertEquals(WirelessUse.BY_ITSELF_ANYWAY, known.wirelessUse(family))
    }

    @Test fun `each choice is read back as it was made, and leaves the car's fixes alone`() {
        known.setQuirks(mine, QuirkSettings(forceElectric = QuirkChoice.ON))
        for (use in WirelessUse.entries + WirelessUse.BY_ITSELF) {
            known.setWirelessUse(mine, use)
            assertEquals(use, known.wirelessUse(mine))
            assertEquals(QuirkChoice.ON, known.quirks(mine).forceElectric)
        }
        assertEquals(emptyList<String>(), known.whenAsked())
    }

    @Test fun `a tap also counts for a car known not to work wirelessly`() {
        known.setWirelessUse(mine, WirelessUse.WHEN_ASKED)
        assertEquals(true, VehicleOverrides.effective(VehicleOverride(wireless = false), known.quirks(mine))?.wireless)
    }

    @Test fun `a choice made before the first connection stays, and is forgotten with the car`() {
        known.setWirelessUse(family, WirelessUse.WHEN_ASKED)
        known.name(family, "Yaris")
        assertEquals(WirelessUse.WHEN_ASKED, known.wirelessUse(family))
        known.forgetCar("Yaris")
        assertEquals(WirelessUse.BY_ITSELF, known.wirelessUse(family))
        assertNull(known.carName(family))
    }

    @Test fun `trying anyway is only offered where it means something`() {
        val usual = listOf(WirelessUse.BY_ITSELF, WirelessUse.WHEN_ASKED, WirelessUse.NEVER)
        assertEquals(usual, WirelessUse.offered(WirelessUse.BY_ITSELF, knownNotToWork = false))
        assertEquals(WirelessUse.entries.toList(), WirelessUse.offered(WirelessUse.BY_ITSELF, knownNotToWork = true))
        assertEquals(WirelessUse.entries.toList(), WirelessUse.offered(WirelessUse.BY_ITSELF_ANYWAY, knownNotToWork = false))
    }
}
