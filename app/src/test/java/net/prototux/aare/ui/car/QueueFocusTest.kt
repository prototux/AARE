package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueFocusTest {

    @Test
    fun queueRowKeysStayStableWhenFrontOfQueueIsTrimmed() {
        val before = listOf(
            QueueTrack(10L, "A", "", current = true),
            QueueTrack(20L, "B", "", current = false),
            QueueTrack(30L, "C", "", current = false),
            QueueTrack(40L, "D", "", current = false),
        )
        val after = listOf(
            QueueTrack(30L, "C", "", current = true),
            QueueTrack(40L, "D", "", current = false),
            QueueTrack(50L, "E", "", current = false),
        )
        val beforeKeys = queueRowKeys(before)
        val afterKeys = queueRowKeys(after)
        assertEquals(beforeKeys[2], afterKeys[0]) // track C keeps its key across the shift
        assertEquals(beforeKeys[3], afterKeys[1]) // track D keeps its key across the shift
    }

    @Test
    fun queueRowKeysDisambiguateDuplicateIds() {
        val dupes = listOf(
            QueueTrack(0L, "A", "", current = true),
            QueueTrack(0L, "B", "", current = false),
            QueueTrack(5L, "C", "", current = false),
            QueueTrack(0L, "D", "", current = false),
        )
        val keys = queueRowKeys(dupes)
        assertEquals(listOf("0#0", "0#1", "5#0", "0#2"), keys)
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun focusFollowsCurrentRowOnlyWhenInCardOrPendingPickMatchesKnobMove() {
        // Touch mode: never grabs focus.
        assertFalse(shouldFocusCurrentQueueRow(keyInput = false, editing = false, cardHasFocus = true, restoreFocusAtMove = 5, knobMoves = 5))
        // Layout editor: never grabs focus.
        assertFalse(shouldFocusCurrentQueueRow(keyInput = true, editing = true, cardHasFocus = true, restoreFocusAtMove = 5, knobMoves = 5))
        // Focus is on another card and no pick is pending: don't steal focus when song changes.
        assertFalse(shouldFocusCurrentQueueRow(keyInput = true, editing = false, cardHasFocus = false, restoreFocusAtMove = -1, knobMoves = 5))
        // Track was picked, then driver tilted/turned away before player updated: don't steal focus back.
        assertFalse(shouldFocusCurrentQueueRow(keyInput = true, editing = false, cardHasFocus = false, restoreFocusAtMove = 5, knobMoves = 6))
        // Focus is still inside QueueCard when song changes: keep focus on newly playing row.
        assertTrue(shouldFocusCurrentQueueRow(keyInput = true, editing = false, cardHasFocus = true, restoreFocusAtMove = -1, knobMoves = 5))
        // Focus was transiently dropped when player re-keyed/disposed the pressed row, knob didn't move: restore focus.
        assertTrue(shouldFocusCurrentQueueRow(keyInput = true, editing = false, cardHasFocus = false, restoreFocusAtMove = 5, knobMoves = 5))
    }

    @Test
    fun queueTrackEqualityComparesArtDataByContent() {
        val a = QueueTrack(1L, "Song", "Artist", current = false, artData = byteArrayOf(1, 2, 3))
        val b = QueueTrack(1L, "Song", "Artist", current = false, artData = byteArrayOf(1, 2, 3))
        val c = QueueTrack(1L, "Song", "Artist", current = false, artData = byteArrayOf(1, 2, 4))
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
    }
}
