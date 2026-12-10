package net.prototux.aare.privileged

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.IInterface
import android.os.RemoteException
import java.util.concurrent.atomic.AtomicBoolean
import net.prototux.aare.BuildConfig
import rikka.shizuku.Shizuku

/**
 * A helper of AARE's run as a Shizuku user service (as the shell), for a [HelperBinding]. One
 * instance per binding: its own connection, so callbacks of an earlier, torn-down bind never reach
 * a later one.
 *
 * [remove]: whether unbinding also stops the helper's process (true for the one-task helpers), or
 * leaves it running until AARE's process ends.
 */
class ShizukuHelper<T : IInterface>(
    private val args: Shizuku.UserServiceArgs,
    private val asInterface: (IBinder) -> T,
    private val remove: Boolean,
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

    // Once only: with remove, a second unbind would remove the helper of a newer bind with the same tag.
    override fun unbind() {
        val c = connection ?: return
        if (unbound.compareAndSet(false, true)) Shizuku.unbindUserService(args, c, remove)
    }

    companion object {
        /**
         * The user service [service] (in AARE's APK) in a process of its own, named with [suffix].
         * [tag] tells helpers of the same class apart (Shizuku keeps one per tag); none: the class name.
         */
        fun args(context: Context, service: Class<*>, suffix: String, tag: String? = null): Shizuku.UserServiceArgs =
            Shizuku.UserServiceArgs(ComponentName(context.packageName, service.name))
                .daemon(false)
                .apply { if (tag != null) this.tag(tag) }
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
