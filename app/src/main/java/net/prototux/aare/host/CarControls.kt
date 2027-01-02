package net.prototux.aare.host

import androidx.compose.ui.input.key.key
import kotlinx.coroutines.flow.first
import net.prototux.aare.car.Calls
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.shown
import net.prototux.aare.home.HomeHub
import net.prototux.aare.ui.car.CarActions
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarNotice
import net.prototux.aare.ui.car.CarPane
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.HeadUnitKey
import net.prototux.aare.ui.car.QueueTrack
import net.prototux.aare.ui.car.backClosesPane
import net.prototux.aare.ui.car.canOpenBeside
import net.prototux.aare.ui.car.layoutKey
import net.prototux.aare.ui.car.messageApp
import net.prototux.aare.ui.car.snapSplitRatio

/** What the driver does on the car screen: opening and closing apps, Back, and every button's action. */
internal class CarControls(
    shared: RuntimeShared,
    private val hosted: HostedApps,
    private val panes: CarPanes,
    private val apps: CarAppList,
    private val navigation: CarNavigation,
    private val assistant: CarAssistant,
    private val feeds: CarFeeds,
) : RuntimePart(shared), CarActions {
    override fun openApp(app: CarAppEntry) {
        // No screen of its own and not a recent app: the projection stays as it is until the car takes focus.
        if (app.kind == CarAppKind.EXIT) { apps.exitToCar?.invoke(); return }
        getReady(app)
        panes.showApp(app.id)
        ui.recentAppIds.remove(app.id)
        ui.recentAppIds.add(0, app.id)
        while (ui.recentAppIds.size > 6) ui.recentAppIds.removeAt(ui.recentAppIds.lastIndex)
    }

    override fun goHome() { ui.secondaryAppId = null; ui.screen = CarScreen.Dashboard }
    override fun openLauncher() { ui.secondaryAppId = null; ui.screen = CarScreen.Launcher }
    override fun assistant() { assistant.voiceButton() }
    override fun mediaPlayPause() = media.playPausePressed()
    override fun mediaNext() = media.next()
    override fun mediaPrevious() = media.previous()
    override fun mediaSkipTo(track: QueueTrack) = media.skipTo(track.id)
    override fun openVisualizer(app: CarAppEntry) {
        openApp(app)
        // Leaving it (a tap, Back, the knob) lands in the player.
        media.enterFullScreen(ui.drivingRestricted)
    }
    override fun dismissNotice(notice: CarNotice) { ui.notices.remove(notice) }
    override fun answerCall() = Calls.answer(context)
    override fun endCall() = Calls.end(context)
    override fun navigateTo(place: String) {
        if (!navigation.navigateTo(place)) navigation.noticeNoNavigation()
    }
    override fun dismissEvent(event: NextEvent) = feeds.dismissEvent(event)
    override fun saveDashLayouts(json: String) {
        ui.dashLayouts = DashLayoutStore.fromJson(json)
        settings.dashboard.dashboardLayouts = json
    }

    override fun moveBarButton(x: Float, y: Float) {
        settings.bar.barButtonPosition = x to y
        ui.barButtonPosition = settings.bar.barButtonPosition
    }
    override fun switchDashLayout(layoutId: String?) {
        val key = ui.layoutKey ?: return
        val store = ui.dashLayouts.selectLayout(key, layoutId)
        if (store !== ui.dashLayouts) saveDashLayouts(store.toJson())
        // A shared layout shows only with the shared dashboard set to Custom.
        if (layoutId != null && key == HeadUnitKey.SHARED && !ui.dashboardCustom) {
            settings.dashboard.dashboardCustom = true
            ui.dashboardCustom = true
        }
    }

    override fun openBeside(app: CarAppEntry) {
        val primaryId = (ui.screen as? CarScreen.App)?.appId
        if (primaryId == null || app.id == primaryId || !ui.splitScreenSetting || !canOpenBeside(app.kind)) return
        getReady(app, beside = true)
        // The ratio isn't reset here: reopening a split during the same session resumes at the
        // width the driver last chose, rather than snapping back to an even half every time.
        ui.secondaryAppId = app.id
        ui.focusedPane = CarPane.SECONDARY
    }

    override fun closeSplit() = panes.closeSplit()

    override fun commitSplitRatio(raw: Float) {
        when (val snapped = snapSplitRatio(raw)) {
            // Dragged to the primary's edge: the secondary takes over as the single app.
            0f -> ui.secondaryAppId?.let { sec -> ui.screen = CarScreen.App(sec); ui.secondaryAppId = null; ui.focusedPane = CarPane.PRIMARY }
            // Dragged to the secondary's edge: it closes, the primary stays full screen.
            1f -> { ui.secondaryAppId = null; ui.focusedPane = CarPane.PRIMARY }
            else -> ui.splitRatio = snapped
        }
    }

    override fun focusPane(pane: CarPane) { ui.focusedPane = pane }
    override fun runHomeAction(id: String) {
        HomeHub.config.value.actions.firstOrNull { it.id == id }?.let(feeds::runHome)
    }

    private fun CarAppEntry.isNavigationLike() = kind == CarAppKind.NAVIGATION || (kind == CarAppKind.STANDALONE && isNavigation)

    /**
     * Gets [app] ready to be shown: connected, or chosen as the active media or navigation app. A
     * navigation app opened [beside] another stays connected only: the dashboard and the cluster
     * keep following the active one.
     */
    private fun getReady(app: CarAppEntry, beside: Boolean = false) {
        if (beside && app.isNavigationLike()) { hosted.connection(app.id)?.connect(); return }
        when (app.kind) {
            CarAppKind.MEDIA -> {
                ui.activeMediaAppId = app.id
                settings.apps.lastMediaApp = app.packageName
                media.apps.value.firstOrNull { it.packageName == app.packageName }?.let { media.select(it) }
            }
            CarAppKind.NAVIGATION -> {
                ui.activeNavAppId = app.id
                settings.apps.lastNavApp = app.packageName
                hosted.connection(app.id)?.connect()
            }
            CarAppKind.STANDALONE -> if (app.isNavigation) {
                ui.activeNavAppId = app.id
                settings.apps.lastNavApp = app.packageName
            }
            else -> hosted.connection(app.id)?.connect()
        }
    }

    /** Opens [packageName]'s app on the car screen, as a tap on its message does; null if the car screen has none. */
    fun opener(packageName: String): (() -> Unit)? {
        val id = messageApp(ui.apps, packageName)?.id ?: return null
        // Looked up again at the tap: the message outlives a refresh of the app list.
        return { ui.app(id)?.let(::openApp) }
    }

    /** Back has nothing left to close: the dashboard, with no editor, assistant or second app over it. */
    val backAtHome: Boolean
        get() = ui.screen == CarScreen.Dashboard && !ui.editingLayout && ui.assistantAppId == null &&
            ui.assistantStandalonePkg == null && !assistant.phoneAssistant.running && ui.secondaryAppId == null

    /** Back key from the car: applies to the focused pane while split, the one app otherwise. */
    fun back() {
        if (ui.assistantStandalonePkg != null) { ui.assistantStandalonePkg = null; return }
        if (ui.assistantAppId != null) { assistant.stop(); return }
        if (assistant.phoneAssistant.running) { assistant.phoneAssistant.stop(); return }
        val secondaryId = ui.secondaryAppId
        if (secondaryId != null && ui.focusedPane == CarPane.SECONDARY) {
            // The secondary pane has no screen stack of the dashboard's own (it's not a CarScreen):
            // its own back stack (if any) first, otherwise back simply closes that pane.
            if (panes.screenBack(secondaryId)) return
            val conn = hosted.connections[secondaryId]
            // A car app goes back itself, as full screen; on its first screen, or still connecting,
            // Back closes the pane instead (with a knob, the way to close just that pane).
            if (conn == null || backClosesPane(conn.status == CarAppConnection.Status.READY, conn.screens)) closeSplit() else conn.back()
            return
        }
        if (ui.editingLayout && ui.screen == CarScreen.Dashboard) {
            if (ui.layoutEditorBack?.invoke() != true) ui.editingLayout = false
            return
        }
        when (val s = ui.screen) {
            is CarScreen.App -> {
                if (panes.screenBack(s.appId)) return
                val conn = hosted.connections[s.appId]
                // An app still connecting or that failed has no screen to go back in: leave it.
                if (conn != null && conn.status == CarAppConnection.Status.READY) conn.back()
                else { ui.screen = CarScreen.Dashboard; ui.secondaryAppId = null }
            }
            CarScreen.Launcher -> { ui.screen = CarScreen.Dashboard; ui.secondaryAppId = null }
            CarScreen.Dashboard -> Unit
        }
    }
}
