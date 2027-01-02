package net.prototux.aare.audio

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import java.io.IOException
import java.util.concurrent.ArrayBlockingQueue
import net.prototux.aare.DiagLog
import net.prototux.aare.privileged.Privileged

/**
 * The car's microphone for the phone's other apps while connected (Settings.sound.carMicForPhoneApps):
 * voice typing, voice recorders and voice-message buttons hear the car instead of the phone.
 *
 * The audio side runs as the shell in the Shizuku or root helper ([ShellAudioService],
 * [ShellMicInjector]), which also says when such an app records. This class opens the car's mic then (through
 * [router], which shares it with car apps), pipes its PCM to the helper, and closes it once they
 * stop ([MicTakeover]). [rate] and [channels] are the car mic's format.
 */
class CarMicForApps(
    private val context: Context,
    private val router: MicRouter,
    private val rate: Int,
    private val channels: Int,
) {
    private val thread = HandlerThread("aare-apps-mic").apply { start() }
    // Everything below runs on this thread, binder calls to the helper included (not on main).
    private val handler = Handler(thread.looper)
    private val takeover = MicTakeover()
    private var service: IShellAudio? = null
    /** The helper [service] came from, to give it back to. */
    private var helper: AudioHelper? = null
    /** Car PCM on its way to the helper: the car's reader thread must never wait on the pipe. */
    private val queue = ArrayBlockingQueue<ByteArray>(QUEUE_CHUNKS)
    private var out: ParcelFileDescriptor.AutoCloseOutputStream? = null
    /** Volatile: [stop] interrupts it from the caller's thread, in case this one is stuck in a binder call. */
    @Volatile private var writer: Thread? = null
    @Volatile private var dropped = 0

    private val listener = object : IShellMicListener.Stub() {
        override fun onPhoneAppsRecording(recording: Boolean) { handler.post { onRecording(recording) } }
    }
    /**
     * The setting or a phone assistant's session wants it, whether or not the helper is bound (this
     * thread). Turning it off unbinds in the same post, so a bound helper's death always finds it
     * set: [onHelperDied] passes it as a guard, not because it can be false there today.
     */
    private var enabled = false
    private val rebinder = CarMicRebinder(SystemClock::elapsedRealtime, { task, delay -> handler.postDelayed(task, delay) }, handler::removeCallbacks, ::bind)
    private val death = IBinder.DeathRecipient { handler.post(::onHelperDied) }
    private val tick = Runnable { act(takeover.onTick(SystemClock.uptimeMillis())); scheduleTick() }

    fun start() { handler.post { enabled = true; bind() } }

    /**
     * The setting changed mid-session: binds or unbinds on this one thread, so turning it off and
     * on again quickly can't have an old unbind stop the helper's injection after a new bind.
     */
    fun setEnabled(on: Boolean) {
        handler.post {
            enabled = on
            // Called with an unchanged value too (a phone assistant's session starts or ends): a
            // waiting rebind keeps its delay then, as a bind before it would find no helper yet
            // and nothing would try again.
            if (on && rebinder.pending) return@post
            rebinder.cancel()
            if (on) bind() else { act(takeover.stop()); unbind() }
        }
    }

    fun stop() {
        // Unblock the writer at once (it waits on queue.take()), then clean up on this thread and
        // only quit it after that: quitting first could drop the posted cleanup, leaving the helper
        // injecting, the car's mic open for phone apps and the writer thread waiting forever.
        writer?.interrupt()
        val posted = handler.post {
            enabled = false
            rebinder.cancel()
            act(takeover.stop())
            unbind()
            thread.quitSafely()
        }
        if (!posted) unbind()
    }

    private fun bind() {
        if (service != null) return
        val h = helper(context) ?: run { DiagLog.add("car mic for phone apps: needs Shizuku or root, allowed for AARE, and Android 10 or newer"); return }
        val s = h.acquire(context) ?: run { DiagLog.add("car mic for phone apps: the ${h.name} helper didn't start"); return }
        val (read, write) = ParcelFileDescriptor.createPipe()
        val ok = runCatching { s.startMicInjection(read, rate, channels, listener) }.onFailure { Log.w(TAG, "startMicInjection", it) }.getOrDefault(false)
        // The helper got its own copy of the read end.
        read.close()
        if (!ok) {
            write.close()
            h.release(s)
            DiagLog.add("car mic for phone apps: the system refused the audio policy, so phone apps keep the phone's mic")
            return
        }
        // Already dead (it can't be watched): the same as dying right after, or nothing would ever say so.
        runCatching { s.asBinder().linkToDeath(death, 0) }.onFailure { handler.post(::onHelperDied) }
        service = s
        helper = h
        val o = ParcelFileDescriptor.AutoCloseOutputStream(write)
        out = o
        writer = Thread({
            try {
                while (true) o.write(queue.take())
            } catch (_: InterruptedException) {
                // stopped
            } catch (_: IOException) {
                // the helper closed its end
            }
        }, "aare-apps-mic-pipe").apply { isDaemon = true; start() }
        DiagLog.add("car mic for phone apps: ready ($rate Hz, $channels ch)")
    }

    /**
     * The helper died (Shizuku's or root's restarted): a new one usually works, so it is bound
     * again while the feature is wanted, the helper's lease replacing the dead one.
     */
    private fun onHelperDied() {
        if (service == null) return
        when (val action = rebinder.onHelperDied(enabled)) {
            is CarMicRecovery.Action.Rebind ->
                DiagLog.add("car mic for phone apps: the helper stopped, binding it again (${action.attempt.number}/${CaptureRestartLimiter.MAX})")
            CarMicRecovery.Action.Off -> DiagLog.add("car mic for phone apps: the ${helper?.name} helper went away")
        }
        unbind()
    }

    private fun onRecording(recording: Boolean) {
        if (service == null) return
        act(takeover.onRecording(recording, SystemClock.uptimeMillis()))
        scheduleTick()
    }

    private fun scheduleTick() {
        handler.removeCallbacks(tick)
        val at = takeover.nextTick()
        if (at >= 0) handler.postAtTime(tick, at)
    }

    private fun act(action: MicTakeover.Action) {
        val s = service ?: return
        when (action) {
            MicTakeover.Action.OPEN -> {
                // Injecting before the car answers, so its first words reach the recording.
                runCatching { s.setMicInjecting(true) }
                if (router.openForPhoneApps(::enqueue) { ok -> handler.post { onCarAnswer(ok) } }) {
                    DiagLog.add("car mic for phone apps: a phone app records, opening the car's mic")
                } else {
                    takeover.onRefused()
                    runCatching { s.setMicInjecting(false) }
                    DiagLog.add("car mic for phone apps: the car's mic isn't available, the phone's stays in use")
                }
            }
            MicTakeover.Action.CLOSE -> {
                router.closeForPhoneApps()
                runCatching { s.setMicInjecting(false) }
                queue.clear()
                DiagLog.add("car mic for phone apps: no phone app records any more, closing the car's mic" +
                    if (dropped > 0) " ($dropped chunks dropped)" else "")
                dropped = 0
            }
            MicTakeover.Action.NONE -> Unit
        }
    }

    /** The car answered (refusals only matter: a granted mic just starts sending). */
    private fun onCarAnswer(ok: Boolean) {
        if (ok || !takeover.open) return
        takeover.onRefused()
        router.closeForPhoneApps()
        runCatching { service?.setMicInjecting(false) }
        DiagLog.add("car mic for phone apps: the car refused its mic, the phone's stays in use")
    }

    /** PCM from the car (its reader thread). */
    private fun enqueue(data: ByteArray, offset: Int, length: Int) {
        // Full: the helper fell behind, and late sound is worse than a gap.
        if (!queue.offer(data.copyOfRange(offset, offset + length))) dropped++
    }

    private fun unbind() {
        handler.removeCallbacks(tick)
        val s = service ?: return
        service = null
        if (takeover.stop() == MicTakeover.Action.CLOSE) router.closeForPhoneApps()
        runCatching { s.asBinder().unlinkToDeath(death, 0) }
        runCatching { s.stopMicInjection() }
        writer?.interrupt()
        writer = null
        runCatching { out?.close() }
        out = null
        queue.clear()
        helper?.release(s)
        helper = null
    }

    companion object {
        private const val TAG = "AareAppsMic"
        /** About a second of the car's mic in its usual chunks. */
        private const val QUEUE_CHUNKS = 50

        /**
         * The helper to use: Shizuku when it runs and is allowed, on Android 10+ (the recording
         * details the shell needs), else root when allowed (Android 12+, see RootAudio); null if none.
         */
        internal fun helper(context: Context): AudioHelper? {
            val p = Privileged.now(context)
            return when {
                p.carMicShizuku -> ShellAudio
                p.carMicRoot -> RootAudio
                else -> null
            }
        }
    }
}
