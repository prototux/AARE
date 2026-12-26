package net.prototux.aare.launch

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import net.prototux.aare.host.projected.ProjectedApp
import net.prototux.aare.host.projected.ProjectedCarInfo
import net.prototux.aare.host.projected.ProjectedLauncher

/**
 * A phone app launched on the car screen: its [model] and [session], which a screen showing it
 * works through. The screen makes and releases its own, but for a navigation app's: the car's
 * runtime keeps that one, so the app (and its route) goes on, on the same display, while its map
 * goes from the dashboard's card to the full screen and back, or another app is shown.
 */
internal class LaunchedApp(val model: LaunchModel, val session: LaunchSession, /** Where it wants to be typed into. */ val field: AppField, /** Its Android Auto screen, not its phone's: [ProjectedLauncher]. */ val projected: Boolean = false,
    /** How many pixels its display has, across and down, for one of the car's screen: drawn finer and averaged, a map has smooth edges. */ val detail: Float = 1f) {
    /** The places on the car's screen that show it now, the newest last: two while one fades into the other. Main thread. */
    val places = mutableStateListOf<Any>()

    /** The keyboard goes, not at the app's wish: it may ask for it again. */
    fun closeKeyboard() {
        if (field.keys == null) return
        field.keys = null
        session.type(Typing.Stop)
    }

    /** Closes the app's display. A screen still on it gets nothing more. Idempotent. Main thread. */
    fun release() {
        if (LaunchEffect.Release in model.send(LaunchEvent.Disposed)) session.release()
    }

    companion object {
        /** [packageName] on a helper of its own under [key] (see [AppLauncher]): bound by the first surface. */
        fun open(context: Context, key: String, packageName: String, detail: Float = 1f, onDestinationLost: () -> Unit): LaunchedApp {
            val model = LaunchModel()
            val field = AppField(detail)
            // The helper died under the app: its display is gone, so the screen says so rather than
            // show a frozen picture. A new surface (parking again, reopening) connects a new helper.
            val session = LaunchSession.open(context, key, packageName, model::send,
                onHelperDied = { model.send(LaunchEvent.HelperDied); field.keys = null },
                onDestinationLost = onDestinationLost,
                helper = { onDeath -> AppLauncher(context, key, field, onDeath) })
            return LaunchedApp(model, session, field, detail = detail)
        }

        /** [app]'s Android Auto screen. [onOpen]: it wants something opened that isn't its own; main thread. */
        fun open(context: Context, key: String, app: ProjectedApp, car: ProjectedCarInfo, detail: Float = 1f, onOpen: (Intent) -> Unit, onDestinationLost: () -> Unit): LaunchedApp {
            val model = LaunchModel()
            val main = Handler(Looper.getMainLooper())
            val field = AppField()
            val session = LaunchSession.open(context, key, app.packageName, model::send,
                onHelperDied = { model.send(LaunchEvent.HelperDied) },
                onDestinationLost = onDestinationLost,
                helper = { onDeath ->
                    ProjectedLauncher(context, app, car, onKeyboard = { main.post { field.keys = it } }, onOpen = { main.post { onOpen(it) } }, key, onDeath)
                })
            return LaunchedApp(model, session, field, projected = true, detail = detail)
        }
    }
}
