package net.prototux.aare.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import androidx.annotation.RequiresApi
import net.prototux.aare.DiagLog
import net.prototux.aare.privileged.Privileged

/**
 * Keeps the sound of every app on the chosen [output] for one drive, when Android would rather use
 * another one that's connected ([SoundOutput.hold]). Only the shell may say so, so it needs Shizuku
 * or root ([ShellOutput]), and Android 11; without them Android picks. Android keeps the choice until
 * it's taken back, so a note of it is saved first, for [recover] after a drive that never ended.
 */
internal class ForcedOutput(private val context: Context, private val output: SoundOutput) {
    private val am = context.getSystemService(AudioManager::class.java)
    private val thread = HandlerThread("aare-sound-output").apply { start() }
    // Everything below runs on this thread: starting the helper waits for it.
    private val handler = Handler(thread.looper)
    private var service: IShellAudio? = null
    private var helper: AudioHelper? = null
    /** Android has been told, by this session. */
    private var holding = false
    /** What the log said last, to say it once. */
    private var said: String? = null

    private val devices = object : AudioDeviceCallback() {
        // Called with what's connected already, too.
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = update()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = update()
    }

    fun start() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) { thread.quitSafely(); return }
        synchronized(lock) { current = this }
        am.registerAudioDeviceCallback(devices, handler)
    }

    fun stop() {
        handler.post {
            am.unregisterAudioDeviceCallback(devices)
            letGo()
            synchronized(lock) { if (current === this) current = null }
            thread.quitSafely()
        }
    }

    private fun update() {
        val types = output.hold(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapTo(HashSet()) { it.type }) ?: return letGo()
        val s = service ?: acquire() ?: return say("Android picks the output: keeping the sound on the ${output.id} needs Shizuku or root")
        synchronized(lock) {
            if (current !== this) return
            val leftOver = !holding && state(context).getBoolean(KEY_HELD, false)
            // Written before, and at once: AARE may be killed right after.
            state(context).edit().putBoolean(KEY_HELD, true).commit()
            val refused = runCatching { s.holdOutput(types.toIntArray(), leftOver) }.getOrElse {
                // What it told Android stays: the next change, or the session's end, starts a new one for it.
                Log.w(TAG, "holdOutput", it)
                giveBackHelper()
                return say("the helper stopped")
            }
            holding = refused == null
            if (!holding) state(context).edit().remove(KEY_HELD).apply()
            say(if (holding) "kept on the ${output.id} (${helper?.name})" else "can't keep it on the ${output.id}: $refused")
        }
    }

    private fun acquire(): IShellAudio? {
        val h = helper(context) ?: return null
        val s = h.acquire(context) ?: return null
        helper = h
        service = s
        return s
    }

    /** Gives the choice back to Android, unless a newer session made its own. */
    private fun letGo() {
        said = null
        val knows = service != null
        val s = service ?: (if (holding) acquire() else null) ?: return
        synchronized(lock) {
            if (holding && current === this && !release(context, s, leftOver = !knows)) Log.w(TAG, "the output stays held until the next start")
        }
        holding = false
        giveBackHelper()
    }

    private fun giveBackHelper() {
        service?.let { helper?.release(it) }
        service = null
        helper = null
    }

    private fun say(what: String) {
        if (what == said) return
        said = what
        DiagLog.add("sound output: $what")
    }

    companion object {
        private const val TAG = "AareSoundOutput"
        private const val KEY_HELD = "held"
        private val lock = Any()
        /** The newest session's: an older one that ends later must not undo its choice. */
        private var current: ForcedOutput? = null

        /** Takes back what a drive that never ended left behind. Off the main thread: it may start the helper. */
        fun recover(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !state(context).getBoolean(KEY_HELD, false)) return
            val h = helper(context) ?: return
            val s = h.acquire(context) ?: return
            synchronized(lock) {
                if (current == null && release(context, s, leftOver = true)) DiagLog.add("sound output: left on one output by an earlier drive, given back to Android")
            }
            h.release(s)
        }

        private fun release(context: Context, s: IShellAudio, leftOver: Boolean): Boolean {
            val done = runCatching { s.releaseOutput(leftOver) }.onFailure { Log.w(TAG, "releaseOutput", it) }.isSuccess
            if (done) state(context).edit().remove(KEY_HELD).apply()
            return done
        }

        private fun helper(context: Context): AudioHelper? = Privileged.now(context).let {
            when {
                it.shellAudioHelper -> ShellAudio
                it.audioRoot -> RootAudio
                else -> null
            }
        }

        private fun state(context: Context): SharedPreferences =
            context.applicationContext.getSharedPreferences("sound_output", Context.MODE_PRIVATE)
    }
}

/**
 * The shell's side of [ForcedOutput], in the audio helper: a preferred device for the kinds of sound
 * a drive has (music, navigation voice, the assistant). Calls are left alone. A choice another app
 * made is kept, and only AARE's own is taken back.
 */
@RequiresApi(Build.VERSION_CODES.R)
internal class ShellOutput(private val am: AudioManager) {
    private val strategyClass = Class.forName("android.media.audiopolicy.AudioProductStrategy")
    private val deviceClass = Class.forName("android.media.AudioDeviceAttributes")
    private val getPreferred = AudioManager::class.java.getMethod("getPreferredDeviceForStrategy", strategyClass)
    private val setPreferred = AudioManager::class.java.getMethod("setPreferredDeviceForStrategy", strategyClass, deviceClass)
    private val removePreferred = AudioManager::class.java.getMethod("removePreferredDeviceForStrategy", strategyClass)

    /** The phone's routing groups for [USAGES]: often one, some phones route navigation apart. */
    private val strategies: List<Any> by lazy {
        val all = AudioManager::class.java.getMethod("getAudioProductStrategies").invoke(null) as List<*>
        val supports = strategyClass.getMethod("supportsAudioAttributes", android.media.AudioAttributes::class.java)
        USAGES.mapNotNull { usage ->
            val sound = android.media.AudioAttributes.Builder().setUsage(usage).build()
            all.firstOrNull { supports.invoke(it, sound) == true }
        }.distinct()
    }
    private val held = HashSet<Any>()

    /** Null when it worked, else why not. [leftOver]: a choice found is AARE's, from a helper that was killed. */
    fun hold(types: IntArray, leftOver: Boolean): String? {
        val device = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { it.type in types }.minByOrNull { types.indexOf(it.type) }
            ?: return "it isn't connected"
        val target = deviceClass.getConstructor(AudioDeviceInfo::class.java).newInstance(device)
        for (s in strategies) {
            if (s !in held && !leftOver && getPreferred.invoke(am, s) != null) { release(false); return "another app chose the output" }
            if (setPreferred.invoke(am, s, target) != true) { release(false); return "Android refused" }
            held += s
        }
        return null
    }

    fun release(leftOver: Boolean) {
        for (s in if (leftOver) strategies else held.toList()) if (getPreferred.invoke(am, s) != null) removePreferred.invoke(am, s)
        held.clear()
    }

    private companion object {
        val USAGES = listOf(android.media.AudioAttributes.USAGE_MEDIA, android.media.AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
            android.media.AudioAttributes.USAGE_ASSISTANT)
    }
}
