package net.prototux.aare.service

import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.Job

/** The locks that keep the phone awake: the running session's, one for each wireless link being made, and one for a link kept after it. */
internal class ServiceWakeLocks(private val context: Context) {
    private var session: PowerManager.WakeLock? = null

    fun acquireForSession() {
        if (session?.isHeld == true) return
        session = context.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aare:projection").apply {
            setReferenceCounted(false)
            acquire(12 * 60 * 60 * 1000L)
        }
    }

    fun releaseSession() {
        session?.takeIf { it.isHeld }?.release()
    }

    /**
     * Keeps the phone awake while a wireless link is made or made again: unplugged and with the
     * screen off it may otherwise sleep through the wait before a try, or through the handshake (a
     * foreground service alone doesn't keep it awake). One per job ([releasing]), taken anew for
     * each try and never longer than [CONNECTING_AWAKE_MS].
     */
    fun connecting(): PowerManager.WakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aare:connecting").apply { setReferenceCounted(false) }

    /**
     * Keeps the phone awake while it waits for the car's own connect button ([CarConnectButton]):
     * asleep it stops pinging, and cars hang up on a phone that does. Never longer than [WAITING_AWAKE_MS].
     */
    fun waiting(): PowerManager.WakeLock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aare:waiting").apply { setReferenceCounted(false) }

    companion object {
        /** How long one wireless try, with the wait before or after it, may keep the phone awake: longer than the slowest one. */
        const val CONNECTING_AWAKE_MS = 5 * 60_000L
        /** A car that stays near for longer, like one in the garage, may lose the link then. */
        const val WAITING_AWAKE_MS = 60 * 60_000L
    }
}

/** Releases [lock] when this job is over, however it ends. */
internal fun Job.releasing(lock: PowerManager.WakeLock): Job = apply {
    invokeOnCompletion { if (lock.isHeld) lock.release() }
}
