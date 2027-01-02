package net.prototux.aare.carplay.pairing

import java.io.ByteArrayOutputStream

/** The body of a pairing message: values by [Item], each at most 255 bytes long, longer ones in several pieces. */
internal class Items(private val values: Map<Int, ByteArray>) {
    constructor(vararg values: Pair<Int, ByteArray>) : this(linkedMapOf(*values))

    operator fun get(item: Int): ByteArray? = values[item]
    /** A value of one byte, such as the step or an error. */
    fun number(item: Int): Int? = values[item]?.singleOrNull()?.let { it.toInt() and 0xFF }

    fun encode(): ByteArray {
        val out = ByteArrayOutputStream()
        for ((item, value) in values) {
            var at = 0
            do {
                val n = minOf(LONGEST, value.size - at)
                out.write(item); out.write(n); out.write(value, at, n)
                at += n
            } while (at < value.size)
        }
        return out.toByteArray()
    }

    companion object {
        const val METHOD = 0
        const val IDENTIFIER = 1
        const val SALT = 2
        const val PUBLIC_KEY = 3
        const val PROOF = 4
        const val ENCRYPTED = 5
        const val STEP = 6
        const val ERROR = 7
        const val WAIT = 8
        const val SIGNATURE = 10
        private const val LONGEST = 255

        /** Null when it is cut off. */
        fun decode(b: ByteArray): Items? {
            val found = LinkedHashMap<Int, ByteArray>()
            var at = 0
            var last = -1
            var full = false
            while (at < b.size) {
                if (at + 2 > b.size) return null
                val item = b[at].toInt() and 0xFF
                val n = b[at + 1].toInt() and 0xFF
                if (at + 2 + n > b.size) return null
                val piece = b.copyOfRange(at + 2, at + 2 + n)
                // Only a full piece goes on: two short ones of the same kind are two values, and the first counts.
                if (item == last && full) found[item] = found.getValue(item) + piece else if (item !in found) found[item] = piece
                last = item; full = n == LONGEST
                at += 2 + n
            }
            return Items(found)
        }
    }
}
