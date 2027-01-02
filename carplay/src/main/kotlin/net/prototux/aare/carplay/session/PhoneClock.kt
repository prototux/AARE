package net.prototux.aare.carplay.session

import java.nio.ByteBuffer

/**
 * The phone's clock, by which the car shows pictures and plays sound in time. Its origin doesn't
 * matter, but everything has to go by the same one: the answers here and the times of each picture.
 */
internal object PhoneClock {
    private const val SECOND = 1_000_000_000L
    private const val SIZE = 32
    private const val QUESTION = 0xD2
    private const val ANSWER = 0xD3

    /** [nanos] as the protocol writes times: seconds in the upper half, their fraction in the lower. */
    fun time(nanos: Long): Long = ((nanos / SECOND) shl 32) or (((nanos % SECOND) shl 32) / SECOND)

    /** The answer to the car's question [packet], which came at [arrived]; null for anything else. */
    fun answer(packet: ByteArray, length: Int, arrived: Long, now: Long): ByteArray? {
        if (length < SIZE || packet[1].toInt() and 0xFF != QUESTION) return null
        return ByteBuffer.allocate(SIZE)
            .put(packet[0]).put(ANSWER.toByte()).putShort(7).putInt(0)
            // When the car asked, in its own time.
            .put(packet, 24, 8)
            .putLong(time(arrived)).putLong(time(now))
            .array()
    }
}
