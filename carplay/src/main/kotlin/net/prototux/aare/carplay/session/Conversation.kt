package net.prototux.aare.carplay.session

/**
 * Questions and answers on one connection, where both sides may ask. An answer is matched by its
 * number, as cars take seconds for some questions and answer others meanwhile. It has no thread or
 * clock: whoever uses it says what time it is, in ms.
 */
internal class Conversation(private val agent: String, private val write: (ByteArray) -> Unit) {
    private class Question(val what: String, val until: Long, val then: (TextMessage) -> Unit)

    private val reader = TextReader()
    private val open = LinkedHashMap<String, Question>()
    private var asked = 0
    private var frames: SecureFrames? = null

    /** From here on both sides encrypt. */
    fun encrypt(frames: SecureFrames) { this.frames = frames }

    /** Asks [what], as "GET /info". [then] gets the answer, whatever its status. */
    fun ask(what: String, now: Long, body: ByteArray = NOTHING, type: String = TextMessage.PLIST, headers: List<Pair<String, String>> = emptyList(), timeoutMs: Long = TIMEOUT_MS, then: (TextMessage) -> Unit = {}) {
        val number = (++asked).toString()
        open[number] = Question(what, now + timeoutMs, then)
        val about = if (body.isEmpty()) emptyList() else listOf("Content-Type" to type)
        send(TextMessage("$what RTSP/1.0", listOf("CSeq" to number, "User-Agent" to "AirPlay/$agent") + headers + about, body))
    }

    fun ask(what: String, now: Long, body: Map<String, Any>, timeoutMs: Long = TIMEOUT_MS, then: (TextMessage) -> Unit = {}) =
        ask(what, now, PropertyList.encode(body), timeoutMs = timeoutMs, then = then)

    fun send(message: TextMessage) = message.encode().let { write(frames?.encrypt(it) ?: it) }

    /** Takes what arrived; [onRequest] gets what the car asks. Throws when the rest can't be read any more. */
    fun receive(bytes: ByteArray, offset: Int, length: Int, onRequest: (TextMessage) -> Unit) {
        val plain = frames?.decrypt(bytes, offset, length) ?: bytes.copyOfRange(offset, offset + length)
        for (message in reader.read(plain)) {
            if (!message.isAnswer) { onRequest(message); continue }
            // Without a number it can only be for the oldest. One nobody waits for is late.
            val number = message.header("CSeq") ?: open.keys.firstOrNull() ?: continue
            open.remove(number)?.then?.invoke(message)
        }
    }

    /** The question the car left unanswered for too long, if there is one. It isn't waited for any longer. */
    fun overdue(now: Long): String? = open.entries.firstOrNull { now >= it.value.until }?.let { open.remove(it.key); it.value.what }

    /** When to look for [overdue] again. */
    val nextDue: Long get() = open.values.minOfOrNull { it.until } ?: Long.MAX_VALUE

    private companion object {
        /** A car took nearly 3 s to set up sound. */
        const val TIMEOUT_MS = 11_000L
        val NOTHING = ByteArray(0)
    }
}
