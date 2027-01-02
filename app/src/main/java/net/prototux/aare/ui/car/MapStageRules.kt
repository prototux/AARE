package net.prototux.aare.ui.car

import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.ui.theme.BarPlace
import net.prototux.aare.ui.theme.CarSkin
import net.prototux.aare.ui.theme.LayoutScreen
import net.prototux.aare.ui.theme.MapLook
import net.prototux.aare.ui.theme.MessageLook

/**
 * Where things go with a theme that draws the map edge to edge ([MapLook.EDGES]): the navigation app's map fills the
 * screen, the same size on the dashboard and with the app open, and the bar and the cards lie over it. What the map's
 * card would take in the dashboard's layout is the part that stays free, which the app is told (see [mapRoom]).
 */

/** The least the map keeps free of the dashboard, except in a layout the user made. */
internal const val EDGES_MAP_SHARE = 0.55f

/** How much of the dashboard the cards beside the map can take, and how far one step of the knob moves their edge. */
internal const val CARD_SHARE_MIN = 0.25f
internal const val CARD_SHARE_MAX = 1f - EDGES_MAP_SHARE
internal const val CARD_SHARE_STEP = 0.02f

/** One card beside the map, on a small screen and on a tall one; and a column of them where the automatic layout leaves the map too little. */
private const val SMALL_CARD_SHARE = 0.36f
private const val TALL_CARD_SHARE = 0.38f
private const val COLUMN_SHARE = 0.32f
/** Narrower than this, a card goes under the map rather than beside it. */
private const val BESIDE_MIN_WIDTH_DP = 560f

private val MAP_LEAF = DashNode.Leaf(DashCard.MAP.id, DashCard.MAP.id)

/** The navigation app whose map fills the whole screen while [screen] shows; null where nothing does. */
internal fun CarUiState.mapAtEdges(look: MapLook, screen: CarScreen = this.screen): CarAppEntry? {
    if (look != MapLook.EDGES || layout != CarLayout.TASKBAR || editingLayout) return null
    val app = when (screen) {
        // The phone's own directions take the map's card, as with any theme.
        CarScreen.Dashboard -> if (phoneGuidance == null && dashboardHasMap()) app(activeNavAppId)?.takeIf { it.onDashboard } else null
        is CarScreen.App -> if (secondaryAppId == null) app(screen.appId) else null
        CarScreen.Launcher -> null
    }
    // Only an app that draws on a surface of ours: one launched from the phone has a display of its own.
    return app?.takeIf { it.kind == CarAppKind.NAVIGATION }
}

private fun CarUiState.dashboardHasMap(): Boolean =
    dashLayoutInUse()?.root?.leaves()?.any { it.cardId == DashCard.MAP.id } ?: (DashCard.MAP in dashboardCards)

/** What tells two screens apart for the change from one to the next: the map's stays as it is between the dashboard and its app. */
internal fun CarUiState.screenKey(look: MapLook, screen: CarScreen): Any = mapAtEdges(look, screen)?.let { "map:${it.id}" } ?: screen

/** A message waiting has its place among the cards ([MessageLook.CARD]), not over the screen: with the dashboard, or the map and its cards, on the screen. */
internal fun CarUiState.messageAmongCards(skin: CarSkin): Boolean =
    skin.messages == MessageLook.CARD && layout == CarLayout.TASKBAR && notices.firstOrNull()?.message == true &&
        !editingLayout && !layoutPickerOpen && (screen == CarScreen.Dashboard || mapAtEdges(skin.map) != null)

/**
 * Whether the bar runs along the bottom: where the user put it, or with their setting on automatic where the theme wants
 * it. A small screen with the map edge to edge has it there too: beside the map it would take too much of it.
 */
internal fun barAlongBottom(setting: String, skin: CarSkin, widthDp: Int, heightDp: Int): Boolean = when (setting) {
    BarPrefs.RAIL_BOTTOM -> true
    BarPrefs.RAIL_AUTO -> skin.bar.place == BarPlace.BOTTOM || (skin.map == MapLook.EDGES && widthDp > 0 && heightDp > 0 &&
        LayoutScreen.of(widthDp.toFloat(), heightDp.toFloat()) == LayoutScreen.SMALL)
    else -> false
}

/** The part of the dashboard [root] gives to its map, 0 without one. */
internal fun mapShare(root: DashNode): Float =
    layoutGeometry(root, 1f, 1f, 0f).leaves.firstOrNull { it.leaf.cardId == DashCard.MAP.id }?.rect?.let { it.width * it.height } ?: 0f

/** A hair under the share, for the weights' rounding. */
private fun mapHasRoom(root: DashNode): Boolean = mapShare(root) >= EDGES_MAP_SHARE - 0.001f

/** The [automatic] layout over a map drawn edge to edge: as it is, unless it leaves the map too little, or the screen is small. */
internal fun edgesTree(automatic: DashNode, widthDp: Float, screen: LayoutScreen): DashNode {
    val cards = automatic.leaves().filter { it.cardId != DashCard.MAP.id }
    if (cards.isEmpty()) return automatic
    return when {
        screen == LayoutScreen.SMALL && widthDp >= BESIDE_MIN_WIDTH_DP ->
            DashNode.Split(SplitAxis.HORIZONTAL, listOf(cards[0], MAP_LEAF), listOf(SMALL_CARD_SHARE, 1 - SMALL_CARD_SHARE))
        mapHasRoom(automatic) -> automatic
        screen == LayoutScreen.TALL || widthDp < BESIDE_MIN_WIDTH_DP ->
            DashNode.Split(SplitAxis.VERTICAL, listOf(MAP_LEAF, cards[0]), listOf(1 - TALL_CARD_SHARE, TALL_CARD_SHARE))
        else -> {
            val column = if (cards.size == 1) cards[0] else DashNode.Split(SplitAxis.VERTICAL, cards.take(2), listOf(1.3f, 1f))
            DashNode.Split(SplitAxis.HORIZONTAL, listOf(MAP_LEAF, column), listOf(1 - COLUMN_SHARE, COLUMN_SHARE))
        }
    }
}

/**
 * What lies over the map: [root], or the [automatic] layout ([edgesTree]) where a theme's leaves the map too little on a
 * small or tall screen. A layout of the user's [own] stays as made, except that the navigation app, once opened
 * ([appOpen]), has the screen to itself when its cards would take most of it.
 */
internal fun stageTree(root: DashNode, automatic: DashNode, own: Boolean, appOpen: Boolean, screen: LayoutScreen): DashNode {
    val tight = screen == LayoutScreen.SMALL || screen == LayoutScreen.TALL
    val tree = if (!own && tight && !mapHasRoom(root)) automatic else root
    return if (appOpen && !mapHasRoom(tree)) MAP_LEAF else tree
}

/** The share of the width the cards take beside the map, where a handle can change it: the map is alone at one end of a row. Null elsewhere. */
internal fun cardShare(root: DashNode): Float? {
    val row = root as? DashNode.Split ?: return null
    val map = row.children.indexOfFirst { it is DashNode.Leaf && it.cardId == DashCard.MAP.id }
    if (row.axis != SplitAxis.HORIZONTAL || (map != 0 && map != row.children.lastIndex)) return null
    return 1f - row.weights[map] / row.weights.sum()
}

/** [root] with its cards taking [share] of the width beside the map ([cardShare]), as they were among themselves. */
internal fun withCardShare(root: DashNode, share: Float): DashNode {
    val now = cardShare(root) ?: return root
    val row = root as DashNode.Split
    val next = share.coerceIn(CARD_SHARE_MIN, CARD_SHARE_MAX)
    val sum = row.weights.sum()
    return row.copy(weights = row.weights.mapIndexed { i, w ->
        if (row.children[i].let { it is DashNode.Leaf && it.cardId == DashCard.MAP.id }) 1f - next else w / sum * next / now
    })
}

/**
 * What is seen of a map whose free part is [rect] in a dashboard laid out on [width] x [height]: [placed], out to the
 * edges of the [areaWidth] x [areaHeight] the bar leaves wherever no card is between.
 */
internal fun seenPlace(rect: DashRect, width: Float, height: Float, placed: DashRect, areaWidth: Float, areaHeight: Float): DashRect {
    val left = if (rect.left < 1f) 0f else placed.left
    val top = if (rect.top < 1f) 0f else placed.top
    val right = if (rect.right > width - 1f) areaWidth else placed.right
    val bottom = if (rect.bottom > height - 1f) areaHeight else placed.bottom
    return DashRect(left, top, right - left, bottom - top)
}

/** The edge between the map and the cards beside it: [x] across the dashboard, the cards' share there, and which side they are on. */
internal data class CardsEdge(val x: Float, val share: Float, val cardsFirst: Boolean) {
    /** The share once the edge has moved by [dx] of a dashboard [width] wide, a whole percent: the cards are laid out again at each. */
    fun movedBy(dx: Float, width: Float): Float =
        (share + (if (cardsFirst) dx else -dx) / width.coerceAtLeast(1f)).coerceIn(CARD_SHARE_MIN, CARD_SHARE_MAX).let { Math.round(it * 100) / 100f }
}

/** The edge of [root]'s cards laid out on [widthDp], [gapDp] apart; null where the map isn't at one end of a row. */
internal fun cardsEdge(root: DashNode, widthDp: Float, gapDp: Float): CardsEdge? {
    val share = cardShare(root) ?: return null
    val cardsFirst = (root as DashNode.Split).children.first().let { it !is DashNode.Leaf || it.cardId != DashCard.MAP.id }
    val map = layoutGeometry(root, widthDp, 1f, gapDp).leaves.first { it.leaf.cardId == DashCard.MAP.id }.rect
    return CardsEdge(if (cardsFirst) map.left - gapDp / 2 else map.right + gapDp / 2, share, cardsFirst)
}

// ---------------------------------------------------------------- a message among the cards

/** The slot of a message waiting. Not a card of its own ([DashCard]): it is never in a layout. */
internal const val MESSAGE_SLOT = "message"
private const val MESSAGE_MIN_HEIGHT_DP = 120f
private const val MESSAGE_MIN_WIDTH_DP = 240f

/**
 * [root] laid out with a message at the top of the column beside the map, about a third of it, and the cards there moved
 * down. Too low a column is all the message's for as long as it waits; with nothing beside the map, it lies over its top end.
 */
internal fun geometryWithMessage(root: DashNode, widthDp: Float, heightDp: Float, gapDp: Float): DashGeometry {
    val plain = layoutGeometry(root, widthDp, heightDp, gapDp)
    val message = DashNode.Leaf(MESSAGE_SLOT, MESSAGE_SLOT)
    val map = plain.leaves.firstOrNull { it.leaf.cardId == DashCard.MAP.id } ?: plain.leaves.maxBy { it.rect.width * it.rect.height }
    val neighbour = beside(root, map.leaf.id)
    if (neighbour == null) {
        val w = (widthDp * COLUMN_SHARE).coerceAtLeast(MESSAGE_MIN_WIDTH_DP).coerceAtMost(widthDp)
        val h = (heightDp / 3).coerceAtLeast(MESSAGE_MIN_HEIGHT_DP).coerceAtMost(heightDp)
        return plain.copy(leaves = plain.leaves + LeafLayout(message, DashRect(widthDp - w, 0f, w, h)))
    }
    val rects = neighbour.leaves().mapNotNull { plain.rectOf(it.id) }
    val height = rects.maxOf { it.bottom } - rects.minOf { it.top }
    val share = maxOf(1f / 3, MESSAGE_MIN_HEIGHT_DP / height.coerceAtLeast(1f))
    val column = if (share > 0.5f) message else DashNode.Split(SplitAxis.VERTICAL, listOf(message, neighbour), listOf(share, 1 - share))
    return layoutGeometry(normalizeTree(replaced(root, neighbour, column)), widthDp, heightDp, gapDp)
}

/** What is beside [leafId] in the row it is in, else above or under it; null for a card alone. */
private fun beside(root: DashNode, leafId: String): DashNode? {
    var stacked: DashNode? = null
    var at = root
    while (at is DashNode.Split) {
        val i = at.children.indexOfFirst { child -> child.leaves().any { it.id == leafId } }
        val next = at.children.getOrNull(i + 1) ?: at.children.getOrNull(i - 1)
        if (at.axis == SplitAxis.HORIZONTAL) return next
        if (stacked == null) stacked = next
        at = at.children[i]
    }
    return stacked
}

private fun replaced(node: DashNode, old: DashNode, new: DashNode): DashNode = when {
    node === old -> new
    node is DashNode.Split -> node.copy(children = node.children.map { replaced(it, old, new) })
    else -> node
}
