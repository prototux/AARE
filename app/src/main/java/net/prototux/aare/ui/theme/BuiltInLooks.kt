package net.prototux.aare.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.car.DashCard

/**
 * A built-in look made the way a theme file is: a few named colours from which the others follow, a font and the
 * choices of a [CarSkin].
 */
private fun look(
    id: String,
    name: String,
    about: Int,
    night: ThemeColors,
    day: ThemeColors,
    skin: CarSkin,
    layouts: List<ThemeLayout>,
    font: CarFont,
    corners: Int,
    icons: IconShape,
): CarThemeSpec {
    val base = AareTheme
    val byNight = Painted(base.night, base.nightColors, base.nightBackdrop).with(night)
    val byDay = Painted(base.day, base.dayColors, base.dayBackdrop).with(day)
    return base.copy(
        id = id, name = name, nameRes = 0, aboutRes = about,
        night = byNight.scheme, nightColors = byNight.colors,
        day = byDay.scheme, dayColors = byDay.colors,
        font = font, shapes = cornersOf(corners), dimens = base.dimens.copy(cardRadius = corners.dp), appIcon = icons.shape,
        skin = skin, daySkin = skin, layouts = layouts,
    )
}

private fun c(rgb: Long) = Color(0xFF000000 or rgb)

/** A layout [id] called [name], and the same on a tall screen, with what was side by side one under the other. */
private fun arranged(id: String, name: Int, vararg cards: Pair<DashCard, CardPlace>): List<ThemeLayout> {
    val places = cards.associate { (card, place) -> card.id to place }
    val turned = places.mapValues { (_, p) -> CardPlace(p.top, p.left, p.height, p.width) }
    return listOf(ThemeLayout(id, places, nameRes = name), ThemeLayout(id, turned, LayoutScreen.TALL, name))
}

private fun at(left: Int, top: Int, width: Int, height: Int) = CardPlace(left.toFloat(), top.toFloat(), width.toFloat(), height.toFloat())

/** The map from edge to edge, a floating bar, and a music card in the cover's colours. */
val AutoDroidCurrentTheme: CarThemeSpec = look(
    "autodroid_2026", "AutoDroid Current", R.string.theme_about_current,
    night = ThemeColors(background = c(0x0B0C0E), card = c(0x131518), text = Color.White, accent = c(0xB9CCFF), line = c(0x34383E)),
    day = ThemeColors(background = c(0xF6F2F8), card = c(0xFBF8FD), text = c(0x1B1B1F), accent = c(0x35478C), line = c(0xC9C2D0)),
    font = CarFont(FontFace.ROUND), corners = 28, icons = IconShape.ROUND,
    layouts = arranged("map", R.string.theme_layout_music, DashCard.MAP to at(0, 0, 66, 100), DashCard.MEDIA to at(66, 0, 34, 100)) +
        arranged("cards", R.string.theme_layout_cards, DashCard.MAP to at(0, 0, 66, 100), DashCard.MEDIA to at(66, 0, 34, 56), DashCard.CALENDAR to at(66, 56, 34, 44)),
    skin = CarSkin(
        progress = ProgressLook.WAVE,
        play = PlayLook(shape = PlayShape.WIDE, first = true),
        cover = CoverLook(CoverPlace.MIDDLE, CoverWash.TONE),
        openApp = OpenMark.TICK,
        bar = BarLook(BarForm.PILL, voice = ButtonFill.NONE),
        background = Pattern.CURVES,
        map = MapLook.EDGES,
        turn = TurnLook(large = true),
        apps = AppsLook(AppsForm.DRAWER, columns = 4, arrows = true),
        messages = MessageLook.CARD,
        motion = MotionLook(Motion.SLIDE, 300),
    ),
)

internal val PreviousLayouts = arranged(
    "cards", R.string.theme_layout_cards, DashCard.MAP to at(0, 0, 64, 100), DashCard.WEATHER to at(64, 0, 36, 34), DashCard.MEDIA to at(64, 34, 36, 66),
) + arranged("half", R.string.theme_layout_music, DashCard.MAP to at(0, 0, 50, 100), DashCard.MEDIA to at(50, 0, 50, 100))

/** Cards on black beside a fixed bar along the bottom; the cover fills the music card. */
internal val PreviousSkin = CarSkin(
    play = PlayLook(fill = ButtonFill.LIGHT),
    cover = CoverLook(CoverPlace.FULL, CoverWash.NONE),
    openApp = OpenMark.LINE,
    bar = BarLook(BarForm.STRIP, BarPlace.BOTTOM, voice = ButtonFill.NONE),
    turn = TurnLook(large = true),
    apps = AppsLook(columns = 5, arrows = true),
    messages = MessageLook.CARD,
)

/** For the open app: alone, or with two cards beside it. */
internal val LegacyLayouts = arranged("full", R.string.theme_layout_full, DashCard.MAP to at(0, 0, 100, 100)) +
    arranged("half", R.string.theme_layout_half, DashCard.MAP to at(0, 0, 58, 100), DashCard.MEDIA to at(58, 0, 42, 50), DashCard.NOTIFICATION to at(58, 50, 42, 50))

/** Apps in a grid on a dark background of height lines; the bar's field has the music, the next turn or the call. */
internal val LegacySkin = CarSkin(
    play = PlayLook(fill = ButtonFill.OUTLINED),
    cover = CoverLook(CoverPlace.BESIDE, CoverWash.NONE),
    openApp = OpenMark.TINT,
    bar = BarLook(BarForm.STRIP, BarPlace.BOTTOM, BarField.PILL, voice = ButtonFill.NONE, line = 1.dp),
    background = Pattern.CONTOURS,
    turn = TurnLook(large = true),
    apps = AppsLook(columns = 4, arrows = true, firstRow = true),
)

/** The first one: paper cards over a landscape of soft shapes, five symbols along the bottom. */
val AutoDroidRetroTheme: CarThemeSpec = look(
    "autodroid_2015", "AutoDroid Retro", R.string.theme_about_first,
    night = ThemeColors(background = c(0x12262B), card = c(0x263238), text = Color.White, accent = c(0xFFB74D), line = c(0x455A64), icon = c(0xB0BEC5)),
    day = ThemeColors(background = c(0xDCE7E6), card = c(0xFAFAFA), text = c(0x212121), accent = c(0xB24D00), line = c(0xBDBDBD), icon = c(0x455A64)),
    font = CarFont(FontFace.CONDENSED), corners = 4, icons = IconShape.ROUND,
    layouts = listOf(
        ThemeLayout("cards", mapOf(DashCard.TRIP.id to at(0, 0, 100, 34), DashCard.MEDIA.id to at(0, 34, 100, 33), DashCard.NOTIFICATION.id to at(0, 67, 100, 33)), nameRes = R.string.dash_cards_title),
    ),
    skin = CarSkin(
        cover = CoverLook(CoverPlace.BESIDE, CoverWash.NONE),
        icons = IconLook(IconDrawing.SYMBOL),
        openApp = OpenMark.LIGHT,
        bar = BarLook(BarForm.STRIP, BarPlace.BOTTOM, voice = ButtonFill.NONE, line = 1.dp),
        background = Pattern.CURVES,
        map = MapLook.EDGES,
        turn = TurnLook(large = true),
        apps = AppsLook(columns = 4, arrows = true),
    ),
)

/** Floating glass: a dock and a home screen of large app icons in pages. */
internal val PlayfulSkin = CarSkin(
    play = PlayLook(fill = ButtonFill.NONE, arrows = true),
    cover = CoverLook(CoverPlace.MIDDLE, CoverWash.NONE),
    card = CardLook(Surface.GLASS),
    openApp = OpenMark.LIGHT,
    bar = BarLook(BarForm.PILL, voice = ButtonFill.NONE),
    background = Pattern.CURVES,
    turn = TurnLook(large = true, arrival = ArrivalLook.COLUMNS),
    apps = AppsLook(AppsForm.PAGES, columns = 4),
    messages = MessageLook.STRIP,
    motion = MotionLook(Motion.SLIDE, 300),
)

/** The 80s: a digital dashboard in green with amber for what is on. */
internal val Retro80Night = ThemeColors(
    background = c(0x070908), card = c(0x0C110F), text = c(0xD5F8DF), accent = c(0xFFB52E), line = c(0x33443B),
    run = c(0xFFB52E), warn = c(0xFF6450), display = c(0x5CFF8F), dial = c(0x0C110F), dialInk = c(0x5CFF8F), icon = c(0x5CFF8F),
    layoutIcon = LayoutIconColors(line = c(0x5CFF8F), map = c(0xFFB52E)),
)
internal val Retro80Day = ThemeColors(
    background = c(0xA9B49F), card = c(0xC8D1BD), text = c(0x131B13), accent = c(0x6A3200), line = c(0x7C8875),
    run = c(0x6A3200), warn = c(0x871A10), display = c(0x10301C), dial = c(0xC8D1BD), dialInk = c(0x10301C), icon = c(0x10301C),
    layoutIcon = LayoutIconColors(line = c(0x10301C), map = c(0x6A3200)),
)
internal val Retro80Layouts = arranged(
    "map", R.string.theme_layout_cards, DashCard.MAP to at(0, 0, 62, 100), DashCard.CLOCK to at(62, 0, 38, 45), DashCard.MEDIA to at(62, 45, 38, 55),
) + arranged(
    "gauges", R.string.theme_layout_gauges,
    DashCard.SPEED to at(0, 0, 66, 68), DashCard.VEHICLE to at(66, 0, 34, 68), DashCard.TRIP to at(0, 68, 50, 32), DashCard.MEDIA to at(50, 68, 50, 32),
)
internal val Retro80Skin = CarSkin(
    numbers = Numbers.SEGMENTS, capitals = true,
    progress = ProgressLook.BLOCKS,
    play = PlayLook(PlayShape.SQUARE, ButtonFill.FILLED, ButtonFill.OUTLINED),
    cover = CoverLook(CoverPlace.BESIDE, CoverWash.NONE, oneColor = true),
    card = CardLook(line = 2.dp, marks = true, title = true),
    icons = IconLook(IconDrawing.SYMBOL, frame = true),
    openApp = OpenMark.FRAME,
    bar = BarLook(BarForm.STRIP, voice = ButtonFill.FILLED),
    turn = TurnLook(TurnColor.THEME, large = true, arrival = ArrivalLook.COLUMNS),
    gauge = GaugeLook.BLOCKS,
    apps = AppsLook(columns = 4, tiles = true, arrows = true),
    messages = MessageLook.STRIP,
    motion = MotionLook(Motion.NONE),
)

/** The dials of the 90s and the 2000s around a large one for the speed. */
private val gauges = arranged(
    "gauges", R.string.theme_layout_gauges,
    DashCard.VEHICLE to at(0, 0, 30, 50), DashCard.TRIP to at(0, 50, 30, 50), DashCard.SPEED to at(30, 0, 40, 100), DashCard.MEDIA to at(70, 0, 30, 100),
)

/** The 90s: a car stereo with a lit display, needles and woven fibre. */
val InitialRetroTheme: CarThemeSpec = look(
    "retro_90s", "Initial Retro", R.string.theme_about_90s,
    night = ThemeColors(
        background = c(0x08080C), card = c(0x14141B), text = c(0xF5F5FA), accent = c(0xFF7A2B), line = c(0x3A3A47),
        run = c(0x45E3FF), warn = c(0xFF4453), display = c(0xFF8A3D), dial = c(0x0E0E14), dialInk = c(0xFFE2C7), icon = c(0xF5F5FA),
    ),
    day = ThemeColors(
        background = c(0xB9BDC6), card = c(0xEFF1F5), text = c(0x12131A), accent = c(0xA63600), line = c(0x9297A4),
        run = c(0xA63600), warn = c(0xB80019), display = c(0x12131A), dial = Color.White, dialInk = c(0x12131A), icon = c(0x12131A),
    ),
    font = CarFont(FontFace.SYSTEM, italic = true), corners = 8, icons = IconShape.SQUARE,
    layouts = arranged("map", R.string.theme_layout_cards, DashCard.MAP to at(0, 0, 62, 100), DashCard.SPEED to at(62, 0, 38, 60), DashCard.CALENDAR to at(62, 60, 38, 40)) +
        gauges,
    skin = CarSkin(
        numbers = Numbers.SEGMENTS,
        progress = ProgressLook.BLOCKS,
        play = PlayLook(PlayShape.SQUARE, ButtonFill.FILLED, ButtonFill.OUTLINED),
        cover = CoverLook(CoverPlace.BESIDE, CoverWash.NONE),
        card = CardLook(line = 2.dp, title = true, pattern = Pattern.WEAVE),
        icons = IconLook(IconDrawing.SYMBOL),
        openApp = OpenMark.LIGHT,
        bar = BarLook(BarForm.STRIP, BarPlace.BOTTOM, BarField.DISPLAY, voice = ButtonFill.FILLED, line = 2.dp),
        background = Pattern.WEAVE,
        turn = TurnLook(TurnColor.THEME, large = true),
        gauge = GaugeLook.NEEDLE,
        apps = AppsLook(columns = 4, tiles = true, arrows = true),
        motion = MotionLook(Motion.SLIDE, 90),
    ),
)

/** The 2000s: brushed metal, gloss, blue dials and a row of covers with their mirror image. */
val FastAndRetroTheme: CarThemeSpec = look(
    "retro_2000s", "Fast and Retro", R.string.theme_about_2000s,
    night = ThemeColors(
        background = c(0x12151A), card = c(0x171B21), text = c(0xF6FAFF), accent = c(0x39A9FF), line = c(0x55606E),
        run = c(0x39A9FF), dial = c(0xCFEBFF), dialInk = c(0x06213A),
    ),
    day = ThemeColors(
        background = c(0xC9CFD7), card = c(0xFBFCFD), text = c(0x11151B), accent = c(0x0B63C9), line = c(0x8A94A2),
        run = c(0x0B63C9), dial = Color.White, dialInk = c(0x11151B),
    ),
    font = CarFont(),
    corners = 12, icons = IconShape.ROUNDED,
    layouts = arranged("map", R.string.theme_layout_music, DashCard.MAP to at(0, 0, 64, 100), DashCard.MEDIA to at(64, 0, 36, 100)) +
        arranged("covers", R.string.theme_layout_covers, DashCard.MEDIA to at(0, 0, 100, 100)) + gauges,
    skin = CarSkin(
        progress = ProgressLook.TUBE,
        play = PlayLook(fill = ButtonFill.GLOSS, skips = ButtonFill.GLOSS, wheel = true),
        cover = CoverLook(CoverPlace.ROW, CoverWash.NONE, reflection = true),
        card = CardLook(Surface.GLOSS, line = 1.dp),
        icons = IconLook(gloss = true),
        openApp = OpenMark.LIGHT,
        bar = BarLook(BarForm.SHELF, BarPlace.BOTTOM, voice = ButtonFill.GLOSS),
        background = Pattern.BRUSHED,
        turn = TurnLook(TurnColor.THEME, large = true),
        gauge = GaugeLook.NEEDLE,
        apps = AppsLook(AppsForm.PAGES, columns = 4),
        motion = MotionLook(Motion.SLIDE, 300),
    ),
)

/**
 * This for panes of glass: cards in [card], translucent, over a backdrop; [solid] is what has to hide a live map under
 * it (alerts, calls, the assistant).
 */
internal fun ColorScheme.ofGlass(card: Color, solid: Color, text: Color, quiet: Color, accent: Color, onAccent: Color, line: Color): ColorScheme = copy(
    primary = accent, onPrimary = onAccent, primaryContainer = lerp(solid, accent, 0.2f), onPrimaryContainer = text,
    secondary = quiet, onSecondary = solid, secondaryContainer = text.copy(alpha = 0.14f), onSecondaryContainer = text,
    background = Color.Transparent, onBackground = text, surface = card, onSurface = text, surfaceVariant = card, onSurfaceVariant = quiet,
    surfaceContainerLowest = Color.Transparent, surfaceContainerLow = card, surfaceContainer = card,
    surfaceContainerHigh = text.copy(alpha = 0.1f).compositeOver(card), surfaceContainerHighest = solid,
    inverseSurface = text, inverseOnSurface = solid, outline = line, outlineVariant = line.copy(alpha = line.alpha * 0.6f),
)

private val GlassSkin = CarSkin(
    cover = CoverLook(CoverPlace.SMALL, CoverWash.NONE),
    card = CardLook(Surface.GLASS, line = 1.dp),
    openApp = OpenMark.LINE,
    bar = BarLook(BarForm.PILL, voice = ButtonFill.NONE),
    map = MapLook.EDGES,
    apps = AppsLook(AppsForm.DRAWER, columns = 4),
    motion = MotionLook(Motion.SLIDE, 300),
)

/** Panes of glass over the map, from edge to edge. */
val GlassTheme: CarThemeSpec = FrostedGlassTheme.copy(
    id = "glass", name = "Glass", nameRes = R.string.theme_glass, aboutRes = R.string.theme_about_glass,
    night = FrostedGlassTheme.night.ofGlass(
        card = c(0x10181E).copy(alpha = 0.8f), solid = c(0x1D2930), text = Color.White, quiet = c(0xD3DBE0),
        accent = c(0x9BE7FF), onAccent = c(0x05222B), line = Color.White.copy(alpha = 0.28f),
    ),
    day = FrostedGlassTheme.day.ofGlass(
        card = Color.White.copy(alpha = 0.78f), solid = c(0xF2F7F9), text = c(0x0E1518), quiet = c(0x333E44),
        accent = c(0x00566E), onAccent = Color.White, line = c(0x0E1518).copy(alpha = 0.22f), // seen on a white map
    ),
    nightBackdrop = listOf(c(0x0A1A24), c(0x12465A), c(0x35265E), c(0x1A1230)),
    dayBackdrop = listOf(c(0xCFE8EE), c(0xA9DCE6), c(0xD3BDEE), c(0xF2DCE4)),
    appIcon = IconShape.ROUNDED.shape,
    layouts = arranged("cards", R.string.theme_layout_cards, DashCard.MAP to at(0, 0, 66, 100), DashCard.MEDIA to at(66, 0, 34, 56), DashCard.CALENDAR to at(66, 56, 34, 44)),
    skin = GlassSkin,
    daySkin = GlassSkin,
)
