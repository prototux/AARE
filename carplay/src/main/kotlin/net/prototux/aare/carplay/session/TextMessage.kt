package net.prototux.aare.carplay.session

import java.io.ByteArrayOutputStream
import java.io.IOException

/** A request or an answer on the control or event connection: a line, some headers and a body. */
internal class TextMessage(val line: String, private val headers: List<Pair<String, String>> = emptyList(), val body: ByteArray = ByteArray(0)) {
    /** Both sides ask on the same connection, so an answer must never be taken for a request. */
    val isAnswer: Boolean get() = line.startsWith("RTSP/") || line.startsWith("HTTP/")
    /** Of an answer, as 200. */
    val status: Int? get() = if (isAnswer) line.split(' ').getOrNull(1)?.toIntOrNull() else null
    val method: String get() = line.substringBefore(' ')
    /** What a request is for: "/info", without the address some put before it. */
    val path: String get() = line.split(' ').getOrElse(1) { "" }.let { t -> if ("://" in t) "/" + t.substringAfter("://").substringAfter('/', "") else t }.substringBefore('?')

    fun header(name: String): String? = headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second

    fun encode(): ByteArray {
        val text = buildString {
            append(line).append("\r\n")
            for ((name, value) in headers) append(name).append(": ").append(value).append("\r\n")
            append("Content-Length: ").append(body.size).append("\r\n\r\n")
        }
        return text.toByteArray() + body
    }

    /** The car's request answered, with [body] as a property list when there is something to say. */
    fun answer(body: Map<String, Any>? = null): TextMessage {
        val content = body?.let(PropertyList::encode) ?: ByteArray(0)
        return TextMessage("RTSP/1.0 200 OK", listOfNotNull(header("CSeq")?.let { "CSeq" to it }, if (content.isNotEmpty()) "Content-Type" to PLIST else null), content)
    }

    companion object { const val PLIST = "application/x-apple-binary-plist" }
}

/** Finds the messages in what arrives, however it is cut. */
internal class TextReader {
    private val waiting = ByteArrayOutputStream()

    /** Throws when it can't be told any more where a message ends. */
    fun read(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size): List<TextMessage> {
        waiting.write(bytes, offset, length)
        val b = waiting.toByteArray()
        val found = ArrayList<TextMessage>()
        var at = 0
        while (true) {
            // Empty lines between two messages are allowed.
            while (at < b.size && (b[at] == CR || b[at] == LF)) at++
            val end = (at..b.size - 4).firstOrNull { b[it] == CR && b[it + 1] == LF && b[it + 2] == CR && b[it + 3] == LF }
            if (end == null) { if (b.size - at > LONGEST_HEAD) throw IOException("the car sent no end of a message's head"); break }
            val lines = String(b, at, end - at, Charsets.UTF_8).split("\r\n")
            val headers = lines.drop(1).mapNotNull { l -> l.indexOf(':').takeIf { it > 0 }?.let { l.take(it).trim() to l.substring(it + 1).trim() } }
            val size = headers.firstOrNull { it.first.equals("Content-Length", ignoreCase = true) }?.let { it.second.toIntOrNull() ?: -1 } ?: 0
            if (size !in 0..LONGEST_BODY) throw IOException("the car announced a body of an impossible size")
            val body = end + 4
            if (b.size - body < size) break
            found += TextMessage(lines[0], headers, b.copyOfRange(body, body + size))
            at = body + size
        }
        waiting.reset()
        waiting.write(b, at, b.size - at)
        return found
    }

    private companion object {
        const val CR = '\r'.code.toByte()
        const val LF = '\n'.code.toByte()
        const val LONGEST_HEAD = 64 * 1024
        const val LONGEST_BODY = 8 * 1024 * 1024
    }
}
