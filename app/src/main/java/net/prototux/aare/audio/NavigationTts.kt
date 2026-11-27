package net.prototux.aare.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import net.prototux.aare.DiagLog
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Turns the turn-by-turn instruction AARE already reads from a navigation app's notification into
 * PCM for the car's Android Auto guidance channel.
 *
 * This is the one part of the Android Auto audio split that needs no privileged audio policy: we
 * generate the words ourselves instead of capturing them. While they play we take phone audio focus
 * with MAY_DUCK. Waze asks for focus with `willPauseWhenDucked=true`, so its own voice stops (no
 * double speaking) and music can duck, just like the head unit does with its navigation channel.
 */
internal class NavigationTts(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var source: TtsGuidanceSource? = null
    private var lastSpoken: String? = null
    private var seq = 0
    private var focusRequest: AudioFocusRequest? = null
    private var focusListener: AudioManager.OnAudioFocusChangeListener? = null

    private val releaseFocus = Runnable { abandonFocus() }

    fun attach(source: TtsGuidanceSource?) {
        this.source = source
    }

    /** Same instruction on every notification refresh: say it once. */
    fun speak(text: String) {
        val words = text.trim()
        if (words.isEmpty() || words == lastSpoken) return
        lastSpoken = words
        pending = words
        requestFocus()
        val engine = tts
        if (engine != null && ready) flush(engine)
        else if (engine == null) {
            lateinit var created: TextToSpeech
            created = TextToSpeech(context) { status -> started(created, status) }
            tts = created
        }
    }

    /** Route ended or projection closed: let the phone's audio go back to normal. */
    fun reset() {
        pending = null
        lastSpoken = null
        main.removeCallbacks(releaseFocus)
        abandonFocus()
    }

    fun shutdown() {
        reset()
        val engine = tts
        tts = null
        ready = false
        engine?.let { runCatching { it.shutdown() } }
    }

    private fun started(engine: TextToSpeech, status: Int) {
        main.post {
            synchronized(this) {
                if (tts !== engine) return@post
                if (status != TextToSpeech.SUCCESS) {
                    Log.w(TAG, "text-to-speech unavailable for navigation voice")
                    tts = null
                    ready = false
                    runCatching { engine.shutdown() }
                    releaseFocus.run()
                    return@post
                }
                val locale = Locale.getDefault()
                val check = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (check == TextToSpeech.LANG_MISSING_DATA || check == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.w(TAG, "text-to-speech has no voice for $locale")
                    tts = null
                    ready = false
                    runCatching { engine.shutdown() }
                    releaseFocus.run()
                    return@post
                }
                engine.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                engine.setOnUtteranceProgressListener(utterances)
                ready = true
                pending?.let { flush(engine) }
            }
        }
    }

    private fun flush(engine: TextToSpeech) {
        val words = pending ?: return
        pending = null
        val id = "aare-nav-${++seq}"
        val result = runCatching {
            engine.synthesizeToFile(words, android.os.Bundle(), File(context.cacheDir, NAV_WAV), id)
        }.getOrDefault(TextToSpeech.ERROR)
        if (result != TextToSpeech.SUCCESS) {
            Log.w(TAG, "text-to-speech refused a navigation instruction")
            releaseFocus.run()
        }
    }

    @Suppress("DEPRECATION")
    private val utterances = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) = Unit
        override fun onDone(utteranceId: String?) = synthesized()
        override fun onError(utteranceId: String?) { synthesized() }
        override fun onStop(utteranceId: String?, interrupted: Boolean) { synthesized() }
    }

    private fun synthesized() {
        main.post {
            val wav = runCatching { readWav(File(context.cacheDir, NAV_WAV)) }.getOrNull()
            val ms = if (wav != null) source?.feed(wav.first, wav.second, wav.third) ?: 0 else 0
            if (ms > 0) {
                DiagLog.add("navigation voice: speaking instruction through the car's guidance channel (${ms} ms)")
                main.postDelayed(releaseFocus, (ms + 700L).coerceAtLeast(1000L))
            } else {
                Log.w(TAG, "navigation text-to-speech produced no audio")
                releaseFocus.run()
            }
        }
    }

    /** Waze pauses on a ducked focus loss; music lowers its volume. Freed after the prompt. */
    private fun requestFocus() {
        if (focusRequest != null || focusListener != null) {
            main.removeCallbacks(releaseFocus)
            return
        }
        val am = context.getSystemService(AudioManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener { }
                .build()
            if (am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) focusRequest = request
        } else {
            val listener = AudioManager.OnAudioFocusChangeListener { }
            @Suppress("DEPRECATION")
            if (am.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                focusListener = listener
        }
    }

    private fun abandonFocus() {
        val am = context.getSystemService(AudioManager::class.java)
        focusRequest?.let { request ->
            focusRequest = null
            runCatching { am?.abandonAudioFocusRequest(request) }
        }
        focusListener?.let { listener ->
            focusListener = null
            @Suppress("DEPRECATION") runCatching { am?.abandonAudioFocus(listener) }
        }
    }

    /** Android's TTS writes a 16-bit PCM WAV; only the data chunk is needed. */
    private fun readWav(file: File): Triple<ShortArray, Int, Int>? {
        val bytes = file.readBytes()
        if (bytes.size < 12 || String(bytes, 0, 4, Charsets.US_ASCII) != "RIFF" ||
            String(bytes, 8, 4, Charsets.US_ASCII) != "WAVE") return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var format = 0
        var channels = 0
        var rate = 0
        var bits = 0
        var dataAt = -1
        var dataLen = 0
        var at = 12
        while (at + 8 <= bytes.size) {
            val id = String(bytes, at, 4, Charsets.US_ASCII)
            val size = b.getInt(at + 4)
            val body = at + 8
            if (id == "fmt " && size >= 16 && body + 16 <= bytes.size) {
                format = b.getShort(body).toInt()
                channels = b.getShort(body + 2).toInt()
                rate = b.getInt(body + 4)
                bits = b.getShort(body + 14).toInt()
            } else if (id == "data") {
                dataAt = body
                dataLen = size
                break
            }
            at = body + size + (size and 1)
        }
        if (format != 1 || bits != 16 || channels < 1 || rate < 1 || dataAt < 0) return null
        val usable = minOf(dataLen, bytes.size - dataAt)
        val frames = usable / (2 * channels)
        if (frames == 0) return null
        val pcm = ShortArray(frames * channels) { i -> b.getShort(dataAt + i * 2) }
        return Triple(pcm, rate, channels)
    }

    private companion object {
        const val TAG = "NavigationTts"
        const val NAV_WAV = "aare-guidance.wav"
    }
}
