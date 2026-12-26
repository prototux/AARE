package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationHistoryTest {
    private fun notice(key: String) = CarNotice(key, "title $key", "text", null)
    private fun CarUiState.keys() = history.map { it.key }

    @Test
    fun restoreBringsBackWhatClearAllRemoved() {
        val ui = CarUiState()
        ui.history.addAll(listOf(notice("c"), notice("b"), notice("a")))
        ui.clearHistory()
        assertTrue(ui.history.isEmpty())
        assertTrue(ui.restoreHistory())
        assertEquals(listOf("c", "b", "a"), ui.keys())
    }

    @Test
    fun newerNoticesStayOnTopOfTheRestoredOnes() {
        val ui = CarUiState()
        ui.history.addAll(listOf(notice("b"), notice("a")))
        ui.clearHistory()
        ui.history.add(0, notice("new"))
        ui.restoreHistory()
        assertEquals(listOf("new", "b", "a"), ui.keys())
    }

    @Test
    fun restoreKeepsTheCapAndIsOneShot() {
        val ui = CarUiState()
        repeat(HISTORY_MAX) { ui.history.add(notice("old$it")) }
        ui.clearHistory()
        ui.history.add(0, notice("new"))
        assertTrue(ui.restoreHistory())
        assertEquals(HISTORY_MAX, ui.history.size)
        assertEquals("new", ui.history.first().key)
        assertFalse(ui.restoreHistory())
    }

    @Test
    fun nothingToRestoreAfterDiscardOrOnAnEmptyClear() {
        val ui = CarUiState()
        ui.clearHistory()
        assertFalse(ui.restoreHistory())
        ui.history.add(notice("a"))
        ui.clearHistory()
        ui.discardCleared()
        assertFalse(ui.restoreHistory())
    }

    @Test
    fun aHiddenOneComesBackWhereItWas() {
        val ui = CarUiState()
        ui.history.addAll(listOf(notice("c"), notice("b"), notice("a")))
        ui.hide(ui.history[1])
        assertEquals(listOf("c", "a"), ui.keys())
        ui.history.add(0, notice("new"))
        ui.hide(ui.history.first { it.key == "a" })
        ui.hide(ui.history.first { it.key == "new" })
        assertEquals(listOf("c"), ui.keys())
        ui.restoreHistory()
        assertEquals(listOf("new", "c", "b", "a"), ui.keys())
    }

    @Test
    fun clearAllAfterASwipeIsUndoneWithIt() {
        val ui = CarUiState()
        ui.history.addAll(listOf(notice("b"), notice("a")))
        ui.hide(ui.history[0])
        ui.clearHistory()
        ui.restoreHistory()
        assertEquals(listOf("b", "a"), ui.keys())
    }

    @Test
    fun aSwipeCountsByHowFarItWent() {
        assertTrue(swipedOff(x = 100f, y = 0f, sideways = 96f, upwards = 32f))
        assertTrue(swipedOff(x = -100f, y = 0f, sideways = 96f, upwards = 32f))
        assertTrue(swipedOff(x = 0f, y = -40f, sideways = 96f, upwards = 32f))
        assertFalse(swipedOff(x = 60f, y = 0f, sideways = 96f, upwards = 32f))
        assertFalse(swipedOff(x = 0f, y = 40f, sideways = 96f, upwards = 32f))
    }
}
