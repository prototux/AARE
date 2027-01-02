package net.prototux.aare.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UndoOfferTest {
    @Test fun `a deleted item comes back in its place`() {
        val all = listOf("a", "b", "c")
        for ((i, x) in all.withIndex()) assertEquals(all, (all - x).withBack(x, i))
    }

    @Test fun `what changed in between is kept`() {
        assertEquals(listOf("a", "b", "c", "new"), listOf("a", "c", "new").withBack("b", 1))
        assertEquals("the list got shorter", listOf("a", "c"), listOf("a").withBack("c", 2))
        assertEquals("already back", listOf("b", "a"), listOf("b", "a").withBack("b", 1))
    }
}
