package net.prototux.aare.host

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.flow.first
import net.prototux.aare.DiagLog
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.CarAppKind

/** The car apps AARE hosts: their connections, which of them are on screen, and the cluster's own. */
internal class HostedApps(shared: RuntimeShared) : RuntimePart(shared) {
    /** Hosted car app connections by entry id. */
    val connections = mutableStateMapOf<String, CarAppConnection>()

    /** Apps that finished themselves: only an explicit open ([connection]) starts them again, not the composition. */
    val finished = HashSet<String>()

    /** The car apps of the phone by entry id, as [CarAppList] last found them. */
    val carApps = HashMap<String, CarAppInfo>()

    private val visibleCount = HashMap<CarAppConnection, Int>()

    /** The instrument cluster's session of [nav], if the app has one (FEATURE_CLUSTER). */
    private val clusterConnections = HashMap<String, CarAppConnection>()

    fun clusterConnection(nav: CarAppEntry): CarAppConnection? {
        if (stopped) return null // see connection()
        clusterConnections[nav.id]?.let { return it }
        // Some versions of some apps get no cluster session (AppQuirks.CLUSTER_DISABLED).
        val info = carApps[nav.id]?.takeIf {
            CarAppInfo.CATEGORY_CLUSTER in it.categories && !AppQuirks.CLUSTER_DISABLED.matches(it.packageName, it.versionCode)
        } ?: return null
        return CarAppConnection(context, info, car, cluster = true).also { clusterConnections[nav.id] = it }
    }

    /** Packages of the navigation apps hosted on the car screen. */
    fun navigationPackages(): Set<String> = carApps.values.filter { it.isNavigation }.mapTo(HashSet()) { it.packageName }

    /** The connection for a car app entry, created on first use. */
    fun connection(id: String): CarAppConnection? {
        // The car has gone: the screen, still drawn for a moment, can ask for its map again. A
        // connection made now is never released, and kept the app (and its GPS) running for hours.
        if (stopped) { DiagLog.add("car apps: $id asked for after the car left; not started"); return null }
        finished.remove(id)
        connections[id]?.let { return it }
        val info = carApps[id] ?: return null
        return CarAppConnection(context, info, car).also { connections[id] = it }
    }

    /** The connection the car screen draws: like [connection], but doesn't start an app that finished itself again. */
    fun shownConnection(id: String): CarAppConnection? = if (id in finished) connections[id] else connection(id)

    fun navConnection(): CarAppConnection? {
        val id = ui.activeNavAppId ?: ui.apps.firstOrNull { it.kind == CarAppKind.NAVIGATION }?.id ?: return null
        ui.activeNavAppId = id
        return connection(id)
    }

    fun idOf(conn: CarAppConnection): String? = connections.entries.firstOrNull { it.value === conn }?.key

    fun acquireVisible(conn: CarAppConnection) {
        val n = (visibleCount[conn] ?: 0) + 1
        visibleCount[conn] = n
        if (n == 1) conn.setVisible(true)
    }

    fun releaseVisible(conn: CarAppConnection) {
        val n = (visibleCount[conn] ?: 1) - 1
        if (n <= 0) {
            visibleCount.remove(conn)
            // Let the other copy (dashboard card ↔ full screen) take over before stopping the app.
            main.postDelayed({ if ((visibleCount[conn] ?: 0) == 0) conn.setVisible(false) }, 500)
        } else visibleCount[conn] = n
    }

    /** [app] (entry [id]) finished itself: it goes, and only an explicit open starts it again. */
    fun finish(id: String, app: CarAppConnection) {
        visibleCount.remove(app)
        app.release()
        // Before the removal: the screen fading out recomposes on it and would otherwise bind the app again.
        finished += id
        connections.remove(id)
    }

    /** Pushes the car's GPS ([location]) and/or compass ([compass]) to subscribed apps. Any thread. */
    fun carSensorsChanged(location: Boolean, compass: Boolean) =
        main.post { connections.values.forEach { it.carSensorsChanged(location, compass) } }

    /** Night mode or screen size changed: tell running apps. */
    fun configurationChanged() {
        connections.values.forEach { it.configurationChanged() }
        clusterConnections.values.forEach { it.configurationChanged() }
    }

    /** Lets every app go, at the end of the runtime. */
    fun release() {
        connections.values.forEach { it.release() }
        connections.clear()
        finished.clear()
        clusterConnections.values.forEach { it.release() }
        clusterConnections.clear()
    }
}
