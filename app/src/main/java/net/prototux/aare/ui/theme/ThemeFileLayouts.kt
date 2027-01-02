package net.prototux.aare.ui.theme

import androidx.compose.runtime.Immutable
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.LayoutProblem
import net.prototux.aare.ui.car.cutIntoCards
import org.json.JSONArray
import org.json.JSONObject

/** A dashboard layout a theme brings, as its file has it: the cards by their ids, in percent of the dashboard. */
@Immutable
internal data class FileLayout(val name: String, val screen: FileScreen = FileScreen.ANY, val cards: List<FileCard>) {
    fun forCar() = ThemeLayout(name, cards.associate { it.id to CardPlace(it.left, it.top, it.width, it.height) }, LayoutScreen.entries.first { it.id == screen.id })
}

/** [left], [top], [width] and [height] in percent. */
@Immutable
internal data class FileCard(val id: String, val left: Float, val top: Float, val width: Float, val height: Float) {
    fun overlaps(other: FileCard) =
        left + width > other.left + SLACK && other.left + other.width > left + SLACK &&
            top + height > other.top + SLACK && other.top + other.height > top + SLACK

    val fits: Boolean get() = left >= 0f && top >= 0f && left + width <= 100f + SLACK && top + height <= 100f + SLACK

    private companion object {
        /** Thirds don't add up to 100 exactly. */
        const val SLACK = 0.5f
    }
}

/** The car screens a layout is for. */
internal enum class FileScreen(override val id: String) : SkinChoice { ANY("any"), SMALL("small"), WIDE("wide"), TALL("tall") }

private const val MAX_LAYOUTS = 12
private const val MAX_CARDS = 12
/** In percent: a smaller card shows nothing. */
private const val MIN_SIDE = 10f

/** The music card is called by what it shows. */
private val CARDS: Map<String, String> = DashCard.entries.associate { (if (it == DashCard.MEDIA) "music" else it.id) to it.id }
private val CARD_NAMES: Map<String, String> = CARDS.entries.associate { (name, id) -> id to name }

/** The "layouts" of a theme file, at [at]. */
internal fun FieldReader.layouts(list: Any, at: String): List<FileLayout> {
    val array = list as? JSONArray ?: throw ThemeException("$at: expected a list […]")
    if (array.length() > MAX_LAYOUTS) throw ThemeException("$at: more than $MAX_LAYOUTS layouts")
    return (0 until array.length()).map { i ->
        val here = "$at[$i]"
        val o = array.opt(i) as? JSONObject ?: throw ThemeException("$here: expected an object {…}")
        ignoreAllBut(o, here, setOf("name", "screen", "cards"))
        val name = text(o, "name", here, ThemeFile.MAX_NAME) ?: throw ThemeException("$here.name is missing")
        val cards = section(o, "cards", here) ?: throw ThemeException("$here.cards is missing")
        FileLayout(name, choice(o, "screen", here, FileScreen.entries) ?: FileScreen.ANY, cards(cards, "$here.cards")).also { it.check("$here.cards") }
    }
}

/** The dashboard is cut into its cards from edge to edge: what can't be is refused here, and not in the car. */
private fun FileLayout.check(at: String) {
    val problem = cutIntoCards(forCar().cards).problem ?: return
    val names = problem.cards.joinToString(" and ") { CARD_NAMES[it] ?: it }
    throw ThemeException(when (problem.kind) {
        LayoutProblem.Kind.HOLE -> "$at: $names leaves room beside it that no card fills"
        LayoutProblem.Kind.NO_CUT -> "$at: $names interlock, so no cut from edge to edge keeps them whole"
        LayoutProblem.Kind.OVERLAP -> "$at: $names lie over each other"
        LayoutProblem.Kind.TOO_SMALL -> "$at: $names is too small"
        LayoutProblem.Kind.OUTSIDE -> "$at: $names reaches over the edge of the screen"
        LayoutProblem.Kind.EMPTY -> "$at: no card that AARE has"
    })
}

private fun FieldReader.cards(o: JSONObject, at: String): List<FileCard> {
    ignoreAllBut(o, at, CARDS.keys)
    val cards = CARDS.entries.mapNotNull { (name, id) ->
        val v = o.opt(name) ?: return@mapNotNull null
        val sides = (v as? JSONArray)?.takeIf { it.length() == 4 }?.let { a -> (0..3).map { (a.opt(it) as? Number)?.toFloat()?.takeIf(Float::isFinite) } }
        if (sides == null || null in sides) throw ThemeException("$at.$name: expected [left, top, width, height] in percent")
        val (left, top, width, height) = sides.filterNotNull()
        FileCard(id, left, top, width, height).also {
            if (width < MIN_SIDE || height < MIN_SIDE) throw ThemeException("$at.$name: smaller than ${MIN_SIDE.toInt()} percent")
            if (!it.fits) throw ThemeException("$at.$name: reaches over the edge of the screen")
        }
    }
    if (cards.isEmpty()) throw ThemeException("$at: no card that AARE has")
    if (cards.size > MAX_CARDS) throw ThemeException("$at: more than $MAX_CARDS cards")
    for ((i, a) in cards.withIndex()) cards.drop(i + 1).firstOrNull(a::overlaps)?.let { b ->
        throw ThemeException("$at: ${CARD_NAMES[a.id]} and ${CARD_NAMES[b.id]} lie over each other")
    }
    return cards
}

internal fun layoutsToJson(layouts: List<FileLayout>): JSONArray = JSONArray(layouts.map { l ->
    val cards = JSONObject()
    for (c in l.cards) cards.put(CARD_NAMES[c.id] ?: c.id, JSONArray(listOf(c.left, c.top, c.width, c.height).map(::plain)))
    JSONObject().put("name", l.name).apply { if (l.screen != FileScreen.ANY) put("screen", l.screen.id) }.put("cards", cards)
})

/** 60 rather than 60.0. */
internal fun plain(number: Float): Number = if (number == number.toInt().toFloat()) number.toInt() else number.toString().toDouble()
