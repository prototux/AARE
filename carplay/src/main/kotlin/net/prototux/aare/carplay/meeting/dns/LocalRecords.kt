package net.prototux.aare.carplay.meeting.dns

import java.io.IOException
import java.net.DatagramPacket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import net.prototux.aare.carplay.meeting.CarRecord
import net.prototux.aare.carplay.meeting.ServiceRecords

/**
 * Announces and finds services on one network only, the car's. Android's own way to do it follows
 * the whole app's network, and moving that to the car's would cut everything else off the internet.
 *
 * [socket] is bound to [port], and to the car's network; [on] is that network here.
 */
class LocalRecords(
    private val socket: MulticastSocket,
    private val on: NetworkInterface,
    /** What the phone's service is called; anything will do. */
    private val instance: String,
    private val host: String,
    private val onNote: (String) -> Unit,
    private val port: Int = PORT,
) : ServiceRecords {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var closed = false
    private var announcement: Announcement? = null
    private var search: ServiceSearch? = null
    private val groups = GROUPS.map { InetSocketAddress(InetAddress.getByName(it), port) }.filter { group ->
        // A network has either or both kinds of address.
        try { socket.joinGroup(group, on); true } catch (e: IOException) { onNote("no announcements over ${group.address.hostAddress}: ${e.message}"); false }
    }

    init {
        socket.networkInterface = on
        // The rule for these messages: they can't have come through a router.
        socket.timeToLive = 255
        thread(name = "car-records", isDaemon = true) { listen() }
        thread(name = "car-records-timer", isDaemon = true) { repeatAll() }
    }

    override fun announce(type: String, port: Int, text: Map<String, String>) = lock.withLock {
        val own = on.inetAddresses.toList().sortedBy { it.address.size }
        announcement = Announcement(DnsName.of("$type.local"), instance, host, port, text, own)
        changed.signalAll()
    }

    override fun find(type: String, onFound: (CarRecord) -> Unit) = lock.withLock {
        search = ServiceSearch(DnsName.of("$type.local"), on.index, onFound)
        changed.signalAll()
    }

    override fun close() {
        val goodbye = lock.withLock { if (closed) return; closed = true; changed.signalAll(); announcement?.goodbye() }
        // Not on the caller's thread, which may be the app's main one.
        thread(name = "car-records-end", isDaemon = true) { goodbye?.let(::send); socket.close() }
    }

    /** Sends what there is at once after a change, a second later, and less and less often. */
    private fun repeatAll() {
        var wait = FIRST_MS
        var last: Any? = null
        while (true) {
            val (say, ask) = lock.withLock {
                if (closed) return
                val now = listOf(announcement, search)
                if (now != last) { last = now; wait = FIRST_MS }
                announcement?.message() to search?.let { DnsMessage(answer = false, questions = it.questions()) }
            }
            say?.let(::send); ask?.let(::send)
            lock.withLock { if (!closed && last == listOf(announcement, search)) changed.await(wait, TimeUnit.MILLISECONDS) }
            wait = (wait * 2).coerceAtMost(LONGEST_MS)
        }
    }

    private fun listen() {
        val buffer = ByteArray(9000)
        while (true) {
            val packet = DatagramPacket(buffer, buffer.size)
            try { socket.receive(packet) } catch (e: IOException) {
                if (lock.withLock { !closed }) onNote("no more announcements: ${e.message}")
                return
            }
            val message = DnsMessage.decode(buffer, packet.length) ?: continue
            if (message.answer) lock.withLock { if (!closed) search?.take(message) } else answer(message, packet)
        }
    }

    private fun answer(asked: DnsMessage, by: DatagramPacket) {
        val its = lock.withLock { announcement.takeIf { !closed } } ?: return
        if (asked.questions.none(its::answers)) return
        // One that asks from another port doesn't listen with the others: it wants an answer of its own.
        if (by.port == port) send(its.message()) else send(its.message(asked.id, asked.questions), InetSocketAddress(by.address, by.port))
    }

    private fun send(message: DnsMessage) = groups.forEach { send(message, it) }

    private fun send(message: DnsMessage, to: InetSocketAddress) {
        val bytes = message.encode()
        try { socket.send(DatagramPacket(bytes, bytes.size, to)) } catch (_: IOException) { /* repeated anyway */ }
    }

    companion object {
        const val PORT = 5353
        private val GROUPS = listOf("224.0.0.251", "ff02::fb")
        private const val FIRST_MS = 1000L
        private const val LONGEST_MS = 20_000L
    }
}
