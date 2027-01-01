package net.prototux.aare.privileged

import android.content.Context
import android.os.IBinder
import android.os.IInterface
import java.util.concurrent.atomic.AtomicReference
import net.prototux.aare.root.RootHandover

/**
 * A helper of AARE's run as root ([RootHandover]: su, app_process, the binder handed back by a
 * broadcast), for a [HelperBinding]. Binding blocks for the whole handover (up to [timeoutS]
 * seconds) and answers before it returns. One instance per binding; unbinding ends the helper.
 */
class RootHelper<T : IInterface>(
    private val context: Context,
    private val mainClass: String,
    private val action: String,
    private val args: List<String>,
    private val asInterface: (IBinder) -> T,
    private val timeoutS: Long = 8,
) : HelperTransport<T> {
    private val helper = AtomicReference<RootHandover.Helper?>()

    override fun bind(sink: HelperTransport.Sink<T>) {
        val h = RootHandover.start(context, mainClass, action, args, timeoutS)
        helper.set(h)
        // Released while it started: the binding ignores this answer and unbinds again, which stops it.
        sink.connected(h?.let { asInterface(it.binder) })
    }

    override fun watch(service: T, onDeath: () -> Unit): (() -> Unit)? = watchBinder(service.asBinder(), onDeath)

    override fun unbind() {
        helper.getAndSet(null)?.stop()
    }
}
