package net.prototux.aare.ui.car

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import net.prototux.aare.audio.Mix

/**
 * A dashboard card's own background: set per layout and per card in the layout editor
 * ([NamedDashLayout.cardColorArgb], [DashNode.Leaf.colorArgb]); null, the theme's. Opacity is the
 * colour's alpha, so the wallpaper can show through.
 */
internal val LocalCardColor = staticCompositionLocalOf<Color?> { null }

/** How strongly this card shows the playing track's art (0..1, [DashNode.Leaf.artOpacity]); 0: no art. */
internal val LocalCardArt = staticCompositionLocalOf { 0f }

/** The line around a dashboard card ([DashNode.Leaf.borderArgb]), drawn by [Card] under the focus ring; null: none. */
internal data class CardBorder(val color: Color, val width: Dp)
internal val LocalCardBorder = staticCompositionLocalOf<CardBorder?> { null }

/** The channel the visualizer card being drawn shows ([DashNode.Leaf.channel]). */
internal val LocalCardChannel = staticCompositionLocalOf { Mix.MONO }

/** The visualizer card's bar colours ([DashNode.Leaf.barColors]); null: the app's setting. */
internal val LocalCardBars = staticCompositionLocalOf<String?> { null }

/** Cards that offer the art behind them: the visualizer, whose bars read well over it. */
internal fun cardTakesArt(cardId: String): Boolean = cardId == DashCard.VISUALIZER.id

/** The background a card is drawn with: its own, else its layout's, else null (the theme's). */
internal fun resolveCardColor(leafArgb: Int?, layoutArgb: Int?): Int? = leafArgb ?: layoutArgb

/** Cards whose background the user can't see: the map and video fill the card edge to edge. */
internal fun cardTakesColor(cardId: String): Boolean = cardId != DashCard.MAP.id && cardId != DashCard.VIDEO.id

/**
 * Light text on a dark background, dark on a light one. Null (keep the theme's) when the colour
 * is mostly see-through: what's behind it, not the colour, decides then.
 */
internal fun readableOn(background: Color): Color? = when {
    background.alpha < 0.5f -> null
    background.luminance() > 0.45f -> Color(0xFF1B1B1F)
    else -> Color(0xFFF1F0F4)
}

/**
 * The theme as seen inside a card with its own [background]: the card's surface is that colour (what
 * fades and panels inside it blend into), and where it's mostly opaque the text, the raised panels
 * (a Home tile, a confirm box) and the accent colour follow it, so they read on it.
 */
internal fun cardScheme(theme: ColorScheme, background: Color): ColorScheme {
    val text = readableOn(background) ?: return theme.copy(surfaceContainer = background)
    val solid = background.copy(alpha = 1f)
    // The theme's accent is made for its own surfaces: on a card the other way round (light on a dark
    // theme, dark on a light one), the same accent shaded halfway to the text reads instead, and what's
    // drawn on it (a filled button's icon) follows.
    val flipped = (background.luminance() > 0.45f) != (theme.surface.luminance() > 0.45f)
    val accent = if (flipped) lerp(theme.primary, text, 0.5f) else theme.primary
    return theme.copy(
        surfaceContainer = background,
        surfaceContainerHigh = text.copy(alpha = 0.08f).compositeOver(solid),
        surfaceContainerHighest = text.copy(alpha = 0.14f).compositeOver(solid),
        onSurface = text,
        onSurfaceVariant = text.copy(alpha = 0.78f),
        primary = accent,
        onPrimary = if (flipped) readableOn(accent) ?: theme.onPrimary else theme.onPrimary,
    )
}

/** Ready-made backgrounds that read well in a car, dark ones first. Fully opaque; opacity is set apart. */
internal val CARD_SWATCHES: List<Int> = listOf(
    0xFF000000, 0xFF1C1B1F, 0xFF2B2930, 0xFF0D1B2A, 0xFF1B263B, 0xFF102A1E,
    0xFF2A1A12, 0xFF2D1B2E, 0xFF3A0F14, 0xFF1F3A5F, 0xFF2E7D32, 0xFFB71C1C,
    0xFFE65100, 0xFFF9A825, 0xFFECEFF1, 0xFFFFFFFF,
).map { it.toInt() }

/** Sets the alpha (0..100 %) of [argb], keeping its colour. */
internal fun withOpacity(argb: Int, percent: Int): Int = (argb and 0x00FFFFFF) or ((percent.coerceIn(0, 100) * 255 / 100) shl 24)

/** The opacity (0..100 %) in [argb]'s alpha. */
internal fun opacityOf(argb: Int): Int = ((argb ushr 24) * 100 + 127) / 255

/** "#AARRGGBB", the form layouts are saved in. */
internal fun encodeColor(argb: Int): String = "#%08X".format(argb)

/** A saved colour back ("#AARRGGBB" or "#RRGGBB", opaque); null for anything else. */
internal fun decodeColor(value: Any?): Int? {
    val s = (value as? String)?.removePrefix("#") ?: return null
    if (s.length != 6 && s.length != 8 || s.any { it !in '0'..'9' && it.lowercaseChar() !in 'a'..'f' }) return null
    val v = s.toLong(16)
    return if (s.length == 6) (0xFF000000L or v).toInt() else v.toInt()
}
