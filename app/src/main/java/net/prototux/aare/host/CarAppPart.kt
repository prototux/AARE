package net.prototux.aare.host

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.util.Log

/** What the parts of one [CarAppConnection] share: the app it hosts, and the car as that app sees it. */
internal class CarAppShared(
    val context: Context,
    val info: CarAppInfo,
    val env: HostEnvironment,
    val main: Handler,
    /** The connection itself, only to tell [env] which app a call is about. */
    val app: CarAppConnection,
)

/** One part of a [CarAppConnection]: what it shares with the others, at hand. Main thread unless noted. */
internal abstract class CarAppPart(private val shared: CarAppShared) {
    protected val context get() = shared.context
    protected val info get() = shared.info
    protected val env get() = shared.env
    protected val main get() = shared.main
    protected val app get() = shared.app

    /** Whether the app itself holds [permission]: it gets nothing from the car that it couldn't get from the phone. Any thread. */
    protected fun hasPermission(permission: String): Boolean =
        context.packageManager.checkPermission(permission, info.packageName) == PackageManager.PERMISSION_GRANTED

    protected fun log(msg: String) = Log.w(TAG, "${info.packageName}: $msg")

    protected companion object {
        const val TAG = "AareCarApp"
    }
}
