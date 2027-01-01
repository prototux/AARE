package net.prototux.aare.setup

import android.content.ComponentName
import android.content.Context
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.Parcel
import android.util.Log
import kotlin.system.exitProcess
import net.prototux.aare.BuildConfig
import net.prototux.aare.notify.CarNotificationListener
import net.prototux.aare.privileged.HelperCaller
import net.prototux.aare.privileged.runFixed

/**
 * Runs AARE's setup commands in a process that Shizuku starts with adb (shell) rights: granting
 * AARE's own permissions and notification access, compiling AARE's code, and disabling or enabling
 * Google's Android Auto. Only the commands [ShizukuSetup] builds, for AARE's package and the caller's user: no call
 * takes a command line.
 */
class ShellSetupService : IShellSetup.Stub {
    /** The only uid served ([HelperCaller]). */
    private val appUid: Int

    constructor() : this(null)

    /** Shizuku passes a Context (made for AARE's package) when the service has this constructor. */
    constructor(context: Context?) {
        appUid = HelperCaller.ofShizuku(context)
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        HelperCaller.enforce(code, appUid, TAG)
        return super.onTransact(code, data, reply, flags)
    }

    override fun grantPermission(permission: String): Bundle {
        val user = callerUser()
        if (!ShizukuSetup.mayGrant(permission, Build.VERSION.SDK_INT)) return result("pm grant $permission", -1, "not a permission AARE's setup asks for")
        return run(ShizukuSetup.grant(BuildConfig.APPLICATION_ID, permission, user))
    }

    override fun allowNotificationListener(): Bundle {
        val component = ComponentName(BuildConfig.APPLICATION_ID, CarNotificationListener::class.java.name).flattenToString()
        return run(ShizukuSetup.allowListener(component, callerUser()))
    }

    override fun setAndroidAutoEnabled(enabled: Boolean): Bundle {
        val user = callerUser()
        return run(if (enabled) ShizukuSetup.enableAndroidAuto(user) else ShizukuSetup.disableAndroidAuto(user))
    }

    override fun compile(): Bundle = run(ShizukuSetup.compile(BuildConfig.APPLICATION_ID), COMPILE_TIMEOUT_MS)

    override fun destroy() = exitProcess(0)

    private fun callerUser() = ShizukuSetup.userId(Binder.getCallingUid())

    /** Runs [argv] as this process (no shell in between), waits for it, and logs what it said. */
    private fun run(argv: List<String>, timeoutMs: Long = TIMEOUT_MS): Bundle {
        val line = argv.joinToString(" ")
        val r = runFixed(argv, timeoutMs, MAX_OUTPUT)
        val exit = r.exit ?: -1
        val output = when {
            r.startFailure != null -> r.startFailure.message ?: r.startFailure.toString()
            r.timedOut -> "timed out"
            else -> r.output
        }
        Log.i(TAG, "$line -> $exit${if (output.isNotEmpty()) ": $output" else ""}")
        return result(line, exit, output)
    }

    private fun result(command: String, exit: Int, output: String) = Bundle().apply {
        putString(KEY_COMMAND, command)
        putInt(KEY_EXIT, exit)
        putString(KEY_OUTPUT, output)
    }

    companion object {
        private const val TAG = "AareShellSetup"
        private const val TIMEOUT_MS = 15_000L
        /** 3.5 s on a Pixel 9 Pro XL. Within what [net.prototux.aare.service.UpdatedReceiver] has, a minute. */
        private const val COMPILE_TIMEOUT_MS = 40_000L
        private const val MAX_OUTPUT = 2000
        const val KEY_COMMAND = "command"
        const val KEY_EXIT = "exit"
        const val KEY_OUTPUT = "output"
    }
}
