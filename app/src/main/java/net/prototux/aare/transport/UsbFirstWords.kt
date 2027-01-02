package net.prototux.aare.transport

import java.io.FilterInputStream
import java.io.InputStream

/**
 * What comes from a USB head unit, with two lines for the connection log: when AARE began to listen, and when the head
 * unit said its first word, its version request. They tell a phone that was late from a head unit that stays silent.
 * The times count from when Android announced the head unit, [announcedAt] on the clock [now], or without that from here.
 */
internal class UsbFirstWords(
    input: InputStream,
    private val announcedAt: Long?,
    private val now: () -> Long,
    private val note: (String) -> Unit,
) : FilterInputStream(input) {
    private val since = announcedAt ?: now()
    private var listening = false
    private var heard = false

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (!listening) { listening = true; tell("AARE listens") }
        val n = super.read(b, off, len)
        if (!heard && n > 0) { heard = true; tell("the head unit's first word came") }
        return n
    }

    private fun tell(what: String) =
        note("USB: $what ${now() - since} ms after " + if (announcedAt != null) "Android announced the head unit" else "AARE opened the link")
}
