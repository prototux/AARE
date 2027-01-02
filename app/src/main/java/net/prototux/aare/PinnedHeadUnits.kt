package net.prototux.aare

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import net.prototux.aare.aap.PinStore
import net.prototux.aare.aap.ProtocolTrace
import net.prototux.aare.transport.UsbPeerKey
import net.prototux.aare.transport.wireless.WirelessConnector
import net.prototux.aare.transport.wireless.WppTcpConfigs

/**
 * Head unit certificates the user trusts, in a private preferences file of their own: a set of
 * SHA-256 fingerprints per head unit, keyed by Bluetooth address (wireless), USB accessory
 * (manufacturer, model, serial) or "tcp" (developer server). Over USB a certificate counts whatever
 * accessory it was trusted for, and is forgotten for all of them ([UsbPeerKey]).
 */
class PinnedHeadUnits(context: Context) : PinStore {
    private val prefs = context.applicationContext.getSharedPreferences("head_unit_pins", Context.MODE_PRIVATE)
    private val knownHeadUnits = KnownHeadUnits(context)
    private val wppTcpConfigs = WppTcpConfigs(context)

    override fun get(peerKey: String): Set<String> = prefs.getStringSet(peerKey, null).orEmpty()

    override fun trusts(peerKey: String, sha256: String): Boolean {
        if (sha256 in get(peerKey)) return true
        if (!UsbPeerKey.trustedOverUsb(all, peerKey, sha256)) return false
        DiagLog.add("head unit ${ProtocolTrace.peer(peerKey)} showed a certificate already trusted over USB")
        return true
    }

    override fun add(peerKey: String, sha256: String) {
        prefs.edit(commit = true) { putStringSet(peerKey, get(peerKey) + sha256) }
        DiagLog.add("trusted head unit certificate for ${ProtocolTrace.peer(peerKey)}: SHA-256 $sha256")
    }

    /** Every trusted head unit: key to fingerprints. */
    val all: Map<String, Set<String>>
        get() = prefs.all.mapNotNull { (k, v) -> (v as? Set<*>)?.let { k to it.filterIsInstance<String>().toSet() } }.toMap()

    /**
     * Also forgets who the head unit said it was (KnownHeadUnits), and how to reach it without
     * Bluetooth (WppTcpConfigs, with its own certificate), when [peerKey] is its Bluetooth address.
     */
    fun forget(peerKey: String) {
        val others = UsbPeerKey.afterForgetting(all, peerKey)
        prefs.edit(commit = true) {
            remove(peerKey); remove(WirelessConnector.WPP_PIN_PREFIX + peerKey.uppercase())
            for ((key, trusted) in others) if (trusted.isEmpty()) remove(key) else putStringSet(key, trusted)
        }
        knownHeadUnits.forget(peerKey)
        wppTcpConfigs.forget(peerKey)
    }

    /** Calls [onChange] whenever the trusted set changes; returns the unsubscribe call. */
    fun listen(onChange: () -> Unit): () -> Unit {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }
        prefs.registerOnSharedPreferenceChangeListener(l)
        return { prefs.unregisterOnSharedPreferenceChangeListener(l) }
    }
}
