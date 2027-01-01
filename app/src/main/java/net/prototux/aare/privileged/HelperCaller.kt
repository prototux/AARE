package net.prototux.aare.privileged

import android.content.Context
import android.os.Binder
import android.os.IBinder
import android.os.Process
import android.util.Log

/**
 * Who may call a privileged helper: AARE only. Today only AARE ever holds a helper's binder
 * (Shizuku hands it to AARE, the root broadcast is sent to AARE's package), so this is a second
 * lock, for a binder that leaks. Each helper's Stub checks every call in its `onTransact`
 * ([enforce]) against AARE's uid, which the helper learns when it starts: from the Context Shizuku
 * builds for AARE's package ([ofShizuku]), or from AARE's package given to a root helper
 * ([ofPackage]).
 */
object HelperCaller {
    private const val TAG = "AareHelperCaller"

    /** AARE's uid isn't known: only the framework's own calls get through. */
    const val UNKNOWN = -1

    /**
     * Shizuku's user-service teardown call as it arrives in onTransact. The AIDL files declare
     * `destroy() = 16777114`, an id counted from IBinder.FIRST_CALL_TRANSACTION (1), so the binder
     * code is one more.
     */
    const val DESTROY_TRANSACTION = 16777114 + 1

    /** What the framework asks any binder (its interface name, alive, dump): no helper rights. */
    private val FRAMEWORK = setOf(IBinder.INTERFACE_TRANSACTION, IBinder.PING_TRANSACTION, IBinder.DUMP_TRANSACTION)

    /**
     * Whether [callingUid] may make call [code] of a helper that runs as [ownUid] and serves
     * [appUid] (AARE): AARE may make any call; the framework's own calls are open to all; teardown
     * is open to the helper's own uid too, as Shizuku's server (the uid its user services run as)
     * sends it when AARE removes the helper. Nothing else, and nothing at all from others while
     * AARE's uid is [UNKNOWN].
     */
    fun allows(code: Int, callingUid: Int, appUid: Int, ownUid: Int): Boolean = when {
        code in FRAMEWORK -> true
        appUid != UNKNOWN && callingUid == appUid -> true
        code == DESTROY_TRANSACTION && callingUid == ownUid -> true
        else -> false
    }

    /** Refuses call [code] (a SecurityException back to the caller) unless [allows] it; [tag] logs it. */
    fun enforce(code: Int, appUid: Int, tag: String) {
        val caller = Binder.getCallingUid()
        if (allows(code, caller, appUid, Process.myUid())) return
        Log.w(tag, "refused call $code from uid $caller (AARE is ${if (appUid == UNKNOWN) "unknown" else appUid})")
        throw SecurityException("uid $caller may not call this helper")
    }

    /** AARE's uid in a Shizuku user service: Shizuku builds its [context] for AARE's package and user. */
    fun ofShizuku(context: Context?): Int =
        context?.let { runCatching { it.applicationInfo.uid }.onFailure { e -> Log.w(TAG, "no uid in Shizuku's context", e) }.getOrNull() }
            ?: UNKNOWN

    /** The uid of [appPackage] (AARE's, given to a root helper), as [context]'s package manager knows it. */
    fun ofPackage(context: Context, appPackage: String): Int =
        runCatching { context.packageManager.getApplicationInfo(appPackage, 0).uid }
            .onFailure { Log.w(TAG, "no uid for $appPackage", it) }.getOrDefault(UNKNOWN)
}
