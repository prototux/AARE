package net.prototux.aare.service

import android.os.Build
import java.io.IOException
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.aap.wireless.WifiSecurity
import net.prototux.aare.aap.wireless.WirelessBootstrapException
import net.prototux.aare.aap.wireless.WppSecurityMode
import net.prototux.aare.aap.wireless.WppStatus
import net.prototux.aare.transport.wireless.WirelessException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** When the car's Wi-Fi is offered to join by hand: only where Android 10 was asked to join it and didn't. */
class JoinByHandTest {
    private val notJoined = WirelessException("bootstrap failed", WirelessBootstrapException("could not join", joinFailed = true))
    private val asked = credentials("secret-passphrase")

    private fun credentials(password: String) =
        WifiCredentials("CarWifi", password, null, WifiSecurity.WPA2_PERSONAL, WppSecurityMode.WPA2_PERSONAL, null)

    private fun offer(e: Throwable = notJoined, wifi: WifiCredentials? = asked, sdk: Int = Build.VERSION_CODES.Q) = wifiToJoinByHand(e, wifi, sdk)

    @Test fun aFailedJoinOnAndroid10IsOffered() {
        assertEquals("CarWifi", offer()?.ssid)
        assertEquals("secret-passphrase", offer()?.password)
    }

    @Test fun otherAndroidVersionsJoinByThemselves() {
        for (sdk in listOf(Build.VERSION_CODES.M, Build.VERSION_CODES.P, Build.VERSION_CODES.R, 36)) assertNull("$sdk", offer(sdk = sdk))
    }

    @Test fun otherFailuresAreNotAboutTheWifi() {
        assertNull(offer(e = WirelessException("no server", IOException("timed out"), serverUnreachable = true)))
        assertNull("the phone's Wi-Fi is off", offer(e = WirelessBootstrapException("Wi-Fi is off", WppStatus.PHONE_WIFI_DISABLED)))
    }

    @Test fun withoutAPasswordThereIsNothingToOffer() {
        assertNull("Android wasn't asked", offer(wifi = null))
        assertNull(offer(wifi = credentials("")))
    }

    @Test fun neitherNameNorPasswordGetsIntoALog() {
        val said = "${offer()} ${ProjectionService.State(joinByHand = offer())}"
        assertFalse("CarWifi" in said)
        assertFalse("secret" in said)
    }
}
