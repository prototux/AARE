package net.prototux.aare.transport.wireless

import org.junit.Assert.assertEquals
import org.junit.Test

class LossTest {
    private var told = 0

    @Test fun toldWhenItHappens() {
        val loss = Loss()
        loss.then { told++ }
        assertEquals(0, told)
        loss.lost()
        assertEquals(1, told)
    }

    /** The car's Wi-Fi can go while the phone still connects over it, before there is a session to end. */
    @Test fun toldAtOnceWhenItHasHappenedAlready() {
        val loss = Loss()
        loss.lost()
        loss.then { told++ }
        assertEquals(1, told)
    }

    @Test fun notToldOfOneThatCameBackBeforeItAsked() {
        val loss = Loss()
        loss.lost()
        loss.undone()
        loss.then { told++ }
        assertEquals(0, told)
        loss.lost()
        assertEquals(1, told)
    }
}
