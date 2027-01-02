package net.prototux.aare.player

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import net.prototux.aare.DiagLog
import java.nio.ByteBuffer
import net.prototux.aare.link.pcm.PcmFormat

/**
 * AARE's video player for the car screen (media3 ExoPlayer).
 *
 * Its sound is converted to the car's media format inside the player (channel mix, then
 * resampling) and tapped there ([CarPlayerAudio]): the car plays it on its media channel while
 * the phone's own output is muted, so no screen capture is needed and the phone stays quiet. The
 * phone output keeps running (muted) because it is the player's clock: video frames follow it,
 * so picture and sound stay in step. What's tapped is ahead of the phone's output by its buffer,
 * which the car's own playback latency roughly cancels out; see the report for measuring it.
 */
@OptIn(UnstableApi::class)
object CarVideoPlayer {
    private const val TAG = "AareVideo"
    /** The car's media format when no car has said yet (the usual media channel format: 48 kHz stereo). */
    val DEFAULT_FORMAT = PcmFormat(48_000, 2)

    /**
     * Sound-to-picture sync in ms (the Videos player's setting), applied live. The picture follows
     * the player's clock, which is the phone's (muted) output: moving the clock moves the picture
     * against the sound the car plays. Positive: the clock runs ahead, so frames show earlier and
     * the sound comes later against them; negative: the picture waits for a sound that's late.
     */
    @Volatile var syncMs = 0

    fun create(context: Context): ExoPlayer {
        val format = CarPlayerAudio.mediaFormat ?: DEFAULT_FORMAT
        val renderers = object : DefaultRenderersFactory(context) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParameters: Boolean): AudioSink =
                object : ForwardingAudioSink(DefaultAudioSink.Builder(context).setAudioProcessors(carProcessors(format)).build()) {
                    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
                        val us = super.getCurrentPositionUs(sourceEnded)
                        return if (us == AudioSink.CURRENT_POSITION_NOT_SET) us else (us + syncMs * 1000L).coerceAtLeast(0L)
                    }
                }
        }
        val player = ExoPlayer.Builder(context, renderers).build()
        // Files with several soundtracks (Japanese and English...): the phone's language first.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(java.util.Locale.getDefault().language).build()
        // A movie, with audio focus: other apps' music pauses while it plays, and it pauses for a call.
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        player.addListener(object : Player.Listener {
            // The car shouldn't keep playing what was buffered before a pause.
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (!isPlaying) CarPlayerAudio.flush() }
            // Playing means play is on and nothing holds it back; buffering keeps the channel.
            override fun onEvents(p: Player, events: Player.Events) {
                CarPlayerAudio.setPlaying(p.playWhenReady && p.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                    p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE)
            }
            override fun onPlaybackSuppressionReasonChanged(reason: Int) {
                if (reason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS) DiagLog.add("car video: paused, another app (voice typing, a call...) has the phone's sound")
                else if (reason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) DiagLog.add("car video: the phone's sound is back, playing on")
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.w(TAG, "playback", error)
                DiagLog.add("car video: playback error ${error.errorCodeName}: ${error.message}")
            }
        })
        return player
    }

    /** Paused only because another app has the phone's audio focus for a while: play is still on. */
    fun heldBack(player: Player): Boolean =
        player.playWhenReady && player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS

    /**
     * Asks for the phone's audio focus again (dropping focus handling and turning it back on makes
     * the player request it anew, which takes it from the app holding it), so playback goes on.
     */
    fun retakeFocus(player: ExoPlayer) {
        val attrs = player.audioAttributes
        player.setAudioAttributes(attrs, false)
        player.setAudioAttributes(attrs, true)
        player.playWhenReady = true
        DiagLog.add("car video: play pressed while another app had the phone's sound: taking it back")
    }

    /** Down/up-mix to the car's channels, resample to its rate, then copy for the car. */
    private fun carProcessors(format: PcmFormat): Array<AudioProcessor> {
        val mix = ChannelMixingAudioProcessor()
        // Every input count needs a matrix, or the player refuses the track.
        for (inCh in 1..8) mix.putChannelMixingMatrix(ChannelMixingMatrix(inCh, format.channels, downmixCoefficients(inCh, format.channels)))
        val rate = SonicAudioProcessor().apply { setOutputSampleRateHz(format.rate) }
        val tee = TeeAudioProcessor(object : TeeAudioProcessor.AudioBufferSink {
            private var usable = false
            override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
                usable = sampleRateHz == format.rate && channelCount == format.channels && encoding == C.ENCODING_PCM_16BIT
                if (!usable) DiagLog.add("car video: sound is $sampleRateHz Hz x $channelCount (encoding $encoding), not the car's ${format.rate} Hz x ${format.channels}: not sent to the car")
                CarPlayerAudio.flush()
            }

            override fun handleBuffer(buffer: ByteBuffer) {
                if (!usable || !buffer.hasRemaining()) return
                val pcm = ByteArray(buffer.remaining())
                buffer.duplicate().get(pcm)
                CarPlayerAudio.push(pcm)
            }
        })
        return arrayOf(mix, rate, tee)
    }
}
