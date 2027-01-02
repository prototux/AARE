package net.prototux.aare.service

import net.prototux.aare.DiagAapLog
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.transport.wireless.CarCompanion
import net.prototux.aare.transport.wireless.ShellWifi
import net.prototux.aare.transport.wireless.WifiApproval

/** Android asks the driver before it joins a car's Wi-Fi, unless it can be approved for them. */
internal class CarWifiApproval(shared: ServiceShared) : ServicePart(shared) {
    /** Android may have shown its "connect to device" dialog in the current wireless attempt (set on the connect thread). */
    @Volatile var mayHaveAsked = false
        private set

    /** The Wi-Fi Android was last asked to join in the current attempt (set on the connect thread). */
    @Volatile var asked: WifiCredentials? = null
        private set

    fun newAttempt() {
        mayHaveAsked = false
        asked = null
    }

    /**
     * Before the car's Wi-Fi request (on the connect thread): for a car associated as a companion
     * device, have the request approved without Android's dialog where that's possible. Null: Android
     * decides as usual. Notes in [mayHaveAsked] whether Android may ask the driver.
     */
    fun approve(address: String, credentials: WifiCredentials): AutoCloseable? {
        mayHaveAsked = true
        asked = credentials
        val associated = CarCompanion.addresses(context)
        if (associated.isEmpty()) return null
        return when (WifiApproval.way(associated, address, credentials.bssid, settings.link.companionWifiShizuku, Privileged.now(context).wifiApproval)) {
            WifiApproval.Way.COMPANION -> { log("wireless: the car's access point is an associated device: Android approves it by itself"); mayHaveAsked = false; null }
            WifiApproval.Way.SHIZUKU -> ShellWifi.approve(context, DiagAapLog)?.also { mayHaveAsked = false }
            WifiApproval.Way.DIALOG -> null
        }
    }
}
