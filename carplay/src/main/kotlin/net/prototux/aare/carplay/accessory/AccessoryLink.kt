package net.prototux.aare.carplay.accessory

import kotlin.random.Random

/** Where an accessory link runs. */
internal enum class AccessoryPlace {
    /** Over Bluetooth, before the session: here both sides can begin. */
    BLUETOOTH,
    /** Inside the session: the phone only says that it's there, and the car begins. */
    SESSION,
    /** As [SESSION], with a car that takes nothing but answers. */
    SESSION_QUIET,
}

/**
 * The accessory link, which carries the [ControlMessage]s between phone and car over Bluetooth: who
 * starts, the terms, numbered packets, and sending again what wasn't confirmed.
 *
 * It has no thread and no clock of its own: [receive] and [tick] are told the time, in ms, and what
 * is to be written goes to [write] before they return. One thread at a time.
 */
internal class AccessoryLink(
    private val write: (ByteArray) -> Unit,
    private val listener: Listener,
    /** For first sequence numbers: some cars never answer one that is always the same. */
    private val random: Random = Random.Default,
    private val place: AccessoryPlace = AccessoryPlace.BLUETOOTH,
) {
    interface Listener {
        /** The link works: for the first time, or again after the car asked to start over, when everything has to be said again. */
        fun onUp()
        fun onMessage(message: ControlMessage)
        /** It's over: the car reset it or stopped confirming. */
        fun onDown(why: String)
    }

    private enum class State { CLOSED, LISTENING, CALLING, ANSWERED, UP }

    /** A packet the car hasn't confirmed. */
    private class Sent(val seq: Int, val bytes: ByteArray, var at: Long, val mayStayUnconfirmed: Boolean) { var resends = 0 }

    private var state = State.CLOSED
    private val reader = LinkReader()
    private val messages = MessageReader()
    /** What the car asked for; ours until it has. */
    private var terms = LinkTerms()

    /** The last number used on this side, and the last one taken in order from the car. */
    private var seq = 0
    private var taken = 0
    private val sent = ArrayDeque<Sent>()

    /** When to speak first, if the car hasn't by then. */
    private var speakAt = NEVER
    private var synAgainAt = NEVER
    private var markerAgainAt = NEVER
    private var ourSyn: ByteArray? = null
    /** The car's last SYN and what we answered: the same one again gets the same answer. */
    private var carSyn: ByteArray? = null
    private var ourAnswer: ByteArray? = null
    private var answerSeq = 0
    private var firstMarkerAt = NEVER
    private var lastMarkerAt = NEVER
    private var marked = false

    val isUp get() = state == State.UP

    /** The connection is there. The car gets [patienceMs] to speak first, null for ever: cars that want to don't take it well when the phone does. */
    fun open(now: Long, patienceMs: Long?) {
        check(state == State.CLOSED) { "already open" }
        state = State.LISTENING
        seq = random.nextInt(256)
        speakAt = patienceMs?.let { now + it } ?: NEVER
        tick(now)
    }

    /** Says once that the phone is there, unless the car already spoke. Its SYN is the answer. */
    fun mark(now: Long) {
        if (state != State.LISTENING || firstMarkerAt != NEVER) return
        firstMarkerAt = now; marked = true
        write(Marker.BYTES)
    }

    /** [mayStayUnconfirmed]: some cars never confirm certain messages, and mean nothing by it. */
    fun send(message: ControlMessage, now: Long, mayStayUnconfirmed: Boolean = false) {
        if (state != State.UP) return
        // The car's own number for it: packets with another one are confirmed and then ignored.
        val session = terms.session(LinkTerms.CONTROL) ?: return
        val bytes = message.encode()
        val piece = (terms.maxPacket - LinkPacket.OVERHEAD).coerceAtLeast(1)
        for (from in bytes.indices step piece) {
            seq = next(seq)
            val packet = LinkPacket(LinkPacket.ACK, seq, taken, session, bytes.copyOfRange(from, minOf(from + piece, bytes.size))).encode()
            // Not held back when many are on the way: the cars that allow one or two of them also leave some unconfirmed.
            if (!terms.confirmsNothing) sent += Sent(seq, packet, now, mayStayUnconfirmed)
            write(packet)
        }
    }

    fun receive(bytes: ByteArray, offset: Int, length: Int, now: Long) {
        for (input in reader.read(bytes, offset, length)) {
            if (state == State.CLOSED) return
            when (input) {
                is Marker -> onMarker(now)
                is LinkPacket -> onPacket(input, now)
            }
        }
    }

    /** Does what is due at [now]; returns when to come back, at the latest. */
    fun tick(now: Long): Long {
        when (state) {
            State.LISTENING -> if (now >= speakAt) call(now)
            State.CALLING -> {
                if (now >= markerAgainAt) { write(Marker.BYTES); markerAgainAt = now + MARKER_EVERY_MS }
                if (now >= synAgainAt) { ourSyn?.let(write); synAgainAt = now + SYN_EVERY_MS }
            }
            State.UP -> resend(now)
            State.ANSWERED, State.CLOSED -> Unit
        }
        return when (state) {
            State.LISTENING -> speakAt
            State.CALLING -> minOf(markerAgainAt, synAgainAt)
            State.UP -> sent.minOfOrNull { it.at + terms.resendAfterMs } ?: NEVER
            State.ANSWERED, State.CLOSED -> NEVER
        }
    }

    fun close() { state = State.CLOSED; sent.clear() }

    private fun down(why: String) {
        close()
        listener.onDown(why)
    }

    /** Speaks first, or starts over. */
    private fun call(now: Long) {
        state = State.CALLING
        sent.clear(); messages.clear()
        carSyn = null
        seq = next(seq)
        val syn = LinkPacket(LinkPacket.SYN, seq, 0, 0, LinkTerms().encode()).encode()
        ourSyn = syn
        write(Marker.BYTES); write(syn)
        markerAgainAt = now + MARKER_EVERY_MS; synAgainAt = now + SYN_EVERY_MS
    }

    private fun onMarker(now: Long) {
        val sinceLast = if (lastMarkerAt == NEVER) NEVER else now - lastMarkerAt
        lastMarkerAt = now
        when (state) {
            State.LISTENING -> {
                if (firstMarkerAt == NEVER) firstMarkerAt = now
                // It speaks first after all: wait for its SYN, but not for ever. Some send markers until they get one.
                if (place != AccessoryPlace.SESSION_QUIET) speakAt = firstMarkerAt + SYN_WAIT_MS
                // To one that is itself an answer there's nothing to say.
                if (now >= speakAt) call(now) else if (!marked) write(Marker.BYTES)
            }
            // One is only a question; two are a wish to start over, identification and all.
            State.UP -> if (sinceLast <= START_OVER_MS) {
                lastMarkerAt = NEVER
                if (place == AccessoryPlace.SESSION_QUIET) { state = State.LISTENING; sent.clear(); messages.clear(); carSyn = null; write(Marker.BYTES) } else call(now)
            }
            State.CALLING, State.ANSWERED, State.CLOSED -> Unit
        }
    }

    private fun onPacket(p: LinkPacket, now: Long) {
        when {
            p.isReset -> down("the car reset the link")
            p.isSyn && !p.isAck -> onSyn(p, now)
            p.isSyn -> onSynAnswered(p)
            else -> onData(p, now)
        }
    }

    /** The car starts: it gets its own terms back. */
    private fun onSyn(p: LinkPacket, now: Long) {
        val bytes = p.encode()
        if (carSyn?.contentEquals(bytes) == true) {
            ourAnswer?.takeIf { state == State.ANSWERED || state == State.UP && sent.isEmpty() }?.let(write)
            return
        }
        val theirs = LinkTerms.decode(p.payload) ?: return
        // The window only grows for a car that answers our call, and inside a session; over Bluetooth one that called keeps its own.
        val answer = if (state == State.CALLING || place != AccessoryPlace.BLUETOOTH) theirs.copy(window = LinkTerms().window) else theirs
        terms = theirs
        sent.clear(); messages.clear()
        taken = p.seq
        seq = next(seq)
        answerSeq = seq
        carSyn = bytes
        ourAnswer = LinkPacket(LinkPacket.SYN or LinkPacket.ACK, seq, taken, 0, answer.encode()).encode().also(write)
        state = State.ANSWERED
    }

    /** The car answers our SYN. It gets a plain confirmation: answering this one with another SYN never ends. */
    private fun onSynAnswered(p: LinkPacket) {
        if (state != State.CALLING) {
            // Ours got lost, or it repeats itself.
            if (state == State.UP && p.seq == taken) confirm()
            return
        }
        terms = LinkTerms.decode(p.payload) ?: return
        taken = p.seq
        confirm()
        up()
    }

    private fun onData(p: LinkPacket, now: Long) {
        if (state == State.ANSWERED && p.isAck && p.ack == answerSeq) up()
        if (state != State.UP) return
        if (p.isAck) while (sent.isNotEmpty() && isUpTo(sent.first().seq, p.ack)) sent.removeFirst()
        if (p.payload.isEmpty()) return
        val isNext = p.seq == next(taken)
        if (isNext) taken = p.seq
        // At once, whatever delay the car allows. A packet that came before is confirmed again, and not read twice.
        if (!terms.confirmsNothing) confirm()
        if (isNext && p.session == terms.session(LinkTerms.CONTROL)) for (m in messages.read(p.payload)) if (state == State.UP) listener.onMessage(m)
    }

    private fun up() {
        state = State.UP
        firstMarkerAt = NEVER; lastMarkerAt = NEVER
        listener.onUp()
    }

    private fun confirm() = write(LinkPacket(LinkPacket.ACK, seq, taken).encode())

    private fun resend(now: Long) {
        val late = sent.filter { now >= it.at + terms.resendAfterMs }
        for (s in late) {
            if (s.resends >= terms.maxResends) {
                if (!s.mayStayUnconfirmed) return down("the car stopped confirming")
                sent.remove(s)
                continue
            }
            s.resends++
            s.at = now
            write(s.bytes)
        }
    }

    private companion object {
        const val NEVER = Long.MAX_VALUE
        const val MARKER_EVERY_MS = 1000L
        const val SYN_EVERY_MS = 500L
        const val SYN_WAIT_MS = 3000L
        const val START_OVER_MS = 3000L

        fun next(seq: Int) = (seq + 1) and 0xFF
        /** Whether [seq] was sent before or as [ack], on a counter that starts again after 255. */
        fun isUpTo(seq: Int, ack: Int) = ((ack - seq) and 0xFF) < 128
    }
}
