package net.prototux.aare.ui.car

/** A card the dashboard can show. */
enum class DashCard(
    /** Stored in the settings: never change it once released. */
    val id: String,
) {
    MAP("map"),
    MEDIA("media"),
    CALENDAR("calendar"),
    NOTIFICATION("notification"),
    WEATHER("weather"),
    /** Smart-home values and buttons; shown only once some are set up. */
    HOME("home"),

    /** The car from the OBD2 adapter (the Cockpit app): only with that setting on, and while it reads. */
    CAR("car"),
    /** The next turn and the trip (arrival, time and distance left) while a navigation app guides. */
    TRIP("trip"),
    CLOCK("clock"),
    /** Battery, signal and calls; on the dashboard it replaces the floating call strip. */
    PHONE("phone"),
    /** The car's speed sensor. */
    SPEED("speed"),
    /** Fuel, range, odometer, tyres, doors…: what the car sends, if anything. */
    VEHICLE("vehicle"),
    /** The playing app's queue: what's next, press a track to play it. */
    QUEUE("queue"),
    /** The music visualizer on its own, while music plays. */
    VISUALIZER("visualizer"),
    /** A video docked from the floating player. */
    VIDEO("video");

    companion object {
        /** The cards of a saved list of ids, in order: unknown ids dropped, each card once. */
        fun parse(ids: List<String>): List<DashCard> = ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }.distinct()

        /** Before the dashboard was configurable: the map, the music, the next event, else the latest notification. */
        val DEFAULT = listOf(MAP, MEDIA, CALENDAR, NOTIFICATION)
    }
}

/**
 * The cards to draw, in slot order: the user's [order], skipping those with nothing to show now
 * ([shown]: no calendar event, no notification…), at most [slots]. The first slot is the big one.
 * The map if nothing is left, so the dashboard is never empty.
 */
internal fun dashboardSlots(order: List<DashCard>, slots: Int, shown: (DashCard) -> Boolean): List<DashCard> =
    order.filter(shown).take(slots).ifEmpty { listOf(DashCard.MAP) }

/**
 * The cards to draw, in drawing order, and the index in [cards] of the one that gets the big size.
 * [bigFirst]: the big card comes before the others in the user's order, so in the default row its slot is drawn first.
 */
internal data class DashSlots(val cards: List<DashCard>, val big: Int, val bigFirst: Boolean)

/** 0 for the big card, then 1, 2… for the others in their order: the position in the size list. */
internal fun DashSlots.rank(i: Int): Int = when {
    i == big -> 0
    i < big -> i + 1
    else -> i
}

/**
 * [dashboardSlots] and which card is big: the first, or with [mapBig] the map wherever it is in [order].
 * The map then takes a slot even past the [slots] limit; the other cards fill the rest, in order.
 * Its side follows [order], not the cards drawn: [DashSlots.bigFirst] only when the map is first in [order].
 */
internal fun dashboardLayout(order: List<DashCard>, slots: Int, mapBig: Boolean, shown: (DashCard) -> Boolean): DashSlots {
    if (!mapBig || DashCard.MAP !in order) return DashSlots(dashboardSlots(order, slots, shown), 0, bigFirst = true)
    val others = order.filter { it != DashCard.MAP && shown(it) }.take(slots - 1).toSet()
    val cards = order.filter { it == DashCard.MAP || it in others }
    return DashSlots(cards, cards.indexOf(DashCard.MAP), bigFirst = order.first() == DashCard.MAP)
}

/** This order with [card] shown (added at the end) or hidden. The last card stays: an empty dashboard is no use. */
internal fun List<DashCard>.withCard(card: DashCard, shown: Boolean): List<DashCard> = when {
    shown -> if (card in this) this else this + card
    size <= 1 -> this
    else -> this - card
}

/**
 * This list with the item at [index] moved [by] places (clamped to the list); out of range, the
 * list unchanged. Generic on purpose: every user-ordered list (the dashboard's cards, the rail's
 * apps, and any order added later) moves its items with this one helper.
 */
internal fun <T> List<T>.movedBy(index: Int, by: Int): List<T> {
    if (index !in indices) return this
    val list = toMutableList()
    list.add((index + by).coerceIn(0, lastIndex), list.removeAt(index))
    return list
}

/**
 * This saved order with the item at [index] of the [shown] ones moved [by] places. Items not shown
 * now (hidden, uninstalled) keep their slots, so one coming back is where it was: the shown ones
 * fill their old slots in the new order, new ones go at the end.
 */
internal fun <T> List<T>.movedAmong(shown: List<T>, index: Int, by: Int): List<T> {
    val queue = ArrayDeque(shown.movedBy(index, by))
    val set = shown.toSet()
    return mapNotNull { if (it in set) queue.removeFirstOrNull() else it } + queue
}

/** How the automatic dashboard arranges its cards for a screen. */
internal enum class DashLayout { PORTRAIT, NARROW, THREE_COLUMNS, BIG_AND_STACKED }

/** The automatic arrangement for a dashboard [width] x [height] (dp): the screen's shape decides. */
internal fun dashboardLayout(width: Float, height: Float, @Suppress("UNUSED_PARAMETER") gutter: Float): DashLayout = when {
    // portrait screens (720x1280, 1080x1920…): the cards stacked, the first two sharing the height
    height > width * 1.2f && height >= 700f -> DashLayout.PORTRAIT
    // small screens: one big card, the other as a strip
    width < 560f -> DashLayout.NARROW
    // very wide screens (1920x720, 2560x720…): three cards side by side, like Android Auto's
    width > height * 2.1f -> DashLayout.THREE_COLUMNS
    // the big card, and the others stacked beside it, the first of them taller
    else -> DashLayout.BIG_AND_STACKED
}

/** Weights of the three side-by-side cards. */
internal const val BIG_WEIGHT = 1.6f
internal const val MEDIA_WEIGHT = 1f
internal const val THIRD_WEIGHT = 0.9f
