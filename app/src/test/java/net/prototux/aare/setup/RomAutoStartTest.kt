package net.prototux.aare.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RomAutoStartTest {
    @Test fun readsAppOpsOutput() {
        assertTrue(ShizukuSetup.appOpAllowed("MIUIOP(10008): allow; time=+8h44m21s30ms ago; rejectTime=+39d ago"))
        assertFalse(ShizukuSetup.appOpAllowed("MIUIOP(10008): ignore; rejectTime=+20d2h17m49s477ms ago"))
        assertFalse(ShizukuSetup.appOpAllowed("MIUIOP(10021): ignore"))
        assertFalse(ShizukuSetup.appOpAllowed(""))
    }

    @Test fun onlyPlainPackageNames() {
        assertTrue(ShizukuSetup.isPackageName("de.blitzer.plus"))
        assertTrue(ShizukuSetup.isPackageName("com.vialsoft.radarbot_free"))
        assertFalse(ShizukuSetup.isPackageName("--user"))
        assertFalse(ShizukuSetup.isPackageName("com.x; reboot"))
        assertFalse(ShizukuSetup.isPackageName("nodots"))
    }

    @Test fun commands() {
        assertEquals(listOf("appops", "set", "--user", "0", "de.blitzer.plus", "10008", "allow"),
            ShizukuSetup.allowAppOp("de.blitzer.plus", ShizukuSetup.MIUI_OP_AUTO_START, 0))
    }

    @Test fun detectsXiaomi() {
        assertTrue(ShizukuSetup.isXiaomiRom { if (it == "ro.mi.os.version.name") "OS4.0" else "" })
        assertFalse(ShizukuSetup.isXiaomiRom { null })
    }
}
