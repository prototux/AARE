package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import net.prototux.aare.R
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarTheme

/** Where the apps of the list go ([AppWheel]). */
enum class AppListShape(val id: String) {
    CENTRE("centre"), LEFT("left"),
    /** Along a big dial at the left edge, which turns with them. */
    ARC("arc"),
    /** At the left, with the chosen app's icon big on the right. */
    SPLIT("split"),
    /** Side by side, the chosen one in the middle with its name under it. */
    CAROUSEL("carousel"),
    /** Names beside a knob with the chosen app's icon, tied to it by a line; the mark moves, not the list ([AppMenu]). */
    KNOB("knob"),
    /** Round a dial on the floor, the chosen one at its top with its name under it. */
    ARCH("arch"),
    /** Through a round glass, with a lit tray under the chosen one. */
    LENS("lens"),
    /** On a ring that turns, the chosen one in front ([AppOrbit]). */
    ORBIT("orbit"),
    /** Glass cards side by side, the mark moving from one to the next ([AppMenu]). */
    CARDS("cards"),
}

/** What is behind the list. */
enum class AppListBackground(val id: String) { THEME("theme"), GLOW("glow"), WALLPAPER("wallpaper") }

/** How the app in the middle stands out, besides its size. */
enum class AppListHighlight(val id: String) { BOX("box"), BAR("bar"), TRAY("tray"), NONE("none") }

/**
 * The look of the app list, kept as one setting: its shape, background and highlight, and the colors of
 * the background and of the chosen app when they aren't the theme's accent ("arc,glow,bar,blue,red").
 */
data class AppListLook(
    val shape: AppListShape = AppListShape.CENTRE,
    val background: AppListBackground = AppListBackground.THEME,
    val highlight: AppListHighlight = AppListHighlight.BOX,
    /** Ids of [CarAccents]. */
    val backAccent: String = CarAccents.THEME,
    val markAccent: String = CarAccents.THEME,
) {
    val id: String get() = base.parts + if (this == base) "" else ",$backAccent,$markAccent"
    private val parts: String get() = "${shape.id},${background.id},${highlight.id}"

    /** This look in the theme's own colors, as the ready-made ones are. */
    val base: AppListLook get() = copy(backAccent = CarAccents.THEME, markAccent = CarAccents.THEME)

    companion object {
        /** Anything unknown (a newer version's backup) falls back to the plain look, part by part. */
        fun parse(id: String?): AppListLook {
            val parts = id.orEmpty().split(',')
            return AppListLook(
                AppListShape.entries.firstOrNull { it.id == parts.getOrNull(0) } ?: AppListShape.CENTRE,
                AppListBackground.entries.firstOrNull { it.id == parts.getOrNull(1) } ?: AppListBackground.THEME,
                AppListHighlight.entries.firstOrNull { it.id == parts.getOrNull(2) } ?: AppListHighlight.BOX,
                CarAccents.byId(parts.getOrNull(3))?.id ?: CarAccents.THEME,
                CarAccents.byId(parts.getOrNull(4))?.id ?: CarAccents.THEME,
            )
        }

        /** Ready-made looks, arranged like the menus of cars driven by a knob. */
        val PLAIN = AppListLook()
        val DIAL = AppListLook(AppListShape.ARC, AppListBackground.GLOW, AppListHighlight.BAR)
        val BIG_ICON = AppListLook(AppListShape.SPLIT, AppListBackground.GLOW, AppListHighlight.BAR)
        val CAROUSEL = AppListLook(AppListShape.CAROUSEL, AppListBackground.GLOW, AppListHighlight.NONE)
        val KNOB = AppListLook(AppListShape.KNOB, AppListBackground.THEME, AppListHighlight.BOX)
        val CARDS = AppListLook(AppListShape.CARDS, AppListBackground.GLOW, AppListHighlight.BAR)
        val FLOOR_DIAL = AppListLook(AppListShape.ARCH, AppListBackground.GLOW, AppListHighlight.BAR)
        val TRAY = AppListLook(AppListShape.LENS, AppListBackground.THEME, AppListHighlight.TRAY)
        val RING = AppListLook(AppListShape.ORBIT, AppListBackground.THEME, AppListHighlight.BOX)
        val PRESETS = listOf(PLAIN, DIAL, KNOB, TRAY, BIG_ICON, CAROUSEL, FLOOR_DIAL, RING, CARDS)
    }
}

/** The list's two colors: what is behind the apps ([back]) and the chosen one's mark ([mark], with [onMark] on it). */
internal class ListColors(val back: Color, val mark: Color, val onMark: Color)

internal val LocalListColors = compositionLocalOf { ListColors(Color.White, Color.White, Color.Black) }

/** The colors of [look] on the surfaces in use: an accent has tones for dark ones and for light ones. */
@Composable
internal fun listColors(look: AppListLook): ListColors {
    val scheme = MaterialTheme.colorScheme
    fun tones(id: String) = CarAccents.byId(id)?.let { if (scheme.onSurface.luminance() > 0.5f) it.dark else it.light }
    val mark = tones(look.markAccent)
    return ListColors(tones(look.backAccent)?.primary ?: scheme.primary, mark?.primary ?: scheme.primary, mark?.onPrimary ?: scheme.onPrimary)
}

/** [content] over the look's background. A wallpaper is always dark: what is on it takes the night colours. */
@Composable
internal fun AppListBackdrop(state: CarUiState, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
    val look = state.appListLook
    val background = look.background.takeIf { state.appListStyle == AppListStyle.LIST } ?: AppListBackground.THEME
    when {
        background == AppListBackground.GLOW -> {
            val scheme = MaterialTheme.colorScheme
            val back = listColors(look).back
            Box(modifier.background(scheme.background).clipToBounds().drawBehind { glow(back, look.shape) }) { content(Modifier.fillMaxSize()) }
        }
        background == AppListBackground.WALLPAPER && state.wallpaper != "none" && state.wallpaper.isNotEmpty() -> CarTheme(night = true) {
            Box(modifier.clipToBounds()) {
                Wallpaper(state, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                content(Modifier.fillMaxSize())
            }
        }
        // Clipped: the dial is bigger than the screen, and must stay off the bar.
        else -> content(modifier.clipToBounds())
    }
}

/** A light in [color] from where the look has its centre: the dial, the big icon or the middle. */
private fun DrawScope.glow(color: Color, shape: AppListShape) {
    val centre = when (shape) {
        AppListShape.ARC, AppListShape.LEFT, AppListShape.KNOB -> Offset(0f, size.height * 0.56f)
        AppListShape.LENS -> Offset(size.width * 0.28f, size.height * 0.5f)
        AppListShape.SPLIT -> Offset(size.width * 0.78f, size.height * 0.56f)
        else -> Offset(size.width / 2, size.height * 0.56f)
    }
    drawRect(Brush.radialGradient(0f to color.copy(alpha = 0.42f), 0.5f to color.copy(alpha = 0.16f), 1f to Color.Transparent,
        center = centre, radius = size.height * 1.05f))
}

/** How far left of the middle row a row [dy] above or below it sits, on a dial of radius [r] (0 or less). */
internal fun arcShift(dy: Float, r: Float): Float = if (r <= 0f) 0f else sqrt((r * r - dy * dy).coerceAtLeast(0f)) - r

/**
 * The dial of [AppListShape.ARC], its icons' circle of radius [r] round [centre]: a disc inside it,
 * with marks that turn with the list ([turn], in rows) and its edge lit beside the chosen app. With a
 * [depth] only the disc's outermost part is seen, down to there.
 */
internal fun DrawScope.dial(centre: Offset, r: Float, gap: Float, turn: Float, row: Float, colors: DialColors, depth: Float = 0f) {
    val disc = r - gap
    // Darker than what is behind it, so that the name on it reads well.
    if (depth > 0f) drawCircle(colors.dark.copy(alpha = 0.8f), disc, centre)
    drawCircle(
        if (depth > 0f) Brush.horizontalGradient(listOf(Color.Transparent, colors.light), centre.x + disc - depth, centre.x + disc)
        else Brush.linearGradient(listOf(colors.light, colors.dark), Offset(centre.x, centre.y - disc), Offset(centre.x, centre.y + disc)), disc, centre)
    drawCircle(colors.edge.copy(alpha = 0.35f), disc, centre, style = Stroke(1.5.dp.toPx()))
    // One mark per app and three between, as far apart as the rows: the dial turns as if it moved them.
    val step = Math.toDegrees((row / r).toDouble()).toFloat() / 4
    val first = -((turn * 4) % 4)
    for (i in -28..28) {
        val a = Math.toRadians(((i + first) * step).toDouble())
        if (a < -Math.PI / 2 || a > Math.PI / 2) continue
        val long = i % 4 == 0
        val outer = disc - 8.dp.toPx()
        val inner = outer - (if (long) 16.dp else 8.dp).toPx()
        val c = cos(a).toFloat(); val s = sin(a).toFloat()
        drawLine(colors.mark.copy(alpha = if (long) 0.55f else 0.25f), Offset(centre.x + inner * c, centre.y + inner * s),
            Offset(centre.x + outer * c, centre.y + outer * s), 2.dp.toPx(), StrokeCap.Round)
    }
    // The lit part of the edge, beside the app in the middle.
    val sweep = Math.toDegrees((row / r).toDouble()).toFloat()
    for ((width, alpha) in listOf(10.dp to 0.18f, 6.dp to 0.35f, 3.dp to 1f)) drawArc(
        colors.edge.copy(alpha = alpha), -sweep / 2, sweep, false, Offset(centre.x - disc, centre.y - disc), Size(disc * 2, disc * 2),
        style = Stroke(width.toPx(), cap = StrokeCap.Round))
}

internal class DialColors(val light: Color, val dark: Color, val edge: Color, val mark: Color)

/** A light tray under an app: a soft, flat haze [rx] by [ry] with a brighter heart. */
internal fun DrawScope.tray(centre: Offset, rx: Float, ry: Float, color: Color, strength: Float) {
    flatGlow(centre, rx, ry, color, 0.6f * strength)
    flatGlow(centre, rx * 0.55f, ry * 0.42f, lerp(color, Color.White, 0.45f), 0.85f * strength)
}

private fun DrawScope.flatGlow(centre: Offset, rx: Float, ry: Float, color: Color, alpha: Float) = scale(1f, ry / rx, centre) {
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = alpha), 0.35f to color.copy(alpha = alpha * 0.55f), 0.7f to color.copy(alpha = alpha * 0.14f),
        1f to Color.Transparent, center = centre, radius = rx), rx, centre)
}

/** A glow round the edge of what is drawn, as if lit from behind. */
internal fun DrawScope.glowFrame(color: Color, corner: Float) {
    for ((w, a) in listOf(18.dp to 0.12f, 11.dp to 0.22f, 5.dp to 0.5f)) drawRoundRect(color.copy(alpha = a * color.alpha), cornerRadius = CornerRadius(corner), style = Stroke(w.toPx()))
}

/**
 * The round glass of [AppListShape.LENS]: dark, the light caught by its sides, between whose two thin
 * rims fine marks turn with the list. [light] (0 to 1) is the horizon under the chosen app, [drop]
 * below the middle, which stays inside the glass.
 */
internal fun DrawScope.lens(centre: Offset, r: Float, turn: Float, colors: ListColors, line: Color, light: Float, drop: Float) {
    val glass = circle(centre, r)
    clipPath(glass) {
        flatGlow(Offset(centre.x, centre.y + drop), r * 1.15f, r * 0.75f, colors.back, 0.28f)
        if (light > 0f) {
            val at = Offset(centre.x, centre.y + drop)
            flatGlow(at, r * 1.05f, r * 0.34f, colors.mark, 0.5f * light)
            flatGlow(at, r * 0.95f, r * 0.10f, lerp(colors.mark, Color.White, 0.35f), 0.7f * light)
            flatGlow(at, r * 0.45f, r * 0.05f, Color.White, 0.6f * light)
        }
    }
    val inner = r * 0.93f
    for (side in listOf(-1f, 1f)) {
        val edge = centre.x + side * inner
        val shine = Path.combine(PathOperation.Difference, circle(centre, inner), circle(Offset(centre.x - side * r * 0.16f, centre.y), inner))
        drawPath(shine, Brush.horizontalGradient(0f to line.copy(alpha = if (side < 0) 0.34f else 0f), 1f to line.copy(alpha = if (side < 0) 0f else 0.34f),
            startX = minOf(edge, edge - side * r * 0.17f), endX = maxOf(edge, edge - side * r * 0.17f)))
    }
    val rim = Brush.horizontalGradient(0f to line.copy(alpha = 0.6f), 0.22f to line.copy(alpha = 0.12f), 0.4f to Color.Transparent, 0.6f to Color.Transparent,
        0.78f to line.copy(alpha = 0.12f), 1f to line.copy(alpha = 0.6f), startX = centre.x - r, endX = centre.x + r)
    drawCircle(rim, r, centre, style = Stroke(1.dp.toPx()))
    drawCircle(rim, inner, centre, style = Stroke(1.5.dp.toPx()))
    val step = 1.8f
    for (i in 0 until 200) {
        val a = Math.toRadians((i * step + (turn * 9f) % step).toDouble())
        val c = cos(a).toFloat(); val s = sin(a).toFloat()
        // Only at the sides, fading out towards the top and the bottom.
        val seen = ((abs(c) - 0.6f) / 0.4f).coerceIn(0f, 1f)
        if (seen > 0f) drawLine(line.copy(alpha = 0.5f * seen), Offset(centre.x + r * 0.945f * c, centre.y + r * 0.945f * s),
            Offset(centre.x + r * 0.985f * c, centre.y + r * 0.985f * s), 1.dp.toPx())
    }
}

private fun circle(centre: Offset, r: Float) = Path().apply { addOval(Rect(centre, r)) }

/** The sliver of light that closes [AppListShape.LENS] on the right: thickest in the middle, gone at its ends. */
internal fun DrawScope.farArc(line: Color) {
    val r = size.height * 0.62f
    val centre = Offset(size.width - 40.dp.toPx() - r, size.height / 2)
    val fade = { a: Float -> Brush.verticalGradient(listOf(Color.Transparent, line.copy(alpha = a), Color.Transparent), size.height * 0.2f, size.height * 0.8f) }
    fun sliver(width: Float) = Path.combine(PathOperation.Difference, circle(centre, r), circle(Offset(centre.x - width, centre.y), r))
    for ((w, a) in listOf(26.dp to 0.06f, 14.dp to 0.10f, 5.dp to 0.85f)) drawPath(sliver(w.toPx()), fade(a))
}

/** A plain clock face [r] across its half, in a soft light: hours marked, two thin hands at [hour]:[minute]. */
internal fun DrawScope.smallClock(centre: Offset, r: Float, hour: Int, minute: Int, line: Color) {
    drawCircle(Brush.radialGradient(listOf(line.copy(alpha = 0.20f), Color.Transparent), centre, r * 1.15f), r * 1.15f, centre)
    fun at(turns: Float, far: Float): Offset {
        val a = turns * 2 * Math.PI - Math.PI / 2
        return Offset(centre.x + (cos(a) * far).toFloat(), centre.y + (sin(a) * far).toFloat())
    }
    for (i in 0 until 12) drawLine(line.copy(alpha = if (i % 3 == 0) 0.9f else 0.5f), at(i / 12f, r * if (i % 3 == 0) 0.86f else 0.91f), at(i / 12f, r), 1.5.dp.toPx())
    drawLine(line, centre, at((hour % 12 + minute / 60f) / 12f, r * 0.5f), 2.5.dp.toPx(), StrokeCap.Round)
    drawLine(line, centre, at(minute / 60f, r * 0.76f), 2.dp.toPx(), StrokeCap.Round)
}

/**
 * The settings of the list's look, on the phone and in the car: a ready-made one ([select]), and with
 * [parts] its three choices one by one.
 */
@Composable
internal fun AppListLookChoices(
    look: AppListLook,
    parts: Boolean,
    select: @Composable (title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) -> Unit,
    onChange: (AppListLook) -> Unit,
) {
    val presets = listOf(
        AppListLook.PLAIN.id to stringResource(R.string.app_list_look_plain),
        AppListLook.DIAL.id to stringResource(R.string.app_list_look_dial),
        AppListLook.KNOB.id to stringResource(R.string.app_list_look_knob),
        AppListLook.TRAY.id to stringResource(R.string.app_list_look_tray),
        AppListLook.BIG_ICON.id to stringResource(R.string.app_list_look_big_icon),
        AppListLook.CAROUSEL.id to stringResource(R.string.app_list_look_carousel),
        AppListLook.FLOOR_DIAL.id to stringResource(R.string.app_list_look_floor_dial),
        AppListLook.RING.id to stringResource(R.string.app_list_look_ring),
        AppListLook.CARDS.id to stringResource(R.string.app_list_look_cards),
    )
    val custom = if (look.base in AppListLook.PRESETS) emptyList() else listOf(look.base.id to stringResource(R.string.setup_style_custom))
    // A ready-made look keeps the chosen colors.
    select(stringResource(R.string.app_list_look_title), presets + custom, look.base.id) {
        onChange(AppListLook.parse(it).copy(backAccent = look.backAccent, markAccent = look.markAccent))
    }
    if (!parts) return
    Spacer(Modifier.height(12.dp))
    select(stringResource(R.string.app_list_shape_title), listOf(
        AppListShape.CENTRE.id to stringResource(R.string.app_list_shape_centre),
        AppListShape.LEFT.id to stringResource(R.string.app_list_shape_left),
        AppListShape.ARC.id to stringResource(R.string.app_list_shape_arc),
        AppListShape.KNOB.id to stringResource(R.string.app_list_shape_knob),
        AppListShape.LENS.id to stringResource(R.string.app_list_shape_lens),
        AppListShape.SPLIT.id to stringResource(R.string.app_list_shape_split),
        AppListShape.CAROUSEL.id to stringResource(R.string.app_list_shape_carousel),
        AppListShape.ARCH.id to stringResource(R.string.app_list_look_floor_dial),
        AppListShape.ORBIT.id to stringResource(R.string.app_list_look_ring),
        AppListShape.CARDS.id to stringResource(R.string.app_list_shape_cards),
    ), look.shape.id) { id -> onChange(look.copy(shape = AppListShape.entries.first { it.id == id })) }
    Spacer(Modifier.height(12.dp))
    select(stringResource(R.string.app_list_background_title), listOf(
        AppListBackground.THEME.id to stringResource(R.string.app_list_background_theme),
        AppListBackground.GLOW.id to stringResource(R.string.app_list_background_glow),
        AppListBackground.WALLPAPER.id to stringResource(R.string.app_list_background_wallpaper),
    ), look.background.id) { id -> onChange(look.copy(background = AppListBackground.entries.first { it.id == id })) }
    Spacer(Modifier.height(12.dp))
    select(stringResource(R.string.app_list_highlight_title), listOf(
        AppListHighlight.BOX.id to stringResource(R.string.app_list_highlight_box),
        AppListHighlight.BAR.id to stringResource(R.string.app_list_highlight_bar),
        AppListHighlight.TRAY.id to stringResource(R.string.app_list_highlight_tray),
        AppListHighlight.NONE.id to stringResource(R.string.app_list_highlight_none),
    ), look.highlight.id) { id -> onChange(look.copy(highlight = AppListHighlight.entries.first { it.id == id })) }
    val accents = listOf(CarAccents.THEME to stringResource(R.string.app_list_accent_same)) + CarAccents.all.map { it.id to stringResource(it.nameRes) }
    Spacer(Modifier.height(12.dp))
    select(stringResource(R.string.app_list_accent_background), accents, look.backAccent) { onChange(look.copy(backAccent = it)) }
    Spacer(Modifier.height(12.dp))
    select(stringResource(R.string.app_list_accent_selected), accents, look.markAccent) { onChange(look.copy(markAccent = it)) }
}
