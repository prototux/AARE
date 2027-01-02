package net.prototux.aare.service

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the log says of the cable around a lost USB link. */
class UsbCableTest {
    @Test fun thePowerSourceIsNamed() {
        assertEquals("none", powerSource(0))
        assertEquals("USB", powerSource(BatteryManager.BATTERY_PLUGGED_USB))
        assertEquals("charger", powerSource(BatteryManager.BATTERY_PLUGGED_AC))
        assertEquals("wireless charger", powerSource(BatteryManager.BATTERY_PLUGGED_WIRELESS))
        assertEquals("other (8)", powerSource(8))
    }

    @Test fun nothingIsMadeUpWhenAndroidDoesNotSay() {
        assertEquals("unknown", powerSource(null))
    }

    @Test fun unpluggingIsTimedFromTheLinkItEnded() {
        assertEquals("USB: unplugged, 3010 ms after the lost link", unpluggedLine(3_010))
        assertEquals("USB: unplugged", unpluggedLine(null))
        assertEquals("long after: about another link", "USB: unplugged", unpluggedLine(600_000))
    }
}
