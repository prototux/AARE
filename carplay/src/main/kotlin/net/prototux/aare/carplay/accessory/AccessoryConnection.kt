package net.prototux.aare.carplay.accessory

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/** What a car says on the accessory link. Called on the connection's own threads, one at a time. */
interface AccessoryListener {
    fun onIdentity(car: AccessoryIdentity)
    fun onHabits(car: AccessoryIdentity, habits: AccessoryHabits)
    fun onWifi(wifi: CarWifi)
    fun onStart(start: CarStart)
    /** Once. Not after [AccessoryConnection.close]. */
    fun onEnded(why: String)
    fun onNote(line: String)
}

/** The accessory link over an open Bluetooth connection, with the threads it needs. */
class AccessoryConnection(
    private val input: InputStream,
    private val output: OutputStream,
    phone: PhoneAbout,
    time: () -> PhoneTime,
    habitsOf: (AccessoryIdentity) -> AccessoryHabits,
    private val listener: AccessoryListener,
    private val clockMs: () -> Long,
    news: PhoneNews = PhoneNews(),
) {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()
    private var ended = false

    private val session = AccessorySession(phone, time, habitsOf, object : AccessorySession.Listener {
        override fun onIdentity(car: AccessoryIdentity) = listener.onIdentity(car)
        override fun onHabits(car: AccessoryIdentity, habits: AccessoryHabits) = listener.onHabits(car, habits)
        override fun onWifi(wifi: CarWifi) = listener.onWifi(wifi)
        override fun onStart(start: CarStart) = listener.onStart(start)
        override fun onEnded(why: String) = end(why)
        override fun onNote(line: String) = listener.onNote(line)
    }, write = { b -> try { output.write(b); output.flush() } catch (e: IOException) { end("writing to the car failed: ${e.message}") } }, news = news)

    /** The app's threads bring the news, and mustn't wait for Bluetooth. */
    private val messenger = Executors.newSingleThreadExecutor { thread(start = false, name = "accessory-news", isDaemon = true) { it.run() } }
    private val reading = news.listen { try { messenger.execute { lock.withLock { if (!ended) { session.tellNews(clockMs()); changed.signalAll() } } } } catch (_: RejectedExecutionException) { /* it ended */ } }

    /** The car gets [patienceMs] to speak first. */
    fun start(patienceMs: Long) {
        lock.withLock { session.open(clockMs(), patienceMs) }
        thread(name = "accessory-reader", isDaemon = true) { read() }
        thread(name = "accessory-timer", isDaemon = true) { keepTime() }
    }

    /** Ends the link; the Bluetooth connection is the caller's to close, which also frees the reader. */
    fun close() = lock.withLock { ended = true; reading.close(); messenger.shutdown(); session.close(); changed.signalAll() }

    private fun end(why: String) {
        if (ended) return
        close()
        listener.onEnded(why)
    }

    private fun read() {
        val buffer = ByteArray(4096)
        while (true) {
            val n = try { input.read(buffer) } catch (e: IOException) { return lock.withLock { end("the connection broke: ${e.message}") } }
            lock.withLock {
                if (n < 0) return end("the car closed the connection")
                if (ended) return
                session.receive(buffer, 0, n, clockMs())
                changed.signalAll()
            }
        }
    }

    private fun keepTime() = lock.withLock {
        while (!ended) {
            val wait = session.tick(clockMs()) - clockMs()
            if (ended) return@withLock
            if (wait > 0) changed.await(wait.coerceAtMost(LONGEST_WAIT_MS), java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    private companion object { const val LONGEST_WAIT_MS = 60_000L }
}
