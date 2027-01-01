package net.prototux.aare.ui.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which of the panel's tabs the bell opens. */
class PanelTabTest {
    @Test fun newNotificationsFirst() {
        val ui = CarUiState()
        ui.openPanel()
        assertTrue(ui.panelOpen)
        assertEquals(PanelTab.CONTROLS, ui.panelTab)
        ui.unseen = 2
        ui.openPanel()
        assertEquals(PanelTab.NOTIFICATIONS, ui.panelTab)
        ui.unseen = 0
        ui.openPanel()
        assertEquals(PanelTab.CONTROLS, ui.panelTab)
    }
}
