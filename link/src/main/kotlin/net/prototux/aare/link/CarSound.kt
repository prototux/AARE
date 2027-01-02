package net.prototux.aare.link

/** What a car's sound channel is for. AARE plays music on MEDIA and navigation voice on GUIDANCE. */
enum class SoundStream { MEDIA, GUIDANCE, SYSTEM_AUDIO, TELEPHONY }

/** PCM, 16 bits a sample. */
data class SoundFormat(val sampleRate: Int, val channels: Int)

/** One of the car's sound channels. A car can have two of a [stream]; the same object stands for a channel all along. */
interface CarSpeaker {
    val stream: SoundStream
    /** What the car wants to be sent, null while it hasn't said. */
    val format: SoundFormat?
    /** A playback is open in the car. */
    val started: Boolean
    /** Whether [sendPcm] would send a chunk now rather than drop it. */
    val hasRoom: Boolean
    /** How long ago the car's last playback on this channel was closed, in ms, whoever fed it; null before the first one was. */
    val idleMs: Long?
    /** Opens a playback in the car (call when sound starts). */
    fun startPlayback()
    /** Closes it (call after a short silence, so the car can go back to its own sound). */
    fun stopPlayback()
    /**
     * Sends a chunk, with 10 bytes free before [offset]. False, and the chunk is lost, when the car or
     * the link to it is too far behind: sound must stay in real time.
     */
    fun sendPcm(buf: ByteArray, offset: Int, length: Int, timestampUs: Long): Boolean

    // For the connection log.
    /** The car doesn't confirm what it takes. */
    val ackless: Boolean
    /** The car drops what it can't take by itself. */
    val dropsOverflow: Boolean
    /** How often the car ran out of sound to play. */
    val underflows: Int
    val droppedChunks: Long
    val streamSent: Int
    val streamAcks: Int
    /** Messages of this playback the car has confirmed: one confirmation may be for several. */
    val streamTaken: Int
    val maxUnacked: Int
    val maxAckGapMs: Long
}

/** Called on the connection's own thread. */
interface CarSpeakerListener {
    /** The car has set [speaker] up: it has a format. Can come again. */
    fun onReady(speaker: CarSpeaker)
    /** The car ran out of sound to play on it. */
    fun onUnderflow(speaker: CarSpeaker) {}
}

/** The car's microphone. */
interface CarMic {
    /** The car accepted the channel: the microphone can be asked for. */
    val opened: Boolean
    /** It is on: the car granted it, or just sends its sound. */
    val open: Boolean
    val format: SoundFormat?
    fun openMic()
    fun closeMic()
}

/** Called on the connection's own thread. */
interface CarMicListener {
    fun onMicOpened(ok: Boolean)
    /** PCM from the car (usually 16 kHz mono). */
    fun onMicData(data: ByteArray, offset: Int, length: Int, timestampUs: Long)
}

/** What AARE asks the car's sound for: [MUSIC] to itself, a [PROMPT] over whatever plays, or nothing any more. */
enum class FocusRequest { MUSIC, PROMPT, RELEASE }

/** Who may play, in the car's words. They are Android's audio focus, which cars use in their own ways. */
enum class FocusState {
    INVALID, GAIN, GAIN_TRANSIENT, LOSS, LOSS_TRANSIENT_CAN_DUCK, LOSS_TRANSIENT, GAIN_MEDIA_ONLY, GAIN_TRANSIENT_GUIDANCE_ONLY
}

/** The car's word on its sound: an answer, or [unsolicited], its own decision (the radio, a call). */
data class CarFocus(val state: FocusState, val unsolicited: Boolean)

/** Asks the car for its sound. */
fun interface CarSoundFocus {
    /** [afterSound]: behind the sound still on its way and the end of its playback, which the request mustn't overtake. */
    fun request(request: FocusRequest, afterSound: Boolean)
}
