package net.prototux.aare.host

import androidx.compose.ui.unit.Dp
import net.prototux.aare.player.VideoDock
import net.prototux.aare.player.VideoSession
import net.prototux.aare.player.VideosMemory
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarScreen

/** The floating video over the car screen: back to the full player, or docked beside an app or on the dashboard. */
internal class CarVideoDock(shared: RuntimeShared, private val controls: CarControls) : RuntimePart(shared) {
    /** The floating video back to the full player, in the Videos app. */
    fun expand() {
        val item = VideoSession.item ?: return
        val entry = ui.app(CarRuntime.VIDEOS_ID) ?: return
        VideosMemory.openPlaying(item, VideoSession.queue)
        VideoSession.mode = VideoSession.Mode.FULL
        controls.openApp(entry)
    }

    /** Where the floating video could dock now, with [contentWidth] of the screen for the apps (see [VideoDock.of]). */
    fun target(contentWidth: Dp): VideoDock? {
        if (ui.app(CarRuntime.VIDEOS_ID) == null) return null
        return VideoDock.of(
            appOnScreen = (ui.screen as? CarScreen.App)?.appId,
            splitOn = ui.splitScreenSetting && ui.layout == CarLayout.TASKBAR,
            contentWidth = contentWidth,
            cardOnScreen = ui.screen == CarScreen.Dashboard && VideoSession.cardsOnScreen > 0,
        )
    }

    /** The floating video, let go against a side: to [dock]. False when it can't (it stays floating). */
    fun dock(dock: VideoDock?): Boolean {
        val item = VideoSession.item ?: return false
        when (dock) {
            VideoDock.BESIDE -> {
                val entry = ui.app(CarRuntime.VIDEOS_ID) ?: return false
                VideosMemory.openPlaying(item, VideoSession.queue)
                controls.openBeside(entry)
                if (ui.secondaryAppId != CarRuntime.VIDEOS_ID) return false
                VideoSession.mode = VideoSession.Mode.FULL
            }
            VideoDock.CARD -> VideoSession.mode = VideoSession.Mode.CARD
            null -> return false
        }
        return true
    }
}
