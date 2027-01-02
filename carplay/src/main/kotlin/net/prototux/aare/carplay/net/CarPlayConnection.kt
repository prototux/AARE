package net.prototux.aare.carplay.net

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import net.prototux.aare.carplay.input.InputDevice
import net.prototux.aare.carplay.meeting.Receiver
import net.prototux.aare.carplay.pairing.PairedCar
import net.prototux.aare.carplay.pairing.PhoneIdentity
import net.prototux.aare.carplay.session.AccessoryMemory
import net.prototux.aare.carplay.session.CarDisplay
import net.prototux.aare.carplay.session.CarInfo
import net.prototux.aare.carplay.session.CarPlaySession
import net.prototux.aare.carplay.session.PhoneClock
import net.prototux.aare.carplay.session.PhoneDescription
import net.prototux.aare.carplay.session.SessionEnd
import net.prototux.aare.carplay.session.SessionHabits
import net.prototux.aare.carplay.session.SessionListener
import net.prototux.aare.carplay.session.SessionOpener
import net.prototux.aare.carplay.session.SoundStream
import net.prototux.aare.carplay.session.featuresFor
import net.prototux.aare.carplay.sound.MicPackets
import net.prototux.aare.carplay.sound.SoundEncoder
import net.prototux.aare.carplay.sound.SoundUse
import net.prototux.aare.carplay.video.VideoMessages
import net.prototux.aare.link.SoundFormat

/** Who the phone is, and what it knows of the car it connects to. See [CarPlaySession]. */
class SessionSettings(
    val phone: PhoneDescription,
    val identity: PhoneIdentity,
    val known: PairedCar?,
    val expectedKey: ByteArray?,
    val habits: SessionHabits,
    /** Makes an encoder for cars that take compressed sound, or says why it can't with an [IOException]. */
    val encoder: (SoundFormat) -> SoundEncoder,
    /** For the accessory link inside the session. */
    val accessory: AccessoryMemory? = null,
)

/** A session's events, and what was opened for it. One at a time, and it mustn't be held up. */
internal interface ConnectionListener : SessionListener {
    /** The picture can be sent once the session runs. */
    fun onScreen(display: CarDisplay, screen: ScreenSender)
    fun onSound(sound: SoundSender)
    /** What the car's microphone hears, low byte first. On a thread of its own, next to everything else. */
    fun onMicrophone(pcm: ByteArray)
}

/** A [CarPlaySession] over real connections to the car at the first of the [receiver]'s addresses that answers, with the threads they need. */
internal class CarPlayConnection(
    private val network: CarNetwork,
    private val receiver: Receiver,
    private val settings: SessionSettings,
    private val listener: ConnectionListener,
) {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var ended = false
    /** All that is open, to be closed at the end. */
    private val open = ArrayList<Closeable>()
    private val sounds = HashMap<SoundUse, SoundSender>()
    private var car: CarInfo? = null
    /** The one that answered. */
    private lateinit var address: InetAddress
    private lateinit var session: CarPlaySession
    /** Wishes are carried out here, so that nobody who has one waits for the connection: the app's threads hold locks that its listener needs. */
    private val wishes = Executors.newSingleThreadExecutor { thread(start = false, name = "car-wishes", isDaemon = true) { it.run() } }

    /** Connects and begins, on a thread of its own. However it goes, [SessionListener.onEnded] comes once, at the end. */
    fun start() = thread(name = "car-control", isDaemon = true) {
        try {
            val clock = keep(network.datagrams())
            val control = keep(reach())
            thread(name = "car-clock", isDaemon = true) { answerClock(clock) }
            lock.withLock {
                if (ended) return@thread
                session = CarPlaySession(settings.phone, settings.identity, settings.known, settings.expectedKey, featuresFor(receiver.version), clock.localPort, settings.habits, settings.accessory,
                    Opener(), Listener(), writeControl = { write(control, it) }, writeEvents = { b -> events?.let { write(it, b) } }, isOld = receiver.isOld)
                session.open(now())
                settings.accessory?.news?.listen { tell { tellNews(it) } }?.let(open::add)
            }
            thread(name = "car-timer", isDaemon = true) { keepTime() }
            read(control, "the connection") { b, n -> session.control(b, 0, n, now()) }
        } catch (e: IOException) {
            finish(SessionEnd("no connection to the car: ${e.message}"))
        }
    }.let {}

    private fun reach(): Socket {
        var why: IOException? = null
        for (one in receiver.addresses) try { return network.connect(one, receiver.port, CONNECT_MS).also { address = one } } catch (e: IOException) { why = e }
        throw why ?: IOException("it gave no address")
    }

    /** Something the user or the phone wants of the running session, soon; nothing when there is none. Never waits. */
    fun tell(what: CarPlaySession.(now: Long) -> Unit) = wish { if (!ended && ::session.isInitialized) { session.what(now()); changed.signalAll() } }

    /** Ends it in order. Never waits. */
    fun close() = wish { if (::session.isInitialized) { session.close(now()); changed.signalAll() } else finish(SessionEnd("closed", wanted = true)) }

    private fun wish(what: () -> Unit) {
        try { wishes.execute { lock.withLock(what) } } catch (_: RejectedExecutionException) { /* it ended */ }
    }

    // ------------------------------------------------------------------ connections

    private var events: Socket? = null
    private var microphone: DatagramSocket? = null

    private inner class Opener : SessionOpener {
        override fun openEvents(eventPort: Int, keepAlivePort: Int?) = connect("for its own requests", eventPort) { socket ->
            lock.withLock { events = socket; session.eventsOpen(now()); changed.signalAll() }
            keepAlivePort?.let { p -> val out = keep(network.datagrams()); thread(name = "car-keep-alive", isDaemon = true) { signOfLife(out, p) } }
            read(socket, "the connection for the car's requests") { b, n -> session.events(b, 0, n, now()) }
        }

        override fun openScreen(display: CarDisplay, port: Int, messages: VideoMessages) = connect("for the picture", port, onLost(display)) { socket ->
            // What is on its way can't be dropped any more, so not much may be.
            socket.sendBufferSize = SCREEN_BUFFER
            lock.withLock {
                if (ended) return@withLock
                val screen = ScreenSender(socket, messages, display.width, display.height, car?.wantsVideoStats ?: false,
                    onKeyFrameNeeded = { wish { if (!ended) listener.onKeyFrameNeeded(cluster = display.cluster) } }, onLost = onLost(display), covered = display.covered)
                open += Closeable(screen::close)
                screen.start()
                listener.onScreen(display, screen)
                session.screenOpen(now())
                changed.signalAll()
            }
        }

        /** The session goes on without the cluster, but not without the main screen. */
        private fun onLost(display: CarDisplay): (String) -> Unit = if (display.cluster) { why -> wish { if (!ended) listener.onNote("the car's cluster stays dark: $why") } } else ::lost

        override fun openSound(stream: SoundStream) {
            // Not every car sends its microphone to another port than the one it hears the phone from.
            val shared = microphone.takeIf { stream.use == SoundUse.ASSISTANT }
            val sender = try { SoundSender(shared ?: network.datagrams(), address, stream, settings.encoder, onNoEncoder = { wish { listener.onNoSound(stream.use, it.message.orEmpty()) } }) } catch (e: IOException) { return listener.onNoSound(stream.use, "no way to send it: ${e.message}") }
            open += Closeable(sender::close)
            sounds.put(stream.use, sender)?.close()
            sender.start()
            listener.onSound(sender)
        }

        override fun closeSound(use: SoundUse) { sounds.remove(use)?.close() }

        override fun microphonePort(): Int? {
            closeMicrophone()
            return try { keep(network.datagrams()).also { microphone = it }.localPort } catch (_: IOException) { null }
        }

        override fun openMicrophone(packets: MicPackets) {
            val socket = microphone ?: return
            thread(name = "car-microphone", isDaemon = true, priority = Thread.MAX_PRIORITY) { hear(socket, packets) }
        }

        override fun closeMicrophone() { microphone?.close(); microphone = null }
    }

    private inner class Listener : SessionListener by listener {
        override fun onCar(car: CarInfo, controls: List<InputDevice>, cluster: CarDisplay?) { this@CarPlayConnection.car = car; listener.onCar(car, controls, cluster) }
        override fun onEnded(end: SessionEnd) = finish(end)
    }

    /** Connects to another of the car's ports and goes on with it there, without holding up who asked. */
    private fun connect(why: String, port: Int, onLost: (String) -> Unit = ::lost, then: (Socket) -> Unit) = thread(name = "car-$port", isDaemon = true) {
        try { then(keep(network.connect(address, port, CONNECT_MS))) } catch (e: IOException) { onLost("no connection to the car $why: ${e.message}") }
    }.let {}

    /** Closed at the end, or at once when that was already. */
    private fun <T : Closeable> keep(what: T): T = lock.withLock {
        if (ended) { what.close(); throw IOException("ended") }
        if (what is Socket) { what.tcpNoDelay = true; what.keepAlive = true }
        what.also(open::add)
    }

    private fun write(to: Socket, bytes: ByteArray) {
        try { to.getOutputStream().run { write(bytes); flush() } } catch (e: IOException) { lost("writing to the car failed: ${e.message}") }
    }

    private fun read(from: Socket, name: String, take: (ByteArray, Int) -> Unit) {
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val n = try { from.getInputStream().read(buffer) } catch (e: IOException) { return lost("$name broke: ${e.message}") }
            if (n < 0) return lost("the car closed $name")
            lock.withLock { if (ended) return; take(buffer, n); changed.signalAll() }
        }
    }

    private fun lost(why: String) = lock.withLock { if (!ended && ::session.isInitialized) session.lost(why) }

    private fun finish(end: SessionEnd) {
        lock.withLock {
            if (ended) return
            ended = true
            open.forEach { try { it.close() } catch (_: IOException) {} }
            changed.signalAll()
            listener.onEnded(end)
            wishes.shutdown()
        }
    }

    // ------------------------------------------------------------------ what goes on by itself

    private fun keepTime() = lock.withLock {
        while (!ended) {
            val wait = session.tick(now()) - now()
            if (!ended && wait > 0) changed.await(wait.coerceAtMost(LONGEST_WAIT_MS), TimeUnit.MILLISECONDS)
        }
    }

    /** The car asks for the time about once a second, and leaves without an answer. From any port, and it goes back there. */
    private fun answerClock(socket: DatagramSocket) {
        val packet = DatagramPacket(ByteArray(64), 64)
        while (true) {
            try {
                packet.length = packet.data.size
                socket.receive(packet)
                val arrived = System.nanoTime()
                val answer = PhoneClock.answer(packet.data, packet.length, arrived, System.nanoTime()) ?: continue
                socket.send(DatagramPacket(answer, answer.size, packet.socketAddress))
            } catch (_: IOException) {
                if (socket.isClosed) return
            }
        }
    }

    /** Until [socket] is closed. */
    private fun hear(socket: DatagramSocket, packets: MicPackets) {
        val packet = DatagramPacket(ByteArray(MOST_IN_A_PACKET), MOST_IN_A_PACKET)
        while (true) {
            try {
                packet.length = packet.data.size
                socket.receive(packet)
                packets.read(packet.data, packet.length)?.let(listener::onMicrophone)
            } catch (_: IOException) {
                if (socket.isClosed) return
            }
        }
    }

    private fun signOfLife(socket: DatagramSocket, port: Int) {
        val random = SecureRandom()
        while (!socket.isClosed) {
            val bytes = ByteArray(4).also(random::nextBytes)
            try { socket.send(DatagramPacket(bytes, bytes.size, address, port)) } catch (_: IOException) {}
            lock.withLock { if (!ended) changed.awaitNanosFully(KEEP_ALIVE_NS) { ended } }
        }
    }

    private inline fun java.util.concurrent.locks.Condition.awaitNanosFully(nanos: Long, until: () -> Boolean) {
        var left = nanos
        while (left > 0 && !until()) left = awaitNanos(left)
    }

    private fun now() = System.nanoTime() / 1_000_000

    private companion object {
        const val CONNECT_MS = 5000
        const val LONGEST_WAIT_MS = 60_000L
        const val KEEP_ALIVE_NS = 5_000_000_000L
        const val SCREEN_BUFFER = 256 * 1024
        const val MOST_IN_A_PACKET = 4096
    }
}
