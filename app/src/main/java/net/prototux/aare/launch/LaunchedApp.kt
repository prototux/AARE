package net.prototux.aare.launch

import android.content.Context

/**
 * A phone app launched on the car screen: its [model] and [session], which a screen showing it
 * works through. The screen makes and releases its own, but for a navigation app's: the car's
 * runtime keeps that one, so the app (and its route) goes on, on the same display, while its map
 * goes from the dashboard's card to the full screen and back, or another app is shown.
 */
internal class LaunchedApp(val model: LaunchModel, val session: LaunchSession) {
    /** Closes the app's display. A screen still on it gets nothing more. Idempotent. Main thread. */
    fun release() {
        if (LaunchEffect.Release in model.send(LaunchEvent.Disposed)) session.release()
    }

    companion object {
        /** [packageName] on a helper of its own under [key] (see [AppLauncher]): bound by the first surface. */
        fun open(context: Context, key: String, packageName: String, onDestinationLost: () -> Unit): LaunchedApp {
            val model = LaunchModel()
            // The helper died under the app: its display is gone, so the screen says so rather than
            // show a frozen picture. A new surface (parking again, reopening) connects a new helper.
            val session = LaunchSession.open(context, key, packageName, model::send,
                onHelperDied = { model.send(LaunchEvent.HelperDied) },
                onDestinationLost = onDestinationLost)
            return LaunchedApp(model, session)
        }
    }
}
