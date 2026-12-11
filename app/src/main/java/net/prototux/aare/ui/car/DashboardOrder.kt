package net.prototux.aare.ui.car

/** A place in the dashboard's order: one of AARE's cards ([DashCard]) or one of the user's own ([FaceCard]). */
sealed interface DashItem {
    /** Stored in the settings and in saved layouts: never change it once released. */
    val id: String
}

/** One of the user's own cards, drawn from its file (`FaceStore`). */
data class FaceCard(val faceId: String) : DashItem {
    override val id: String get() = PREFIX + faceId

    companion object {
        const val PREFIX = "face:"

        /** The card of a saved id, or null when it isn't one of the user's cards. */
        fun of(id: String): FaceCard? = if (id.startsWith(PREFIX) && id.length > PREFIX.length) FaceCard(id.removePrefix(PREFIX)) else null
    }
}

/** A card of AARE's the dashboard can show. */
enum class DashCard(override val id: String) : DashItem {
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
    /** The time, in the style picked on the phone (Car screen > Clock and custom cards). */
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
    VISUALIZER("visualizer");

    companion object {
        /** The cards of a saved list of ids, in order: unknown ids dropped, each card once. */
        fun parse(ids: List<String>): List<DashItem> = ids.mapNotNull { id -> FaceCard.of(id) ?: byId(id) }.distinct()

        /** AARE's card with this saved id, or null (one of the user's, or from a later version). */
        fun byId(id: String): DashCard? = entries.firstOrNull { it.id == id }

        /** Before the dashboard was configurable: the map, the music, the next event, else the latest notification. */
        val DEFAULT = listOf(MAP, MEDIA, CALENDAR, NOTIFICATION)
    }
}

/**
 * The cards to draw, in slot order: the user's [order], skipping those with nothing to show now
 * ([shown]: no calendar event, no notification…), at most [slots]. The first slot is the big one.
 * The map if nothing is left, so the dashboard is never empty.
 */
internal fun dashboardSlots(order: List<DashItem>, slots: Int, shown: (DashItem) -> Boolean): List<DashItem> =
    order.filter(shown).take(slots).ifEmpty { listOf(DashCard.MAP) }

/**
 * The cards to draw, in drawing order, and the index in [cards] of the one that gets the big size.
 * [bigFirst]: the big card comes before the others in the user's order, so in the default row its slot is drawn first.
 */
internal data class DashSlots(val cards: List<DashItem>, val big: Int, val bigFirst: Boolean)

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
internal fun dashboardLayout(order: List<DashItem>, slots: Int, mapBig: Boolean, shown: (DashItem) -> Boolean): DashSlots {
    if (!mapBig || DashCard.MAP !in order) return DashSlots(dashboardSlots(order, slots, shown), 0, bigFirst = true)
    val others = order.filter { it != DashCard.MAP && shown(it) }.take(slots - 1).toSet()
    val cards = order.filter { it == DashCard.MAP || it in others }
    return DashSlots(cards, cards.indexOf(DashCard.MAP), bigFirst = order.first() == DashCard.MAP)
}

/** This order with [card] shown (added at the end) or hidden. The last card stays: an empty dashboard is no use. */
internal fun List<DashItem>.withCard(card: DashItem, shown: Boolean): List<DashItem> = when {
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


/**
 * The cards taking turns in the last place of the automatic dashboard (Settings.dashboardTakeTurns),
 * by id: the one that has the place ([leaves], the cards drawn, the last that isn't the map), then
 * those of [order] there was no room for that have something to show ([visible]). The map never
 * takes turns: its surface would be torn down and rebuilt on every change. Empty when there is
 * nothing to take turns with.
 */
internal fun dashboardTurns(order: List<String>, leaves: List<String>, visible: (String) -> Boolean): List<String> {
    val holder = leaves.lastOrNull { it != DashCard.MAP.id } ?: return emptyList()
    val rest = order.filter { it != DashCard.MAP.id && it !in leaves && visible(it) }
    return if (rest.isEmpty()) emptyList() else listOf(holder) + rest
}

/** The card of [turning] that comes after [current] when the cards change by themselves, round and round; null to stay. */
internal fun <T> nextInTurn(turning: List<T>, current: T): T? {
    val i = turning.indexOf(current)
    return if (i < 0 || turning.size < 2) null else turning[(i + 1) % turning.size]
}

/** What a card's place in the automatic order means, for the settings' list. */
internal enum class DashZone { BIG, FIXED, TURNING }

/**
 * Each card of [order]'s zone on the usual screen (3 places), with *Cards without room take turns*
 * on: the big one, those that always show, and those that take turns in the last place. The
 * settings draw a line between zones. As on the dashboard, the map never takes turns.
 */
internal fun dashboardZones(order: List<DashItem>, mapBig: Boolean): Map<DashItem, DashZone> {
    val layout = dashboardLayout(order, 3, mapBig) { true }
    val turns = dashboardTurns(order.map { it.id }, layout.cards.map { it.id }) { true }.toSet()
    return order.associateWith { card ->
        when {
            card == layout.cards[layout.big] -> DashZone.BIG
            card.id in turns -> DashZone.TURNING
            else -> DashZone.FIXED
        }
    }
}
