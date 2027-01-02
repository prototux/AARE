package net.prototux.aare.carplay.net

import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import net.prototux.aare.carplay.session.SessionCar

/** The made-up car on real connections, on this computer only. */
internal class CarServer(val car: SessionCar = SessionCar(), port: Int = 0,
    /** Each message of the cluster's screen, and of the main one: its head and the rest. */
    private val onCluster: (ByteArray, ByteArray) -> Unit = { _, _ -> }, private val onScreen: (ByteArray, ByteArray) -> Unit = { _, _ -> }) : Closeable {
    val address: InetAddress = InetAddress.getByName("127.0.0.1")
    private val controls = ServerSocket(port, 5, address)
    private val events = ServerSocket(0, 5, address)
    private val screens = ServerSocket(0, 5, address)
    val port get() = controls.localPort

    /** What arrived, with when (ns) and from which port. */
    class Arrived(val bytes: ByteArray, val at: Long, val from: Int)
    val sound = CopyOnWriteArrayList<Arrived>()
    val syncs = CopyOnWriteArrayList<Arrived>()
    val signs = CopyOnWriteArrayList<Arrived>()
    /** The kinds of messages on the screen's connection. */
    val screen = CopyOnWriteArrayList<Int>()
    val cluster = CopyOnWriteArrayList<Int>()
    private val pictures = CopyOnWriteArrayList<Socket>()

    private val open = CopyOnWriteArrayList<Closeable>()
    private var control: Socket? = null
    private var event: Socket? = null

    init {
        open += listOf(controls, events, screens)
        car.eventPort = events.localPort
        car.screenPort = screens.localPort
        car.soundPort = collect(sound)
        car.syncPort = collect(syncs)
        car.keepAlivePort = collect(signs)
        accept(controls) { s -> control = s; pump(s) { car.hearsControl(it) } }
        accept(events) { s -> event = s; pump(s) { car.hearsEvents(it) } }
        // The main screen's comes first.
        accept(screens) { s -> pictures += s; if (pictures.size == 1) watch(s, screen, onScreen) else watch(s, cluster, onCluster) }
    }

    private fun watch(from: Socket, into: MutableList<Int>, each: (ByteArray, ByteArray) -> Unit) = quietly {
        val input = DataInputStream(from.getInputStream())
        while (true) {
            val head = ByteArray(128).also(input::readFully)
            each(head, ByteArray(ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).getInt(0)).also(input::readFully))
            into += head[4].toInt()
        }
    }

    fun closeCluster() = pictures[1].close()

    /** Something the car does by itself, and what it has to say then. */
    fun act(what: SessionCar.() -> Unit) = synchronized(car) { car.what(); flush() }

    /** The driver speaks. */
    fun speak(pcm: ByteArray) = synchronized(car) {
        val packet = car.microphone(pcm)
        DatagramSocket().use { it.send(DatagramPacket(packet, packet.size, address, car.microphonePort!!)) }
    }

    fun hangUp() = control!!.close()

    /** Asks the phone what time it is, as the car does. */
    fun askTime(port: Int): ByteArray = DatagramSocket().use { s ->
        s.soTimeout = 2000
        val question = ByteArray(32).also { it[0] = 0x80.toByte(); it[1] = 0xD2.toByte(); it[3] = 7; it[31] = 42 }
        s.send(DatagramPacket(question, 32, address, port))
        DatagramPacket(ByteArray(64), 64).also(s::receive).let { it.data.copyOf(it.length) }
    }

    private fun flush() {
        control?.getOutputStream()?.let { out -> while (car.control.isNotEmpty()) out.write(car.control.removeFirst()) }
        event?.getOutputStream()?.let { out -> while (car.events.isNotEmpty()) out.write(car.events.removeFirst()) }
    }

    private fun pump(from: Socket, take: (ByteArray) -> Unit) {
        val buffer = ByteArray(4096)
        while (true) {
            val n = from.getInputStream().read(buffer)
            if (n < 0) return
            synchronized(car) { take(buffer.copyOf(n)); flush() }
        }
    }

    private fun accept(server: ServerSocket, serve: (Socket) -> Unit) = quietly { while (true) server.accept().let { open += it; serve(it) } }

    private fun collect(into: MutableList<Arrived>): Int = DatagramSocket(0, address).also { s ->
        open += s
        quietly { while (true) { val p = DatagramPacket(ByteArray(2048), 2048); s.receive(p); into += Arrived(p.data.copyOf(p.length), System.nanoTime(), p.port) } }
    }.localPort

    private fun quietly(run: () -> Unit) = thread(isDaemon = true) { try { run() } catch (_: IOException) {} }

    override fun close() = open.forEach { it.close() }
}
