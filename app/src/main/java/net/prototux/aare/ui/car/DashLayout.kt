package net.prototux.aare.ui.car

import net.prototux.aare.audio.Mix
import kotlin.math.abs

/** Direction along which a [DashNode.Split] arranges its children. */
internal enum class SplitAxis {
    /** Children placed left to right; dividers between them are vertical bars. */
    HORIZONTAL,
    /** Children placed top to bottom; dividers between them are horizontal bars. */
    VERTICAL,
}

/** Visual orientation of a divider bar between two adjacent panes. */
internal enum class DividerOrientation {
    /** Tall vertical bar separating left and right panes (dragged along X). */
    VERTICAL,
    /** Wide horizontal bar separating top and bottom panes (dragged along Y). */
    HORIZONTAL,
}

/** How a saved layout handles cards that currently have nothing to show (e.g. no calendar event). */
internal enum class EmptyCardPolicy {
    /** Drop empty cards for rendering so neighbours take their space; never leaves the screen empty. */
    COLLAPSE,
    /** Keep every slot in place so the UI can draw an empty state (also used in edit mode). */
    KEEP,
    /** Drop only empty cards with [DashNode.Leaf.hideWhenEmpty] set; others keep their slot. */
    PER_CARD,
}

/**
 * Pure-Kotlin split tree describing a dashboard arrangement. No gaps, no overlap.
 *
 * Every mutation returns a new canonical tree: weights within each [Split] are normalized to sum
 * to 1, single-child splits collapse, and nested splits sharing the same [SplitAxis] flatten.
 */
internal sealed interface DashNode {
    /**
     * One card slot. [id] stays stable across swaps and resizes so the UI can key composables
     * (keeping the hosted map surface alive) and stays separate from [cardId] so the same card
     * type may appear more than once in a layout. [cardId] is an open string id (`"map"`,
     * `"media"`, or future card types). When [hideWhenEmpty] is true, [EmptyCardPolicy.PER_CARD]
     * collapses this slot while it has nothing to show so neighbours take its space. [cornerDp]:
     * the card's own corner radius (0..[DASH_CORNER_MAX] dp, or [DASH_CORNER_ROUND]); null follows
     * its layout's ([NamedDashLayout.cornerDp]). [colorArgb]: the card's own background, opacity in
     * its alpha; null follows its layout's ([NamedDashLayout.cardColorArgb]), then the theme's.
     * [showArt]: the playing track's art over the card's background ([cardTakesArt]), at [artOpacity].
     */
    data class Leaf(
        val id: String,
        val cardId: String,
        val hideWhenEmpty: Boolean = false,
        val cornerDp: Int? = null,
        val colorArgb: Int? = null,
        /** The album art over the card's background, under the bars (the visualizer's option). */
        val showArt: Boolean = false,
        /** How strongly that art shows, in percent ([ART_OPACITY_STEP]..100). */
        val artOpacity: Int = DEFAULT_ART_OPACITY,
        /** A picture of the user's behind the card ([CardImages] id); null: its layout's, if any. */
        val imageId: String? = null,
        /** Which channel the visualizer card shows: both mixed (mono), or one, for a pair side by side. */
        val channel: Mix = Mix.MONO,
        /** The visualizer card's bar colours: [BARS_SPECTRUM], [BARS_THEME], or "#AARRGGBB"; null: the app's setting. */
        val barColors: String? = null,
        /** Space around the card inside its slot, so one card can stand apart (dp, 0..[MAX_CARD_PAD]). */
        val padDp: Int = 0,
        /** A line around the card: its colour (ARGB) and width ([borderDp], 0..[MAX_CARD_BORDER]); none without both. */
        val borderArgb: Int? = null,
        val borderDp: Int = 0,
        /** The cards sharing the slot after [cardId], one shown at a time; set with [withCards], which keeps them valid. */
        val more: List<String> = emptyList(),
        /** Seconds before the cards sharing the slot change by themselves (0..[MAX_ROTATE_SECONDS]); 0: only with a swipe. */
        val rotateSeconds: Int = 0,
    ) : DashNode {
        init {
            require(id.isNotBlank()) { "Leaf id must not be blank" }
            require(cardId.isNotBlank()) { "Leaf cardId must not be blank" }
        }

        /** Every card of the slot, in order: [cardId], then those sharing its place. */
        val cards: List<String> get() = if (more.isEmpty()) listOf(cardId) else listOf(cardId) + more
    }

    /** Two or more children arranged along [axis], sized proportionally by [weights] (> 0). */
    data class Split(
        val axis: SplitAxis,
        val children: List<DashNode>,
        val weights: List<Float>,
    ) : DashNode {
        init {
            require(children.size >= 2) { "Split needs at least 2 children, got ${children.size}" }
            require(children.size == weights.size) {
                "children (${children.size}) and weights (${weights.size}) must match"
            }
            require(weights.all { it.isFinite() && it > 0f }) {
                "all split weights must be finite and > 0: $weights"
            }
        }
    }
}

/** Axis-aligned rectangle in container dp coordinates (origin at top-left). */
internal data class DashRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/**
 * Identifies the divider between child [index] and child `[index] + 1` of the [DashNode.Split]
 * reached by following child indices in [path] from the root (empty path = root split).
 */
internal data class DividerId(
    val path: List<Int>,
    val index: Int,
)

/** Computed position of a leaf card in dp. */
internal data class LeafLayout(
    val leaf: DashNode.Leaf,
    val rect: DashRect,
)

/** Computed position and orientation of a divider bar in dp. */
internal data class DividerLayout(
    val id: DividerId,
    val splitAxis: SplitAxis,
    val orientation: DividerOrientation,
    val rect: DashRect,
)

/** Complete laid-out geometry for a [DashNode] inside a container. */
internal data class DashGeometry(
    val leaves: List<LeafLayout>,
    val dividers: List<DividerLayout>,
) {
    fun rectOf(leafId: String): DashRect? = leaves.firstOrNull { it.leaf.id == leafId }?.rect
    fun divider(id: DividerId): DividerLayout? = dividers.firstOrNull { it.id == id }
}

/** Minimum usable size in dp for one card type. */
internal data class CardMinSize(
    val minWidth: Float,
    val minHeight: Float,
) {
    init {
        require(minWidth >= 0f && minHeight >= 0f) { "Minimum size must be >= 0" }
    }
}

/**
 * Minimum size table keyed by open string card id, with [fallback] for any unlisted or future
 * card id. Passed in by the UI when validating layouts or clamping divider drags.
 */
internal data class DashMinSizes(
    val byCardId: Map<String, CardMinSize> = emptyMap(),
    val fallback: CardMinSize = DEFAULT_CARD_MIN_SIZE,
) {
    fun of(cardId: String): CardMinSize = byCardId[cardId] ?: fallback
}

/**
 * Valid drag range for a divider in dp relative to its current position, plus valid snap targets
 * inside `[minDeltaDp, maxDeltaDp]`. Lets the UI clamp a live drag overlay without mutating the
 * tree (or rebuilding the map surface) until release.
 */
internal data class DividerBounds(
    val minDeltaDp: Float,
    val maxDeltaDp: Float,
    val snapDeltasDp: List<Float>,
) {
    /** Clamps a live drag offset to the safe range where no card drops below its minimum size. */
    fun clampDelta(deltaDp: Float): Float = deltaDp.coerceIn(minDeltaDp, maxDeltaDp)
}

/** Default gutter matching `LocalCarDimens.current.gutter` (`ui/theme/CarTheme.kt`). */
internal const val DEFAULT_GUTTER_DP = 12f

/** Magnetic snap radius as a fraction of the split's usable span (3% ≈ 30 dp on a 1000 dp split). */
internal const val DEFAULT_SNAP_THRESHOLD = 0.03f

/** Fallback minimum size for unknown or future card types. */
internal val DEFAULT_CARD_MIN_SIZE = CardMinSize(minWidth = 100f, minHeight = 60f)

/** Sensible defaults for v1 built-in card types; future/unknown card ids use [DEFAULT_CARD_MIN_SIZE]. */
/**
 * The floor for showing a saved layout on the car: below it a card can't draw anything useful, and the
 * dashboard falls back to the automatic layout. Much lower than [DEFAULT_MIN_SIZES], which only guide the
 * editors (splits, dividers): a swap can put a card in a slot smaller than its minimum, and the user still
 * wants that layout, not the automatic one.
 */
internal val DISPLAY_MIN_SIZES = DashMinSizes(fallback = CardMinSize(minWidth = 64f, minHeight = 40f))

internal val DEFAULT_MIN_SIZES = DashMinSizes(
    byCardId = mapOf(
        DashCard.MAP.id to CardMinSize(minWidth = 160f, minHeight = 110f),
        DashCard.MEDIA.id to CardMinSize(minWidth = 140f, minHeight = 80f),
        DashCard.CALENDAR.id to CardMinSize(minWidth = 120f, minHeight = 70f),
        DashCard.NOTIFICATION.id to CardMinSize(minWidth = 120f, minHeight = 70f),
        DashCard.WEATHER.id to CardMinSize(minWidth = 90f, minHeight = 50f),
        DashCard.HOME.id to CardMinSize(minWidth = 120f, minHeight = 70f),
        DashCard.CAR.id to CardMinSize(minWidth = 140f, minHeight = 80f),
        DashCard.TRIP.id to CardMinSize(minWidth = 120f, minHeight = 60f),
        DashCard.CLOCK.id to CardMinSize(minWidth = 80f, minHeight = 50f),
        DashCard.PHONE.id to CardMinSize(minWidth = 90f, minHeight = 44f),
        DashCard.SPEED.id to CardMinSize(minWidth = 70f, minHeight = 50f),
        DashCard.VEHICLE.id to CardMinSize(minWidth = 120f, minHeight = 70f),
        DashCard.QUEUE.id to CardMinSize(minWidth = 130f, minHeight = 80f),
        DashCard.VISUALIZER.id to CardMinSize(minWidth = 80f, minHeight = 50f),
        DashCard.MONTH.id to CardMinSize(minWidth = 140f, minHeight = 140f),
        DashCard.VIDEO.id to CardMinSize(minWidth = 160f, minHeight = 90f),
    ),
    fallback = DEFAULT_CARD_MIN_SIZE,
)

private val SPLIT_SNAP_TARGETS = floatArrayOf(1f / 3f, 0.5f, 2f / 3f)
private const val MIN_WEIGHT_EPS = 1e-4f
private const val FIT_EPS = 0.05f

/** All leaves in left-to-right / top-to-bottom traversal order. */
internal fun DashNode.leaves(): List<DashNode.Leaf> = buildList {
    fun visit(node: DashNode) {
        when (node) {
            is DashNode.Leaf -> add(node)
            is DashNode.Split -> node.children.forEach(::visit)
        }
    }
    visit(this@leaves)
}

/** Finds a leaf by its stable [id], or null if not present. */
internal fun DashNode.findLeaf(id: String): DashNode.Leaf? = leaves().firstOrNull { it.id == id }

/**
 * Returns a canonical copy of [node]: weights in every split sum to 1, single-child splits are
 * collapsed, and nested splits along the same axis are flattened into their parent.
 */
internal fun normalizeTree(node: DashNode): DashNode = when (node) {
    is DashNode.Leaf -> node
    is DashNode.Split -> {
        val rawSum = node.weights.sum()
        val flatChildren = ArrayList<DashNode>(node.children.size)
        val flatWeights = ArrayList<Float>(node.weights.size)
        for (i in node.children.indices) {
            val child = normalizeTree(node.children[i])
            val share = node.weights[i] / rawSum
            if (child is DashNode.Split && child.axis == node.axis) {
                val childSum = child.weights.sum()
                for (j in child.children.indices) {
                    flatChildren.add(child.children[j])
                    flatWeights.add(share * (child.weights[j] / childSum))
                }
            } else {
                flatChildren.add(child)
                flatWeights.add(share)
            }
        }
        if (flatChildren.size == 1) {
            flatChildren[0]
        } else {
            val sum = flatWeights.sum()
            DashNode.Split(node.axis, flatChildren, flatWeights.map { it / sum })
        }
    }
}

// ---------------------------------------------------------------- geometry

/**
 * Computes the dp rectangle of every leaf and every divider inside `[0, widthDp] x [0, heightDp]`
 * with [gutterDp] between adjacent panes. Pure function: no gaps and no overlap.
 */
internal fun layoutGeometry(
    root: DashNode,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
): DashGeometry {
    val leaves = ArrayList<LeafLayout>()
    val dividers = ArrayList<DividerLayout>()
    val g = gutterDp.coerceAtLeast(0f)
    val bounds = DashRect(0f, 0f, widthDp.coerceAtLeast(0f), heightDp.coerceAtLeast(0f))

    fun layout(node: DashNode, rect: DashRect, path: List<Int>) {
        when (node) {
            is DashNode.Leaf -> leaves.add(LeafLayout(node, rect))
            is DashNode.Split -> {
                val n = node.children.size
                val horizontal = node.axis == SplitAxis.HORIZONTAL
                val totalSpan = if (horizontal) rect.width else rect.height
                val effGutter = if (n > 1) minOf(g, totalSpan / (n - 1)) else 0f
                val usable = (totalSpan - effGutter * (n - 1)).coerceAtLeast(0f)
                val weightSum = node.weights.sum()
                val start = if (horizontal) rect.left else rect.top
                val end = if (horizontal) rect.right else rect.bottom
                var cursor = start
                val divOrientation = if (horizontal) DividerOrientation.VERTICAL else DividerOrientation.HORIZONTAL

                for (i in 0 until n) {
                    val span = if (i < n - 1) {
                        usable * (node.weights[i] / weightSum)
                    } else {
                        (end - cursor).coerceAtLeast(0f)
                    }
                    val childRect = if (horizontal) {
                        DashRect(cursor, rect.top, span, rect.height)
                    } else {
                        DashRect(rect.left, cursor, rect.width, span)
                    }
                    layout(node.children[i], childRect, path + i)
                    cursor += span

                    if (i < n - 1) {
                        val divRect = if (horizontal) {
                            DashRect(cursor, rect.top, effGutter, rect.height)
                        } else {
                            DashRect(rect.left, cursor, rect.width, effGutter)
                        }
                        dividers.add(DividerLayout(DividerId(path, i), node.axis, divOrientation, divRect))
                        cursor += effGutter
                    }
                }
            }
        }
    }

    layout(root, bounds, emptyList())
    return DashGeometry(leaves, dividers)
}

// ---------------------------------------------------------------- minimum sizes & fit

/**
 * Exact minimum width or height that [node] needs along [axis] so that every descendant leaf stays
 * at or above its minimum size without changing any of [node]'s own internal weights.
 */
internal fun requiredSpan(
    node: DashNode,
    axis: SplitAxis,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
): Float {
    val g = gutterDp.coerceAtLeast(0f)
    return when (node) {
        is DashNode.Leaf -> {
            val m = minSizes.of(node.cardId)
            if (axis == SplitAxis.HORIZONTAL) m.minWidth else m.minHeight
        }
        is DashNode.Split -> {
            if (node.axis != axis) {
                node.children.maxOf { requiredSpan(it, axis, g, minSizes) }
            } else {
                val sum = node.weights.sum()
                val gutters = g * (node.children.size - 1)
                var maxNeededUsable = 0f
                for (i in node.children.indices) {
                    val share = node.weights[i] / sum
                    val childReq = requiredSpan(node.children[i], axis, g, minSizes)
                    val neededUsable = if (share > 0f) childReq / share else Float.POSITIVE_INFINITY
                    if (neededUsable > maxNeededUsable) maxNeededUsable = neededUsable
                }
                gutters + maxNeededUsable
            }
        }
    }
}

/**
 * Whether every leaf in [root] meets its type's minimum width and height inside
 * `[widthDp] x [heightDp]`. Callers fall back to [defaultDashLayout] when this returns false.
 */
internal fun fits(
    root: DashNode,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
): Boolean {
    if (widthDp <= 0f || heightDp <= 0f) return false
    val geom = layoutGeometry(root, widthDp, heightDp, gutterDp)
    return geom.leaves.all { (leaf, rect) ->
        val min = minSizes.of(leaf.cardId)
        rect.width + FIT_EPS >= min.minWidth && rect.height + FIT_EPS >= min.minHeight
    }
}

// ---------------------------------------------------------------- divider dragging & snapping

/**
 * Snaps a normalized position [raw] (0..1) to the nearest point in [targets] within [threshold],
 * or returns [raw] unchanged if no target is close enough.
 */
internal fun snapSplitFraction(
    raw: Float,
    targets: FloatArray = SPLIT_SNAP_TARGETS,
    threshold: Float = DEFAULT_SNAP_THRESHOLD,
): Float {
    if (threshold <= 0f || targets.isEmpty()) return raw
    val best = targets.minByOrNull { abs(it - raw) } ?: return raw
    return if (abs(best - raw) <= threshold) best else raw
}

private data class LocatedSplit(
    val split: DashNode.Split,
    val rect: DashRect,
)

private fun locateSplit(
    root: DashNode,
    path: List<Int>,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float,
): LocatedSplit? {
    val g = gutterDp.coerceAtLeast(0f)
    var node: DashNode = root
    var rect = DashRect(0f, 0f, widthDp.coerceAtLeast(0f), heightDp.coerceAtLeast(0f))
    for (childIndex in path) {
        val split = node as? DashNode.Split ?: return null
        if (childIndex !in split.children.indices) return null
        val n = split.children.size
        val horizontal = split.axis == SplitAxis.HORIZONTAL
        val totalSpan = if (horizontal) rect.width else rect.height
        val effGutter = if (n > 1) minOf(g, totalSpan / (n - 1)) else 0f
        val usable = (totalSpan - effGutter * (n - 1)).coerceAtLeast(0f)
        val weightSum = split.weights.sum()
        val start = if (horizontal) rect.left else rect.top
        val end = if (horizontal) rect.right else rect.bottom
        var cursor = start
        for (i in 0 until childIndex) {
            cursor += usable * (split.weights[i] / weightSum) + effGutter
        }
        val span = if (childIndex < n - 1) {
            usable * (split.weights[childIndex] / weightSum)
        } else {
            (end - cursor).coerceAtLeast(0f)
        }
        rect = if (horizontal) {
            DashRect(cursor, rect.top, span, rect.height)
        } else {
            DashRect(rect.left, cursor, rect.width, span)
        }
        node = split.children[childIndex]
    }
    val target = node as? DashNode.Split ?: return null
    return LocatedSplit(target, rect)
}

/**
 * Computes the safe drag range and valid snap points (as dp deltas from the divider's current
 * position) for [dividerId]. Returns null if [dividerId] does not match a divider in [root].
 */
internal fun dividerBounds(
    root: DashNode,
    dividerId: DividerId,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
): DividerBounds? {
    val located = locateSplit(root, dividerId.path, widthDp, heightDp, gutterDp) ?: return null
    val split = located.split
    val i = dividerId.index
    if (i !in 0 until split.children.lastIndex) return null

    val g = gutterDp.coerceAtLeast(0f)
    val n = split.children.size
    val totalSpan = if (split.axis == SplitAxis.HORIZONTAL) located.rect.width else located.rect.height
    val effGutter = if (n > 1) minOf(g, totalSpan / (n - 1)) else 0f
    val usable = (totalSpan - effGutter * (n - 1)).coerceAtLeast(0f)
    if (usable <= 0f) return DividerBounds(0f, 0f, emptyList())

    val weightSum = split.weights.sum()
    val norm = FloatArray(n) { split.weights[it] / weightSum }
    val curShareI = norm[i]
    val pairShare = curShareI + norm[i + 1]
    val curSpanI = usable * curShareI
    val pairSpan = usable * pairShare

    val minI = requiredSpan(split.children[i], split.axis, g, minSizes)
    val minNext = requiredSpan(split.children[i + 1], split.axis, g, minSizes)
    val epsSpan = MIN_WEIGHT_EPS * usable

    // If the pair is already over-constrained on a shrunk screen, lock the divider in place.
    if (minI + minNext > pairSpan + FIT_EPS) {
        return DividerBounds(0f, 0f, emptyList())
    }
    val loSpanI = minI.coerceAtLeast(epsSpan).coerceAtMost(pairSpan - epsSpan)
    val hiSpanI = (pairSpan - minNext).coerceAtLeast(loSpanI).coerceAtMost(pairSpan - epsSpan)

    val cumBefore = (0 until i).fold(0f) { acc, k -> acc + norm[k] }
    val candidatePositions = buildList {
        // Whole-split landmarks (1/3, 1/2, 2/3)
        for (t in SPLIT_SNAP_TARGETS) add(t)
        // All n children equal
        add((i + 1).toFloat() / n.toFloat())
        // Adjacent pair equal (child[i] == child[i + 1])
        add(cumBefore + pairShare * 0.5f)
    }
    val snapDeltas = candidatePositions
        .map { pos -> (pos - cumBefore) * usable }
        .filter { spanI -> spanI >= loSpanI - FIT_EPS && spanI <= hiSpanI + FIT_EPS }
        .map { spanI -> spanI.coerceIn(loSpanI, hiSpanI) - curSpanI }
        .sorted()
        .fold(mutableListOf<Float>()) { acc, d ->
            if (acc.isEmpty() || abs(acc.last() - d) > 0.5f) acc.add(d)
            acc
        }

    return DividerBounds(
        minDeltaDp = loSpanI - curSpanI,
        maxDeltaDp = hiSpanI - curSpanI,
        snapDeltasDp = snapDeltas,
    )
}

/**
 * Moves [dividerId] by [deltaDp] along its split axis, clamped so no card drops below [minSizes].
 * When [snap] is true, snaps magnetically to 1/3, 1/2, 2/3, or equal within [snapThreshold]
 * (fraction of the split's usable span). Returns [root] unchanged if [dividerId] is invalid.
 */
internal fun moveDivider(
    root: DashNode,
    dividerId: DividerId,
    deltaDp: Float,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
    snap: Boolean = true,
    snapThreshold: Float = DEFAULT_SNAP_THRESHOLD,
): DashNode {
    if (!deltaDp.isFinite()) return root
    val located = locateSplit(root, dividerId.path, widthDp, heightDp, gutterDp) ?: return root
    val bounds = dividerBounds(root, dividerId, widthDp, heightDp, gutterDp, minSizes) ?: return root
    val split = located.split
    val i = dividerId.index
    val g = gutterDp.coerceAtLeast(0f)
    val n = split.children.size
    val totalSpan = if (split.axis == SplitAxis.HORIZONTAL) located.rect.width else located.rect.height
    val effGutter = if (n > 1) minOf(g, totalSpan / (n - 1)) else 0f
    val usable = (totalSpan - effGutter * (n - 1)).coerceAtLeast(0f)
    if (usable <= 0f) return root

    val clampedDelta = bounds.clampDelta(deltaDp)
    val finalDelta = if (snap && snapThreshold > 0f && bounds.snapDeltasDp.isNotEmpty()) {
        val thresholdDp = usable * snapThreshold
        val nearest = bounds.snapDeltasDp.minByOrNull { abs(it - clampedDelta) }
        if (nearest != null && abs(nearest - clampedDelta) <= thresholdDp) nearest else clampedDelta
    } else {
        clampedDelta
    }

    val weightSum = split.weights.sum()
    val norm = split.weights.map { it / weightSum }.toMutableList()
    val pairShare = norm[i] + norm[i + 1]
    val newShareI = ((norm[i] * usable + finalDelta) / usable).coerceIn(MIN_WEIGHT_EPS, pairShare - MIN_WEIGHT_EPS)
    val newShareNext = (pairShare - newShareI).coerceAtLeast(MIN_WEIGHT_EPS)
    norm[i] = newShareI
    norm[i + 1] = newShareNext
    val newSum = norm.sum()
    val updatedSplit = split.copy(weights = norm.map { it / newSum })
    return replaceAtPath(root, dividerId.path, updatedSplit)
}

private fun replaceAtPath(node: DashNode, path: List<Int>, replacement: DashNode): DashNode {
    if (path.isEmpty()) return replacement
    val split = node as? DashNode.Split ?: return node
    val idx = path.first()
    if (idx !in split.children.indices) return node
    val nextChildren = split.children.toMutableList()
    nextChildren[idx] = replaceAtPath(split.children[idx], path.drop(1), replacement)
    return split.copy(children = nextChildren)
}

// ---------------------------------------------------------------- tree edits

/**
 * Swaps two leaves by their stable ids. Each [DashNode.Leaf] moves with its own [DashNode.Leaf.id]
 * so Compose `key(leaf.id)` keeps the map surface alive across swaps.
 */
internal fun swapLeaves(root: DashNode, idA: String, idB: String): DashNode {
    if (idA == idB) return root
    val leafA = root.findLeaf(idA) ?: return root
    val leafB = root.findLeaf(idB) ?: return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> when (node.id) {
            idA -> leafB
            idB -> leafA
            else -> node
        }
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/**
 * Splits [targetLeafId] to insert a new card of type [cardId]. If [axis] is null, splits along
 * the target leaf's longer dimension computed from [widthDp] x [heightDp] (horizontal if wide or
 * square, vertical if tall). If [after] is true the new card goes right/below; otherwise left/above.
 */
internal fun addCard(
    root: DashNode,
    targetLeafId: String,
    cardId: String,
    axis: SplitAxis? = null,
    after: Boolean = true,
    widthDp: Float = 0f,
    heightDp: Float = 0f,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    newLeafId: String? = null,
): DashNode {
    if (cardId.isBlank()) return root
    val existing = root.leaves()
    if (existing.none { it.id == targetLeafId }) return root

    val resolvedAxis = axis ?: run {
        val rect = if (widthDp > 0f && heightDp > 0f) {
            layoutGeometry(root, widthDp, heightDp, gutterDp).rectOf(targetLeafId)
        } else {
            null
        }
        if (rect == null || rect.width >= rect.height) SplitAxis.HORIZONTAL else SplitAxis.VERTICAL
    }

    val usedIds = existing.mapTo(HashSet()) { it.id }
    val leafId = nextUniqueLeafId(cardId, usedIds, preferred = newLeafId)
    val newLeaf = DashNode.Leaf(id = leafId, cardId = cardId)

    fun insert(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == targetLeafId) {
            val pair = if (after) listOf(node, newLeaf) else listOf(newLeaf, node)
            DashNode.Split(resolvedAxis, pair, listOf(0.5f, 0.5f))
        } else {
            node
        }
        is DashNode.Split -> node.copy(children = node.children.map(::insert))
    }
    return normalizeTree(insert(root))
}

/**
 * Adds [cardId] as a whole new column of the dashboard ([axis] HORIZONTAL: at the right, full
 * height) or row (VERTICAL: at the bottom, full width). A dashboard already split that way gets one
 * more part, an equal share taken from the others; otherwise the whole layout and the new card
 * split, the new card a third.
 */
internal fun addEdgeCard(root: DashNode, cardId: String, axis: SplitAxis, newLeafId: String? = null): DashNode {
    if (cardId.isBlank()) return root
    val used = root.leaves().mapTo(HashSet()) { it.id }
    val leaf = DashNode.Leaf(id = nextUniqueLeafId(cardId, used, preferred = newLeafId), cardId = cardId)
    val next = if (root is DashNode.Split && root.axis == axis) {
        val share = 1f / (root.children.size + 1)
        val total = root.weights.sum().takeIf { it > 0f } ?: 1f
        root.copy(children = root.children + leaf, weights = root.weights.map { it / total * (1f - share) } + share)
    } else {
        DashNode.Split(axis, listOf(root, leaf), listOf(2f / 3f, 1f / 3f))
    }
    return normalizeTree(next)
}

/** Whether splitting [targetLeafId] to add [cardId] still fits every card's minimum size. */
internal fun canAddCard(
    root: DashNode,
    targetLeafId: String,
    cardId: String,
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    axis: SplitAxis? = null,
    minSizes: DashMinSizes = DEFAULT_MIN_SIZES,
): Boolean {
    val next = addCard(root, targetLeafId, cardId, axis = axis, widthDp = widthDp, heightDp = heightDp, gutterDp = gutterDp)
    return next != root && fits(next, widthDp, heightDp, gutterDp, minSizes)
}

/** Whether [leafId] can be removed without emptying the dashboard. */
internal fun canRemoveLeaf(root: DashNode, leafId: String): Boolean {
    val all = root.leaves()
    return all.size > 1 && all.any { it.id == leafId }
}

/**
 * Removes [leafId] from [root], collapsing any resulting single-child split so its sibling(s) take
 * the freed space. Never removes the last remaining card.
 */
internal fun removeLeaf(root: DashNode, leafId: String): DashNode {
    if (!canRemoveLeaf(root, leafId)) return root
    fun prune(node: DashNode): DashNode? = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) null else node
        is DashNode.Split -> {
            val keptChildren = ArrayList<DashNode>(node.children.size)
            val keptWeights = ArrayList<Float>(node.weights.size)
            for (i in node.children.indices) {
                val kept = prune(node.children[i])
                if (kept != null) {
                    keptChildren.add(kept)
                    keptWeights.add(node.weights[i])
                }
            }
            when (keptChildren.size) {
                0 -> null
                1 -> keptChildren[0]
                else -> DashNode.Split(node.axis, keptChildren, keptWeights)
            }
        }
    }
    return normalizeTree(prune(root) ?: root)
}

/** Changes the card type displayed in [leafId] (the first, in a shared slot), keeping its slot position, stable id, and flags. */
internal fun changeCard(root: DashNode, leafId: String, newCardId: String): DashNode {
    if (newCardId.isBlank()) return root
    if (root.findLeaf(leafId) == null) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.withCards(listOf(newCardId) + node.more) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/**
 * The slot with [cards] in it, the first as its [DashNode.Leaf.cardId]: blanks and repeats are
 * dropped, and with none left it stays as it is. The map never shares its slot (its surface would be
 * torn down on every change): first, it has the slot alone; after another card, it's left out.
 */
internal fun DashNode.Leaf.withCards(cards: List<String>, rotateSeconds: Int = this.rotateSeconds): DashNode.Leaf {
    val valid = cards.filter { it.isNotBlank() }.distinct()
    val first = valid.firstOrNull() ?: return this
    val more = if (first == DashCard.MAP.id) emptyList() else valid.drop(1).filter { it != DashCard.MAP.id }
    return copy(cardId = first, more = more, rotateSeconds = if (more.isEmpty()) 0 else rotateSeconds.coerceIn(0, MAX_ROTATE_SECONDS))
}

/** Sets the cards sharing [leafId]'s slot and the seconds between them (see [withCards]). */
internal fun setLeafCards(root: DashNode, leafId: String, cards: List<String>, rotateSeconds: Int): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    val next = current.withCards(cards, rotateSeconds)
    if (next == current) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) next else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** Whether this slot shrinks to a strip, rather than closing up, when empty ([MINIMIZING_CARDS]): not one that's shared. */
internal val DashNode.Leaf.shrinksWhenEmpty: Boolean get() = more.isEmpty() && cardId in MINIMIZING_CARDS

/** Sets whether [leafId] collapses when it has nothing to show (neighbours take its space). */
internal fun setHideWhenEmpty(root: DashNode, leafId: String, hideWhenEmpty: Boolean): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    if (current.hideWhenEmpty == hideWhenEmpty) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(hideWhenEmpty = hideWhenEmpty) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** Sets [leafId]'s own corner radius (see [DashNode.Leaf.cornerDp]); null: its layout's. */
internal fun setLeafCorner(root: DashNode, leafId: String, cornerDp: Int?): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    val corner = cornerDp?.let { clampCorner(it, round = true) }
    if (current.cornerDp == corner) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(cornerDp = corner) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** Sets [leafId]'s own background (ARGB, see [DashNode.Leaf.colorArgb]); null: its layout's. */
internal fun setLeafColor(root: DashNode, leafId: String, colorArgb: Int?): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    if (current.colorArgb == colorArgb) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(colorArgb = colorArgb) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** Sets whether [leafId] shows the playing track's art behind it (see [DashNode.Leaf.showArt]). */
internal fun setLeafShowArt(root: DashNode, leafId: String, show: Boolean): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    if (current.showArt == show) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(showArt = show) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** Sets how strongly [leafId]'s album art shows (see [DashNode.Leaf.artOpacity]). */
internal fun setLeafArtOpacity(root: DashNode, leafId: String, percent: Int): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    val v = clampArtOpacity(percent)
    if (current.artOpacity == v) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(artOpacity = v) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** The album art's default strength: faint, so the bars stay the main thing. */
internal const val DEFAULT_ART_OPACITY = 30
internal const val ART_OPACITY_STEP = 10

internal fun clampArtOpacity(percent: Int): Int = percent.coerceIn(ART_OPACITY_STEP, 100)

/** Sets [leafId]'s own picture ([CardImages] id); null: its layout's. */
internal fun setLeafImage(root: DashNode, leafId: String, imageId: String?): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    if (imageId != null && !validCardImageId(imageId)) return root
    if (current.imageId == imageId) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(imageId = imageId) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** Sets [leafId]'s visualizer bar colours (see [DashNode.Leaf.barColors]); anything else is ignored. */
internal fun setLeafBarColors(root: DashNode, leafId: String, barColors: String?): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    if (barColors != null && !validBarColors(barColors)) return root
    if (current.barColors == barColors) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(barColors = barColors) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** Bar colours from low to high notes, as the app's "Spectrum". */
internal const val BARS_SPECTRUM = "spectrum"
/** Bar colours in the theme's accent. */
internal const val BARS_THEME = "theme"
/** [BARS_SPECTRUM], [BARS_THEME] or a saved colour ("#AARRGGBB"). */
internal fun validBarColors(value: String): Boolean = value == BARS_SPECTRUM || value == BARS_THEME || decodeColor(value) != null

/** The most space a card can keep around itself in its slot (dp). */
internal const val MAX_CARD_PAD = 48

internal fun clampCardPad(dp: Int): Int = dp.coerceIn(0, MAX_CARD_PAD)

/**
 * A slot shrunk by the card's [padDp]; never below half the slot's shorter side, so a small slot
 * keeps a card.
 */
internal fun DashRect.padded(padDp: Int): DashRect {
    val p = minOf(clampCardPad(padDp).toFloat(), minOf(width, height) / 4f).coerceAtLeast(0f)
    return DashRect(left + p, top + p, width - 2 * p, height - 2 * p)
}

/** The widest line around a card (dp), and the width a first colour picks. */
internal const val MAX_CARD_BORDER = 8
internal const val DEFAULT_CARD_BORDER = 2

internal fun clampCardBorder(dp: Int): Int = dp.coerceIn(0, MAX_CARD_BORDER)

/** Sets the line around [leafId] (see [DashNode.Leaf.borderArgb]); a null colour or 0 dp: none. */
internal fun setLeafBorder(root: DashNode, leafId: String, colorArgb: Int?, widthDp: Int): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    val w = if (colorArgb == null) 0 else clampCardBorder(widthDp)
    val c = colorArgb.takeIf { w > 0 }
    if (current.borderArgb == c && current.borderDp == w) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(borderArgb = c, borderDp = w) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

internal fun setLeafPad(root: DashNode, leafId: String, padDp: Int): DashNode {
    val pad = clampCardPad(padDp)
    val current = root.findLeaf(leafId) ?: return root
    if (current.padDp == pad) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(padDp = pad) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** Sets the channel [leafId]'s visualizer shows (see [DashNode.Leaf.channel]). */
internal fun setLeafChannel(root: DashNode, leafId: String, channel: Mix): DashNode {
    val current = root.findLeaf(leafId) ?: return root
    if (current.channel == channel) return root
    fun rewrite(node: DashNode): DashNode = when (node) {
        is DashNode.Leaf -> if (node.id == leafId) node.copy(channel = channel) else node
        is DashNode.Split -> node.copy(children = node.children.map(::rewrite))
    }
    return rewrite(root)
}

/** The largest corner radius a slider offers, in dp: well rounded on any card. */
internal const val DASH_CORNER_MAX = 40
internal const val DASH_CORNER_STEP = 2

/** A layout's gap between cards and its outer margin: 0 to this many dp, in steps of [DASH_GAP_STEP]. */
internal const val DASH_GAP_MAX = 32
internal const val DASH_GAP_STEP = 2

/** The longest the cards sharing a slot can wait to change by themselves, in seconds. */
internal const val MAX_ROTATE_SECONDS = 600

/**
 * The gap, margin or corners for a slider thumb at [dp] of [max], saved as null for the theme's
 * ([themeDp]): near it the thumb sticks to it, elsewhere it goes by [DASH_GAP_STEP]. Less than a
 * screen reader's step (a twentieth of the slider, 1.6 dp or more), so it doesn't hold that.
 */
internal fun snapToTheme(dp: Float, themeDp: Float = DEFAULT_GUTTER_DP, max: Int = DASH_GAP_MAX): Int? =
    if (abs(dp - themeDp) <= 1.5f) null
    else (Math.round(dp / DASH_GAP_STEP) * DASH_GAP_STEP).coerceIn(0, max)

/**
 * Where a layout's cards go in a [widthDp] x [heightDp] dashboard laid out with a [gutterDp] margin
 * all round: its own margin moves the cards by the difference ([inset], negative to reach further
 * out), its own gap goes between them. Null: the gutter, as before these existed.
 */
internal data class DashSpacing(val gapDp: Float, val inset: Float) {
    fun width(widthDp: Float) = widthDp - 2 * inset
    fun height(heightDp: Float) = heightDp - 2 * inset
}

internal fun dashSpacing(gapDp: Int?, marginDp: Int?, gutterDp: Float) =
    DashSpacing(gapDp?.toFloat() ?: gutterDp, (marginDp?.toFloat() ?: gutterDp) - gutterDp)

/** A card's own corners at "Round": half its shorter side, so a square card is a circle and a wide one a pill. */
internal const val DASH_CORNER_ROUND = 1000

/** [dp] within 0..[DASH_CORNER_MAX], or [DASH_CORNER_ROUND] where allowed ([round]: a card's own, not a layout's). */
internal fun clampCorner(dp: Int, round: Boolean): Int =
    if (round && dp >= DASH_CORNER_ROUND) DASH_CORNER_ROUND else dp.coerceIn(0, DASH_CORNER_MAX)

/** A card's corners: its own, else its layout's, else null (the theme's, as before corners could be set). */
internal fun resolveCardCorner(leafCornerDp: Int?, layoutCornerDp: Int?): Int? = leafCornerDp ?: layoutCornerDp

/** The car editor's corner button goes through these (null: the theme's, or for a card its layout's). */
internal val LAYOUT_CORNER_STEPS: List<Int?> = listOf(null, 0, 8, 16, 24, 32, DASH_CORNER_MAX)
internal val CARD_CORNER_STEPS: List<Int?> = LAYOUT_CORNER_STEPS + DASH_CORNER_ROUND

/**
 * One step of [steps] [up] or down from [current]: up from the last (or down from the first) wraps
 * through null, the theme's (a layout) or the layout's (a card). A value set on the phone between two
 * steps goes to the nearest one that way.
 */
internal fun stepCorner(steps: List<Int?>, current: Int?, up: Boolean): Int? {
    val values = steps.filterNotNull()
    if (up) return nextCornerStep(steps, current)
    if (current == null) return values.last()
    return values.lastOrNull { it < current }
}

/** The step after [current] in [steps], back to the first after the last; a value set on the phone goes to the next step up. */
internal fun nextCornerStep(steps: List<Int?>, current: Int?): Int? {
    if (current == null) return steps.getOrNull(1)
    val next = steps.firstOrNull { it != null && it > current }
    return next ?: steps.first()
}

internal fun nextUniqueLeafId(base: String, usedIds: Set<String>, preferred: String? = null): String {
    if (!preferred.isNullOrBlank() && preferred !in usedIds) return preferred
    val seed = base.trim().ifEmpty { "card" }
    if (seed !in usedIds) return seed
    var n = 2
    while ("$seed-$n" in usedIds) n++
    return "$seed-$n"
}

// ---------------------------------------------------------------- empty cards & default tree

/**
 * Prepares a saved [root] for live display given which card ids currently have content ([hasContent]).
 *
 * With [EmptyCardPolicy.COLLAPSE] (default), all empty cards are dropped and their siblings take
 * the space. With [EmptyCardPolicy.PER_CARD], only empty cards flagged [DashNode.Leaf.hideWhenEmpty]
 * collapse, while unflagged cards keep their slot. A shared slot is empty when all its cards are. In both modes, at least the first leaf stays if
 * every card would collapse so the screen is never blank. Pass [EmptyCardPolicy.KEEP] in edit mode.
 */
internal fun resolveEmptyCards(
    root: DashNode,
    hasContent: (String) -> Boolean,
    policy: EmptyCardPolicy = EmptyCardPolicy.COLLAPSE,
): DashNode {
    if (policy == EmptyCardPolicy.KEEP) return root
    fun filter(node: DashNode): DashNode? = when (node) {
        is DashNode.Leaf -> {
            val keep = when (policy) {
                EmptyCardPolicy.COLLAPSE -> node.cards.any(hasContent)
                EmptyCardPolicy.PER_CARD -> !node.hideWhenEmpty || node.cards.any(hasContent)
                EmptyCardPolicy.KEEP -> true
            }
            if (keep) node else null
        }
        is DashNode.Split -> {
            val keptChildren = ArrayList<DashNode>(node.children.size)
            val keptWeights = ArrayList<Float>(node.weights.size)
            for (i in node.children.indices) {
                val kept = filter(node.children[i])
                if (kept != null) {
                    keptChildren.add(kept)
                    keptWeights.add(node.weights[i])
                }
            }
            when (keptChildren.size) {
                0 -> null
                1 -> keptChildren[0]
                else -> DashNode.Split(node.axis, keptChildren, keptWeights)
            }
        }
    }
    val filtered = filter(root)
    return if (filtered != null) normalizeTree(filtered) else root.leaves().first()
}

/**
 * AARE's automatic dashboard tree for a container of [widthDp] x [heightDp] dp: the same as the
 * dashboard draws without a saved layout, from the screen's shape (`dashboardLayout(width, height,
 * gutter)`) and the card rules of `dashboardLayout(order, slots, mapBig, shown)` in
 * `ui/car/DashboardOrder.kt`, on card ids so unknown ones work too.
 *
 * Used both for unknown head units / automatic mode and for "Reset to default".
 */
internal fun defaultDashLayout(
    widthDp: Float,
    heightDp: Float,
    gutterDp: Float = DEFAULT_GUTTER_DP,
    cardOrder: List<String> = DashCard.DEFAULT.map { it.id },
    isVisible: (String) -> Boolean = { true },
    fallbackCardId: String = DashCard.MAP.id,
    mapBig: Boolean = false,
): DashNode {
    val g = gutterDp.coerceAtLeast(0f)
    val shape = dashboardLayout(widthDp, heightDp, g)
    val maxSlots = if (shape == DashLayout.NARROW) 2 else 3
    val order = cardOrder.filter { it.isNotBlank() }.distinct()
    val map = DashCard.MAP.id

    // The cards in drawing order, the index of the big one, and whether it comes before the others.
    val cards: List<String>
    val big: Int
    val bigFirst: Boolean
    if (!mapBig || map !in order) {
        cards = order.filter(isVisible).take(maxSlots).ifEmpty { listOf(fallbackCardId) }
        big = 0
        bigFirst = true
    } else {
        // The map first, on the left, wherever it is in the order: as the first card is without the setting.
        cards = listOf(map) + order.filter { it != map && isVisible(it) }.take(maxSlots - 1)
        big = 0
        bigFirst = true
    }
    // 0 for the big card, then 1, 2... for the others in order (DashSlots.rank).
    fun rank(i: Int) = when {
        i == big -> 0
        i < big -> i + 1
        else -> i
    }

    fun leaf(cardId: String) = DashNode.Leaf(id = cardId, cardId = cardId)
    if (cards.size == 1) return leaf(cards[0])

    return when (shape) {
        DashLayout.PORTRAIT -> {
            // Stacked: weights 1.6 and 1.0 for the first two, a 180 dp third card when present.
            val byRank = if (cards.size == 2) {
                listOf(1.6f, 1f)
            } else {
                val usable = heightDp - 2f * g
                if (usable > 180f) {
                    val rest = usable - 180f
                    listOf(rest * (1.6f / 2.6f), rest * (1f / 2.6f), 180f)
                } else {
                    listOf(1.6f, 1f, 0.8f)
                }
            }
            normalizeTree(DashNode.Split(SplitAxis.VERTICAL, cards.map(::leaf), cards.indices.map { byRank[rank(it)] }))
        }
        DashLayout.NARROW -> {
            // One big card and a 112 dp strip.
            val usable = heightDp - g
            val byRank = if (usable > 112f) listOf(usable - 112f, 112f) else listOf(1f, 0.5f)
            normalizeTree(DashNode.Split(SplitAxis.VERTICAL, cards.map(::leaf), cards.indices.map { byRank[rank(it)] }))
        }
        DashLayout.THREE_COLUMNS -> {
            // Up to three cards side by side (1.6 : 1.0 : 0.9).
            val byRank = listOf(BIG_WEIGHT, MEDIA_WEIGHT, THIRD_WEIGHT)
            normalizeTree(DashNode.Split(SplitAxis.HORIZONTAL, cards.map(::leaf), cards.indices.map { byRank[rank(it)] }))
        }
        DashLayout.BIG_AND_STACKED -> {
            // The big card (1.65) beside a column (1.0) of the others, stacked 1.3 : 1.0.
            val rest = cards.filterIndexed { i, _ -> i != big }
            val column: DashNode = if (rest.size == 1) {
                leaf(rest[0])
            } else {
                DashNode.Split(SplitAxis.VERTICAL, rest.map(::leaf), listOf(1.3f, 1f))
            }
            val bigLeaf = leaf(cards[big])
            val children = if (bigFirst) listOf(bigLeaf, column) else listOf(column, bigLeaf)
            val weights = if (bigFirst) listOf(1.65f, 1f) else listOf(1f, 1.65f)
            normalizeTree(DashNode.Split(SplitAxis.HORIZONTAL, children, weights))
        }
    }
}

// ---------------------------------------------------------------- minimized cards

/**
 * Cards that, set to hide when empty, shrink to a strip instead: they always have a little to show
 * (the phone: battery and signal), the rest only sometimes (the phone: a call).
 */
internal val MINIMIZING_CARDS: Set<String> = setOf(DashCard.PHONE.id)

/** A minimized card's size along its split: one line in a column of cards, a narrow column in a row. */
internal const val MINIMIZED_ROW_DP = 52f
internal const val MINIMIZED_COLUMN_DP = 110f

/**
 * Shrinks each leaf in [ids] to a strip ([MINIMIZED_ROW_DP] tall in a vertical split, [MINIMIZED_COLUMN_DP]
 * wide in a horizontal one), its siblings sharing what it gives up. A leaf that's already smaller, or one
 * that isn't in a split (the only card), stays as it is.
 */
internal fun minimizeLeaves(root: DashNode, ids: Set<String>, widthDp: Float, heightDp: Float, gutterDp: Float = DEFAULT_GUTTER_DP): DashNode {
    if (ids.isEmpty()) return root
    val g = gutterDp.coerceAtLeast(0f)
    fun walk(node: DashNode, w: Float, h: Float): DashNode {
        if (node !is DashNode.Split) return node
        val n = node.children.size
        val span = if (node.axis == SplitAxis.HORIZONTAL) w else h
        val usable = (span - g * (n - 1)).coerceAtLeast(0f)
        val sum = node.weights.sum()
        val shares = node.weights.map { it / sum }.toMutableList()
        if (usable > 0f) {
            val strip = (if (node.axis == SplitAxis.VERTICAL) MINIMIZED_ROW_DP else MINIMIZED_COLUMN_DP) / usable
            val small = node.children.indices.filter { i ->
                val c = node.children[i]
                c is DashNode.Leaf && c.id in ids && shares[i] > strip
            }
            // Never every card of a split: one has to take the space.
            if (small.isNotEmpty() && small.size < n) {
                val freed = small.sumOf { (shares[it] - strip).toDouble() }.toFloat()
                val others = node.children.indices.filter { it !in small }
                val othersSum = others.sumOf { shares[it].toDouble() }.toFloat()
                for (i in small) shares[i] = strip
                for (i in others) shares[i] += freed * (if (othersSum > 0f) shares[i] / othersSum else 1f / others.size)
            }
        }
        val children = node.children.mapIndexed { i, c ->
            val along = usable * shares[i]
            if (node.axis == SplitAxis.HORIZONTAL) walk(c, along, h) else walk(c, w, along)
        }
        return node.copy(children = children, weights = shares)
    }
    return walk(root, widthDp, heightDp)
}
