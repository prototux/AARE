package net.prototux.aare.mirror

import org.junit.Assert.assertEquals
import org.junit.Test

class ShownWindowTest {
    private fun shown(pkg: String, className: String?, activity: Boolean = false) =
        shownWindow(pkg, className, keyboard = "com.keyboard") { activity }

    @Test
    fun anAppsWindowIsInFront() {
        assertEquals(ShownWindow.APP, shown("com.maps", "com.maps.MapsActivity", activity = true))
        // A dialog of the app: it is in front too.
        assertEquals(ShownWindow.APP, shown("com.maps", "android.app.Dialog"))
        assertEquals(ShownWindow.APP, shown("com.maps", null))
    }

    @Test
    fun theShadeIsNot() = assertEquals(ShownWindow.SYSTEM, shown("com.android.systemui", "android.widget.FrameLayout"))

    @Test
    fun theKeyboardOverAnAppIsNot() {
        assertEquals(ShownWindow.KEYBOARD, shown("com.keyboard", "android.inputmethodservice.SoftInputWindow"))
        // Its popups (a long press on a key) have a plain class.
        assertEquals(ShownWindow.KEYBOARD, shown("com.keyboard", "android.widget.FrameLayout"))
        // Just switched to: not the current keyboard yet.
        assertEquals(ShownWindow.KEYBOARD, shown("com.otherkeyboard", "android.inputmethodservice.SoftInputWindow"))
    }

    @Test
    fun theKeyboardsOwnSettingsAre() =
        assertEquals(ShownWindow.APP, shown("com.keyboard", "com.keyboard.inputmethod.SettingsActivity", activity = true))
}
