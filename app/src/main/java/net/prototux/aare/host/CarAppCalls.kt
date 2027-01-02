package net.prototux.aare.host

import android.util.Log
import androidx.car.app.FailureResponse
import androidx.car.app.IOnDoneCallback
import androidx.car.app.serialization.Bundleable
import java.util.concurrent.CountDownLatch

/** The calls into the app, and what becomes of its answers. Calls are made on the main thread, answers come on binder threads. */
internal class CarAppCalls(
    shared: CarAppShared,
    /** Open while a session runs: answers of an ended one are dropped. */
    private val replies: ReplyGate,
    /** A call of the running session failed: its name, and what the app said. Main thread. */
    private val onFailed: (call: String, message: String) -> Unit,
) : CarAppPart(shared) {
    /**
     * Calls a oneway app method with a done-callback. Results are unwrapped from their Bundleable
     * and delivered on the main thread; failures are logged and, during the handshake, end the
     * connection with an explanation. An answer that comes after its session ended is dropped (a
     * failure is still logged): by then it would be taken for the next session's. [answered] counts down for it all the same.
     */
    fun call(name: String, onSuccess: ((Any?) -> Unit)? = null, answered: CountDownLatch? = null, block: (IOnDoneCallback) -> Unit) {
        val session = replies.current
        val cb = object : IOnDoneCallback.Stub() {
            override fun getInterfaceVersion(): Int = IOnDoneCallback.VERSION

            override fun onSuccess(response: Bundleable?) {
                answered?.countDown()
                val value = runCatching { response?.get() }.getOrElse { e -> main.post { onFailure(name, e.toString(), replies.isCurrent(session)) }; return }
                main.post {
                    if (!replies.isCurrent(session)) return@post
                    // The answer is the app's data: one with a required field missing throws when it's
                    // read. That is this app's failure, not a reason for AARE to go down with it.
                    try {
                        onSuccess?.invoke(value)
                    } catch (e: Exception) {
                        Log.w(TAG, "${info.packageName}.$name: unusable answer", e)
                        onFailure(name, e.toString())
                    }
                }
            }

            override fun onFailure(response: Bundleable) {
                answered?.countDown()
                val msg = runCatching { (response.get() as FailureResponse).stackTrace }.getOrDefault("unknown error")
                main.post { onFailure(name, msg, replies.isCurrent(session)) }
            }
        }
        try {
            block(cb)
        } catch (e: Exception) {
            answered?.countDown()
            onFailure(name, e.toString())
        }
    }

    /** [ofRunningSession] false: a late answer of an ended session, logged and nothing more. */
    private fun onFailure(call: String, message: String, ofRunningSession: Boolean = true) {
        Log.w(TAG, "${info.packageName}.$call failed: ${message.lineSequence().firstOrNull()}")
        if (!ofRunningSession) return
        onFailed(call, message)
    }
}

/**
 * Whether a failed start says the app only accepts Google's host: its host validator refused ours.
 * [message] is what the app's failure carried (a stack trace or an exception's text).
 */
internal fun refusesOtherHosts(message: String): Boolean =
    "Unknown host" in message || "not allowed" in message || "SecurityException" in message

/**
 * A failed start's line for the log: the call that failed and the exception's class when the
 * failure names one. Never the exception's own text, which is the app's and may hold anything.
 */
internal fun startFailureReason(call: String, message: String): String {
    if (refusesOtherHosts(message)) return "$call refused, it only accepts Google's host"
    val exception = message.lineSequence().firstOrNull().orEmpty().substringBefore(':').trim()
    return if (EXCEPTION_CLASS.matches(exception)) "$call failed ($exception)" else "$call failed"
}

/** A qualified class name that ends like a throwable's: other dotted text (a host name, a person's) is the app's. */
private val EXCEPTION_CLASS = Regex("""[A-Za-z_][\w$]*(\.[A-Za-z_][\w$]*)*\.([A-Z][\w$]*)?(Exception|Error|Throwable)""")
