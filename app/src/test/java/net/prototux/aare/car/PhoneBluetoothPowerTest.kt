package net.prototux.aare.car

import net.prototux.aare.car.PhoneBluetoothPower.AfterDrive
import net.prototux.aare.privileged.FixedRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneBluetoothPowerTest {
    private val ran = ArrayList<String>()
    private fun run(vararg exits: Int?): (List<String>) -> FixedRun {
        val left = ArrayDeque(exits.toList())
        return { ran += it.joinToString(" "); val e = left.removeFirst(); FixedRun(e, if (e == 0) "" else "no such service", timedOut = e == null) }
    }

    @Test fun theFirstCommandIsEnoughWhereItExists() {
        assertNull(PhoneBluetoothPower.runAsShell(true, run(0)))
        assertEquals(listOf("cmd bluetooth_manager enable"), ran)
    }

    @Test fun theOlderCommandIsTriedNext() {
        assertNull(PhoneBluetoothPower.runAsShell(false, run(20, 0)))
        assertEquals(listOf("cmd bluetooth_manager disable", "svc bluetooth disable"), ran)
    }

    @Test fun whenNeitherWorksItSaysWhy() {
        assertEquals("exit 1 no such service", PhoneBluetoothPower.runAsShell(true, run(20, 1)))
        assertEquals("timed out no such service", PhoneBluetoothPower.runAsShell(true, run(20, null)))
    }

    private fun after(ours: Boolean = true, chosen: Boolean = true, enabled: Boolean = true, inCall: Boolean = false) =
        PhoneBluetoothPower.afterDrive(ours, chosen, enabled, inCall)

    @Test fun offAfterTheDriveOnlyWhenAareTurnedItOnAndItWasChosen() {
        assertEquals(AfterDrive.TURN_OFF, after())
        assertEquals(AfterDrive.LEAVE, after(ours = false))
        assertEquals(AfterDrive.FORGET, after(chosen = false))
        assertEquals(AfterDrive.FORGET, after(enabled = false))
    }

    /** The call may be on it; the next drive's end turns it off. */
    @Test fun aCallKeepsItOn() = assertEquals(AfterDrive.LEAVE, after(inCall = true))
}
