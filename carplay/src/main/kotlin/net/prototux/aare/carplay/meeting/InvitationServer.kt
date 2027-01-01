package net.prototux.aare.carplay.meeting

import java.io.Closeable
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

/**
 * Takes the car's invitations: one small HTTP request each. [server] stays open, at the same port,
 * for as long as the phone announces it. [onInvited] gets the car's number for itself, if it gave one.
 */
internal class InvitationServer(private val server: ServerSocket, private val onInvited: (Long?) -> Unit, private val onNote: (String) -> Unit) : Closeable {
    val port get() = server.localPort

    fun start() = thread(name = "car-invitations", isDaemon = true) {
        while (true) {
            val socket = try { server.accept() } catch (_: IOException) { return@thread }
            // One at a time: the car asks rarely, and anything else gets little of the phone.
            try { socket.use(::answer) } catch (e: IOException) { onNote("a broken invitation: ${e.message}") }
        }
    }.let {}

    private fun answer(socket: Socket) {
        socket.soTimeout = TIMEOUT_MS
        val lines = read(socket) ?: return
        val asked = lines.first().split(' ')
        val invited = asked.size >= 2 && asked[0] == "GET" && asked[1].substringBefore('?') == PATH
        socket.getOutputStream().run {
            write("HTTP/1.1 ${if (invited) "200 OK" else "404 Not Found"}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
            flush()
        }
        if (!invited) return onNote("asked for something else than a connection")
        onInvited(lines.drop(1).firstOrNull { it.substringBefore(':').trim().equals(WHO, ignoreCase = true) }?.substringAfter(':')?.trim()?.toLongOrNull())
    }

    /** The request's lines, or null when it's no request. */
    private fun read(socket: Socket): List<String>? {
        val input = socket.getInputStream()
        val until = System.nanoTime() + TIMEOUT_MS * 1_000_000L
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            // Also against one that sends a byte now and then, which would keep the car out.
            if (head.length >= LONGEST || System.nanoTime() > until) throw IOException("too long")
            val b = input.read()
            if (b < 0) return null
            head.append(b.toChar())
        }
        return head.trimEnd().lines()
    }

    override fun close() = server.close()

    private companion object {
        const val PATH = "/ctrl-int/1/connect"
        const val WHO = "AirPlay-Receiver-Device-ID"
        const val TIMEOUT_MS = 3000
        const val LONGEST = 4096
    }
}
