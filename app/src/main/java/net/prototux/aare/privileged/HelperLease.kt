package net.prototux.aare.privileged

import kotlin.concurrent.thread

/**
 * One privileged helper shared by several users: the first [acquire] binds it, the last [release]
 * lets it go. A helper that died is replaced at the next [acquire], whatever its users still hold:
 * they fail over on their own, and their late releases no longer count.
 *
 * [A] is what a bind needs (a Context); [newBinding] makes the binding for one helper,
 * [available] says whether the helper may be started at all. [onFailed] is told, for the log, of
 * each acquire its binding gave no helper: it didn't start or answer in time, or it started and
 * went (died, or was replaced) before it could be handed out.
 *
 * With [lingerMs], the helper stays for so long after its last user, for the one that comes right
 * after: a capture that fails over, a car that reconnects. [later] runs an action after a delay.
 */
class HelperLease<A, T : Any>(
    private val newBinding: (A) -> HelperBinding<T>,
    private val timeoutMs: Long,
    private val available: (A) -> Boolean = { true },
    private val onFailed: (HelperBinding<T>) -> Unit = {},
    private val lingerMs: Long = 0,
    private val later: (delayMs: Long, () -> Unit) -> Unit = { ms, action -> thread(isDaemon = true, name = "aare-helper-linger") { Thread.sleep(ms); action() } },
) {
    private val lock = Any()
    private var users = 0
    private var binding: HelperBinding<T>? = null
    /** The helper the binding handed out, kept after it dies so its users' releases still count. */
    private var service: T? = null
    /** Counts the times the helper was left without users, so that only the last one's linger ends it. */
    private var idles = 0

    /** How many users hold (or wait for) the current helper. */
    internal val userCount: Int get() = synchronized(lock) { users }

    /**
     * The helper, bound if needed; null if it can't be started or doesn't answer within the
     * timeout. Blocks while it binds: never on the main thread (see [HelperBinding.connect]).
     * Callers that arrive during a bind wait for the same helper. Pair with [release].
     */
    fun acquire(arg: A): T? {
        if (!available(arg)) return null
        val b = synchronized(lock) {
            liveBinding()?.also { users++ } ?: replaceBinding(arg)
        }
        val s = b.connect(timeoutMs)
        if (s != null && handOut(b, s)) return s
        giveUp(b)
        onFailed(b)
        return null
    }

    /** Done with [service], as [acquire] gave it: a helper started since doesn't count it. */
    fun release(service: T) = synchronized(lock) {
        if (service === this.service && dropUser()) letGoLater()
    }

    private fun liveBinding(): HelperBinding<T>? = binding?.takeUnless {
        it.currentState == HelperBinding.State.DEAD || it.currentState == HelperBinding.State.RELEASED
    }

    /**
     * Gone (it died, or never started): its users fail over, and their releases no longer count.
     * The caller is the new binding's first user.
     */
    private fun replaceBinding(arg: A): HelperBinding<T> {
        binding?.release()
        service = null
        users = 1
        return newBinding(arg).also { binding = it }
    }

    /** False when [b] was replaced while [s] was on its way: [s] belongs to a helper that is gone. */
    private fun handOut(b: HelperBinding<T>, s: T): Boolean = synchronized(lock) {
        if (binding !== b) return false
        service = s
        true
    }

    /** A wait on [b] that gave no helper: its user goes, unless a newer binding took over the count. */
    private fun giveUp(b: HelperBinding<T>) = synchronized(lock) {
        if (binding === b && dropUser()) letGo()
    }

    /** Whether that was the last one. */
    private fun dropUser(): Boolean = users > 0 && --users == 0

    private fun letGoLater() {
        if (lingerMs == 0L) return letGo()
        val idle = ++idles
        later(lingerMs) { synchronized(lock) { if (users == 0 && idle == idles) letGo() } }
    }

    private fun letGo() {
        binding?.release()
        binding = null
        service = null
    }
}
