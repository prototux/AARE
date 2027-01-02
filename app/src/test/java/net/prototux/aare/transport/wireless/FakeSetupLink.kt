package net.prototux.aare.transport.wireless

import java.io.ByteArrayOutputStream
import java.io.PipedInputStream
import net.prototux.aare.aap.AapLog
import net.prototux.aare.aap.wireless.JoinResult
import net.prototux.aare.aap.wireless.WifiCredentials
import net.prototux.aare.aap.wireless.WirelessBootstrap

/** A [SetupLink] to no car: a test says what happens on it. */
internal class FakeSetupLink(overBluetooth: Boolean = true) {
    var closed = 0
        private set

    val link = SetupLink(WirelessBootstrap(PipedInputStream(), ByteArrayOutputStream(), Nobody, Quiet), overBluetooth) { closed++ }

    private object Nobody : WirelessBootstrap.Listener {
        override fun connectWifi(credentials: WifiCredentials): JoinResult = error("no car here")
        override fun onReady(ip: String, port: Int) = Unit
    }

    private object Quiet : AapLog {
        override fun i(msg: String) = Unit
        override fun w(msg: String, t: Throwable?) = Unit
        override fun e(msg: String, t: Throwable?) = Unit
    }
}
