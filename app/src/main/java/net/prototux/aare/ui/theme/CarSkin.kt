package net.prototux.aare.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme

/**
 * How a theme draws the parts of the car's screen: everything besides its colours, type and corners. Every default is
 * AARE's own look, so a theme names only what it does differently. All of it is plain data with an id for each choice,
 * as a theme can also come from a file.
 *
 * What is not in here can't be changed by a theme: how large a touch target is, contrast, and what is hidden while
 * driving.
 */
@Immutable
data class CarSkin(
    /** The digits of clocks, speed, distances and times. */
    val numbers: Numbers = Numbers.TEXT,
    /** Titles in capitals, as on an old display. */
    val capitals: Boolean = false,
    val progress: ProgressLook = ProgressLook.LINE,
    val play: PlayLook = PlayLook(),
    val cover: CoverLook = CoverLook(),
    val card: CardLook = CardLook(),
    val icons: IconLook = IconLook(),
    /** How the bar marks the app on the screen. */
    val openApp: OpenMark = OpenMark.TINT,
    val bar: BarLook = BarLook(),
    val background: Pattern = Pattern.NONE,
    val map: MapLook = MapLook.CARD,
    val turn: TurnLook = TurnLook(),
    val gauge: GaugeLook = GaugeLook.PLAIN,
    val apps: AppsLook = AppsLook(),
    /** Where a new message or a call appears. */
    val messages: MessageLook = MessageLook.BANNER,
    val motion: MotionLook = MotionLook(),
)

/** A choice a theme file can name. An [id] never changes once released. */
interface SkinChoice { val id: String }

enum class Numbers(override val id: String) : SkinChoice {
    TEXT("text"),
    /** Seven segments, the unlit ones faintly behind ([SegmentFont]). */
    SEGMENTS("segments"),
}

/** How far a track or a route is. */
enum class ProgressLook(override val id: String) : SkinChoice {
    LINE("line"),
    /** The played part is a wave that moves while it plays. */
    WAVE("wave"),
    BLOCKS("blocks"),
    /** A thick, glossy tube. */
    TUBE("tube"),
    /** Around the play button. */
    RING("ring"),
}

@Immutable
data class PlayLook(
    val shape: PlayShape = PlayShape.ROUND,
    val fill: ButtonFill = ButtonFill.FILLED,
    /** Previous and next. */
    val skips: ButtonFill = ButtonFill.NONE,
    /** First in the row, with previous and next after it, instead of between them. */
    val first: Boolean = false,
    /** Double arrows for previous and next instead of the bar and arrow. */
    val arrows: Boolean = false,
    /** All buttons on one round pad, where the card has room for it. */
    val wheel: Boolean = false,
)

enum class PlayShape(override val id: String) : SkinChoice { ROUND("round"), WIDE("wide"), SQUARE("square") }

enum class ButtonFill(override val id: String) : SkinChoice {
    /** Only the symbol, larger. */
    NONE("none"),
    FILLED("filled"), OUTLINED("outlined"), GLOSS("gloss"),
    /** In the text's colour, with a dark symbol (a light one by day). */
    LIGHT("light"),
}

@Immutable
data class CoverLook(
    val place: CoverPlace = CoverPlace.SMALL,
    /** What the cover does to the card behind the text. */
    val wash: CoverWash = CoverWash.FADED,
    /** In shades of the theme's text colour instead of its own colours. */
    val oneColor: Boolean = false,
    /** Mirrored faintly below itself. */
    val reflection: Boolean = false,
)

enum class CoverPlace(override val id: String) : SkinChoice {
    /** At the top, next to the player's icon. */
    SMALL("small"),
    /** Large, in the middle, the titles under it. */
    MIDDLE("middle"),
    /** From edge to edge, the titles on its lower part. */
    FULL("full"),
    /** At the side, the titles beside it. */
    BESIDE("beside"),
    /** In a row with the covers before and after it. */
    ROW("row"),
    NONE("none"),
}

enum class CoverWash(override val id: String) : SkinChoice {
    NONE("none"),
    /** Faintly behind the whole card. */
    FADED("faded"),
    /** The card, its text and buttons in one tone taken from the cover. */
    TONE("tone"),
    BLUR("blur"),
}

@Immutable
data class CardLook(
    val surface: Surface = Surface.SOLID,
    /** A line around the card, in the outline colour; 0: none. At most [MAX_LINE]. */
    val line: Dp = 0.dp,
    /** Brighter marks in the corners of the line. */
    val marks: Boolean = false,
    /** The card's name on a strip at its top, where it has one. */
    val title: Boolean = false,
    val pattern: Pattern = Pattern.NONE,
) {
    companion object { val MAX_LINE = 4.dp }
}

enum class Surface(override val id: String) : SkinChoice {
    SOLID("solid"),
    /** What is behind shows through, blurred where AARE draws it itself. */
    GLASS("glass"),
    /** A shine on the upper part. */
    GLOSS("gloss"),
}

/** Drawn on the background or on cards, in faint shades of their colour. */
enum class Pattern(override val id: String) : SkinChoice {
    NONE("none"),
    /** Height lines, as on a map. */
    CONTOURS("contours"),
    /** Woven fibre. */
    WEAVE("weave"),
    BRUSHED("brushed"),
    /** Large soft curves of the theme's background colours. */
    CURVES("curves"),
}

@Immutable
data class IconLook(
    val drawing: IconDrawing = IconDrawing.PICTURE,
    /** A frame around each. */
    val frame: Boolean = false,
    val gloss: Boolean = false,
)

enum class IconDrawing(override val id: String) : SkinChoice {
    /** The app's own icon. */
    PICTURE("picture"),
    /** The app's own icon in shades of the accent. */
    TINTED("tinted"),
    /** A simple symbol for what the app is, in one colour; the app's own one-colour icon where it has one. */
    SYMBOL("symbol"),
}

enum class OpenMark(override val id: String) : SkinChoice {
    TINT("tint"),
    /** A short mark at the edge of the bar. */
    TICK("tick"),
    /** A line under it. */
    LINE("line"),
    /** A small light under it. */
    LIGHT("light"),
    FRAME("frame"), FILLED("filled"),
}

@Immutable
data class BarLook(
    val form: BarForm = BarForm.STRIP,
    /** Where the bar is as long as the user didn't choose. */
    val place: BarPlace = BarPlace.DRIVER,
    /** A wide field in a bar along the bottom with the music, the next turn or the call, and its buttons. */
    val field: BarField = BarField.NONE,
    /** The voice button; null: as the bar's [form] has it. */
    val voice: ButtonFill? = null,
    /** A line along the inner edge of a [BarForm.STRIP], in the outline colour; 0: none. At most [CardLook.MAX_LINE]. */
    val line: Dp = 0.dp,
)

enum class BarForm(override val id: String) : SkinChoice {
    STRIP("strip"),
    /** Floats over the content, with round ends. */
    PILL("pill"),
    /** A shelf the icons stand on; only along the bottom. */
    SHELF("shelf"),
}

enum class BarPlace(override val id: String) : SkinChoice { DRIVER("driver"), BOTTOM("bottom") }

enum class BarField(override val id: String) : SkinChoice {
    NONE("none"), PILL("pill"),
    /** As on a car stereo: a lit display with the levels of the music. */
    DISPLAY("display"),
}

enum class MapLook(override val id: String) : SkinChoice {
    CARD("card"),
    /** From edge to edge, with the bar and the other cards over it. */
    EDGES("edges"),
}

/** The turn card over a map, for navigation apps whose directions AARE draws. */
@Immutable
data class TurnLook(
    val color: TurnColor = TurnColor.APP,
    /** A large arrow, with the distance and the road beside it. */
    val large: Boolean = false,
    val arrival: ArrivalLook = ArrivalLook.ROW,
)

enum class TurnColor(override val id: String) : SkinChoice {
    /** The one the navigation app asks for, or else the theme's. */
    APP("app"),
    THEME("theme"),
}

enum class ArrivalLook(override val id: String) : SkinChoice {
    ROW("row"),
    /** Arrival, minutes and distance next to each other, each with its name below. */
    COLUMNS("columns"),
}

/** Speed and car data. */
enum class GaugeLook(override val id: String) : SkinChoice {
    PLAIN("plain"), NEEDLE("needle"), BLOCKS("blocks"),
}

@Immutable
data class AppsLook(
    val form: AppsForm = AppsForm.FULL,
    /** Icons in a row; 0: as many as fit. Fewer where they wouldn't fit at their touch size. */
    val columns: Int = 0,
    /** Arrows and a track beside the list, to scroll without swiping. */
    val arrows: Boolean = false,
    /** A line under the first row. */
    val firstRow: Boolean = false,
    /** Each app on a tile. */
    val tiles: Boolean = false,
) {
    companion object { const val MAX_COLUMNS = 8 }
}

enum class AppsForm(override val id: String) : SkinChoice {
    FULL("full"),
    /** Beside the map or the app that was on the screen. */
    DRAWER("drawer"),
    /** Pages to swipe or turn through. */
    PAGES("pages"),
}

enum class MessageLook(override val id: String) : SkinChoice {
    BANNER("banner"),
    /** Among the dashboard's cards, where the dashboard is on the screen; else a banner. */
    CARD("card"),
    /** Flat, along the bottom. */
    STRIP("strip"),
}

@Immutable
data class MotionLook(val kind: Motion = Motion.FADE, val ms: Int = 160) {
    companion object { const val MAX_MS = 400 }
}

enum class Motion(override val id: String) : SkinChoice { NONE("none"), FADE("fade"), SLIDE("slide") }

/** The skin of the theme applied, by day or by night. */
val LocalCarSkin = staticCompositionLocalOf { CarSkin() }

/** What is running: progress, levels of the music, the rest of a route. */
val CarColors.running: Color @Composable @ReadOnlyComposable get() = run ?: MaterialTheme.colorScheme.primary

/** Too much: the red end of a gauge, a speed over the limit. */
val CarColors.warning: Color @Composable @ReadOnlyComposable get() = warn ?: red

/** The digits of a display ([CarSkin.numbers]). */
val CarColors.digits: Color @Composable @ReadOnlyComposable get() = display ?: MaterialTheme.colorScheme.onSurface
