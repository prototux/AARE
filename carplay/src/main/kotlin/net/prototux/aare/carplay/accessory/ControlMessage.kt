package net.prototux.aare.carplay.accessory

import java.io.ByteArrayOutputStream

/** A value of a [ControlMessage], or of a group inside one. */
class Field(val id: Int, val value: ByteArray)

/** Fields by number. What a car leaves out or writes its own way reads as null, never as an error. */
open class Fields(val all: List<Field>) {
    private fun first(id: Int) = all.firstOrNull { it.id == id }?.value

    /** For a flag, whose presence is all it says. */
    fun has(id: Int): Boolean = all.any { it.id == id }
    fun bytes(id: Int): ByteArray? = first(id)
    fun u8(id: Int): Int? = first(id)?.takeIf { it.isNotEmpty() }?.let { u8(it, 0) }
    fun bool(id: Int): Boolean? = u8(id)?.let { it != 0 }
    fun u16(id: Int): Int? = first(id)?.takeIf { it.size >= 2 }?.let { u16(it, 0) }
    fun u32(id: Int): Long? = first(id)?.takeIf { it.size >= 4 }?.let { (u16(it, 0).toLong() shl 16) or u16(it, 2).toLong() }
    /** Without the zeros that end it: cars add one, or fill a fixed width with them. */
    fun string(id: Int): String? = first(id)?.text()
    fun strings(id: Int): List<String> = all.filter { it.id == id }.map { it.value.text() }
    /** A list of numbers: in one field behind each other, or the field repeated. */
    fun u16s(id: Int): List<Int> = all.filter { it.id == id }.flatMap { f -> (0..f.value.size - 2 step 2).map { u16(f.value, it) } }
    fun group(id: Int): Fields? = first(id)?.let { Fields(read(it, 0)) }
    fun groups(id: Int): List<Fields> = all.filter { it.id == id }.map { Fields(read(it.value, 0)) }

    internal companion object {
        private fun ByteArray.text(): String = String(this, 0, indexOf(0).let { if (it < 0) size else it }, Charsets.UTF_8)

        /** As far as [b] makes sense from [from] on. */
        fun read(b: ByteArray, from: Int): List<Field> {
            val fields = ArrayList<Field>()
            var at = from
            while (at + 4 <= b.size) {
                val length = u16(b, at)
                if (length < 4 || at + length > b.size) break
                fields += Field(u16(b, at + 2), b.copyOfRange(at + 4, at + length))
                at += length
            }
            return fields
        }
    }
}

/** What the phone and the car say to each other on the accessory link: an [id] (see [Messages]) and its fields. */
class ControlMessage(val id: Int, fields: List<Field> = emptyList()) : Fields(fields) {
    fun encode(): ByteArray {
        val body = encode(all)
        return ByteArrayOutputStream(HEADER + body.size).also { o -> o.u16(START); o.u16(HEADER + body.size); o.u16(id); o.write(body) }.toByteArray()
    }

    override fun toString() = "%04X".format(id)

    companion object {
        internal const val START = 0x4040
        internal const val HEADER = 6

        private fun encode(fields: List<Field>): ByteArray = ByteArrayOutputStream().also { o ->
            for (f in fields) { o.u16(f.value.size + 4); o.u16(f.id); o.write(f.value) }
        }.toByteArray()

        fun of(id: Int, fill: Builder.() -> Unit = {}) = ControlMessage(id, Builder().apply(fill).fields)
    }

    class Builder internal constructor() {
        internal val fields = ArrayList<Field>()

        fun flag(id: Int) = bytes(id, ByteArray(0))
        fun bytes(id: Int, v: ByteArray) { fields += Field(id, v) }
        fun u8(id: Int, v: Int) = bytes(id, byteArrayOf(v.toByte()))
        fun bool(id: Int, v: Boolean) = u8(id, if (v) 1 else 0)
        fun u16(id: Int, v: Int) = bytes(id, byteArrayOf((v ushr 8).toByte(), v.toByte()))
        /** Below zero too. */
        fun s16(id: Int, v: Int) = u16(id, v)
        fun u32(id: Int, v: Long) = bytes(id, ByteArray(4) { (v ushr (24 - 8 * it)).toByte() })
        fun u16s(id: Int, v: List<Int>) = bytes(id, ByteArray(v.size * 2) { (v[it / 2] ushr (8 - it % 2 * 8)).toByte() })
        fun u64(id: Int, v: Long) = bytes(id, ByteArray(8) { (v ushr (56 - 8 * it)).toByte() })
        fun string(id: Int, v: String) = bytes(id, v.toByteArray() + 0)
        fun group(id: Int, fill: Builder.() -> Unit) = bytes(id, encode(Builder().apply(fill).fields))
    }
}

/** Puts the control messages of a link back together: one can take several packets, and a packet hold several. */
internal class MessageReader {
    private var held = ByteArray(0)

    fun read(payload: ByteArray): List<ControlMessage> {
        val b = held + payload
        val found = ArrayList<ControlMessage>()
        var at = 0
        while (at + ControlMessage.HEADER <= b.size) {
            val length = u16(b, at + 2)
            if (u16(b, at) != ControlMessage.START || length < ControlMessage.HEADER) { at++; continue }
            if (at + length > b.size) break
            found += ControlMessage(u16(b, at + 4), Fields.read(b.copyOfRange(at, at + length), ControlMessage.HEADER))
            at += length
        }
        held = b.copyOfRange(at, b.size)
        return found
    }

    fun clear() { held = ByteArray(0) }
}
