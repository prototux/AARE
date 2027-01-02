package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarSettingsSectionTest {
    @Test fun `look and dashboard wait until the car is parked`() {
        for (picked in CarSettingsSection.entries) {
            assertEquals(CarSettingsSection.DRIVING, sectionShown(picked, drivingRestricted = true))
            assertEquals("parked again: back to what was open", picked, sectionShown(picked, drivingRestricted = false))
        }
    }

    @Test fun `passenger mode is turned on only while parked and off at any time`() {
        assertFalse(passengerSwitchable(on = false, drivingRestricted = true))
        assertTrue(passengerSwitchable(on = false, drivingRestricted = false))
        assertTrue(passengerSwitchable(on = true, drivingRestricted = false))
        assertTrue(passengerSwitchable(on = true, drivingRestricted = true))
    }
}
