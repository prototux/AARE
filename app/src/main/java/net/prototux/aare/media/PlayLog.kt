package net.prototux.aare.media

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.prototux.aare.DiagLog
import java.util.Locale

/**
 * What plays and whether it is heard, for the connection log: the lines that begin with "music:",
 * for a video app (YouTube) as well. Apps by their package, never what they play: the log is posted
 * with reports.
 *
 * An app can say it plays and be silent: Android 17 mutes one that plays from the background, with
 * the phone locked, and more so when its battery use is restricted. Only the sound on its way to
 * the car tells, so [sound] is given when it was last heard there.
 *
 * Main thread.
 */
internal class PlayWatch(
    private val clock: () -> Long,
    /** What may keep an app silent now: see [phoneState]. */
    private val phone: (packageName: String) -> String,
    private val log: (String) -> Unit = DiagLog::add,
) {
    private enum class State { PLAYING, LOADING, PAUSED }

    private var app: String? = null
    private var state: State? = null
    private var since = 0L
    /** This play was heard already. */
    private var heard = false
    /** When it was said that nothing is heard, or that it loads for long; 0: not said. */
    private var toldAt = 0L

    /** The app that plays, if any, and how: [wanted] without [playing] is one that still loads. */
    fun playback(packageName: String?, playing: Boolean, wanted: Boolean) {
        val next = when {
            packageName == null -> null
            playing -> State.PLAYING
            wanted -> State.LOADING
            else -> State.PAUSED
        }
        if (packageName == app && next == state) return
        val before = state
        val same = packageName == app
        val loadedLong = same && before == State.LOADING && toldAt != 0L
        val name = app
        app = packageName
        state = next
        when (next) {
            State.PLAYING -> {
                // Loading for a moment, after a seek, is the same play going on.
                if (!same || before == null || before == State.PAUSED || loadedLong) log("music: $packageName plays (${phone(packageName!!)})")
            }
            State.PAUSED -> if (same && before != null) log("music: $packageName paused")
            State.LOADING -> Unit
            null -> if (before == State.PLAYING || before == State.LOADING) log("music: $name is gone")
        }
        since = clock()
        heard = false
        toldAt = 0L
    }

    /** Each second or so: when sound was last on its way to the car ([lastHeardMs], 0: not yet), or null when none is taken for it. */
    fun sound(lastHeardMs: Long?) {
        val now = clock()
        when (state) {
            State.LOADING -> if (toldAt == 0L && now - since >= LOADING_MS) {
                toldAt = now
                log("music: $app still loads after ${seconds(now - since)}")
            }
            State.PLAYING -> {
                if (lastHeardMs == null) return
                if (toldAt != 0L) {
                    if (lastHeardMs <= toldAt) return
                    log("music: $app is heard again after ${seconds(lastHeardMs - toldAt)} (${phone(app!!)})")
                    toldAt = 0L
                    heard = true
                } else if (!heard && lastHeardMs > since) {
                    heard = true
                    log("music: $app is heard in the car")
                } else if (now - maxOf(since, lastHeardMs) >= SILENT_MS) {
                    toldAt = now
                    log("music: $app says it plays, but NO SOUND comes from it for ${seconds(now - maxOf(since, lastHeardMs))} (${phone(app!!)})")
                }
            }
            else -> Unit
        }
    }

    private fun seconds(ms: Long) = String.format(Locale.US, "%.0f s", ms / 1000.0)

    companion object {
        /** Longer than the quiet between two tracks. */
        const val SILENT_MS = 5_000L
        const val LOADING_MS = 6_000L
    }
}

/** What may keep [packageName] silent: whether the phone is locked, its screen, and what Android lets the app do in the background. */
internal fun phoneState(context: Context, packageName: String): String {
    val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
    val on = context.getSystemService(PowerManager::class.java)?.isInteractive == true
    return listOfNotNull(
        if (locked) "phone locked" else "phone unlocked",
        if (on) "screen on" else "screen off",
        "its battery use is restricted on the phone".takeIf { backgroundRestricted(context, packageName) },
    ).joinToString()
}

/** Whether the user set [packageName]'s battery use to "Restricted": it may not play from the background then. */
internal fun backgroundRestricted(context: Context, packageName: String): Boolean = runCatching {
    if (android.os.Build.VERSION.SDK_INT < 29) return false
    val uid = context.packageManager.getApplicationInfo(packageName, 0).uid
    context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow("android:run_any_in_background", uid, packageName) != AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

/** Notes that [source] was asked to [play] or pause, and, for a play, when nothing came of it. */
internal fun CoroutineScope.logAsked(source: PlaybackSource, play: Boolean) {
    DiagLog.add("music: ${source.packageName} asked to ${if (play) "play" else "pause"}")
    if (!play) return
    launch {
        delay(ASKED_MS)
        val info = source.state.value.info
        if (info?.playing != true) DiagLog.add("music: ${source.packageName} doesn't play ${ASKED_MS / 1000} s after it was asked to (" +
            when {
                info == null -> "it has nothing loaded"
                info.playWanted -> "still loading"
                else -> "paused"
            } + ")")
    }
}

private const val ASKED_MS = 5_000L
