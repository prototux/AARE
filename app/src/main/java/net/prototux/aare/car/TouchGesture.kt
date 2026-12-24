package net.prototux.aare.car

import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction
import aap_protobuf.service.inputsource.message.TouchEventOuterClass.TouchEvent

/**
 * Follows the fingers on the car's screen, to make up for head units whose reports would spoil a
 * gesture. Reports of any other head unit pass unchanged. One thread.
 */
internal class TouchGesture {
    /** The fingers down, by pointer id, with their last plausible raw position (x to y). */
    private val held = LinkedHashMap<Int, Pair<Int, Int>>()

    /**
     * The action to give Android for [e], call it once per report. Some head units call the only
     * finger's press ACTION_POINTER_DOWN, and its lift ACTION_POINTER_UP. Android picks what is
     * touched on ACTION_DOWN alone, so without one the whole gesture reached nothing.
     */
    fun action(e: TouchEvent): PointerAction {
        val id = e.getPointerData(e.actionIndex.coerceIn(0, e.pointerDataCount - 1)).pointerId
        val alone = e.pointerDataCount == 1 && held.keys.all { it == id }
        return when (e.action) {
            PointerAction.ACTION_POINTER_DOWN -> if (alone) PointerAction.ACTION_DOWN else e.action
            PointerAction.ACTION_POINTER_UP -> if (alone) PointerAction.ACTION_UP else e.action
            else -> e.action
        }
    }

    /**
     * The raw position to use for finger [id], reported at [x], [y]. A value beyond [maxX] or
     * [maxY] can't be on the screen: some head units send such garbage with the lift, which would
     * turn a tap into a drag to the edge. The finger's last value stands in for it, if there is one.
     */
    fun position(id: Int, x: Int, y: Int, maxX: Int, maxY: Int): Pair<Int, Int> =
        held[id].let { last ->
            (if (last == null || plausible(x, maxX)) x else last.first) to (if (last == null || plausible(y, maxY)) y else last.second)
        }

    /** Takes in report [e], once its [action] (from the function above) and positions were read. */
    fun done(e: TouchEvent, action: PointerAction, positions: List<Pair<Int, Int>>) {
        if (action == PointerAction.ACTION_DOWN) held.clear()
        if (action == PointerAction.ACTION_UP) return held.clear()
        val lifted = if (action == PointerAction.ACTION_POINTER_UP) e.actionIndex.coerceIn(0, e.pointerDataCount - 1) else -1
        positions.forEachIndexed { i, p ->
            val id = e.getPointerData(i).pointerId
            // A move of a finger that never came down isn't the start of a gesture.
            if (i == lifted) held.remove(id) else if (action != PointerAction.ACTION_MOVED || id in held) held[id] = p
        }
    }

    companion object {
        /** A little below 0 is a finger sliding off the near edge. */
        fun plausible(v: Int, max: Int): Boolean = v in -max..max
    }
}
