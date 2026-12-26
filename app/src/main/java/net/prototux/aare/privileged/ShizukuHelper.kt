package net.prototux.aare.privileged

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.IInterface
import android.os.RemoteException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import net.prototux.aare.BuildConfig
import rikka.shizuku.Shizuku

/**
 * A helper of AARE's run as a Shizuku user service (as the shell), for a [HelperBinding]. One
 * instance per binding: its own connection, so callbacks of an earlier, torn-down bind never reach
 * a later one. Unbinding ends the helper's process.
 */
class ShizukuHelper<T : IInterface>(
    private val args: Shizuku.UserServiceArgs,
    private val asInterface: (IBinder) -> T,
) : HelperTransport<T> {
    @Volatile private var connection: ServiceConnection? = null
    private val unbound = AtomicBoolean(false)

    override fun bind(sink: HelperTransport.Sink<T>) {
        val c = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                sink.connected(binder?.takeIf { it.pingBinder() }?.let(asInterface))
            }
            override fun onServiceDisconnected(name: ComponentName?) = sink.disconnected()
        }
        connection = c
        Shizuku.bindUserService(args, c)
    }

    override fun watch(service: T, onDeath: () -> Unit): (() -> Unit)? = watchBinder(service.asBinder(), onDeath)

    // Always removed: a helper only unbound outlives AARE, its updates included (Shizuku ends it
    // with AARE's process only while AARE is bound), and is then what the next bind gets.
    override fun unbind() {
        val c = connection ?: return
        if (unbound.compareAndSet(false, true)) Shizuku.unbindUserService(args, c, true)
    }

    companion object {
        /** The user service [service] (in AARE's APK) in a process of its own, named with [suffix]. For one binding. */
        fun args(context: Context, service: Class<*>, suffix: String): Shizuku.UserServiceArgs =
            args(context, service, suffix, newTag())

        /**
         * Ends the helper [service] that an earlier AARE left running for good: it was only unbound
         * then, under its class's name. Nothing happens if there is none.
         */
        fun endLeftOver(context: Context, service: Class<*>, suffix: String) =
            Shizuku.unbindUserService(args(context, service, suffix, service.name), null, true)

        private val process = System.nanoTime().toString(36)
        private val made = AtomicInteger()

        /**
         * Shizuku keeps one helper per tag, and its client one connection, which it drops only when
         * the helper's process is gone: a bind with the tag of a helper on its way out joins that
         * one's connection and never hears from the new helper. So each binding has its own.
         */
        internal fun newTag(): String = "$process.${made.incrementAndGet()}"

        private fun args(context: Context, service: Class<*>, suffix: String, tag: String): Shizuku.UserServiceArgs =
            Shizuku.UserServiceArgs(ComponentName(context.packageName, service.name))
                .daemon(false)
                .tag(tag)
                .processNameSuffix(suffix)
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)
    }
}

/** Calls [onDeath] when [binder]'s process dies; how to stop, or null if it is dead already. */
internal fun watchBinder(binder: IBinder, onDeath: () -> Unit): (() -> Unit)? {
    val recipient = IBinder.DeathRecipient { onDeath() }
    try {
        binder.linkToDeath(recipient, 0)
    } catch (e: RemoteException) {
        return null
    }
    return { runCatching { binder.unlinkToDeath(recipient, 0) } }
}
