package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.LocalCarTheme

/**
 * A glass shelf seen from the front, a little from above: it runs back to both sides by [back], and
 * its [front] edge lies along the bottom. Above its back edge, where the icons stick out, nothing.
 */
@Composable
internal fun shelfSurface(back: Dp, front: Dp): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val glass = scheme.surfaceContainerHigh.compositeOver(scheme.background).copy(alpha = 0.8f)
    val edge = if (dark) scheme.outline else Color.White
    val rim = if (dark) scheme.outline else scheme.outlineVariant
    return Modifier.drawWithCache {
        val floor = size.height - front.toPx()
        val far = floor * 0.16f
        val depth = back.toPx()
        val line = 2.dp.toPx()
        val sides = Path().apply {
            moveTo(0f, floor)
            lineTo(depth, far)
            lineTo(size.width - depth, far)
            lineTo(size.width, floor)
        }
        val top = Path().apply { addPath(sides); close() }
        val metal = Brush.verticalGradient(listOf(lerp(rim, Color.White, 0.25f), lerp(rim, Color.Black, 0.5f), rim), floor, size.height)
        onDrawBehind {
            drawPath(top, glass)
            drawPath(sides, edge, style = Stroke(line))
            drawRect(metal, Offset(0f, floor), Size(size.width, size.height - floor))
        }
    }
}

/** Something [touch] high that stands on the shelf: its [picture], as large as it's told, over its own faint mirror image. */
@Composable
internal fun Standing(touch: Dp, picture: @Composable (Dp) -> Unit) {
    val size = touch * 0.74f
    Column(Modifier.size(touch), horizontalAlignment = Alignment.CenterHorizontally) {
        picture(size)
        Box(Modifier.width(size).height(touch * 0.22f).clipToBounds().fadingDown()) {
            Box(Modifier.wrapContentHeight(Alignment.Top, unbounded = true).size(size).graphicsLayer { scaleY = -1f }.clearAndSetSemantics {}) { picture(size) }
        }
    }
}

/** Faint at the top and gone at the bottom, whatever is behind. */
private fun Modifier.fadingDown(): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
    val fade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.34f), Color.Transparent))
    onDrawWithContent {
        drawContent()
        drawRect(fade, blendMode = BlendMode.DstIn)
    }
}

/** A button of the bar's own as a glossy tile like the apps next to it. [fill]: its colour. */
@Composable
internal fun ShelfTile(size: Dp, fill: Color, content: @Composable () -> Unit) {
    val shape = LocalCarTheme.current.appIcon
    Box(
        Modifier.size(size).clip(shape).background(Brush.verticalGradient(listOf(lerp(fill, Color.White, 0.12f), lerp(fill, Color.Black, 0.25f))))
            .glossy().border(1.dp, Color.White.copy(alpha = 0.25f), shape),
        contentAlignment = Alignment.Center,
    ) { content() }
}
