package net.prototux.aare.host

import android.content.res.Configuration
import androidx.car.app.ICarApp

/** The configuration the app is given: the room it has on the car screen, the density, day or night. */
internal class CarAppConfiguration(shared: CarAppShared, private val calls: CarAppCalls) : CarAppPart(shared) {
    /** The slot the app is drawn in, in px; 0 until it has been laid out ([setSlot]). */
    private var slotWidth = 0
    private var slotHeight = 0
    /** The configuration this session of the app was last given. */
    private var toldConfig: AppConfig? = null

    fun setSlot(width: Int, height: Int) {
        slotWidth = width
        slotHeight = height
    }

    /**
     * What a session is created with: the whole content area, not its slot. The library sizes the app's display
     * metrics from this one for the whole session, and the first slot is often the dashboard's
     * card. The slot follows as a change, as soon as the app is up.
     */
    fun forNewSession(): Configuration {
        val whole = AppConfig(wholeRoom(), env.densityDpi, env.night)
        toldConfig = whole
        return configuration(whole)
    }

    /** Gives [carApp] its new configuration, if it is up and something changed (night mode, its slot, the density). */
    fun tell(carApp: ICarApp, status: CarAppConnection.Status) {
        val now = AppConfig(slotRoom(slotWidth, slotHeight, env.densityDpi, wholeRoom()), env.densityDpi, env.night)
        if (!configurationDue(status, toldConfig, now)) return
        toldConfig = now
        calls.call("onConfigurationChanged") { carApp.onConfigurationChanged(configuration(now), it) }
    }

    /** The car screen's whole content area, whatever part of it the app has. */
    private fun wholeRoom() = SlotRoom(env.screenWidthDp, env.screenHeightDp)

    private fun configuration(c: AppConfig): Configuration = Configuration(context.resources.configuration).apply {
        screenWidthDp = c.room.widthDp
        screenHeightDp = c.room.heightDp
        smallestScreenWidthDp = c.room.smallestDp
        densityDpi = c.dpi
        orientation = if (c.room.landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            (if (c.night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
    }
}
