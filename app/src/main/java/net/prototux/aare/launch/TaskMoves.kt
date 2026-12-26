package net.prototux.aare.launch

import android.annotation.SuppressLint
import android.os.Binder
import android.os.Parcel
import android.os.Process
import android.util.Log
import java.lang.reflect.Proxy

/**
 * Tells when an app's task goes from one display to another, as it does when an app that is on the
 * car's display is opened on the phone, and when a task comes to the front of any. By the system's
 * own listener for it, which has no public form: only these of its calls are read, the others are
 * taken and left. For the privileged helper.
 *
 * [onMoved] gets the task's id and the display it is on now. Both are called on a binder thread.
 */
@SuppressLint("PrivateApi", "BlockedPrivateApi") // the helper runs as adb or root, with these exempted (HiddenApi)
internal class TaskMoves(private val onMoved: (task: Int, display: Int) -> Unit, private val onFront: () -> Unit) {
    private var listener: Any? = null

    private inner class Listener(private val moved: Int, private val front: Set<Int>) : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code !in FIRST_CALL_TRANSACTION..LAST_CALL_TRANSACTION) return super.onTransact(code, data, reply, flags)
            if (getCallingUid() != Process.SYSTEM_UID) return true
            if (code == moved) {
                data.enforceInterface(LISTENER)
                onMoved(data.readInt(), data.readInt())
            } else if (code in front) {
                onFront()
            }
            return true
        }
    }

    @Synchronized
    fun start() {
        if (listener != null) return
        runCatching {
            val type = Class.forName(LISTENER)
            val stub = Class.forName("$LISTENER\$Stub")
            fun code(call: String) = stub.getDeclaredField("TRANSACTION_$call").apply { isAccessible = true }.getInt(null)
            val binder = Listener(code("onTaskDisplayChanged"), setOf(code("onTaskCreated"), code("onTaskMovedToFront")))
            val new = Proxy.newProxyInstance(TaskMoves::class.java.classLoader, arrayOf(type)) { proxy, method, args ->
                when (method.name) {
                    "asBinder" -> binder
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.firstOrNull()
                    "toString" -> "AARE's task listener"
                    else -> null
                }
            }
            call("registerTaskStackListener", type, new)
            listener = new
        }.onFailure { Log.w(TAG, "no news of apps moved to the phone: ${(it.cause ?: it).message}") }
    }

    @Synchronized
    fun stop() {
        val old = listener ?: return
        listener = null
        runCatching { call("unregisterTaskStackListener", Class.forName(LISTENER), old) }
            .onFailure { Log.w(TAG, "task listener not removed: ${(it.cause ?: it).message}") }
    }

    private fun call(name: String, type: Class<*>, listener: Any) {
        val atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        atm.javaClass.getMethod(name, type).invoke(atm, listener)
    }

    private companion object {
        const val TAG = "AareLaunchHost"
        const val LISTENER = "android.app.ITaskStackListener"
    }
}
