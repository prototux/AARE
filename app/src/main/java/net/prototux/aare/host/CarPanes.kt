package net.prototux.aare.host

import net.prototux.aare.ui.car.CarPane
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.openInPanes

/** What is on the car screen: one app, or two beside each other, and each one's own Back. */
internal class CarPanes(shared: RuntimeShared) : RuntimePart(shared) {
    /**
     * Puts [appId] on screen without it ever being in both panes: an app already beside the main
     * one (the phone during a call, say) just takes the focus there (see [openInPanes]).
     */
    fun showApp(appId: String) {
        val panes = openInPanes(appId, (ui.screen as? CarScreen.App)?.appId, ui.secondaryAppId)
        ui.screen = CarScreen.App(panes.primary)
        ui.secondaryAppId = panes.secondary
        ui.focusedPane = panes.focused
    }

    /** Whether [appId] is on screen, alone or in one of the panes. */
    fun shows(appId: String): Boolean =
        (ui.screen as? CarScreen.App)?.let { it.appId == appId || ui.secondaryAppId == appId } == true

    fun closeSplit() {
        ui.secondaryAppId = null
        ui.focusedPane = CarPane.PRIMARY
    }

    /**
     * Screens with their own back stack (a conversation open in messaging, a browser's page
     * history, a launched standalone app, the phone mirror's launcher), keyed by the app id that
     * installed the handler. With split screen, two such screens can be on-screen together, each
     * in its own pane: a single global hook (as before split screen) would have one stomp the
     * other's, so [CarControls.back] looks the handler up by whichever app owns the focused pane.
     */
    private val screenBacks = HashMap<String, () -> Boolean>()

    fun registerScreenBack(appId: String, handler: () -> Boolean) { screenBacks[appId] = handler }

    fun unregisterScreenBack(appId: String, handler: () -> Boolean) {
        if (screenBacks[appId] === handler) screenBacks.remove(appId)
    }

    /** The handler of [appId]'s screen went back a step; false when it has none, or nothing left to close. */
    fun screenBack(appId: String): Boolean = screenBacks[appId]?.invoke() == true
}
