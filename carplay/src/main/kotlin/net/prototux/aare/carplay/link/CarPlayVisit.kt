package net.prototux.aare.carplay.link

import java.io.Closeable
import java.io.IOException
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import net.prototux.aare.carplay.meeting.CarMeeting
import net.prototux.aare.carplay.meeting.MeetingListener
import net.prototux.aare.carplay.meeting.Receiver
import net.prototux.aare.carplay.meeting.ServiceRecords
import net.prototux.aare.link.CarFocus
import net.prototux.aare.link.CarIntroduction
import net.prototux.aare.link.CarLink
import net.prototux.aare.link.CarLinkListener
import net.prototux.aare.link.CarNotices
import net.prototux.aare.link.CarSoundFocus
import net.prototux.aare.link.LinkEnd
import net.prototux.aare.link.LinkStage

/**
 * The phone on a car's network, until it leaves. First [arrive], then the one [link] of the visit.
 * Some cars refuse the first connection on purpose and invite the phone again, so behind that link
 * there can be several connections, one after the other, until a car has said who it is.
 */
class CarPlayVisit(
    records: ServiceRecords,
    server: ServerSocket,
    bluetoothAddress: String,
    /** Makes a connection, without starting it. */
    private val connect: (Receiver, CarLinkListener) -> CarLink,
    private val onNote: (String) -> Unit,
    /** The phone can leave the network. Once. */
    private val onOver: () -> Unit,
) : Closeable {
    private val meeting = CarMeeting(records, server, bluetoothAddress, object : MeetingListener {
        override fun onConnect(to: Receiver) = link?.begin(to) ?: first.put(Result.success(to))
        override fun onNewSession() { link?.startOver() }
        override fun onGaveUp(why: String) = link?.giveUp(why) ?: first.put(Result.failure(IOException(why)))
        override fun onNote(line: String) = this@CarPlayVisit.onNote(line)
    })
    /** Where to connect first, or why not. */
    private val first = LinkedBlockingQueue<Result<Receiver>>()
    @Volatile private var link: Visit? = null
    private var over = false

    /** What the car said of itself over Bluetooth, at any time. */
    fun told(where: Receiver?, deviceId: String?) = meeting.told(where, deviceId)

    /** The phone is on the car's network: waits for its invitation, or the moment to go without. */
    @Throws(IOException::class)
    fun arrive(): Receiver {
        meeting.start()
        return first.take().getOrThrow()
    }

    /** The visit's connection, which begins with [to]. */
    fun link(to: Receiver, listener: CarLinkListener): CarLink = Visit(to, listener).also { link = it }

    /** Leaves. A link that runs should be stopped instead, which leads here. */
    override fun close() {
        synchronized(this) { if (over) return; over = true }
        meeting.close()
        first.offer(Result.failure(IOException("cancelled")))
        onOver()
    }

    private inner class Visit(private val to: Receiver, private val listener: CarLinkListener) : CarLink {
        /** Guards what follows; never held while calling anyone. */
        private val lock = Any()
        private var current: CarLink? = null
        private var stopped = false
        private var ended = false
        private var startsOver = false
        /** How the last connection failed, which says more than that no other followed. */
        private var failure: LinkEnd? = null

        override val stage get() = synchronized(lock) { if (ended) LinkStage.ENDED else current?.stage?.takeIf { it != LinkStage.ENDED } ?: LinkStage.ANSWERING }
        @Volatile override var answered = false
            private set
        override val introduced get() = now?.introduced == true
        override val roundTripMs get() = now?.roundTripMs ?: -1
        private val now get() = synchronized(lock) { current }

        override val soundFocus = CarSoundFocus { request, afterSound -> now?.soundFocus?.request(request, afterSound) }
        override val notices = object : CarNotices {
            override fun guiding(byPhone: Boolean) { now?.notices?.guiding(byPhone) }
            override fun battery(percent: Int, critical: Boolean, secondsLeft: Int?) { now?.notices?.battery(percent, critical, secondsLeft) }
            override fun listening(on: Boolean) { now?.notices?.listening(on) }
        }

        override fun start() = begin(to)

        fun begin(to: Receiver) {
            val next = connect(to, Through())
            synchronized(lock) { if (stopped || ended) return; current = next }
            next.start()
        }

        override fun stop() = end { it.stop() }
        override fun stopForWirelessOff() = end { it.stopForWirelessOff() }

        private fun end(how: (CarLink) -> Unit) {
            val its = synchronized(lock) { stopped = true; current?.takeIf { it.stage != LinkStage.ENDED } }
            // Between two connections there's nothing to end but the wait.
            if (its != null) how(its) else deliver(LinkEnd("closed", error = null, during = LinkStage.ANSWERING))
        }

        /** The car wants another session: this one ends, and the app comes back for the next. */
        fun startOver() {
            val its = synchronized(lock) { startsOver = true; current } ?: return
            its.stop()
        }

        fun giveUp(why: String) = deliver(synchronized(lock) { failure } ?: LinkEnd(why, IOException(why), during = LinkStage.ANSWERING))

        private fun deliver(end: LinkEnd) {
            synchronized(lock) { if (ended) return; ended = true }
            listener.onEnded(end)
            close()
        }

        private inner class Through : CarLinkListener {
            override fun onNote(line: String) = listener.onNote(line)
            override fun onCar(car: CarIntroduction) = listener.onCar(car)
            override fun onRunning() { meeting.connected(); listener.onRunning() }
            override fun onSoundFocus(focus: CarFocus) = listener.onSoundFocus(focus)

            override fun onEnded(end: LinkEnd) {
                val again = synchronized(lock) {
                    if (end.during > LinkStage.ANSWERING) answered = true
                    failure = end
                    // Once it has said who it is the app has built on it, and comes back by itself.
                    !stopped && !startsOver && end.error != null && current?.introduced != true
                }
                if (again) {
                    listener.onNote("the car didn't keep the connection (${end.reason}): waiting for it to invite the phone again")
                    return meeting.failed()
                }
                val why = "the car asked for a new session"
                deliver(if (synchronized(lock) { startsOver && !stopped }) LinkEnd(why, IOException(why), during = end.during) else end)
            }
        }
    }
}
