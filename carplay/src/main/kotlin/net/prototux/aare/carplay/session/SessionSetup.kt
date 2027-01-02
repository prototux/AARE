package net.prototux.aare.carplay.session

import java.security.SecureRandom
import java.util.UUID
import net.prototux.aare.carplay.sound.CarSoundOffer
import net.prototux.aare.carplay.sound.SoundPackets
import net.prototux.aare.carplay.sound.SoundUse
import net.prototux.aare.link.SoundFormat

/** Who the phone says it is. Cars only know one maker's phones, and some check that the versions belong together. */
class PhoneDescription(
    val name: String,
    /** Its real Bluetooth address: some cars turn down any other. */
    val bluetoothAddress: String,
    val wifiAddress: String,
    val model: String = "iPhone14,2",
    val system: String = "iPhone OS",
    val systemVersion: String = "15.0.2",
    val systemBuild: String = "19A404",
    val senderVersion: String = "566.25.21",
)

/** The requests that open a session, its screen and its sound ("SETUP"), and what the car answers. */
internal object SessionSetup {
    /**
     * [clockPort] is where the phone answers questions about its clock ([PhoneClock]). [features] are
     * those the phone has: some cars refuse the screen without the right ones, one leaves when there
     * are any. Without [paired] the car is told that nothing is encrypted.
     */
    fun session(phone: PhoneDescription, clockPort: Int, features: List<String>, paired: Boolean = true): Map<String, Any> = mapOf(
        "deviceID" to phone.bluetoothAddress,
        "macAddress" to phone.wifiAddress,
        "name" to phone.name,
        "model" to phone.model,
        "osName" to phone.system,
        "osVersion" to phone.systemVersion,
        "osBuildVersion" to phone.systemBuild,
        "sourceVersion" to phone.senderVersion,
        "sessionUUID" to newId(),
        "sessionCorrelationUUID" to newId(),
        "timingPort" to clockPort,
        "features" to features,
        "keepAliveLowPower" to true,
        "statsCollectionEnabled" to false,
        "updateSessionRequest" to false,
        "isScreenMirroringSession" to false,
    ) + if (paired) emptyMap() else mapOf("et" to NO_ENCRYPTION)

    private const val NO_ENCRYPTION = 1

    private fun newId() = UUID.randomUUID().toString().uppercase()

    class Session(
        /** Where the phone connects to hear the car's requests. */
        val eventPort: Int,
        /** Where the car waits for a sign of life, null if it doesn't. */
        val keepAlivePort: Int?,
        /** The features both have. */
        val features: List<String>,
    )

    /** Null when there is nowhere to hear the car: no session without that. */
    fun session(answer: Dict): Session? =
        answer.port("eventPort")?.let { Session(it, answer.port("keepAlivePort"), answer.strings("enabledFeatures")) }

    /** A screen's stream. [stream] is its number, of which its key is made. */
    fun screen(display: CarDisplay, stream: Long, latencyMs: Int = 100): Map<String, Any> = mapOf(
        "streams" to listOf(
            buildMap {
                put("type", typeOf(display))
                put("streamConnectionID", stream)
                put("latencyMs", latencyMs)
                display.id?.let { put("uuid", it) }
            },
        ),
    )

    /** Where the car takes the picture for [display], null when it gives no place. */
    fun screenPort(display: CarDisplay, answer: Dict): Int? = answer.stream(typeOf(display))?.port("dataPort")

    /** A sound stream, in [format]. With [microphonePort], where the phone listens, the car's microphone is part of it. */
    fun sound(offer: CarSoundOffer, use: SoundUse, format: SoundFormat, stream: Long, microphonePort: Int? = null): Map<String, Any> = mapOf(
        "streams" to listOf(
            buildMap {
                put("type", use.stream)
                put("audioType", offer.title(use))
                put("audioFormat", 1L shl CarSoundOffer.bit(format))
                put("audioLatencyMs", offer.latencyMs(use))
                put("streamConnectionID", stream)
                // One car played nothing without it.
                put("spf", SoundPackets.SAMPLES)
                put("input", microphonePort != null)
                microphonePort?.let { put("dataPort", it) }
                put("supportsRTPPacketRedundancy", false)
                put("supportsHighAccuracyTimestamps", false)
            },
        ),
    )

    /** Where the car takes a stream's packets, and those that keep it in time. */
    class SoundPorts(val data: Int, val sync: Int?)

    fun soundPorts(use: SoundUse, answer: Dict): SoundPorts? =
        answer.stream(use.stream)?.let { s -> s.port("dataPort")?.let { SoundPorts(it, s.port("controlPort")) } }

    /** Ends one stream ("TEARDOWN"). Without any, the same request ends the session. */
    fun end(use: SoundUse, offer: CarSoundOffer, stream: Long): Map<String, Any> =
        mapOf("streams" to listOf(mapOf("type" to use.stream, "audioType" to offer.title(use), "streamConnectionID" to stream)))

    private fun Dict.stream(type: Int): Dict? = dicts("streams").let { all -> all.firstOrNull { it.int("type") == type } ?: all.singleOrNull() }

    private fun typeOf(display: CarDisplay) = if (display.cluster) CLUSTER_STREAM else SCREEN_STREAM

    /** A new stream's number. Never negative and below 2^53, or some cars make another key of it than the phone. */
    fun newStream(random: SecureRandom): Long = (random.nextLong() ushr 11).coerceAtLeast(1)

    private fun Dict.port(key: String): Int? = int(key)?.takeIf { it in 1..0xFFFF }

    private const val SCREEN_STREAM = 110
    private const val CLUSTER_STREAM = 111
}
