package net.prototux.aare.transport.carplay

import android.net.Network
import java.io.Closeable
import java.io.IOException
import java.net.DatagramSocket
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.Socket
import net.prototux.aare.carplay.net.CarNetwork
import net.prototux.aare.transport.wireless.WirelessConnector
import net.prototux.aare.transport.wireless.WirelessVpnBlockedException

/** Opens everything on the car's [network]. Closing it, also when that network is lost, closes them all. */
internal class CarWifiNetwork(private val network: Network) : CarNetwork, Closeable {
    private val open = ArrayList<Closeable>()
    private var closed = false

    override fun connect(address: InetAddress, port: Int, timeoutMs: Int): Socket {
        val socket = bound { network.socketFactory.createSocket() }
        try { socket.connect(InetSocketAddress(address, port), timeoutMs) } catch (e: IOException) { socket.close(); throw e }
        return socket
    }

    override fun datagrams(): DatagramSocket = DatagramSocket().also { s -> bound { network.bindSocket(s); s } }

    /** For messages to everyone on the network, at [port], which others on this phone may be listening to as well. */
    fun toEveryone(port: Int): MulticastSocket = MulticastSocket(port).also { s -> bound { network.bindSocket(s); s } }

    private fun <T : Closeable> bound(make: () -> T): T {
        val made = try { make() } catch (e: IOException) { throw if (WirelessConnector.isNetworkBindRefused(e)) WirelessVpnBlockedException(e) else e }
        synchronized(open) { if (!closed) { open += made; return made } }
        made.close()
        throw IOException("the car's Wi-Fi is gone")
    }

    override fun close() {
        val all = synchronized(open) { closed = true; open.toList().also { open.clear() } }
        all.forEach { try { it.close() } catch (_: IOException) {} }
    }
}

/**
 * The phone's Wi-Fi address on this network, which Android keeps from apps: the address a phone gives
 * itself there is often made from it. Null when it isn't.
 */
internal fun wifiAddressFrom(addresses: List<InetAddress>): String? = addresses.filterIsInstance<Inet6Address>().firstNotNullOfOrNull { a ->
    val b = a.address
    if (b[11] != 0xFF.toByte() || b[12] != 0xFE.toByte()) return@firstNotNullOfOrNull null
    listOf(b[8].toInt() xor 2, b[9].toInt(), b[10].toInt(), b[13].toInt(), b[14].toInt(), b[15].toInt()).joinToString(":") { "%02X".format(it and 0xFF) }
}
