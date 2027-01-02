package net.prototux.aare.carplay.video

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/**
 * For a screen of [width] x [height]. The configuration is a whole description of the track, as in a
 * video file, and not just the decoder's part: that is what an iPhone sends, and all that was seen to work.
 */
internal class H265(private val width: Int, private val height: Int) : ScreenCodec {
    override fun configuration(data: ByteArray, offset: Int, length: Int): ByteArray? {
        val units = units(data, offset, length)
        val sets = PARAMETER_SETS.map { kind -> units.firstOrNull { data.kind(it) == kind }?.let { data.copyOfRange(it.first, it.last + 1) } ?: return null }
        val (vps, sps, pps) = sets
        val sequence = wholePictures(sps, SPS_PROFILE)
        val about = unescaped(sequence).takeIf { it.size >= SPS_PROFILE + PROFILE_BYTES } ?: return null
        return entry(decoder(about, listOf(wholePictures(vps, VPS_PROFILE), sequence, pps)))
    }

    /** Only the slices: the car takes the first unit for what the frame is, and a mark or parameters there for one it can't start with. */
    override fun frame(data: ByteArray, offset: Int, length: Int): ByteArray =
        data.withLengths(units(data, offset, length).filter { data.kind(it) < PARAMETER_SETS.first() })

    private fun entry(decoder: ByteArray) = box("hvc1") {
        write(ByteArray(6)); writeShort(-1)
        write(ByteArray(8)); writeInt(NORMAL_QUALITY); writeInt(NORMAL_QUALITY)
        writeShort(width); writeShort(height)
        writeInt(DPI_72); writeInt(DPI_72)
        writeInt(0); writeShort(1)
        // A text of 32 bytes, its length first.
        write(byteArrayOf(4) + "HEVC".toByteArray() + ByteArray(27))
        writeShort(24); writeShort(-1)
        write(box("hvcC") { write(decoder) })
        // BT.709, with the curve of a computer's screen.
        write(box("colr") { writeBytes("nclc"); writeShort(1); writeShort(13); writeShort(1) })
    }

    /** [about]: the sequence's parameters, which begin with the profile. AARE asks encoders for the main one only, so 8 bits and 4:2:0. */
    private fun decoder(about: ByteArray, sets: List<ByteArray>) = written {
        writeByte(1)
        write(about, SPS_PROFILE, PROFILE_BYTES)
        writeShort(0xF000); writeByte(0xFC)
        writeByte(0xFD); writeByte(0xF8); writeByte(0xF8)
        writeShort(0)
        val layers = (about[2].toInt() shr 1 and 7) + 1
        val nested = about[2].toInt() and 1
        writeByte(layers shl 3 or (nested shl 2) or 3) // lengths of 4 bytes
        writeByte(sets.size)
        for ((kind, set) in PARAMETER_SETS zip sets) { writeByte(0x80 or kind); writeShort(1); writeShort(set.size); write(set) }
    }

    /**
     * Says in a parameter [set] that its pictures are whole ones, not every other line. They always are,
     * but not every phone's encoder says so, and there are screens that stay black then.
     */
    private fun wholePictures(set: ByteArray, profile: Int): ByteArray {
        val plain = unescaped(set)
        val at = profile + FLAGS_IN_PROFILE
        if (at >= plain.size) return set
        plain[at] = (plain[at].toInt() or PROGRESSIVE or FRAMES_ONLY).toByte()
        return escaped(plain)
    }

    private fun box(name: String, content: DataOutputStream.() -> Unit): ByteArray {
        val inside = written(content)
        return written { writeInt(8 + inside.size); writeBytes(name); write(inside) }
    }

    private fun written(content: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).content() }.toByteArray()

    private fun ByteArray.kind(unit: IntRange) = this[unit.first].toInt() shr 1 and 0x3F

    internal companion object {
        /** Video, sequence and picture, in the order they belong in. Slices come before them, all else after. */
        private val PARAMETER_SETS = listOf(32, 33, 34)
        /** Where the profile begins in two of them, without [escaped]'s bytes. */
        private const val VPS_PROFILE = 6
        private const val SPS_PROFILE = 3
        private const val PROFILE_BYTES = 12
        private const val FLAGS_IN_PROFILE = 5
        private const val PROGRESSIVE = 0x80
        private const val FRAMES_ONLY = 0x10
        private const val NORMAL_QUALITY = 0x200
        private const val DPI_72 = 72 shl 16

        /** Without the threes that keep a unit's zeros from looking like a mark. */
        fun unescaped(unit: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(unit.size)
            var zeros = 0
            for (b in unit) {
                if (zeros >= 2 && b.toInt() == 3) { zeros = 0; continue }
                zeros = if (b.toInt() == 0) zeros + 1 else 0
                out.write(b.toInt())
            }
            return out.toByteArray()
        }

        fun escaped(plain: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(plain.size + 4)
            var zeros = 0
            for (b in plain) {
                if (zeros >= 2 && b in 0..3) { out.write(3); zeros = 0 }
                zeros = if (b.toInt() == 0) zeros + 1 else 0
                out.write(b.toInt())
            }
            return out.toByteArray()
        }
    }
}
