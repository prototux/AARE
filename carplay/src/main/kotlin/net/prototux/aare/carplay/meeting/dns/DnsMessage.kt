package net.prototux.aare.carplay.meeting.dns

import java.io.ByteArrayOutputStream
import java.net.InetAddress

/** A name in its parts, which may hold dots themselves. Upper and lower case are the same. */
internal class DnsName(val parts: List<String>) {
    private val key = parts.map { it.lowercase() }
    override fun equals(other: Any?) = other is DnsName && other.key == key
    override fun hashCode() = key.hashCode()
    override fun toString() = parts.joinToString(".")

    fun child(part: String) = DnsName(listOf(part) + parts)

    companion object {
        /** For names without dots in their parts. */
        fun of(text: String) = DnsName(text.split('.'))
    }
}

internal class DnsQuestion(val name: DnsName, val type: Int)

/** What is known of [name], for [seconds]: 0 takes it back. */
internal sealed class DnsRecord(val name: DnsName, val seconds: Long) {
    class Pointer(name: DnsName, seconds: Long, val to: DnsName) : DnsRecord(name, seconds)
    class Service(name: DnsName, seconds: Long, val host: DnsName, val port: Int) : DnsRecord(name, seconds)
    class Text(name: DnsName, seconds: Long, val entries: Map<String, String>) : DnsRecord(name, seconds)
    class Address(name: DnsName, seconds: Long, val address: InetAddress) : DnsRecord(name, seconds)
}

/** As much of a DNS message as finding services on a local network takes. */
internal class DnsMessage(val answer: Boolean, val questions: List<DnsQuestion> = emptyList(), val records: List<DnsRecord> = emptyList(), val id: Int = 0) {
    fun encode(): ByteArray = Writer().apply {
        u16(id); u16(if (answer) ANSWER else 0)
        u16(questions.size); u16(records.size); u16(0); u16(0)
        for (q in questions) { name(q.name); u16(q.type); u16(INTERNET) }
        for (r in records) record(r)
    }.bytes()

    private class Writer {
        private val out = ByteArrayOutputStream()
        fun bytes(): ByteArray = out.toByteArray()
        fun u16(v: Int) { out.write(v shr 8); out.write(v) }

        fun name(n: DnsName) {
            for (part in n.parts) part.toByteArray().let { b -> require(b.size in 1..63) { "a name's part of ${b.size} bytes" }; out.write(b.size); out.write(b, 0, b.size) }
            out.write(0)
        }

        fun record(r: DnsRecord) {
            name(r.name)
            val body = Writer()
            val type = when (r) {
                is DnsRecord.Pointer -> { body.name(r.to); POINTER }
                is DnsRecord.Service -> { body.u16(0); body.u16(0); body.u16(r.port); body.name(r.host); SERVICE }
                is DnsRecord.Text -> { r.entries.forEach { (k, v) -> "$k=$v".toByteArray().let { b -> body.out.write(b.size); body.out.write(b, 0, b.size) } }; TEXT }
                is DnsRecord.Address -> { r.address.address.let { body.out.write(it, 0, it.size) }; if (r.address.address.size == 4) ADDRESS else ADDRESS6 }
            }
            u16(type)
            // A pointer is shared by all who offer the service; the rest is this phone's alone.
            u16(if (r is DnsRecord.Pointer) INTERNET else INTERNET or ONLY_MINE)
            u16((r.seconds shr 16).toInt()); u16(r.seconds.toInt())
            body.bytes().let { u16(it.size); out.write(it, 0, it.size) }
        }
    }

    companion object {
        const val ADDRESS = 1
        const val POINTER = 12
        const val TEXT = 16
        const val ADDRESS6 = 28
        const val SERVICE = 33
        const val ANYTHING = 255
        private const val INTERNET = 1
        private const val ONLY_MINE = 0x8000
        private const val ANSWER = 0x8400

        /** Null for what isn't one, or is cut off. Anyone on the network can send anything. */
        fun decode(bytes: ByteArray, length: Int = bytes.size): DnsMessage? = try { Reader(bytes, length).message() } catch (_: BadMessage) { null }

        private class BadMessage : Exception() { override fun fillInStackTrace() = this }

        private class Reader(private val b: ByteArray, private val end: Int) {
            private var at = 0
            private fun u8(): Int = if (at < end) b[at++].toInt() and 0xFF else throw BadMessage()
            private fun u16(): Int = (u8() shl 8) or u8()
            private fun u32(): Long = (u16().toLong() shl 16) or u16().toLong()

            fun message(): DnsMessage {
                val id = u16(); val flags = u16()
                val questions = u16(); val records = u16() + u16() + u16()
                return DnsMessage(
                    answer = flags and 0x8000 != 0,
                    // Most of a class is always "internet"; the top bit asks for an answer to the asker alone.
                    questions = (0 until questions).map { DnsQuestion(name(), u16()).also { u16() } },
                    records = (0 until records).mapNotNull { record() },
                    id = id,
                )
            }

            private fun record(): DnsRecord? {
                val name = name(); val type = u16(); u16()
                val seconds = u32(); val size = u16()
                val next = at + size
                if (next > end) throw BadMessage()
                val record = when (type) {
                    POINTER -> DnsRecord.Pointer(name, seconds, name())
                    SERVICE -> { u32(); val port = u16(); DnsRecord.Service(name, seconds, name(), port) }
                    TEXT -> DnsRecord.Text(name, seconds, text(next))
                    ADDRESS, ADDRESS6 -> if (size == (if (type == ADDRESS) 4 else 16)) DnsRecord.Address(name, seconds, InetAddress.getByAddress(b.copyOfRange(at, next))) else throw BadMessage()
                    else -> null
                }
                at = next
                return record
            }

            private fun text(next: Int): Map<String, String> {
                val entries = LinkedHashMap<String, String>()
                while (at < next) {
                    val size = u8()
                    if (at + size > next) throw BadMessage()
                    val entry = String(b, at, size, Charsets.UTF_8)
                    at += size
                    entry.substringBefore("=").lowercase().let { if ("=" in entry && it !in entries) entries[it] = entry.substringAfter("=") }
                }
                return entries
            }

            /** Names may go on somewhere earlier in the message, but only earlier: no going round. */
            private fun name(): DnsName {
                val parts = ArrayList<String>()
                var back: Int? = null
                var limit = at
                while (true) {
                    val size = u8()
                    when {
                        size == 0 -> break
                        size and 0xC0 == 0xC0 -> {
                            val to = ((size and 0x3F) shl 8) or u8()
                            if (to >= limit) throw BadMessage()
                            if (back == null) back = at
                            limit = to; at = to
                        }
                        size > 63 || at + size > end || parts.size >= MOST_PARTS -> throw BadMessage()
                        else -> { parts += String(b, at, size, Charsets.UTF_8); at += size }
                    }
                }
                back?.let { at = it }
                return DnsName(parts)
            }
        }

        private const val MOST_PARTS = 32
    }
}
