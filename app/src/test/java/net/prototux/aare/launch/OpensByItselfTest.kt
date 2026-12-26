package net.prototux.aare.launch

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which screens over a launched app go to the phone, by their ActivityInfo flags. */
class OpensByItselfTest {
    @Test fun aCallsScreenShowsOverTheLockScreen() = assertTrue(opensByItself(0x800000 or 0x20))

    @Test fun anAlarmMayTurnTheScreenOn() = assertTrue(opensByItself(0x1000000))

    @Test fun whatTheDriverOpensFromTheAppStays() = assertFalse(opensByItself(0x20 or 0x200))
}
