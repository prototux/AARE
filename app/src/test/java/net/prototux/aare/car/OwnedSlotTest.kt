package net.prototux.aare.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A value only its owner can clear: what keeps an old session's end off a newer session's state. */
class OwnedSlotTest {
    private val old = Any()
    private val new = Any()
    private val slot = OwnedSlot<String>()

    @Test fun theOwnerClearsItsValue() {
        slot.set(old, "old")
        assertEquals("old", slot.value)
        assertTrue(slot.clear(old))
        assertNull(slot.value)
    }

    @Test fun anotherOwnerClearsNothing() {
        slot.set(old, "old")
        assertFalse(slot.clear(new))
        assertEquals("old", slot.value)
    }

    @Test fun theOldOwnerDoesNotClearTheNewOwnersValue() {
        slot.set(old, "old")
        slot.set(new, "new")
        assertFalse(slot.clear(old))
        assertEquals("new", slot.value)
        assertTrue(slot.clear(new))
        assertNull(slot.value)
    }

    @Test fun clearingAnEmptySlotIsHarmless() {
        assertFalse(slot.clear(old))
        assertNull(slot.value)
    }

    @Test fun aClearedOwnerNoLongerOwnsTheSlot() {
        slot.set(old, "old")
        slot.clear(old)
        slot.set(new, "new")
        assertFalse(slot.clear(old))
        assertEquals("new", slot.value)
    }

    @Test fun valueOfIsOnlyTheOwners() {
        slot.set(old, "old")
        assertEquals("old", slot.valueOf(old))
        assertNull(slot.valueOf(new))
    }

    @Test fun equalOwnersAreNotTheSameOwner() {
        val a = String(charArrayOf('s'))
        val b = String(charArrayOf('s'))
        slot.set(a, "a")
        assertFalse(slot.clear(b))
        assertEquals("a", slot.value)
    }
}
