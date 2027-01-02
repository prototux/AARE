package net.prototux.aare.carplay.input

/**
 * What an input device says about its own reports: which bits mean what. It is USB's format for
 * keyboards and the like, and cars describe their touchscreens, knobs and buttons in it.
 *
 * A usage, what something is for, is written as its page and number in one: 0x0D0042.
 */
internal class ReportDescriptor private constructor(val fields: List<Field>, private val hasIds: Boolean) {
    /** One value in a report. */
    class Field(
        val reportId: Int,
        val offset: Int,
        val bits: Int,
        val usage: Int,
        /** The number of fields for the same before it in this report: a second finger has a second X. */
        val nth: Int,
        val min: Int,
        val max: Int,
        /** How far it moved, rather than where it is. */
        val relative: Boolean,
        /** The value picks one of these, and nothing when it's none of them. Null for a plain value. */
        val choices: List<Int>?,
        /** The kind of device this part of it says it is. */
        val application: Int,
    )

    /** [value] is null when the report says "nothing" there, which is how many devices let go of a button. */
    class Reading(val field: Field, val usage: Int, val value: Int?)

    fun field(usage: Int): Field? = fields.firstOrNull { it.usage == usage }

    /** What [report] says, for every field of its kind. Nothing at all when it is of no known kind, or too short. */
    fun read(report: ByteArray): List<Reading> {
        if (report.isEmpty()) return emptyList()
        val id = if (hasIds) report[0].toInt() and 0xFF else 0
        val start = if (hasIds) 8 else 0
        return fields.mapNotNull { f ->
            if (f.reportId != id || start + f.offset + f.bits > report.size * 8) return@mapNotNull null
            val v = value(report, start + f.offset, f.bits, signed = f.min < 0)
            when {
                // Outside of its own range a value means "nothing".
                v !in f.min..f.max -> Reading(f, f.usage, null)
                f.choices == null -> Reading(f, f.usage, v.toInt())
                else -> f.choices.getOrNull((v - f.min).toInt())?.takeIf { it and 0xFFFF != 0 }?.let { Reading(f, it, 1) } ?: Reading(f, f.usage, null)
            }
        }
    }

    companion object {
        private const val LONGEST = 4096
        private const val MOST_FIELDS = 1024

        private fun value(b: ByteArray, at: Int, bits: Int, signed: Boolean): Long {
            var v = 0L
            for (i in 0 until bits) if (b[(at + i) ushr 3].toInt() ushr ((at + i) and 7) and 1 != 0) v = v or (1L shl i)
            return if (signed && v ushr (bits - 1) and 1 != 0L) v - (1L shl bits) else v
        }

        private data class Globals(val page: Int = 0, val min: Int = 0, val max: Int = 0, val unsignedMax: Long = 0, val bits: Int = 0, val count: Int = 0, val reportId: Int = 0)

        /** Null when it makes no sense. It comes from the car, so nothing in it is taken for granted. */
        fun parse(b: ByteArray): ReportDescriptor? {
            if (b.size > LONGEST) return null
            val fields = ArrayList<Field>()
            val offsets = HashMap<Int, Int>()
            val seen = HashMap<Pair<Int, Int>, Int>()
            val collections = ArrayList<Int>()
            val saved = ArrayList<Globals>()
            var g = Globals()
            var usages = ArrayList<Int>()
            var from: Int? = null
            var hasIds = false
            var at = 0
            while (at < b.size) {
                val head = b[at].toInt() and 0xFF
                if (head == LONG_ITEM) { at += 3 + (b.getOrNull(at + 1)?.toInt()?.and(0xFF) ?: return null); continue }
                val size = (head and 3).let { if (it == 3) 4 else it }
                if (at + 1 + size > b.size) return null
                var unsigned = 0L
                for (i in 0 until size) unsigned = unsigned or ((b[at + 1 + i].toLong() and 0xFF) shl (8 * i))
                val signed = if (size in 1..3 && unsigned ushr (size * 8 - 1) != 0L) (unsigned - (1L shl (size * 8))).toInt() else unsigned.toInt()
                val n = unsigned.toInt()
                at += 1 + size
                // A usage of four bytes names its page itself.
                val usage = if (size == 4) n else (g.page shl 16) or (n and 0xFFFF)
                when (head and 0xFC) {
                    USAGE_PAGE -> g = g.copy(page = n and 0xFFFF)
                    LOGICAL_MIN -> g = g.copy(min = signed)
                    LOGICAL_MAX -> g = g.copy(max = signed, unsignedMax = unsigned)
                    REPORT_SIZE -> g = g.copy(bits = n)
                    REPORT_COUNT -> g = g.copy(count = n)
                    REPORT_ID -> { g = g.copy(reportId = n and 0xFF); hasIds = true }
                    PUSH -> if (saved.size < 16) saved += g else return null
                    POP -> g = saved.removeLastOrNull() ?: return null
                    USAGE -> usages += usage
                    USAGE_MIN -> from = usage
                    USAGE_MAX -> { val first = from ?: return null; if (usage - first !in 0 until MOST_FIELDS) return null; usages.addAll(first..usage); from = null }
                    COLLECTION -> { collections += if (n == APPLICATION) usages.firstOrNull() ?: 0 else collections.lastOrNull() ?: 0; usages = ArrayList() }
                    END_COLLECTION -> { collections.removeLastOrNull() ?: return null; usages = ArrayList() }
                    OUTPUT, FEATURE -> { usages = ArrayList(); from = null }
                    INPUT -> {
                        if (g.bits !in 0..256 || g.count !in 0..MOST_FIELDS) return null
                        val start = offsets[g.reportId] ?: 0
                        offsets[g.reportId] = start + g.bits * g.count
                        // The largest value of a range that starts at 0 is often written without room for its sign.
                        val max = if (g.min >= 0 && g.max < 0) g.unsignedMax.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else g.max
                        val constant = n and 1 != 0
                        val isList = n and 2 == 0
                        if (!constant && g.bits in 1..32 && max > g.min && usages.isNotEmpty()) repeat(g.count) { i ->
                            val what = if (isList) 0 else usages.getOrElse(i) { usages.last() }
                            val nth = seen.merge(g.reportId to what, 1, Int::plus)!! - 1
                            fields += Field(g.reportId, start + i * g.bits, g.bits, what, nth, g.min, max, n and 4 != 0, if (isList) usages.toList() else null, collections.lastOrNull() ?: 0)
                        }
                        if (fields.size > MOST_FIELDS) return null
                        usages = ArrayList(); from = null
                    }
                }
            }
            return ReportDescriptor(fields, hasIds).takeIf { fields.isNotEmpty() }
        }

        private const val LONG_ITEM = 0xFE
        private const val USAGE_PAGE = 0x04
        private const val LOGICAL_MIN = 0x14
        private const val LOGICAL_MAX = 0x24
        private const val REPORT_SIZE = 0x74
        private const val REPORT_ID = 0x84
        private const val REPORT_COUNT = 0x94
        private const val PUSH = 0xA4
        private const val POP = 0xB4
        private const val USAGE = 0x08
        private const val USAGE_MIN = 0x18
        private const val USAGE_MAX = 0x28
        private const val INPUT = 0x80
        private const val OUTPUT = 0x90
        private const val FEATURE = 0xB0
        private const val COLLECTION = 0xA0
        private const val END_COLLECTION = 0xC0
        private const val APPLICATION = 1
    }
}
