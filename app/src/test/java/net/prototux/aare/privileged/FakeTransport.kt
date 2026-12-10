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
