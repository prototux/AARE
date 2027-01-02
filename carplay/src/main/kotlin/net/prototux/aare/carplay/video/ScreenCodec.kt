package net.prototux.aare.carplay.video

/** One of the picture's codecs: turns what an encoder makes into what the car reads. */
internal interface ScreenCodec {
    /** What the car's decoder needs to start, from the encoder's own. Null when that isn't one. */
    fun configuration(data: ByteArray, offset: Int = 0, length: Int = data.size): ByteArray?

    /** A frame's units, each with its length in front instead of a mark between them. Empty when nothing is left to show. */
    fun frame(data: ByteArray, offset: Int = 0, length: Int = data.size): ByteArray
}

internal val IntRange.size get() = last - first + 1

internal fun ByteArray.withLengths(units: List<IntRange>): ByteArray {
    val out = ByteArray(units.sumOf { 4 + it.size })
    var at = 0
    for (unit in units) {
        val size = unit.size
        for (i in 0 until 4) out[at + i] = (size ushr (24 - 8 * i)).toByte()
        copyInto(out, at + 4, unit.first, unit.last + 1)
        at += 4 + size
    }
    return out
}

/** Where the units are, between the marks (two or three zeros and a one). */
internal fun units(b: ByteArray, offset: Int, length: Int): List<IntRange> {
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
