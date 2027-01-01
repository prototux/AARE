package net.prototux.aare.carplay.meeting

import java.io.Closeable
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/** Announcements on the car's network: the phone's own, and the receivers'. */
interface ServiceRecords : Closeable {
    /** Announces the service [type] at [port] with [text], until [close]. */
    fun announce(type: String, port: Int, text: Map<String, String>)
    /** Reports every receiver of [type], and again when it changes, until [close]. Any thread. */
    fun find(type: String, onFound: (CarRecord) -> Unit)
}

/** Called on threads of the meeting's own, never with a lock of its own held. */
interface MeetingListener {
    /** Connect there; then call [CarMeeting.connected] when the session runs, or [CarMeeting.failed]. */
    fun onConnect(to: Receiver)
    /** The car wants a new session in place of the running one: end that, then [CarMeeting.failed] leads to the next. */
    fun onNewSession()
    fun onGaveUp(why: String)
    fun onNote(line: String)
}

/** Lets the car and the phone find each other on the car's network, for as long as the phone is on it. */
class CarMeeting(
    private val records: ServiceRecords,
    server: ServerSocket,
    /** The phone's real one, by which the car knows whom to invite. */
    private val bluetoothAddress: String,
    private val listener: MeetingListener,
) : Closeable {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var over = false
    /** What to tell the [listener], in order, once the lock is free. */
    private val news = ArrayDeque<MeetingListener.() -> Unit>()

    private val meeting = Meeting(object : Meeting.Listener {
        override fun onConnect(to: Receiver) { news += { onConnect(to) } }
        override fun onNewSession() { news += { onNewSession() } }
        override fun onGaveUp(why: String) { news += { onGaveUp(why) } }
        override fun onNote(line: String) { news += { onNote(line) } }
    })
    private val invitations = InvitationServer(server, onInvited = { id -> then { invited(id, now()) } }, onNote = { line -> then { news += { onNote(line) } } })

    /** The phone is on the car's network. */
    fun start() {
        then { begin(now()) }
        thread(name = "car-meeting", isDaemon = true) { run() }
        invitations.start()
        records.find(RECEIVERS) { record -> then { seen(record, now()) } }
        // Last: from here on the car may invite.
        records.announce(INVITATIONS, invitations.port, mapOf("id" to bluetoothAddress.uppercase(), "srcvers" to VERSION))
    }

    /** What the car said of itself over Bluetooth, before [start] or after. */
    fun told(where: Receiver?, deviceId: String?) = then { told(where, deviceId?.let(CarRecord::deviceNumber), now()) }

    fun connected() = then { connected() }
    fun failed() = then { failed(now()) }

    override fun close() {
        lock.withLock { over = true; news.clear(); meeting.close(); changed.signalAll() }
        records.close()
        invitations.close()
    }

    private fun then(what: Meeting.() -> Unit) = lock.withLock { if (!over) { meeting.what(); changed.signalAll() } }

    private fun run() {
        while (true) {
            val tell = lock.withLock {
                while (!over && news.isEmpty()) {
                    val wait = meeting.tick(now()) - now()
                    if (news.isEmpty() && wait > 0) changed.await(wait.coerceAtMost(LONGEST_WAIT_MS), TimeUnit.MILLISECONDS)
                }
                if (over) return
                news.removeFirst()
            }
            listener.tell()
        }
    }

    private fun now() = System.nanoTime() / 1_000_000

    private companion object {
        const val INVITATIONS = "_carplay-ctrl._tcp"
        const val RECEIVERS = "_airplay._tcp"
        /** One that the strictest car known takes. */
        const val VERSION = "950.7.1"
        const val LONGEST_WAIT_MS = 60_000L
    }
}
