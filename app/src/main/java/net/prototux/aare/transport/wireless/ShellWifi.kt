package net.prototux.aare.transport.wireless

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import net.prototux.aare.aap.AapLog
import net.prototux.aare.privileged.HelperBinding
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.privileged.ShizukuHelper
import java.util.concurrent.atomic.AtomicBoolean

/**
 * App side of [ShellWifiService]: one bind per join, released with the approval it gave.
 *
 * The approval Android keeps is for the whole app (every network request AARE makes is approved
 * while it is on), and it stays on if AARE is killed before taking it back. So it is on only for
 * the join, taken back in a finally whatever happens, and noted in a file of its own before it is
 * given: [recover] takes back one a killed process left behind.
 */
internal object ShellWifi {
    private const val KEY_LEFT_ON = "approval_left_on"
    /** How many starts have tried to take back the approval [KEY_LEFT_ON] notes. */
    private const val KEY_RECOVER_TRIES = "recover_tries"
    /** Starts that may try to take back a left-on approval before [recover] gives up on it. */
    const val MAX_RECOVER_TRIES = 5
    /** The Android build ([Build.FINGERPRINT]) whose Wi-Fi service refused the command to the shell. */
    private const val KEY_REFUSED_BUILD = "shell_refused_build"

    /** Held while an approval is given, taken back or recovered, so [recover] never undoes a live one. */
    private val lock = Any()
    /** Approvals this process gave and hasn't taken back yet (guarded by [lock]). */
    private var live = 0

    /**
     * Has Android approve AARE's Wi-Fi network requests until the returned handle is closed, which
     * takes the approval back and stops the helper. Null if Shizuku isn't usable or refused: then
     * Android asks the user as usual. Blocks for a few seconds at most; not on the main thread
     * (Shizuku answers the bind there).
     */
    fun approve(context: Context, log: AapLog): AutoCloseable? = synchronized(lock) {
        if (!Privileged.now(context).wifiApproval) return null
        if (refusedOnThisBuild(context)) {
            log.i("wireless: this Android doesn't let Shizuku approve the car's network; Android will ask")
            return null
        }
        val helper = Helper.bind(context, log) ?: return null
        // Written before the approval exists (commit, not apply): a process killed from here on
        // leaves the note for recover() at the next start.
        state(context).edit().putBoolean(KEY_LEFT_ON, true).remove(KEY_RECOVER_TRIES).commit()
        live++
        var handedOver = false
        try {
            val error = runCatching { helper.service.setNetworkRequestsApproved(true) }.getOrElse { it.toString() }
            if (error != null) {
                if (shellRefused(error)) {
                    state(context).edit().putString(KEY_REFUSED_BUILD, Build.FINGERPRINT).commit()
                    log.w("wireless: this Android doesn't let Shizuku approve the car's network ($error); Android will ask, and AARE stops trying until the next system update")
                } else {
                    log.w("wireless: Shizuku couldn't approve the network request ($error); Android will ask")
                }
                return null
            }
            log.i("wireless: AARE's network requests approved through Shizuku while it joins the car's network")
            handedOver = true
            val closed = AtomicBoolean(false)
            AutoCloseable { if (closed.compareAndSet(false, true)) synchronized(lock) { revoke(context, helper, log) } }
        } finally {
            // A failed "yes" is taken back too: the command may have run before the error came back.
            if (!handedOver) revoke(context, helper, log)
        }
    }

    /**
     * Takes back an approval an earlier process gave and couldn't take back (killed or crashed
     * mid-join). Call when the service starts; does nothing without one. If Shizuku isn't usable
     * now, the note stays and the next start tries again. After [MAX_RECOVER_TRIES] starts that
     * tried and failed, it gives up (logged once) rather than start the helper at every start:
     * the next join's own approval is taken back as usual, which ends it too. Blocks; not on the
     * main thread.
     */
    fun recover(context: Context, log: AapLog) {
        synchronized(lock) {
            if (live > 0 || !state(context).getBoolean(KEY_LEFT_ON, false)) return
            if (refusedOnThisBuild(context)) {
                // The shell can't give the approval on this build either, so there is none of ours to take back.
                state(context).edit().remove(KEY_LEFT_ON).remove(KEY_RECOVER_TRIES).commit()
                return
            }
            if (!Privileged.now(context).wifiApproval) {
                log.w("wireless: a Wi-Fi approval was left on by an earlier run, and Shizuku isn't available to take it back; trying at the next start")
                return
            }
            val tries = state(context).getInt(KEY_RECOVER_TRIES, 0)
            if (giveUpRecovering(tries)) {
                log.w("wireless: couldn't take back the Wi-Fi approval left on by an earlier run in $tries tries; giving up (the next join takes it back)")
                state(context).edit().remove(KEY_LEFT_ON).remove(KEY_RECOVER_TRIES).commit()
                return
            }
            // Counted before trying: a start that dies while trying counts too.
            state(context).edit().putInt(KEY_RECOVER_TRIES, tries + 1).commit()
            val helper = Helper.bind(context, log) ?: return
            live++
            log.i("wireless: taking back a Wi-Fi approval left on by an earlier run")
            revoke(context, helper, log)
        }
    }

    /** "no", the note cleared only if that worked, and the helper stopped. Called with [lock] held. */
    private fun revoke(context: Context, helper: Helper, log: AapLog) {
        try {
            val error = runCatching { helper.service.setNetworkRequestsApproved(false) }.getOrElse { it.toString() }
            if (error == null || shellRefused(error)) {
                // Refused: the shell can't change the approval on this Android at all, so it didn't
                // give one either; trying again at each start would only fail the same way.
                if (error != null) state(context).edit().putString(KEY_REFUSED_BUILD, Build.FINGERPRINT).commit()
                if (live == 1) state(context).edit().remove(KEY_LEFT_ON).remove(KEY_RECOVER_TRIES).commit()
            } else {
                log.w("wireless: Shizuku couldn't take the network approval back ($error); trying again at the next start")
            }
        } finally {
            live--
            helper.unbind()
        }
    }

    /**
     * True when [error] (from [ShellWifiService.setNetworkRequestsApproved]) says the Wi-Fi service
     * refuses this command to the shell, as Android 17 does: a permission refusal, not a failure
     * that may pass next time (no answer, an older Android without the command).
     */
    fun shellRefused(error: String): Boolean = "java.lang.SecurityException" in error

    /** Whether [recover] stops trying, after [tries] starts that tried. */
    fun giveUpRecovering(tries: Int): Boolean = tries >= MAX_RECOVER_TRIES

    private fun refusedOnThisBuild(context: Context): Boolean =
        state(context).getString(KEY_REFUSED_BUILD, null) == Build.FINGERPRINT

    private fun state(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences("shell_wifi", Context.MODE_PRIVATE)

    /** A helper that looks for a car's Wi-Fi, until it is closed; null without Shizuku. Blocks for a few seconds, like [approve]. */
    fun scanner(context: Context, log: AapLog): Scanner? {
        if (!Privileged.now(context).wifiApproval) return null
        return Helper.bind(context, log, "wifi-scan")?.let { Scanner(it.service::scanFor, it::unbind) }
    }

    class Scanner internal constructor(private val scan: (String, String?) -> Int, private val end: () -> Unit) : AutoCloseable {
        fun look(ssid: String, bssid: String?): CarLook = when (val found = runCatching { scan(ssid, bssid) }.getOrDefault(IShellWifi.NO_SCAN)) {
            IShellWifi.NO_SCAN -> CarLook.Blind
            IShellWifi.NOT_HEARD -> CarLook.Silent
            else -> CarLook.Heard(found)
        }

        override fun close() = end()
    }

    /** A bound [ShellWifiService]. */
    private class Helper(val service: IShellWifi, private val binding: HelperBinding<IShellWifi>) {
        fun unbind() = binding.release()

        companion object {
            fun bind(context: Context, log: AapLog, process: String = "wifi"): Helper? {
                val args = ShizukuHelper.args(context, ShellWifiService::class.java, process)
                val binding = HelperBinding(ShizukuHelper(args, IShellWifi.Stub::asInterface))
                val service = binding.connect(5_000)
                if (service == null) {
                    binding.bindError?.let {
                        log.w("wireless: can't start the Shizuku Wi-Fi helper", it)
                        return null
                    }
                    log.w("wireless: the Shizuku Wi-Fi helper didn't start" + if (process == "wifi") "; Android will ask to approve the network" else "")
                    binding.release()
                    return null
                }
                return Helper(service, binding)
            }
        }
    }
}
