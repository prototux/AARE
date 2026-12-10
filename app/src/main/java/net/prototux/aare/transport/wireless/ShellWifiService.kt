package net.prototux.aare.transport.wireless

import android.content.Context
import android.os.Parcel
import net.prototux.aare.BuildConfig
import net.prototux.aare.privileged.HelperCaller
import net.prototux.aare.privileged.runFixed
import kotlin.system.exitProcess

/**
 * Runs in a process Shizuku starts with adb (shell) rights. Its only job: tell the Wi-Fi service
 * that AARE's own network requests are approved, so joining an associated car's network skips the
 * "connect to device" dialog. The request stays AARE's (a WifiNetworkSpecifier: app-only,
 * local-only, never the phone's default network); the shell only answers the dialog's question.
 *
 * The command and the package are fixed here: the helper can do nothing else.
 */
class ShellWifiService : IShellWifi.Stub {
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

    override fun setNetworkRequestsApproved(approved: Boolean): String? {
        val r = runFixed(listOf("cmd", "wifi", "network-requests-set-user-approved", BuildConfig.APPLICATION_ID, if (approved) "yes" else "no"), TIMEOUT_MS)
        return when {
            r.startFailure != null -> r.startFailure.toString()
            r.timedOut -> "the Wi-Fi service did not answer"
            // Success prints nothing; an older Android answers an unknown command with an error and a non-zero exit.
            r.exit == 0 && r.output.isEmpty() -> null
            else -> "exit ${r.exit}: ${r.output.take(200)}"
        }
    }

    override fun destroy() {
        exitProcess(0)
    }

    private companion object {
        const val TAG = "AareShellWifi"
        const val TIMEOUT_MS = 5_000L
    }
}
