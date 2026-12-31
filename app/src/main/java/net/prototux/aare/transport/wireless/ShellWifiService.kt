package net.prototux.aare.transport.wireless

import android.content.Context
import android.os.Parcel
import android.os.SystemClock
import net.prototux.aare.BuildConfig
import net.prototux.aare.privileged.HelperCaller
import net.prototux.aare.privileged.runFixed
import kotlin.system.exitProcess

/**
 * Runs in a process Shizuku starts with adb (shell) rights. Its first job: tell the Wi-Fi service
 * that AARE's own network requests are approved, so joining an associated car's network skips the
 * "connect to device" dialog. The request stays AARE's (a WifiNetworkSpecifier: app-only,
 * local-only, never the phone's default network); the shell only answers the dialog's question.
 *
 * Its second: say how strong the car's Wi-Fi is, for an AARE that Android shows no scan results ([CarWifiScan]).
 *
 * The commands and the package are fixed here: the helper can do nothing else.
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

    override fun scanFor(ssid: String?, bssid: String?): Int {
        if (ssid.isNullOrEmpty()) return IShellWifi.NO_SCAN
        val asked = SystemClock.elapsedRealtime()
        if (!runFixed(listOf("cmd", "wifi", "start-scan"), TIMEOUT_MS).ok) return IShellWifi.NO_SCAN
        while (SystemClock.elapsedRealtime() - asked < SCAN_MAX_MS) {
            Thread.sleep(SCAN_LOOK_MS)
            val table = runFixed(listOf("cmd", "wifi", "list-scan-results"), TIMEOUT_MS, SCAN_MAX_BYTES)
            if (!table.ok) return IShellWifi.NO_SCAN
            val found = ScanTable.find(table.output, ssid, bssid, maxAgeMs = SystemClock.elapsedRealtime() - asked)
            if (found != IShellWifi.NO_SCAN) return found
        }
        return IShellWifi.NO_SCAN
    }

    override fun destroy() {
        exitProcess(0)
    }

    private companion object {
        const val TAG = "AareShellWifi"
        const val TIMEOUT_MS = 5_000L
        /** A scan took 2.5 s. */
        const val SCAN_MAX_MS = 8_000L
        const val SCAN_LOOK_MS = 700L
        /** 100 bytes and its flags per network. */
        const val SCAN_MAX_BYTES = 128 * 1024
    }
}

/** What `cmd wifi list-scan-results` prints: a line per network, with those of older scans among them. */
internal object ScanTable {
    /** BSSID, frequency, RSSI (some phones add each antenna's), age in seconds, SSID, flags. */
    private val ROW = Regex("""\s*((?:[0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2})\s+\d+\s+(-?\d+)(?:\([^)]*\))?\s+(\S+)\s(.*?)\s*(?:\[.*)?""")

    /**
     * The strongest signal of the network [ssid] ([bssid], where known) among what was found in the last [maxAgeMs];
     * [IShellWifi.NOT_HEARD] when only others were, [IShellWifi.NO_SCAN] when nothing was.
     */
    fun find(table: String, ssid: String, bssid: String?, maxAgeMs: Long): Int {
        var scanned = false
        var best: Int? = null
        for (line in table.lineSequence()) {
            val (id, dbm, age, name) = ROW.matchEntire(line)?.destructured ?: continue
            // In the phone's language: "0,366". Text for one that is too old or not known.
            val seconds = age.replace(',', '.').toDoubleOrNull() ?: continue
            if (seconds * 1_000 > maxAgeMs) continue
            scanned = true
            if (if (bssid != null) !id.equals(bssid, ignoreCase = true) else name.trim() != ssid) continue
            val level = dbm.toIntOrNull()?.takeIf(::isSignal) ?: continue
            if (best == null || level > best) best = level
        }
        return best ?: if (scanned) IShellWifi.NOT_HEARD else IShellWifi.NO_SCAN
    }
}
