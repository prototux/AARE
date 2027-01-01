package net.prototux.aare.carplay.net

import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket

/** Opens connections on the car's own network, which isn't the phone's usual one: anything else would go out to the internet. */
interface CarNetwork {
    /** Within [timeoutMs]. */
    @Throws(IOException::class)
    fun connect(address: InetAddress, port: Int, timeoutMs: Int): Socket

    @Throws(IOException::class)
    fun datagrams(): DatagramSocket
}
