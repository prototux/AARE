package net.prototux.aare.carplay.session

import java.security.SecureRandom
import java.util.UUID

/** Who the phone says it is. Cars only know one maker's phones, and some check that the versions belong together. */
internal class PhoneDescription(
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

/** The requests that open a session and its screen ("SETUP"), and what the car answers. */
internal object SessionSetup {
    /**
     * [clockPort] is where the phone answers questions about its clock ([PhoneClock]). [features] are
     * those the phone has: some cars refuse the screen without the right ones, one leaves when there
     * are any.
     */
    fun session(phone: PhoneDescription, clockPort: Int, features: List<String>): Map<String, Any> = mapOf(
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
    )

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
    fun screenPort(display: CarDisplay, answer: Dict): Int? =
        answer.dicts("streams").let { all -> all.firstOrNull { it.int("type") == typeOf(display) } ?: all.singleOrNull() }?.port("dataPort")

    private fun typeOf(display: CarDisplay) = if (display.cluster) CLUSTER_STREAM else SCREEN_STREAM

    /** A new stream's number. Never negative and below 2^53, or some cars make another key of it than the phone. */
    fun newStream(random: SecureRandom): Long = (random.nextLong() ushr 11).coerceAtLeast(1)

    private fun Dict.port(key: String): Int? = int(key)?.takeIf { it in 1..0xFFFF }

    private const val SCREEN_STREAM = 110
    private const val CLUSTER_STREAM = 111
}
