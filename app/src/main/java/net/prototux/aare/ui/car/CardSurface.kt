package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.prototux.aare.host.templates.titleText
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.MapLook
import net.prototux.aare.ui.theme.Surface
import net.prototux.aare.ui.theme.carPattern
import net.prototux.aare.ui.theme.digits

/** True inside a card that shows its name on a strip: its content leaves its own heading out. */
internal val LocalCardTitled = staticCompositionLocalOf { false }

/** [text] as the theme writes titles: in capitals where it says so. */
@Composable
internal fun skinCase(text: String): String = titleText(text, LocalCarSkin.current.capitals)

/** Glass over a map that an app draws: it can't be blurred, so the tint does the work. */
internal const val GLASS_OVER_MAP = 0.86f

/** Glass over AARE's own background, which holds nothing that text can't be read on. */
internal const val GLASS_OVER_OWN = 0.68f

/**
 * The colour of a glass card of [container] colour, [base] being what lies under the whole screen.
 * A container that is already see-through stays as the theme made it, except over a map.
 */
internal fun glassColor(container: Color, base: Color, overMap: Boolean): Color = when {
    overMap -> container.compositeOver(base).copy(alpha = GLASS_OVER_MAP)
    container.alpha < 1f -> container
    else -> container.copy(alpha = GLASS_OVER_OWN)
}

/** What a card fills itself with: [own] (set in the layout editor), else the theme's, as glass where it says so. */
@Composable
internal fun cardFill(own: Color?, container: Color = MaterialTheme.colorScheme.surfaceContainer): Color {
    if (own != null) return own
    val skin = LocalCarSkin.current
    if (skin.card.surface != Surface.GLASS) return container
    val theme = LocalCarTheme.current
    val scheme = MaterialTheme.colorScheme
    val backdrop = (if (scheme == theme.night) theme.nightBackdrop else theme.dayBackdrop).firstOrNull()
    val base = backdrop ?: scheme.background.takeIf { it.alpha == 1f } ?: if (scheme.onSurface.luminance() > 0.5f) Color.Black else Color.White
    return glassColor(container, base, overMap = skin.map == MapLook.EDGES)
}

/** The pattern and the shine, between a card's colour and its content; nothing for a plain card. */
@Composable
internal fun Modifier.cardTexture(fill: Color, patterned: Boolean = true): Modifier {
    val card = LocalCarSkin.current.card
    val scheme = MaterialTheme.colorScheme
    val textured = if (patterned) carPattern(card.pattern, fill.compositeOver(scheme.background), listOf(fill, scheme.primary, scheme.tertiary, scheme.secondary)) else this
    if (card.surface != Surface.GLOSS) return textured
    val shine = if (scheme.onSurface.luminance() > 0.5f) 0.09f else 0.4f
    return textured.drawWithCache {
        val brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = shine), Color.White.copy(alpha = shine * 0.25f)), endY = size.height * SHINE_PART)
        onDrawBehind { drawRect(brush, size = size.copy(height = size.height * SHINE_PART)) }
    }
}

private const val SHINE_PART = 0.45f

/** The length of a corner mark: [wanted], less on a card too small to keep them apart. */
internal fun markLength(width: Float, height: Float, wanted: Float): Float = minOf(wanted, width / 3, height / 3)

/**
 * The bright edge of glass and gloss, and the corner marks: over the content, as a card's line is.
 * [marked]: false where the card has a line of the user's own instead.
 */
@Composable
internal fun Modifier.cardEdge(shape: Shape, marked: Boolean = true): Modifier {
    val card = LocalCarSkin.current.card
    val marks = card.marks && marked
    if (card.surface == Surface.SOLID && !marks) return this
    val scheme = MaterialTheme.colorScheme
    val night = scheme.onSurface.luminance() > 0.5f
    val mark = LocalCarColors.current.digits
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val edge = if (card.surface == Surface.SOLID) null else {
            val alphas = when {
                card.surface == Surface.GLOSS -> if (night) listOf(0.35f, 0.08f, 0.10f) else listOf(0.9f, 0.5f, 0.4f)
                else -> if (night) listOf(0.45f, 0.08f, 0.22f) else listOf(1f, 0.5f, 0.9f)
            }
            Brush.linearGradient(alphas.map { Color.White.copy(alpha = it) }, start = Offset.Zero, end = Offset(size.width, size.height))
        }
        // Half of each stroke is clipped off with the card's shape.
        val edgeStroke = Stroke(1.5.dp.toPx() * 2)
        val markStroke = Stroke(3.dp.toPx() * 2)
        val length = markLength(size.width, size.height, 24.dp.toPx())
        onDrawWithContent {
            drawContent()
            if (edge != null) drawOutline(outline, edge, style = edgeStroke)
            if (marks) {
                for (left in listOf(0f, size.width - length)) for (top in listOf(0f, size.height - length)) {
                    clipRect(left, top, left + length, top + length) { drawOutline(outline, mark, style = markStroke) }
                }
            }
        }
    }
}

/** Whether a card [height] high has room for a [strip] with its name above its content. */
internal fun titleStripFits(height: Dp, strip: Dp): Boolean = height >= maxOf(150.dp, strip * 5)

/** [content], under a strip with [title] where the theme wants one and the card is high enough. */
@Composable
internal fun TitledContent(title: String?, content: @Composable () -> Unit) {
    if (title == null || !LocalCarSkin.current.card.title) {
        content()
        return
    }
    BoxWithConstraints {
        val style = MaterialTheme.typography.labelMedium
        val strip = with(LocalDensity.current) { (if (style.lineHeight.isSp) style.lineHeight else 24.sp).toDp() } + 12.dp
        if (!titleStripFits(maxHeight, strip)) {
            content()
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxSize()) {
            val scheme = MaterialTheme.colorScheme
            Text(
                skinCase(title), style = style, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().background(scheme.onSurface.copy(alpha = 0.06f)).padding(cardPadding(16.dp, 6.dp)),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.runtime.CompositionLocalProvider(LocalCardTitled provides true, content = content)
            }
        }
    }
}
