package net.prototux.aare.carplay.video

import java.io.ByteArrayOutputStream

internal object H264 : ScreenCodec {
    private const val PARAMETERS = 7
    private const val PICTURE_PARAMETERS = 8
    private const val DELIMITER = 9

    override fun configuration(data: ByteArray, offset: Int, length: Int): ByteArray? {
        val units = units(data, offset, length)
        val sps = units.firstOrNull { data.kind(it) == PARAMETERS && it.size >= 4 } ?: return null
        val pps = units.firstOrNull { data.kind(it) == PICTURE_PARAMETERS } ?: return null
        return ByteArrayOutputStream().apply {
            write(1)
            // Profile, compatibility and level stand at the start of the parameters.
            write(data, sps.first + 1, 3)
            write(0xFF) // lengths of 4 bytes
            write(0xE1) // one set of each
            for ((i, unit) in listOf(sps, pps).withIndex()) {
                if (i == 1) write(1)
                write(unit.size ushr 8); write(unit.size)
                write(data, unit.first, unit.size)
            }
        }.toByteArray()
    }

    /** Without the parameters, which the car gets ahead of it. */
    override fun frame(data: ByteArray, offset: Int, length: Int): ByteArray =
        data.withLengths(units(data, offset, length).filter { data.kind(it) !in setOf(PARAMETERS, PICTURE_PARAMETERS, DELIMITER) })

    private fun ByteArray.kind(unit: IntRange) = this[unit.first].toInt() and 0x1F
}
