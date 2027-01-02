package net.prototux.aare.service

import net.prototux.aare.link.LinkStage
import org.junit.Assert.assertEquals
import org.junit.Test

class AfterLanSessionTest {
    private fun after(stillOnLan: Boolean = true, untrusted: Boolean = false, during: LinkStage = LinkStage.RUNNING, drops: Int = 0) =
        afterLanSession(stillOnLan, untrusted, during, drops)

    @Test fun `a session that ran switches the LAN listener off`() {
        assertEquals(AfterLanSession.SWITCH_OFF, after())
    }

    @Test fun `a head unit that isn't trusted yet can come back after Trust`() {
        for (stage in LinkStage.entries) for (drops in 0..LAN_VERSION_DROP_RETRIES) {
            assertEquals("$stage, $drops drops", AfterLanSession.KEEP_FOR_TRUST, after(untrusted = true, during = stage, drops = drops))
        }
    }

    @Test fun `a head unit that drops its first tries keeps the listener, twice`() {
        assertEquals(AfterLanSession.KEEP_AFTER_DROP, after(during = LinkStage.ANSWERING, drops = 0))
        assertEquals(AfterLanSession.KEEP_AFTER_DROP, after(during = LinkStage.ANSWERING, drops = 1))
        assertEquals(AfterLanSession.SWITCH_OFF, after(during = LinkStage.ANSWERING, drops = 2))
    }

    @Test fun `only a drop before the head unit answered counts as one of those`() {
        for (stage in LinkStage.entries - LinkStage.ANSWERING) assertEquals("$stage", AfterLanSession.SWITCH_OFF, after(during = stage))
    }

    @Test fun `a listener no longer on the LAN isn't put back there`() {
        for (untrusted in listOf(false, true)) for (stage in LinkStage.entries) {
            assertEquals("$stage, untrusted=$untrusted", AfterLanSession.SWITCH_OFF, after(stillOnLan = false, untrusted = untrusted, during = stage))
        }
    }
}
