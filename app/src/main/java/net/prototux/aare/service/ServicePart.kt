package net.prototux.aare.service

import android.content.Context
import android.os.Handler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import net.prototux.aare.DiagLog
import net.prototux.aare.Settings

/** What the parts of the running [ProjectionService] share: the app around it, and what it shows and stays for. */
internal class ServiceShared(
    /** The service itself. */
    val context: Context,
    val settings: Settings,
    val main: Handler,
    val scope: CoroutineScope,
    val notifications: ServiceNotifications,
    /** What the app's screens see of the service. */
    val state: MutableStateFlow<ProjectionService.State>,
    /** Stops the service in a moment if nothing keeps it by then ([ServiceIdle]). */
    val scheduleIdleStop: () -> Unit,
) {
    /** onDestroy ran: a session closing late must not touch this instance any more. */
    var destroyed = false
}

/** One part of [ProjectionService]: what it shares with the others, at hand. Main thread unless noted. */
internal abstract class ServicePart(private val shared: ServiceShared) {
    protected val context get() = shared.context
    protected val settings get() = shared.settings
    protected val main get() = shared.main
    protected val scope get() = shared.scope
    protected val notifications get() = shared.notifications
    protected val state get() = shared.state
    protected val destroyed get() = shared.destroyed

    protected fun scheduleIdleStop() = shared.scheduleIdleStop()
    protected fun log(line: String) = DiagLog.add(line)
}
