package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ControlPanelTest {

    private fun action(id: String, onCard: Boolean = true) = HomeButton(id, id, confirm = false, onCard = onCard, running = false)

    @Test
    fun untilTheUserChoosesTheUsualButtonsAndTheHomeCardsOwn() {
        val usual = PanelButton.DEFAULT.map { it.id }
        assertEquals(usual, panelOrder(null, emptyList()))
        assertEquals(usual + "home:gate", panelOrder(null, listOf(action("gate"), action("lamp", onCard = false))))
    }

    @Test
    fun theUsersChoiceStaysAsItIs() {
        val home = listOf(action("gate"), action("lamp"))
        assertEquals(listOf("settings", "home:lamp", "warm_up"), panelOrder(listOf("settings", "home:lamp", "warm_up"), home))
        assertEquals("none is a choice too", emptyList<String>(), panelOrder(emptyList(), home))
    }

    @Test
    fun backInTheUsualOrderItIsNoChoiceAnyMore() {
        val home = listOf(action("gate"))
        val usual = panelOrder(null, home)
        assertNull(panelChoice(usual.movedBy(0, 1).movedBy(1, -1), home))
        assertEquals(usual - "colors", panelChoice(usual - "colors", home))
    }

    @Test
    fun whatIsGoneOrUnknownIsLeftOut() {
        assertEquals(listOf("colors"), panelOrder(listOf("home:gate", "colors", "from_a_later_version", "colors"), emptyList()))
    }

    @Test
    fun idsAreUniqueAndNoneLooksLikeAHomeAction() {
        assertEquals(PanelButton.entries.size, PanelButton.entries.map { it.id }.toSet().size)
        assertTrue(PanelButton.entries.none { it.id.startsWith(HOME_BUTTON) || '\n' in it.id })
        assertNull(PanelButton.byId("one_pedal"))
    }

    @Test
    fun passengerModeIsNotOneTapAwayUnlessChosen() {
        assertTrue(PanelButton.PASSENGER !in PanelButton.DEFAULT)
    }
}
