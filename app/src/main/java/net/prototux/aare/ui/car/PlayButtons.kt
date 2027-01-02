package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.ButtonFill
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.PlayLook
import net.prototux.aare.ui.theme.PlayShape

/** The music's three buttons. */
internal enum class PlayKey { PREVIOUS, PLAY, NEXT }

/** Each button by itself looks as AARE draws it, whatever their order. */
internal val PlayLook.plain: Boolean get() = copy(first = false, arrows = false, wheel = false) == PlayLook()

internal fun PlayLook.fillOf(key: PlayKey): ButtonFill = if (key == PlayKey.PLAY) fill else skips

internal fun PlayLook.order(skips: Boolean): List<PlayKey> = when {
    !skips -> listOf(PlayKey.PLAY)
    first -> listOf(PlayKey.PLAY, PlayKey.PREVIOUS, PlayKey.NEXT)
    else -> listOf(PlayKey.PREVIOUS, PlayKey.PLAY, PlayKey.NEXT)
}

internal fun PlayLook.icon(key: PlayKey, playing: Boolean): ImageVector = when (key) {
    PlayKey.PREVIOUS -> if (arrows) Icons.Rounded.FastRewind else Icons.Rounded.SkipPrevious
    PlayKey.PLAY -> if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
    PlayKey.NEXT -> if (arrows) Icons.Rounded.FastForward else Icons.Rounded.SkipNext
}

/** How large the symbol on a button of [height] is; [icon]: on AARE's own. Alone, without a button around it, larger. */
internal fun PlayLook.symbolSize(height: Dp, icon: Dp): Dp =
    (if (fill == ButtonFill.NONE) icon * 1.6f else icon * 1.15f).coerceAtMost(height * 0.8f)

/** The buttons' widths in a row and the [gap] between them; null: spread evenly. */
@Immutable
internal data class PlayWidths(val play: Dp, val skip: Dp, val gap: Dp?)

/** How wide the buttons are on [width]: no button is narrower than [touch], and together they fit. [skips] as [mediaSkipsFit] says. */
internal fun playWidths(shape: PlayShape, width: Dp, touch: Dp, skips: Boolean): PlayWidths {
    if (shape == PlayShape.ROUND) return PlayWidths(touch, touch, null)
    if (!skips) return PlayWidths(width.coerceIn(touch, touch * 2.6f), touch, 0.dp)
    // What three smallest buttons leave.
    val spare = (width - touch * 3).coerceAtLeast(0.dp)
    return when (shape) {
        PlayShape.WIDE -> {
            val play = (width * 0.49f).coerceIn(touch, minOf(touch + spare, maxOf(touch, touch * 3.2f)))
            PlayWidths(play, touch, ((width - play - touch * 2) / 2).coerceIn(0.dp, touch * 0.5f))
        }
        else -> {
            val gap = (spare / 2).coerceAtMost(14.dp)
            val each = ((width - gap * 2) / 3).coerceIn(touch, touch * 2.6f)
            PlayWidths(each, each, gap)
        }
    }
}

/** How large the round pad with all buttons is on a card [width] wide; 0: no room for it at full touch size. */
internal fun playWheelSize(width: Dp, touch: Dp): Dp = if (width < touch * WHEEL_LEAST) 0.dp else minOf(width, touch * WHEEL_MOST)

/** In touch targets: three of them next to each other, and a little between them. */
internal const val WHEEL_LEAST = 3.2f
internal const val WHEEL_MOST = 3.4f
/** Previous and next are this share of the wheel from its middle. */
internal const val WHEEL_SIDE = 0.335f

/** Previous, play and next in a row, in the theme's order and look. [ring]: how far the track is, around the play button. */
@Composable
internal fun PlayRow(playing: Boolean, actions: CarActions, skips: Boolean, width: Dp, ring: (() -> Float)?) {
    val look = LocalCarSkin.current.play
    val touch = LocalCarDimens.current.touchTarget
    val widths = remember(look, width, touch, skips) { playWidths(look.shape, width, touch, skips) }
    val spread = when {
        widths.gap == null -> Arrangement.SpaceEvenly
        look.first -> Arrangement.spacedBy(widths.gap)
        else -> Arrangement.spacedBy(widths.gap, Alignment.CenterHorizontally)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = spread) {
        for (key in look.order(skips)) PlayKeyButton(key, playing, actions, width = if (key == PlayKey.PLAY) widths.play else widths.skip, ring = ring)
    }
}

private val PlayKey.label: Int
    get() = when (this) {
        PlayKey.PREVIOUS -> R.string.media_action_previous
        PlayKey.PLAY -> R.string.media_action_play_pause
        PlayKey.NEXT -> R.string.media_action_next
    }

private fun CarActions.press(key: PlayKey) = when (key) {
    PlayKey.PREVIOUS -> mediaPrevious()
    PlayKey.PLAY -> mediaPlayPause()
    PlayKey.NEXT -> mediaNext()
}

/** One of the dashboard's music buttons: [RoundIcon] unless the theme draws it differently. */
@Composable
internal fun PlayKeyButton(
    key: PlayKey,
    playing: Boolean,
    actions: CarActions,
    size: Dp = LocalCarDimens.current.touchTarget,
    width: Dp = size,
    ring: (() -> Float)? = null,
) {
    val look = LocalCarSkin.current.play
    val label = stringResource(key.label)
    val onClick = { actions.press(key) }
    val around = ring.takeIf { key == PlayKey.PLAY }
    if (look.plain && around == null) RoundIcon(look.icon(key, playing), label, filled = key == PlayKey.PLAY, size = size, onClick = onClick)
    else SkinButton(look.icon(key, playing), label, look, key, width, size, ring = around, onClick = onClick)
}

/** One of the music's buttons as [look] says; [key] null: another button next to them, which looks like previous and next. */
@Composable
internal fun SkinButton(
    icon: ImageVector, label: String, look: PlayLook, key: PlayKey?, width: Dp, height: Dp,
    modifier: Modifier = Modifier, enabled: Boolean = true, ring: (() -> Float)? = null, onClick: () -> Unit,
) {
    val symbol = look.symbolSize(height, LocalCarDimens.current.iconSize)
    SkinButton(look, key, width, height, modifier, enabled, ring, onClick) { ink -> Icon(icon, label, tint = ink, modifier = Modifier.size(symbol)) }
}

@Composable
internal fun SkinButton(
    look: PlayLook, key: PlayKey?, width: Dp, height: Dp,
    modifier: Modifier = Modifier, enabled: Boolean = true, ring: (() -> Float)? = null, onClick: () -> Unit,
    symbol: @Composable (ink: Color) -> Unit,
) {
    val main = key == PlayKey.PLAY
    val fill = if (main) look.fill else look.skips
    val shape = if (look.shape == PlayShape.ROUND) CircleShape else MaterialTheme.shapes.medium
    // The ring is a circle: around a wide or square button there is none.
    val around = ring.takeIf { look.shape == PlayShape.ROUND }
    Box(
        modifier.size(width, height).clip(shape)
            .then(if (around != null) Modifier.trackRing(around) else Modifier)
            .playSurface(fill, main, shape, if (around != null) RING_ROOM else 0.dp)
            .alpha(if (enabled) 1f else 0.38f)
            .carClickable(shape, enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { symbol(playInk(fill, main)) }
}

/** The symbol's colour on a button. */
@Composable
private fun playInk(fill: ButtonFill, main: Boolean): Color = when {
    fill == ButtonFill.NONE || fill == ButtonFill.OUTLINED -> MaterialTheme.colorScheme.onSurface
    fill == ButtonFill.LIGHT -> MaterialTheme.colorScheme.inverseOnSurface
    main -> MaterialTheme.colorScheme.onPrimary
    fill == ButtonFill.FILLED -> MaterialTheme.colorScheme.onSecondaryContainer
    else -> MaterialTheme.colorScheme.onSurface
}

/** All buttons on one round pad, [size] across ([playWheelSize]). */
@Composable
internal fun PlayWheel(size: Dp, playing: Boolean, actions: CarActions, ring: (() -> Float)?, modifier: Modifier = Modifier) {
    val look = LocalCarSkin.current.play
    val touch = LocalCarDimens.current.touchTarget
    val scheme = MaterialTheme.colorScheme
    val pad = remember(scheme) { Modifier.wheelPad(scheme.surfaceContainerHigh.compositeOver(scheme.surface), scheme.onSurface) }
    Box(modifier.size(size).clip(CircleShape).then(pad), contentAlignment = Alignment.Center) {
        // The pad is the button of previous and next: only their symbols are on it.
        val sides = look.copy(shape = PlayShape.ROUND, skips = ButtonFill.NONE)
        WheelKey(PlayKey.PREVIOUS, sides, playing, actions, touch, null, Modifier.offset(x = -size * WHEEL_SIDE))
        WheelKey(PlayKey.PLAY, sides, playing, actions, touch, ring, Modifier)
        WheelKey(PlayKey.NEXT, sides, playing, actions, touch, null, Modifier.offset(x = size * WHEEL_SIDE))
    }
}

@Composable
private fun WheelKey(key: PlayKey, look: PlayLook, playing: Boolean, actions: CarActions, touch: Dp, ring: (() -> Float)?, modifier: Modifier) {
    SkinButton(look.icon(key, playing), stringResource(key.label), look, key, touch, touch, modifier, ring = ring, onClick = { actions.press(key) })
}

// ---------------------------------------------------------------- how a button is drawn

private val OUTLINE_LINE = 3.dp
private val GLOSS_EDGE = 2.5.dp

/** The button itself, [inset] from its bounds. */
@Composable
private fun Modifier.playSurface(fill: ButtonFill, main: Boolean, shape: Shape, inset: Dp): Modifier {
    val scheme = MaterialTheme.colorScheme
    return then(
        remember(scheme, fill, main, shape, inset) {
            when (fill) {
                ButtonFill.NONE -> Modifier
                ButtonFill.FILLED -> Modifier.filled(if (main) scheme.primary else scheme.secondaryContainer, shape, inset)
                ButtonFill.OUTLINED -> Modifier.outlined(scheme.onSurface.copy(alpha = 0.55f), shape, inset)
                ButtonFill.LIGHT -> Modifier.filled(scheme.onSurface, shape, inset)
                ButtonFill.GLOSS -> {
                    val solid = if (main) scheme.primary else scheme.surfaceContainerHighest.compositeOver(scheme.surface)
                    Modifier.glossy(playGloss(solid, if (main) scheme.onPrimary else scheme.onSurface), shape, inset)
                }
            }
        },
    )
}

private fun Modifier.filled(color: Color, shape: Shape, inset: Dp): Modifier = drawWithCache {
    val at = inset.toPx()
    val outline = outlineAt(shape, at)
    onDrawBehind { translate(at, at) { drawOutline(outline, color) } }
}

private fun Modifier.outlined(color: Color, shape: Shape, inset: Dp): Modifier = drawWithCache {
    val w = OUTLINE_LINE.toPx()
    val at = inset.toPx() + w / 2
    val outline = outlineAt(shape, at)
    val style = Stroke(w)
    onDrawBehind { translate(at, at) { drawOutline(outline, color, style = style) } }
}

private fun Modifier.glossy(gloss: PlayGloss, shape: Shape, inset: Dp): Modifier = drawWithCache {
    val at = inset.toPx()
    val edge = GLOSS_EDGE.toPx()
    val outer = outlineAt(shape, at)
    val inner = outlineAt(shape, at + edge)
    val box = inner.bounds
    val metal = Brush.verticalGradient(listOf(gloss.edge, lerp(gloss.edge, Color.Black, 0.6f)))
    val body = Brush.verticalGradient(listOf(gloss.top, gloss.bottom), endY = box.height)
    // The light on the upper part, gone before the symbol's middle: an oval on a round button, else the button's own shape.
    val radius = (inner as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
    val round = radius > 0f && radius >= box.maxDimension * 0.45f
    val shineAt = if (round) Offset(box.width * 0.14f, box.height * 0.04f) else Offset(box.height * 0.06f, box.height * 0.04f)
    val shineSize = Size((box.width - shineAt.x * 2).coerceAtLeast(0f), box.height * SHINE_TO)
    val corner = CornerRadius(radius.coerceAtMost(shineSize.height * 0.9f))
    val shine = Brush.verticalGradient(
        listOf(Color.White.copy(alpha = gloss.shine), Color.White.copy(alpha = gloss.shine * 0.1f)),
        startY = shineAt.y, endY = shineAt.y + shineSize.height,
    )
    onDrawBehind {
        translate(at, at) { drawOutline(outer, metal) }
        translate(at + edge, at + edge) {
            drawOutline(inner, body)
            if (round) drawOval(shine, shineAt, shineSize) else drawRoundRect(shine, shineAt, shineSize, corner)
        }
    }
}

/** The pad: a metal edge, and a face a little lighter at the top. */
private fun Modifier.wheelPad(face: Color, ink: Color): Modifier = drawWithCache {
    val edge = 4.dp.toPx()
    val gloss = playGloss(face, ink)
    val metal = Brush.verticalGradient(listOf(gloss.edge, lerp(gloss.edge, Color.Black, 0.6f), lerp(gloss.edge, Color.Black, 0.2f)))
    val body = Brush.verticalGradient(listOf(gloss.top, gloss.bottom))
    val radius = size.minDimension / 2
    onDrawBehind {
        drawCircle(metal, radius)
        drawCircle(body, radius - edge)
    }
}

private fun CacheDrawScope.outlineAt(shape: Shape, inset: Float): Outline =
    shape.createOutline(Size((size.width - inset * 2).coerceAtLeast(0f), (size.height - inset * 2).coerceAtLeast(0f)), layoutDirection, this)

/** How far down the light on a glossy button goes, and how much of it is left where the symbol starts. */
private const val SHINE_TO = 0.44f
internal const val SHINE_AT_SYMBOL = 0.55f

/** The colours of a glossy button: its [top] and [bottom], the [edge] around it, and the strength of the light on it. */
@Immutable
internal data class PlayGloss(val top: Color, val bottom: Color, val edge: Color, val shine: Float)

/**
 * A glossy button in [base] with a symbol in [ink]: as much depth and light as leaves the symbol readable, which is at
 * [READABLE] or what the plain button had, if that's less.
 */
internal fun playGloss(base: Color, ink: Color): PlayGloss {
    val need = minOf(READABLE, coverContrast(ink, base))
    /** The most of [toward] that can be mixed in. */
    fun most(toward: Color, from: Color, limit: Float): Float {
        for (i in 10 downTo 1) { val a = limit * i / 10; if (coverContrast(ink, lerp(from, toward, a)) >= need) return a }
        return 0f
    }
    val bottom = lerp(base, Color.Black, most(Color.Black, base, 0.35f))
    val shine = most(Color.White, base, 0.55f * SHINE_AT_SYMBOL) / SHINE_AT_SYMBOL
    val edge = lerp(base, if (base.luminance() > 0.5f) Color.Black else Color.White, 0.35f)
    return PlayGloss(base, bottom, edge, maxOf(shine, 0.12f))
}
