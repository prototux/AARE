package net.prototux.aare.host

import android.content.Context
import android.os.Handler
import kotlinx.coroutines.CoroutineScope
import net.prototux.aare.Settings
import net.prototux.aare.media.MediaHub
import net.prototux.aare.ui.car.CarUiState

/** What the parts of one [CarRuntime] share: the app around it, and the car screen's state. */
internal class RuntimeShared(
    val context: Context,
    val scope: CoroutineScope,
    val settings: Settings,
    val media: MediaHub,
    val ui: CarUiState,
    val main: Handler,
    /** The car as its apps see it: the runtime itself. */
    val car: HostEnvironment,
) {
    /** The runtime was stopped (main thread): what was queued before that must not start anything. */
    var stopped = false
}

/** One part of a [CarRuntime]: what it shares with the others, at hand. Main thread unless noted. */
internal abstract class RuntimePart(private val shared: RuntimeShared) {
    protected val context get() = shared.context
    protected val scope get() = shared.scope
    protected val settings get() = shared.settings
    protected val media get() = shared.media
    protected val ui get() = shared.ui
    protected val main get() = shared.main
    protected val car get() = shared.car
    protected val stopped get() = shared.stopped

    protected companion object {
        const val TAG = "AareRuntime"
    }
}
