package net.prototux.aare.privileged

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import net.prototux.aare.DiagLog
import net.prototux.aare.root.Root
import rikka.shizuku.Shizuku

/**
 * The one place that knows whether AARE can use Shizuku or root now ([PrivilegedState], with each
 * feature's gate). [now] reads the phone for code that is about to use a helper; [state] is the
 * last reading, for screens, kept current by Shizuku's own events while someone [watch]es it.
 */
object Privileged {
    private val _state = MutableStateFlow(
        PrivilegedState(Build.VERSION.SDK_INT, shizukuRunning = false, shizukuPermission = null, rootAllowed = false, rootFound = false),
    )

    /** The last reading; read it (or [now]) once before collecting, [watch] to keep it current. */
    val state: StateFlow<PrivilegedState> = _state.asStateFlow()

    /** Reads the phone now (Shizuku answers at once, no su runs), publishes it in [state] and returns it. Any thread. */
    fun now(context: Context): PrivilegedState = read(context).also { _state.value = it }

    /** Re-reads the phone into [state]. */
    fun refresh(context: Context) {
        now(context)
    }

    /** su refused AARE in this run (see [PrivilegedState.rootRefused]); never stored. */
    @Volatile private var suRefused = false

    /**
     * su refused AARE (the root manager said no, or su is gone): root counts as unavailable for the
     * rest of this run, so the features that use it fall back or stay off instead of asking su again
     * at each start. The stored setting stays: [rootGranted] (the user asking again) or AARE's next
     * start checks again. Any thread.
     */
    fun rootRefused(context: Context) {
        if (!suRefused) {
            suRefused = true
            DiagLog.add("root: su refused AARE; root stays unused until it is allowed again or AARE restarts")
        }
        refresh(context)
    }

    /** su granted root again (Root.ask): the features that use it may again. */
    fun rootGranted(context: Context) {
        suRefused = false
        refresh(context)
    }

    private fun read(context: Context): PrivilegedState = PrivilegedState.read(
        sdk = Build.VERSION.SDK_INT,
        // Below API 24 Shizuku's provider is disabled, so there is never a binder: pingBinder is
        // false and nothing else is asked (see the manifest and docs/decisions.md).
        running = { Shizuku.pingBinder() && !Shizuku.isPreV11() },
        allows = { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED },
        rootAllowed = Root.allowed(context),
        rootFound = Root.found(),
        rootRefused = suRefused,
    )

    // --- watching: Shizuku's listeners, added for the first watcher and removed after the last ---
    private val lock = Any()
    private var watchers = 0
    @Volatile private var appContext: Context? = null
    private val onReceived = Shizuku.OnBinderReceivedListener { appContext?.let(::refresh) }
    private val onDead = Shizuku.OnBinderDeadListener { appContext?.let(::refresh) }
    private val onPermission = Shizuku.OnRequestPermissionResultListener { _, _ -> appContext?.let(::refresh) }

    /**
     * Keeps [state] current until the returned handle is closed: Shizuku starting, stopping, or
     * answering AARE's permission request. Root changes reach it through [Root] itself.
     */
    fun watch(context: Context): AutoCloseable {
        val app = context.applicationContext
        appContext = app
        synchronized(lock) {
            // Shizuku's own floor is API 24, where its provider starts (see the manifest).
            if (watchers++ == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) runCatching {
                // Sticky: called at once when the binder is already there.
                Shizuku.addBinderReceivedListenerSticky(onReceived)
                Shizuku.addBinderDeadListener(onDead)
                Shizuku.addRequestPermissionResultListener(onPermission)
            }
        }
        refresh(app)
        var closed = false
        return AutoCloseable {
            synchronized(lock) {
                if (closed) return@AutoCloseable
                closed = true
                if (--watchers == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) runCatching {
                    Shizuku.removeBinderReceivedListener(onReceived)
                    Shizuku.removeBinderDeadListener(onDead)
                    Shizuku.removeRequestPermissionResultListener(onPermission)
                }
            }
        }
    }
}
