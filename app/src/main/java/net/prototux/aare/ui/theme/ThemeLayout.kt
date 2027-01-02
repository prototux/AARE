package net.prototux.aare.ui.theme

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable

/** The screens a [ThemeLayout] is for. Every screen is one of them ([of]); [ANY] is an ordinary one too. */
enum class LayoutScreen(override val id: String) : SkinChoice {
    ANY("any"),
    /** Room for one card beside the map. */
    SMALL("small"),
    /** More than twice as wide as high. */
    WIDE("wide"),
    /** Higher than wide. */
    TALL("tall");

    companion object {
        /** What a screen of [widthDp] x [heightDp] is. */
        fun of(widthDp: Float, heightDp: Float): LayoutScreen = when {
            heightDp > widthDp -> TALL
            widthDp < SMALL_WIDTH_DP || heightDp < SMALL_HEIGHT_DP -> SMALL
            widthDp > heightDp * 2.1f -> WIDE
            else -> ANY
        }

        private const val SMALL_WIDTH_DP = 900f
        private const val SMALL_HEIGHT_DP = 440f
    }
}

/** Where a card lies, in percent of the room the cards share (the screen without the bar). */
@Immutable
data class CardPlace(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

/**
 * An arrangement of the cards that comes with a theme. The layout switch offers it beside the ones the user made; it
 * never becomes one of them unless the user changes it, which makes a copy.
 *
 * The places must be ones that cuts from edge to edge can make, as in the layout editor (see `cutIntoCards`).
 */
@Immutable
data class ThemeLayout(
    /** Shown in the layout switch, or [nameRes] if set (a word to translate). No two of a theme's for one screen share it. */
    val name: String,
    /** By the cards' ids (`DashCard`): "map" is the navigation app, or in the classic layout the open app. */
    val cards: Map<String, CardPlace>,
    val screen: LayoutScreen = LayoutScreen.ANY,
    @StringRes val nameRes: Int = 0,
)

/**
 * Those of [layouts] for a screen that is [screen], in the theme's order: the ones made for it, and the ones for any
 * screen, except where one made for it has the same name.
 */
fun themeLayoutsFor(layouts: List<ThemeLayout>, screen: LayoutScreen): List<ThemeLayout> {
    val own = if (screen == LayoutScreen.ANY) emptySet() else layouts.filter { it.screen == screen }.mapTo(HashSet()) { it.name }
    return layouts.filter { it.screen == screen || (it.screen == LayoutScreen.ANY && it.name !in own) }.distinctBy { it.name }
}
