package net.prototux.aare.launch

import android.view.Display
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which displays may be kept awake without the phone's own screen staying on with them, by their Display flags. */
class OwnDisplayGroupTest {
    /** As Android reports a launched app's display: presentation, trusted, own group, always unlocked. */
    @Test fun aDisplayWithAGroupOfItsOwn() = assertTrue(hasOwnGroup(Display.FLAG_PRESENTATION or 0x80 or 0x100 or 0x200))

    /** The plain public display made where the hidden flags are refused. */
    @Test fun aDisplayInThePhonesGroup() = assertFalse(hasOwnGroup(Display.FLAG_PRESENTATION))

    @Test fun trustedAloneIsNotEnough() = assertFalse(hasOwnGroup(Display.FLAG_PRESENTATION or 0x80 or 0x200))
}
