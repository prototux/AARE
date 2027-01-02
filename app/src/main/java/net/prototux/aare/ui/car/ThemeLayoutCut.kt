package net.prototux.aare.ui.car

import net.prototux.aare.ui.theme.CardPlace

/** Why a theme's layout can't be used. [cards]: the ids of the cards it is about. */
internal data class LayoutProblem(val kind: Kind, val cards: List<String> = emptyList()) {
    enum class Kind {
        /** It has no cards, or one without a name. */
        EMPTY,
        /** A card is partly off the screen, or its numbers aren't numbers. */
        OUTSIDE,
        /** A card is narrower or lower than [MIN_CARD_PERCENT]. */
        TOO_SMALL,
        /** Two cards lie over each other. */
        OVERLAP,
        /** Room beside a card belongs to none. */
        HOLE,
        /** The cards interlock: no cut from edge to edge keeps them whole. */
        NO_CUT,
    }
}

/** What [cutIntoCards] makes of a theme's places. Exactly one of them is set. */
internal data class CutResult(val root: DashNode? = null, val problem: LayoutProblem? = null)

/** How far two places may lie over each other, and a card past the edge, by rounding (percent). */
private const val OVERLAP_PERCENT = 1f
/** How much room a place may leave to its neighbour or the edge and still be taken to reach it (percent): a gap as drawn. */
private const val GAP_PERCENT = 6f
internal const val MIN_CARD_PERCENT = 8f

/**
 * A theme's places as the split tree the dashboard is made of: cut from edge to edge, between two groups of cards, until
 * each card is alone. Small gaps between places close up (the dashboard has its own space between cards).
 */
internal fun cutIntoCards(places: Map<String, CardPlace>): CutResult {
    fun refuse(kind: LayoutProblem.Kind, vararg cards: String) = CutResult(problem = LayoutProblem(kind, cards.toList()))
    val cards = places.toList()
    if (cards.isEmpty() || cards.any { it.first.isBlank() }) return refuse(LayoutProblem.Kind.EMPTY)
    for ((id, p) in cards) {
        val inside = p.left >= -OVERLAP_PERCENT && p.top >= -OVERLAP_PERCENT && p.right <= 100 + OVERLAP_PERCENT && p.bottom <= 100 + OVERLAP_PERCENT
        if (!inside || !p.width.isFinite() || !p.height.isFinite()) return refuse(LayoutProblem.Kind.OUTSIDE, id)
        if (p.width < MIN_CARD_PERCENT || p.height < MIN_CARD_PERCENT) return refuse(LayoutProblem.Kind.TOO_SMALL, id)
    }
    for (i in cards.indices) for (j in i + 1 until cards.size) {
        val (a, b) = cards[i].second to cards[j].second
        val across = minOf(a.right, b.right) - maxOf(a.left, b.left)
        val down = minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)
        if (across > OVERLAP_PERCENT && down > OVERLAP_PERCENT) return refuse(LayoutProblem.Kind.OVERLAP, cards[i].first, cards[j].first)
    }
    return cut(cards, CardPlace(0f, 0f, 100f, 100f))
}

private fun cut(cards: List<Pair<String, CardPlace>>, room: CardPlace): CutResult {
    cards.singleOrNull()?.let { (id, p) ->
        val left = maxOf(p.left - room.left, room.right - p.right, p.top - room.top, room.bottom - p.bottom)
        return if (left > GAP_PERCENT) CutResult(problem = LayoutProblem(LayoutProblem.Kind.HOLE, listOf(id))) else CutResult(DashNode.Leaf(id, id))
    }
    val axis = SplitAxis.entries.firstOrNull { groups(cards, it).size > 1 }
        ?: return CutResult(problem = LayoutProblem(LayoutProblem.Kind.NO_CUT, cards.map { it.first }))
    val across = axis == SplitAxis.HORIZONTAL
    val parts = groups(cards, axis)
    // Each cut in the middle of the gap between two groups.
    val cuts = parts.zipWithNext { a, b -> (a.maxOf { it.second.end(across) } + b.minOf { it.second.start(across) }) / 2 }
    val edges = listOf(room.start(across)) + cuts + room.end(across)
    val children = parts.mapIndexed { i, part ->
        val size = edges[i + 1] - edges[i]
        val inner = if (across) room.copy(left = edges[i], width = size) else room.copy(top = edges[i], height = size)
        val child = cut(part, inner)
        child.root ?: return child
    }
    return CutResult(normalizeTree(DashNode.Split(axis, children, edges.zipWithNext { a, b -> b - a })))
}

private fun CardPlace.start(across: Boolean) = if (across) left else top
private fun CardPlace.end(across: Boolean) = if (across) right else bottom

/** [cards] in groups that a cut across the whole room can part, in order: one group when none can. */
private fun groups(cards: List<Pair<String, CardPlace>>, axis: SplitAxis): List<List<Pair<String, CardPlace>>> {
    val across = axis == SplitAxis.HORIZONTAL
    val groups = ArrayList<MutableList<Pair<String, CardPlace>>>()
    var reach = Float.NEGATIVE_INFINITY
    for (card in cards.sortedBy { it.second.start(across) }) {
        if (groups.isEmpty() || card.second.start(across) >= reach - OVERLAP_PERCENT) groups.add(ArrayList())
        groups.last().add(card)
        reach = maxOf(reach, card.second.end(across))
    }
    return groups
}
