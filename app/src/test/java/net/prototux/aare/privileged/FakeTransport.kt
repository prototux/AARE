package net.prototux.aare.privileged

import java.util.concurrent.atomic.AtomicInteger

internal class FakeService(val name: String)

/** A [HelperTransport] that answers only when told, and records what its binding asked of it. */
internal class FakeTransport(private val answerOnBind: FakeService? = null, private val throwOnBind: Boolean = false) : HelperTransport<FakeService> {
    @Volatile var sink: HelperTransport.Sink<FakeService>? = null
    val binds = AtomicInteger()
    val unbinds = AtomicInteger()
    val unwatches = AtomicInteger()
    var deadAlready = false
    var death: (() -> Unit)? = null
    /** Runs at the end of a bind that didn't throw, on the binding thread. */
    var afterBind: (() -> Unit)? = null

    override fun bind(sink: HelperTransport.Sink<FakeService>) {
        binds.incrementAndGet()
        if (throwOnBind) throw IllegalStateException("no Shizuku")
        this.sink = sink
        answerOnBind?.let(sink::connected)
        afterBind?.invoke()
    }

    override fun watch(service: FakeService, onDeath: () -> Unit): (() -> Unit)? {
        if (deadAlready) return null
        death = onDeath
        return { unwatches.incrementAndGet() }
    }

    override fun unbind() { unbinds.incrementAndGet() }
}

/**
 * Shizuku's user services as a binding sees them: one helper per tag, shared by every bind of that
 * tag, and ended for all of them by the first unbind (as with remove).
 */
internal class FakeUserServices {
    private val lock = Any()
    private val records = HashMap<String, Record>()
    private var started = 0

    private class Record(val service: FakeService) {
        val sinks = ArrayList<HelperTransport.Sink<FakeService>>()
    }

    /** A transport for one bind of the helper with [tag]. */
    fun transport(tag: String): HelperTransport<FakeService> = object : HelperTransport<FakeService> {
        private var sink: HelperTransport.Sink<FakeService>? = null

        override fun bind(sink: HelperTransport.Sink<FakeService>) {
            val service = synchronized(lock) {
                val record = records.getOrPut(tag) { Record(FakeService("$tag#${++started}")) }
                record.sinks += sink
                record.service
            }
            this.sink = sink
            sink.connected(service)
        }

        override fun watch(service: FakeService, onDeath: () -> Unit): (() -> Unit)? = {}

        override fun unbind() {
            val others = synchronized(lock) { records.remove(tag)?.sinks.orEmpty().filter { it !== sink } }
            others.forEach { it.disconnected() }
        }
    }
}
