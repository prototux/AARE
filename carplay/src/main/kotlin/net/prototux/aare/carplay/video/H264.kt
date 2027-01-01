package net.prototux.aare.carplay.video

import java.io.ByteArrayOutputStream

/** What an encoder makes, in the form the car reads: each unit with its length in front instead of a mark between them. */
internal object H264 {
    private const val PARAMETERS = 7
    private const val PICTURE_PARAMETERS = 8
    private const val DELIMITER = 9

    /** The decoder's configuration, from the encoder's. Null when that isn't one. */
    fun configuration(data: ByteArray, offset: Int = 0, length: Int = data.size): ByteArray? {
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

    /** A frame's units. Without the parameters, which the car gets ahead of it. Empty when nothing is left to show. */
    fun frame(data: ByteArray, offset: Int = 0, length: Int = data.size): ByteArray {
        val units = units(data, offset, length).filter { data.kind(it) !in setOf(PARAMETERS, PICTURE_PARAMETERS, DELIMITER) }
        val out = ByteArray(units.sumOf { 4 + it.size })
        var at = 0
        for (unit in units) {
            val size = unit.size
            for (i in 0 until 4) out[at + i] = (size ushr (24 - 8 * i)).toByte()
            data.copyInto(out, at + 4, unit.first, unit.last + 1)
            at += 4 + size
        }
        return out
    }

    private fun ByteArray.kind(unit: IntRange) = this[unit.first].toInt() and 0x1F

    private val IntRange.size get() = last - first + 1

    /** Where the units are, between the marks (two or three zeros and a one). */
    private fun units(b: ByteArray, offset: Int, length: Int): List<IntRange> {
        val end = offset + length
        val found = ArrayList<IntRange>()
        var start = -1
        fun close(at: Int) {
            if (start < 0) return
            // A unit never ends with a zero: those belong to the next mark.
            var last = at - 1
            while (last >= start && b[last].toInt() == 0) last--
            if (last >= start) found += start..last
        }
        var i = offset
        while (i + 2 < end) {
            when {
                b[i + 2] > 1 || b[i + 2] < 0 -> i += 3
                b[i].toInt() == 0 && b[i + 1].toInt() == 0 && b[i + 2].toInt() == 1 -> { close(i); start = i + 3; i += 3 }
                else -> i++
            }
        }
        close(end)
        return found
    }
}
