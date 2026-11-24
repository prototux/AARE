package net.prototux.aare.audio

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.os.Binder
import android.os.Build
import android.os.HandlerThread
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import android.util.Log
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.io.FileOutputStream
import kotlin.system.exitProcess

/**
 * Runs in a separate process that Shizuku starts with adb (shell) rights, which may record the
 * "remote submix": everything the phone plays, navigation voice included. While it is recorded
 * the phone itself goes quiet, as it does with Android Auto. This is how scrcpy captures audio.
 *
 * Android 12+ uses AudioRecord.Builder.setContext to attribute the recording to the shell. On
 * Android 10/11 the legacy constructor is used instead: the recorder is created inside the shell
 * process, which already holds CAPTURE_AUDIO_OUTPUT. Either way there is no screen-capture consent.
 * The car's mic for the phone's apps (startMicInjection) records nothing and needs Android 10.
 */
class ShellAudioService : IShellAudio.Stub {
    private val context: Context?
    @Volatile private var record: AudioRecord? = null
    private var pump: Thread? = null

    constructor() : this(null)

    /** Shizuku passes a Context when the service has this constructor. */
    constructor(context: Context?) {
        this.context = context
    }

    // The shell holds RECORD_AUDIO and CAPTURE_AUDIO_OUTPUT; REMOTE_SUBMIX isn't in AudioRecord's public list.
    @SuppressLint("MissingPermission", "WrongConstant")
    override fun start(sampleRate: Int, channels: Int): ParcelFileDescriptor? {
        stop()
        // The su helper runs as root, which can't record the remote submix: see dropRootToShell.
        // Shizuku already runs this as uid 2000. Android 10/11 are not excluded: the legacy
        // AudioRecord constructor below records as that shell uid without setContext().
        runCatching { dropRootToShell() }.onFailure { Log.w(TAG, "could not drop to the shell uid", it); return null }
        return try {
            val channelMask = if (channels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(channelMask)
                .build()
            val chunk = sampleRate / 50 * channels * 2
            val min = AudioRecord.getMinBufferSize(sampleRate, channelMask, AudioFormat.ENCODING_PCM_16BIT)
            val bufferSize = maxOf(chunk * 8, min)
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AudioRecord.Builder()
                    .setContext(shellContext())
                    .setAudioSource(MediaRecorder.AudioSource.REMOTE_SUBMIX)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferSize)
                    .build()
            } else {
                // This code already runs as the shell (uid 2000), which holds CAPTURE_AUDIO_OUTPUT.
                // The legacy constructor exists on Android 10/11 and keeps that identity; the
                // Builder variant with setContext() only exists from API 31.
                @Suppress("DEPRECATION")
                AudioRecord(
                    MediaRecorder.AudioSource.REMOTE_SUBMIX,
                    sampleRate,
                    channelMask,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize,
                )
            }
            r.startRecording()
            record = r
            val (read, write) = ParcelFileDescriptor.createPipe()
            pump = Thread({
                pump(r, write, chunk) { record === r }
                // Nobody reads any more (AARE closed the pipe without stop(), or went away): don't
                // keep recording, or the phone stays silent with nothing playing it anywhere.
                if (record === r) { Log.i(TAG, "capture pipe closed; stopping"); stop() }
            }, "aare-shell-audio").apply { start() }
            read
        } catch (e: Exception) {
            Log.w(TAG, "remote submix capture failed", e)
            stop()
            null
        }
    }

    /** An audio policy stream (startPolicy): the policy's recorder, pumped into a pipe. */
    private class PolicyStream(val handle: AudioPolicyCapture.Handle) {
        @Volatile var open = true
        var pump: Thread? = null
    }
    private val policies = HashMap<Int, PolicyStream>()
    private val policyLooper: Looper by lazy { HandlerThread("aare-shell-policy").apply { start() }.looper }

    override fun startPolicy(key: Int, sampleRate: Int, channels: Int, usages: IntArray): ParcelFileDescriptor? = asShell {
        try {
            openPolicy(key, sampleRate, channels, usages)
        } catch (e: Throwable) {
            Log.w(TAG, "audio policy as the shell failed", e)
            null
        }
    }

    /**
     * [startPolicy], throwing when the system refuses: the root helper ([SuAudioMain]) calls it
     * directly, to tell AARE why. Run as the process itself (see [asShell]).
     */
    internal fun openPolicy(key: Int, sampleRate: Int, channels: Int, usages: IntArray): ParcelFileDescriptor = synchronized(policies) {
        stopPolicyLocked(key)
        val ctx = shellContext()
        val handle = AudioPolicyCapture.open(ctx, shellAudioManager(ctx), usages, sampleRate, channels, policyLooper, recordContext = ctx)
        val stream = PolicyStream(handle)
        val (read, write) = ParcelFileDescriptor.createPipe()
        val chunk = sampleRate / 50 * channels * 2
        stream.pump = Thread({
            pump(handle.record, write, chunk) { stream.open }
            // As for the remote submix: a policy nobody reads keeps its sound off the phone's
            // speaker for good, so it goes with its reader.
            if (stream.open) synchronized(policies) {
                if (policies[key] === stream) { Log.i(TAG, "policy $key pipe closed; stopping"); stopPolicyLocked(key) }
            }
        }, "aare-shell-policy-$key").apply { start() }
        policies[key] = stream
        read
    }

    override fun stopPolicy(key: Int) = asShell { synchronized(policies) { stopPolicyLocked(key) } }

    /** The car's microphone for the phone's other apps (see [ShellMicInjector]). */
    private var mic: ShellMicInjector? = null
    private val micLock = Any()

    override fun startMicInjection(pcm: ParcelFileDescriptor, sampleRate: Int, channels: Int, listener: IShellMicListener): Boolean {
        // Read before clearing: the caller is AARE, whose own recordings aren't taken over.
        val caller = Binder.getCallingUid()
        return asShell { synchronized(micLock) {
            stopMicLocked()
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { pcm.close(); return@synchronized false }
            try {
                val ctx = shellContext()
                mic = ShellMicInjector.open(ctx, shellAudioManager(ctx), policyLooper, pcm, sampleRate, channels,
                    excludedUids = setOf(caller, Process.myUid()), listener = listener)
                true
            } catch (e: Throwable) {
                Log.w(TAG, "car mic injection as the shell failed", e)
                runCatching { pcm.close() }
                false
            }
        } }
    }

    override fun setMicInjecting(on: Boolean) = asShell {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) synchronized(micLock) { mic?.setInjecting(on) }
    }

    override fun stopMicInjection() = asShell { synchronized(micLock) { stopMicLocked() } }

    private fun stopMicLocked() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) mic?.close()
        mic = null
    }

    /**
     * Runs [block] as this process (the shell), not as the AARE call that brought us here: the
     * audio policy checks MODIFY_AUDIO_ROUTING with checkCallingOrSelfPermission, which would
     * otherwise check AARE's uid and refuse.
     */
    private inline fun <T> asShell(block: () -> T): T {
        val id = Binder.clearCallingIdentity()
        try { return block() } finally { Binder.restoreCallingIdentity(id) }
    }

    private fun stopPolicyLocked(key: Int) {
        val s = policies.remove(key) ?: return
        s.open = false
        runCatching { s.handle.record.stop() }
        s.pump?.takeIf { it !== Thread.currentThread() }?.join(500)
        s.handle.close()
    }

    /**
     * Copies [r] into [write] while [open]. The audio server hands over sound in bursts as big as
     * the record buffer, so a pump that wakes late loses a burst: heard as crackle in the car,
     * with no gap on the car's side. Hence audio priority, and a log line whenever sound got lost.
     */
    private fun pump(r: AudioRecord, write: ParcelFileDescriptor, chunk: Int, open: () -> Boolean) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO) }
            .onFailure { Log.w(TAG, "no audio priority for the capture", it) }
        val frameBytes = r.format.frameSizeInBytes
        val ts = AudioTimestamp()
        var read = 0L
        var lost = 0L
        var checkedAt = 0L
        val buf = ByteArray(chunk)
        FileOutputStream(write.fileDescriptor).use { out ->
            try {
                while (open()) {
                    val n = r.read(buf, 0, buf.size)
                    if (n < 0) break
                    if (n > 0) out.write(buf, 0, n)
                    read += n / frameBytes
                    // Captured by the server but never read, beyond what the buffer holds: lost.
                    val now = System.nanoTime()
                    if (now - checkedAt > 2_000_000_000L && r.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
                        checkedAt = now
                        val missing = ts.framePosition - read - r.bufferSizeInFrames
                        if (missing > lost + chunk / frameBytes) {
                            Log.w(TAG, "capture lost ${(missing - lost) * 1000 / r.sampleRate} ms of sound (buffer ${r.bufferSizeInFrames * 1000 / r.sampleRate} ms)")
                            lost = missing
                        }
                    }
                }
            } catch (_: Exception) {
                // AARE closed its end of the pipe
            }
        }
        write.close()
    }

    /** An AudioManager that speaks for the shell, as the uid holding MODIFY_AUDIO_ROUTING. */
    @SuppressLint("PrivateApi")
    private fun shellAudioManager(ctx: Context): AudioManager = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) HiddenApiBypass.addHiddenApiExemptions("Landroid/media/AudioManager;")
        AudioManager::class.java.getConstructor(Context::class.java).newInstance(ctx)
    }.getOrElse { ctx.getSystemService(AudioManager::class.java) }

    // Synchronized: AARE's call and the pump noticing its reader is gone can come together.
    @Synchronized
    override fun stop() {
        val r = record ?: return
        record = null
        runCatching { r.stop() }
        pump?.takeIf { it !== Thread.currentThread() }?.join(500)
        pump = null
        r.release()
    }

    override fun destroy() {
        stop()
        synchronized(policies) { policies.keys.toList().forEach(::stopPolicyLocked) }
        synchronized(micLock) { stopMicLocked() }
        exitProcess(0)
    }

    /** The system context of this (app_process) process. */
    @SuppressLint("PrivateApi")
    private fun systemContext(): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) HiddenApiBypass.addHiddenApiExemptions("Landroid/app/ActivityThread;")
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getMethod("currentActivityThread").invoke(null) ?: at.getMethod("systemMain").invoke(null)
        return at.getMethod("getSystemContext").invoke(thread) as Context
    }

    /**
     * A context that says "the shell", so the recording is attributed to the uid running it.
     * On Android 12+ [ShellAttributionContext] adds getAttributionSource(); it is loaded by name so
     * Android 10 never has to resolve AttributionSource (an API 31 class) while verifying us.
     */
    private fun shellContext(): Context {
        val base = context ?: systemContext()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                Class.forName("net.prototux.aare.audio.ShellAttributionContext")
                    .getConstructor(Context::class.java).newInstance(base) as Context
            }.getOrElse { ShellContext(base) }
        } else ShellContext(base)
    }

    open internal class ShellContext(base: Context) : ContextWrapper(base) {
        override fun getPackageName() = SHELL_PACKAGE
        override fun getOpPackageName() = SHELL_PACKAGE
        override fun getApplicationContext(): Context = this
    }

    private companion object {
        const val TAG = "AareShellAudio"
    }
}

private const val SHELL_PACKAGE = "com.android.shell"
private const val SHELL_UID = 2000

/**
 * Drops the su helper (uid 0) to the shell uid; any other uid is left as it is. Shizuku runs this
 * service as the shell (2000), which holds CAPTURE_AUDIO_OUTPUT and MODIFY_AUDIO_ROUTING; root
 * doesn't hold the first: it is checked against the recording uid, and being root isn't enough
 * (the audio policy's recorder is a remote-submix one too). Gid before uid; once dropped there's
 * no way back, which is fine: the helper only records audio from then on. Throws if refused.
 */
internal fun dropRootToShell() {
    if (Process.myUid() == 0) { Os.setgid(SHELL_UID); Os.setuid(SHELL_UID) }
}
