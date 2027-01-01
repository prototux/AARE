package net.prototux.aare.privileged

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * How a privileged helper is reached: a Shizuku user service ([ShizukuHelper]) or a root process
 * ([RootHelper]). [HelperBinding] drives it; tests drive the binding with a fake.
 *
 * Each instance serves one binding, once.
 */
interface HelperTransport<T : Any> {
    /** What the transport tells its binding. Any thread. */
    interface Sink<T : Any> {
        /** The helper answered: its service, or null when it answered without a live one. */
        fun connected(service: T?)
        /** The helper's connection went (its process ended). */
        fun disconnected()
    }

    /**
     * Starts the helper. It may answer [sink] later on another thread (Shizuku), or before it
     * returns (root, which blocks). Throws when it can't even start.
     */
    fun bind(sink: Sink<T>)

    /** Calls [onDeath] when [service]'s process dies. Returns how to stop watching, or null if it is dead already. */
    fun watch(service: T, onDeath: () -> Unit): (() -> Unit)?

    /**
     * Ends the helper (or leaves it running, as the transport was told). Called once by [HelperBinding.release],
     * and again when a helper answers after that, so a late one is ended too: must be safe to repeat.
     */
    fun unbind()
}

/**
 * One binding to a privileged helper: idle → binding → bound → released. Death (the helper's
 * process ended) takes a bound one to [State.DEAD] and calls [onDeath], once; never after
 * [release], which ends the helper on purpose.
 *
 * An answer that comes after [release] is ignored and its helper ended, so no caller ever gets a
 * helper it has let go. A binding is used once: bind again with a new one.
 */
class HelperBinding<T : Any>(
    private val transport: HelperTransport<T>,
    /** The bound helper died. On a binder thread; not after [release]. */
    private val onDeath: () -> Unit = {},
) {
    enum class State { IDLE, BINDING, BOUND, DEAD, RELEASED }

    private val lock = Any()
    private val answered = CountDownLatch(1)
    private var state = State.IDLE
    @Volatile private var service: T? = null
    private var unwatch: (() -> Unit)? = null

    /** Why the bind couldn't start (the transport threw), for the caller's log. */
    @Volatile var bindError: Throwable? = null
        private set

    val currentState: State get() = synchronized(lock) { state }

    /** The helper while bound, else null. */
    val current: T? get() = service

    /**
     * Binds (the first call), then waits up to [timeoutMs] for the helper. The helper, or null:
     * no answer in time, it answered without a service, it died, or the binding was released.
     * Several threads may wait at once; each gets the same helper. Blocks: never on the main thread
     * (Shizuku answers there).
     */
    fun connect(timeoutMs: Long): T? {
        val first = synchronized(lock) {
            when (state) {
                State.IDLE -> { state = State.BINDING; true }
                State.BINDING -> false
                else -> return service
            }
        }
        if (first) {
            runCatching { transport.bind(sink) }.onFailure { e ->
                bindError = e
                // Nothing was bound, so there is nothing to unbind.
                synchronized(lock) { if (state == State.BINDING) state = State.RELEASED }
                answered.countDown()
                return null
            }
        }
        if (!answered.await(timeoutMs, TimeUnit.MILLISECONDS)) return null
        return service
    }

    /** Lets the helper go (the transport's unbind); later answers and deaths are ignored. Idempotent, any thread. */
    fun release() {
        val wasBound: Boolean
        val stopWatching: (() -> Unit)?
        synchronized(lock) {
            if (state == State.RELEASED) return
            wasBound = state != State.IDLE
            state = State.RELEASED
            service = null
            stopWatching = unwatch
            unwatch = null
        }
        // Wakes any connect() still waiting: it returns null.
        answered.countDown()
        stopWatching?.let { runCatching(it) }
        if (wasBound) runCatching { transport.unbind() }
    }

    private fun died() {
        synchronized(lock) {
            if (state != State.BOUND) return
            state = State.DEAD
            service = null
        }
        onDeath()
    }

    private val sink = object : HelperTransport.Sink<T> {
        override fun connected(service: T?) {
            val late = synchronized(lock) {
                when (state) {
                    State.BINDING -> {
                        if (service == null) state = State.DEAD
                        else { state = State.BOUND; this@HelperBinding.service = service }
                        false
                    }
                    State.RELEASED -> true
                    // A second answer for the same binding: the first stands.
                    else -> false
                }
            }
            if (late) {
                runCatching { transport.unbind() }
            } else if (service != null) {
                watch(service)
            }
            answered.countDown()
        }

        override fun disconnected() = died()
    }

    /** Watches [s] for death, outside the lock (a fake transport may report it at once). */
    private fun watch(s: T) {
        val stop = transport.watch(s) { died() }
        if (stop == null) { died(); return }
        val keep = synchronized(lock) {
            if (state == State.BOUND && service === s) { unwatch = stop; true } else false
        }
        // Released (or dead) meanwhile: nobody will unwatch it later.
        if (!keep) runCatching(stop)
    }
}
