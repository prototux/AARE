package net.prototux.aare.carplay.input

import kotlin.math.abs
import net.prototux.aare.link.CarKeyReport
import net.prototux.aare.link.CarTouch
import net.prototux.aare.link.CarTouchpad
import net.prototux.aare.link.TouchAction
import net.prototux.aare.link.TouchPoint

/** What a report of an [InputDevice] came down to. */
internal sealed interface InputEvent {
    data class Touch(val touch: CarTouch) : InputEvent
    data class Pad(val touch: CarTouch) : InputEvent
    data class Keys(val keys: List<CarKeyReport>) : InputEvent
    data class Turn(val steps: Int) : InputEvent
}

/**
 * One of the car's input devices, known by its [descriptor] alone: names, numbers and the length of
 * the reports differ between cars that mean the same. Reports say what is held, not what changed,
 * so the last state is kept to tell.
 *
 * Touches come out in the pixels of the picture, [width] by [height].
 */
internal class InputDevice(private val descriptor: ReportDescriptor, private val width: Int, private val height: Int) {
    private val xs = descriptor.fields.filter { it.usage == X && !it.relative }
    private val ys = descriptor.fields.filter { it.usage == Y && !it.relative }
    private val touches = descriptor.fields.any { it.usage == TIP || it.usage == TOUCH } && xs.isNotEmpty() && ys.isNotEmpty()

    /** A pad has its own units; the phone decides what moving on it does. */
    val touchpad: CarTouchpad? = if (touches && xs[0].application == PAD) CarTouchpad(xs[0].max - xs[0].min, ys[0].max - ys[0].min) else null
    val isTouchscreen: Boolean = touches && touchpad == null
    val hasKnob: Boolean = descriptor.fields.any { it.usage == WHEEL || it.usage == DIAL }

    private var fingers: List<TouchPoint> = emptyList()
    private var held: Set<Int> = emptySet()
    /** See [pixels]. */
    private var provenRange = false

    fun take(report: ByteArray): List<InputEvent> {
        val readings = descriptor.read(report)
        if (readings.isEmpty()) return emptyList()
        return buildList {
            if (touches) fingers(readings).forEach { add(if (touchpad != null) InputEvent.Pad(it) else InputEvent.Touch(it)) }
            keys(readings).let { if (it.isNotEmpty()) add(InputEvent.Keys(it)) }
            for (r in readings) if (r.usage == WHEEL || r.usage == DIAL) steps(r.value ?: 0, r.field).let { if (it != 0) add(InputEvent.Turn(it)) }
        }
    }

    // ------------------------------------------------------------------ touch

    private fun fingers(readings: List<ReportDescriptor.Reading>): List<CarTouch> {
        fun of(usage: Int, nth: Int) = readings.firstOrNull { it.usage == usage && it.field.nth == nth }
        val slots = readings.filter { it.usage == TIP }.ifEmpty { readings.filter { it.usage == TOUCH } }
        if (slots.isEmpty()) return emptyList()
        val down = LinkedHashMap<Int, TouchPoint>()
        val up = HashSet<Int>()
        for (slot in slots) {
            val n = slot.field.nth
            val id = of(CONTACT, n)?.value ?: n
            val x = of(X, n); val y = of(Y, n)
            val px = x?.value; val py = y?.value
            if (slot.value != 1 || px == null || py == null) up += id else down[id] = point(id, px - x.field.min, py - y.field.min, x.field, y.field)
        }
        // With room for one finger only, the others come in reports of their own; otherwise who isn't named is gone.
        val gone = fingers.filter { it.id !in down && (slots.size > 1 || it.id in up) }

        val out = ArrayList<CarTouch>()
        for (f in gone) {
            out += CarTouch(if (fingers.size == 1) TouchAction.UP else TouchAction.POINTER_UP, fingers.indexOfFirst { it.id == f.id }, fingers)
            fingers = fingers.filter { it.id != f.id }
        }
        val moved = fingers.map { down[it.id] ?: it }
        if (moved != fingers) { fingers = moved; out += CarTouch(TouchAction.MOVE, 0, moved) }
        for (f in down.values) if (fingers.none { it.id == f.id }) {
            fingers = fingers + f
            out += CarTouch(if (fingers.size == 1) TouchAction.DOWN else TouchAction.POINTER_DOWN, fingers.size - 1, fingers)
        }
        return out
    }

    private fun point(id: Int, x: Int, y: Int, xField: ReportDescriptor.Field, yField: ReportDescriptor.Field): TouchPoint {
        if (touchpad != null) return TouchPoint(id, x, y)
        if (x > width || y > height) provenRange = true
        return TouchPoint(id, pixels(x, xField, width), pixels(y, yField, height))
    }

    /**
     * Some devices say they count to 32767 and then send pixels. So a range far larger than the
     * picture is believed once a value too large for a pixel has come.
     */
    private fun pixels(v: Int, field: ReportDescriptor.Field, size: Int): Int {
        val range = field.max.toLong() - field.min
        val scaled = if (range > size * 2L && !provenRange) v.toLong() else (v * (size - 1L) + range / 2) / range
        return scaled.coerceIn(0, size - 1L).toInt()
    }

    // ------------------------------------------------------------------ keys and knob

    private fun keys(readings: List<ReportDescriptor.Reading>): List<CarKeyReport> {
        // A device can have several kinds of report: one without buttons says nothing about them.
        if (readings.none { isButton(it.field) }) return emptyList()
        val now = readings.flatMapTo(LinkedHashSet()) { r ->
            val v = r.value
            listOfNotNull(when {
                v == null -> null
                r.usage == HAT -> hat(v - r.field.min, r.field)
                (r.usage == X || r.usage == Y) && !touches -> tilt(v, r.field)
                v != 0 -> CarKeys.codeOf(r.usage)
                else -> null
            })
        }
        val changes = (held - now).map { CarKeyReport(it, down = false) } + (now - held).map { CarKeyReport(it, down = true) }
        held = now
        return changes
    }

    private fun isButton(f: ReportDescriptor.Field) = f.choices != null || f.usage == HAT || ((f.usage == X || f.usage == Y) && !touches) || CarKeys.codeOf(f.usage) != null

    /** Pushed at least half the way. */
    private fun tilt(v: Int, f: ReportDescriptor.Field): Int? = when {
        f.min >= 0 || abs(v) * 2L < f.max -> null
        f.usage == X -> if (v < 0) CarKeys.LEFT else CarKeys.RIGHT
        else -> if (v < 0) CarKeys.UP else CarKeys.DOWN
    }

    /** Clockwise from the top, in four or eight directions. Between two of them is neither. */
    private fun hat(v: Int, f: ReportDescriptor.Field): Int? =
        when (if (f.max - f.min < 4) v * 2 else v) { 0 -> CarKeys.UP; 2 -> CarKeys.RIGHT; 4 -> CarKeys.DOWN; 6 -> CarKeys.LEFT; else -> null }

    /** One that only ever says "all the way" means one step by it. */
    private fun steps(v: Int, f: ReportDescriptor.Field): Int = if (f.max > 15 && abs(v) >= f.max) (if (v < 0) -1 else 1) else v

    private companion object {
        const val X = 0x010030
        const val Y = 0x010031
        const val DIAL = 0x010037
        const val WHEEL = 0x010038
        const val HAT = 0x010039
        const val PAD = 0x0D0005
        const val TOUCH = 0x0D0033
        const val TIP = 0x0D0042
        const val CONTACT = 0x0D0051
    }
}
