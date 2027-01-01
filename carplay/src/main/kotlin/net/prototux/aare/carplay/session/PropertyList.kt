package net.prototux.aare.carplay.session

import java.io.ByteArrayOutputStream

/**
 * A binary property list, the form of nearly every request and answer: dictionaries, lists, text,
 * numbers, yes or no, and bytes. In Kotlin's own types; whole numbers are always [Long].
 */
internal object PropertyList {
    private val MAGIC = "bplist00".toByteArray()
    private const val TRAILER = 32
    private const val DEEPEST = 32
    /** More than any real one. An item can be used in many places, so a small list may unfold into a huge one. */
    private const val MOST_ITEMS = 100_000

    private class Item(val value: Any, val refs: IntArray = IntArray(0))

    // ------------------------------------------------------------------ writing

    fun encode(root: Map<String, Any>): ByteArray {
        // The root comes first: old receivers take the first item for it, whatever the end says.
        val items = ArrayList<Item>()
        number(root, items)
        val refSize = if (items.size <= 0xFF) 1 else 2
        require(items.size <= 0xFFFF) { "too many items" }

        val out = ByteArrayOutputStream()
        out.write(MAGIC)
        val offsets = items.map { item -> out.size().also { out.item(item, refSize) } }
        val table = out.size()
        offsets.forEach { out.number(it.toLong(), 4) }
        repeat(6) { out.write(0) }
        out.write(4); out.write(refSize)
        out.number(items.size.toLong(), 8); out.number(0, 8); out.number(table.toLong(), 8)
        return out.toByteArray()
    }

    private fun number(value: Any, items: ArrayList<Item>): Int {
        val at = items.size
        items += Item(value)
        val refs = when (value) {
            is Map<*, *> -> value.keys.map { number(it as String, items) } + value.values.map { number(it!!, items) }
            is List<*> -> value.map { number(it!!, items) }
            else -> return at
        }
        items[at] = Item(value, refs.toIntArray())
        return at
    }

    private fun ByteArrayOutputStream.item(item: Item, refSize: Int) {
        when (val v = item.value) {
            is Boolean -> write(if (v) 0x09 else 0x08)
            is Int -> whole(v.toLong())
            is Long -> whole(v)
            is Float -> { write(0x22); number(v.toRawBits().toLong(), 4) }
            is Double -> { write(0x23); number(v.toRawBits(), 8) }
            is ByteArray -> { head(0x40, v.size); write(v) }
            is String -> if (v.all { it.code < 0x80 }) { head(0x50, v.length); write(v.toByteArray(Charsets.US_ASCII)) } else { head(0x60, v.length); write(v.toByteArray(Charsets.UTF_16BE)) }
            is List<*> -> { head(0xA0, v.size); item.refs.forEach { number(it.toLong(), refSize) } }
            is Map<*, *> -> { head(0xD0, v.size); item.refs.forEach { number(it.toLong(), refSize) } }
            else -> throw IllegalArgumentException("no property list holds a ${v.javaClass.simpleName}")
        }
    }

    private fun ByteArrayOutputStream.head(kind: Int, count: Int) {
        if (count < 0xF) write(kind or count) else { write(kind or 0xF); whole(count.toLong()) }
    }

    /** In a size that stays positive for receivers that read the sign: 40000 takes four bytes, not two. */
    private fun ByteArrayOutputStream.whole(v: Long) = when (v) {
        in 0..Byte.MAX_VALUE -> { write(0x10); number(v, 1) }
        in 0..Short.MAX_VALUE -> { write(0x11); number(v, 2) }
        in 0..Int.MAX_VALUE -> { write(0x12); number(v, 4) }
        else -> { write(0x13); number(v, 8) }
    }

    private fun ByteArrayOutputStream.number(v: Long, size: Int) { for (i in size - 1 downTo 0) write((v ushr (8 * i)).toInt()) }

    // ------------------------------------------------------------------ reading

    /** The dictionary in [b], null when it isn't one or can't be read. */
    fun decode(b: ByteArray): Dict? = try { (Reader(b).root() as? Map<*, *>)?.let(::Dict) } catch (_: Unreadable) { null }

    private class Unreadable : Exception()

    private class Reader(private val b: ByteArray) {
        private val offsetSize: Int
        private val refSize: Int
        private val count: Int
        private val root: Int
        private val table: Int
        private var budget = MOST_ITEMS

        init {
            check(b.size >= MAGIC.size + TRAILER && MAGIC.indices.all { b[it] == MAGIC[it] })
            val t = b.size - TRAILER
            offsetSize = number(t + 6, 1).toInt(); refSize = number(t + 7, 1).toInt()
            count = small(number(t + 8, 8)); root = small(number(t + 16, 8)); table = small(number(t + 24, 8))
            check(offsetSize in 1..8 && refSize in 1..8 && table + count.toLong() * offsetSize <= t)
        }

        fun root(): Any? = item(root, 0)

        private fun check(ok: Boolean) { if (!ok) throw Unreadable() }
        private fun small(v: Long): Int { check(v in 0..b.size); return v.toInt() }

        private fun number(at: Int, size: Int): Long {
            check(at >= 0 && size >= 0 && at.toLong() + size <= b.size)
            var v = 0L
            // Of a number wider than 64 bits the low ones count.
            for (i in at until at + size) v = (v shl 8) or (b[i].toLong() and 0xFF)
            return v
        }

        private fun item(ref: Int, depth: Int): Any? {
            check(ref < count && depth < DEEPEST && --budget >= 0)
            val at = small(number(table + ref * offsetSize, offsetSize))
            val head = number(at, 1).toInt()
            val low = head and 0xF
            when (head ushr 4) {
                0x0 -> return when (low) { 8 -> false; 9 -> true; else -> null }
                0x1 -> { check(low <= 4); return number(at + 1, 1 shl low) }
                0x2 -> return when (low) { 2 -> Float.fromBits(number(at + 1, 4).toInt()).toDouble(); 3 -> Double.fromBits(number(at + 1, 8)); else -> throw Unreadable() }
                0x3 -> return Double.fromBits(number(at + 1, 8))
                0x8 -> return number(at + 1, low + 1)
            }
            var from = at + 1
            var n = low
            if (low == 0xF) {
                val size = number(from, 1).toInt()
                check(size ushr 4 == 1 && size and 0xF <= 3)
                n = small(number(from + 1, 1 shl (size and 0xF)))
                from += 1 + (1 shl (size and 0xF))
            }
            fun refs(skip: Int) = List(n) { small(number(from + (skip + it) * refSize, refSize)) }
            fun bytes(size: Long): Int { check(from + size <= b.size); return size.toInt() }
            return when (head ushr 4) {
                0x4 -> b.copyOfRange(from, from + bytes(n.toLong()))
                0x5 -> String(b, from, bytes(n.toLong()), Charsets.UTF_8)
                0x6 -> String(b, from, bytes(n * 2L), Charsets.UTF_16BE)
                0xA, 0xC -> refs(0).map { item(it, depth + 1) }
                0xD -> { val values = refs(n); refs(0).map { item(it, depth + 1) }.zip(values) { k, v -> k.toString() to item(v, depth + 1) }.toMap() }
                else -> throw Unreadable()
            }
        }
    }
}

/**
 * A dictionary a car sent. Old cars write numbers as text and yes or no as numbers, so each is
 * taken for what is asked. Null is missing, or something else entirely.
 */
internal class Dict(private val map: Map<*, *>) {
    operator fun contains(key: String) = key in map
    fun raw(key: String): Any? = map[key]
    fun string(key: String): String? = when (val v = map[key]) { is String -> v; is Long, is Double, is Boolean -> v.toString(); else -> null }
    fun long(key: String): Long? = number(map[key])
    fun int(key: String): Int? = long(key)?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()
    fun double(key: String): Double? = when (val v = map[key]) { is Double -> v; is String -> v.trim().toDoubleOrNull(); else -> number(v)?.toDouble() }
    fun bool(key: String): Boolean? = when (val v = map[key]) { is Boolean -> v; is String -> when (v.trim().lowercase()) { "true", "yes", "1" -> true; "false", "no", "0" -> false; else -> null }; else -> number(v)?.let { it != 0L } }
    fun bytes(key: String): ByteArray? = map[key] as? ByteArray
    fun dict(key: String): Dict? = (map[key] as? Map<*, *>)?.let(::Dict)
    fun dicts(key: String): List<Dict> = (map[key] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(::Dict) }
    fun strings(key: String): List<String> = (map[key] as? List<*>).orEmpty().filterIsInstance<String>()

    private fun number(v: Any?): Long? = when (v) {
        is Long -> v
        is Double -> v.takeIf { it.isFinite() }?.toLong()
        is Boolean -> if (v) 1 else 0
        is String -> v.trim().let { if (it.startsWith("0x", ignoreCase = true)) it.drop(2).toLongOrNull(16) else it.toLongOrNull() }
        else -> null
    }

    /** What is in it and of which kind, for the log: cars differ most in that. The values stay out. */
    fun shape(): String = map.entries.joinToString(", ", "{", "}") { (k, v) -> "$k ${shape(v)}" }

    private fun shape(v: Any?): String = when (v) {
        null -> "nothing"; is Map<*, *> -> Dict(v).shape(); is List<*> -> v.map(::shape).distinct().joinToString("|", "[", "]") + " x${v.size}"
        is ByteArray -> "${v.size} bytes"; is String -> "text"; is Long -> "number"; is Double -> "fraction"; is Boolean -> "yes/no"; else -> v.javaClass.simpleName
    }
}
