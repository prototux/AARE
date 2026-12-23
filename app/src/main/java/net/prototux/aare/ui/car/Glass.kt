package net.prototux.aare.ui.car

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.CardGradient
import net.prototux.aare.ui.theme.ClearGlass
import net.prototux.aare.ui.theme.GlassLook
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.LocalFlowTime
import net.prototux.aare.ui.theme.glassLook
import net.prototux.aare.ui.theme.onePane
import net.prototux.aare.ui.theme.rememberFlowPainter
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round

/**
 * What lies behind the glass of the cards: the picture [glassSource] draws, kept blurred so a card over
 * it can draw its own part of that ([glass]). It works on what Compose draws itself, a launched
 * app's TextureView included. A hosted app's map is a SurfaceView, a hole in the window: the
 * cards over it are tinted glass without the blur.
 *
 * The blur is the costly part, and the map moves all the time. So there is one for all the cards, of a
 * picture [GLASS_SCALE] times smaller each way: the [map], [frosted], and that as clear glass colors it
 * ([colored]). Drawn large again it looks the same, a blur having no detail to lose.
 */
internal class Glass(internal val map: GraphicsLayer, internal val frosted: GraphicsLayer, internal val colored: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
    private var owner by mutableStateOf<Owner?>(null)
    /** Something is behind the glass now: a map, not an app's page. */
    val shown: Boolean get() = owner != null
    /**
     * Goes up with each new picture on Android 12 and older, where a layer doesn't see that one drawn
     * in it has changed. Later versions draw the glass anew in the same frame; this would cost a second.
     */
    var picture by mutableIntStateOf(0)

    /** One screen's picture: two overlap while the car fades between them, and the one leaving takes only its own away. */
    class Owner private constructor() {
        companion object { @Composable operator fun invoke(): Owner = remember { Owner() } }
    }
    /** What is behind can be read back and blurred: not a hosted app's map. */
    var readable by mutableStateOf(false)
        private set
    /** What the cards and the bar over it take from it. */
    var room by mutableStateOf(MapRoom(0.dp, 0.dp))
        private set
    fun show(by: Owner, readable: Boolean, room: MapRoom) { owner = by; this.readable = readable; this.room = room }
    fun hide(by: Owner) { if (owner === by) owner = null }
}

/** The glass the cards here are made of; null: they have the theme's own plain background. */
internal val LocalGlass = staticCompositionLocalOf<Glass?> { null }

@Composable
internal fun rememberGlass(): Glass {
    val (map, frosted, colored) = List(3) { rememberGraphicsLayer() }
    return remember { Glass(map, frosted, colored) }
}

/**
 * What is drawn here shows through the cards made of [glass]. In a layer of its own, as they are: a
 * new picture redraws the glass, and that mustn't redraw the picture, and so on without end.
 *
 * The picture leaves [beside] empty on the right and [below] at the bottom, where the cards and the
 * bar float: its outermost [STRIP_SOURCE], mirrored and drawn out, goes on there, so that it seems to
 * run on under them. Only that much of it, as a launched app keeps its buttons out of its margin: a
 * mirror image of the whole showed them in the gaps, like buttons hidden under the cards.
 *
 * Any other app has no such margin: a player's line along its edge would be drawn out to a broad band.
 * That one is [reflected] as it is.
 */
@Composable
internal fun Modifier.glassSource(glass: Glass, beside: Dp, below: Dp, reflected: Boolean = false): Modifier {
    val clear = glassLook()?.clear
    val radius = with(LocalDensity.current) { (if (clear != null) CLEAR_BLUR else GLASS_BLUR).toPx() } / GLASS_SCALE
    val blur = remember(radius) { blurEffect(radius) }
    val color = remember(clear) { if (clear != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) colorEffect(clear) else null }
    return onGloballyPositioned { glass.origin = it.positionInRoot() }.graphicsLayer { }.drawWithContent {
        // Over the picture's last row, which may be half a pixel.
        val right = if (beside > 0.dp) floor(size.width - beside.toPx()) - 1f else size.width
        val bottom = if (below > 0.dp) floor(size.height - below.toPx()) - 1f else size.height
        val (acrossBy, downBy) = if (reflected) 1f to 1f else size.width / STRIP_SOURCE.toPx() to size.height / STRIP_SOURCE.toPx()
        glass.map.record { this@drawWithContent.drawContent() }
        fun DrawScope.drawnOutSideways() {
            clipRect(right = right, bottom = bottom) { drawLayer(glass.map) }
            if (right < size.width) clipRect(left = right, bottom = bottom) { scale(-acrossBy, 1f, Offset(right, 0f)) { drawLayer(glass.map) } }
        }
        val whole = size
        val small = IntSize(ceil(size.width / GLASS_SCALE).toInt(), ceil(size.height / GLASS_SCALE).toInt())
        glass.frosted.renderEffect = blur
        glass.frosted.record(size = small) {
            // To its very edge, which the blur would else darken: a fraction of a pixel wider than to scale.
            scale(size.width / whole.width, size.height / whole.height, Offset.Zero) {
                inset(0f, 0f, size.width - whole.width, size.height - whole.height) {
                    drawnOutSideways()
                    if (bottom < size.height) clipRect(top = bottom) { scale(1f, -downBy, Offset(0f, bottom)) { drawnOutSideways() } }
                }
            }
        }
        if (color != null) {
            glass.colored.renderEffect = color
            glass.colored.record(size = small) { drawLayer(glass.frosted) }
        }
        clipRect(right = right, bottom = bottom) { drawLayer(glass.map) }
        // Between the cards, where they are apart, and where the one pane sets in.
        if (right < size.width) clipRect(left = right, bottom = bottom) { drawEnlarged(glass.frosted) }
        if (bottom < size.height) clipRect(top = bottom) { drawEnlarged(glass.frosted) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) Snapshot.withoutReadObservation { glass.picture++ }
    }
}

/** How much smaller the blurred picture is than what it is of. More would let thin roads flicker as they move. */
private const val GLASS_SCALE = 4f

private fun DrawScope.drawEnlarged(layer: GraphicsLayer) = scale(GLASS_SCALE, Offset.Zero) { drawLayer(layer) }

/** The theme's glass over a map: its own tint, or its card color, translucent just enough for the map to show. */
@Composable
internal fun glassTint(): Color {
    val theme = LocalCarTheme.current
    val scheme = MaterialTheme.colorScheme
    glassLook()?.let { return it.tint }
    val behind = (if (scheme == theme.night) theme.nightBackdrop else theme.dayBackdrop).firstOrNull() ?: scheme.background
    return scheme.surfaceContainer.compositeOver(behind).copy(alpha = GLASS_ALPHA)
}

private const val GLASS_ALPHA = 0.86f
private val GLASS_BLUR = 24.dp
/**
 * Clear glass shows the map: less of a blur. Measured, even none at all costs the same, so the look
 * decides: from 4 dp down the roads, drawn out sideways, are sharp lines that strike the text through.
 */
private val CLEAR_BLUR = 8.dp
/** What goes on under the cards: the map in a launched app's margin, short of the shadows of its buttons. */
private val STRIP_SOURCE = EDGE_MARGIN - 4.dp

/** Null before Android 12, which can't blur. */
private fun blurEffect(radius: Float) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BlurEffect(radius, radius, TileMode.Clamp) else null

/** What a map becomes seen through [glass]: dimmed and colored. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun colorEffect(glass: ClearGlass): RenderEffect {
    val shader = RuntimeShader(ClearGlass.SHADER).apply {
        setFloatUniform("curve", glass.curve.first, glass.curve.second, glass.curve.third)
        setFloatUniform("glass", glass.color.first, glass.color.second, glass.color.third)
        setFloatUniform("saturation", glass.saturation)
    }
    return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "map").asComposeRenderEffect()
}

/** The [light] of a pane or a card, from [center] on, gone at [reach] from there: an oval, as wide and high as what it is in. */
private fun DrawScope.drawLight(light: CardGradient, color: Color?, center: Offset, reach: Size) {
    if (reach.width <= 0f || reach.height <= 0f) return
    scale(reach.width / reach.height, 1f, center) { drawCircle(light.brush(color, center, reach.height), reach.height, center) }
}

/** The light of a card's own [color] behind it (null: none), in a theme with such ([CardGradient]). It ends within the card: the pane goes on. */
@Composable
internal fun Modifier.glow(color: Color?): Modifier {
    val gradient = glassLook()?.gradient
    // Where a card's color counts for nothing (white glass), its light would only double the pane's.
    if (gradient == null || gradient.own == 0f || color == null) return this
    return drawBehind { drawLight(gradient, color, center, size / 2f) }
}

/**
 * A card's or the bar's pane of frosted glass in [shape]: what is behind it blurred (Android 12 and
 * later) under the theme's tint, or seen through its [ClearGlass]; and, if its cards have an outline, a
 * light edge that fades towards the bottom, as light falls on a pane from above. In a theme with one
 * pane for them all ([onePane]) a card has none: it lies on that.
 */
@Composable
internal fun Modifier.glass(shape: Shape, bar: Boolean = false): Modifier = if (LocalCarTheme.current.onePane) clip(shape) else frosted(shape, bar)

/**
 * The side of a pane where it sets in without an edge: it reaches [MELT_OUT] over what is beside it, which is
 * seen through it at first, then less and less. Where the pane itself begins it is all glass: an app's
 * picture or a page ends there, and nothing of that end may be seen.
 */
internal enum class Melts { SIDE, TOP }

/** Thin still where a launched app's buttons are ([EDGE_MARGIN]). */
internal val MELT_OUT = 28.dp

/** From nothing to all of it, slow at both ends, slower at the first: neither shows where it begins. */
private val MELT = (0..10).map { val t = it / 10f; t to Color.Black.copy(alpha = (t * t * (3 - 2 * t)).pow(1.3f)) }.toTypedArray()

/**
 * The one pane under all the cards, or, as [bar], its part under the bar, where its light has faded. Nothing
 * in themes whose cards have their own. It goes on [under] the bar for so much of its height: where both
 * [melts] into the map, in the corner between them, it is round and soft then. Along its last [covered]
 * the bar has cards above it, and no map to melt into: it would only dull what lies on them.
 */
@Composable
internal fun Modifier.pane(bar: Boolean = false, melts: Melts? = null, under: Dp = 0.dp, covered: Dp = 0.dp): Modifier =
    if (LocalCarTheme.current.onePane) frosted(RectangleShape, bar, melts, under, covered) else this

@Composable
private fun Modifier.frosted(shape: Shape, bar: Boolean = false, melts: Melts? = null, under: Dp = 0.dp, covered: Dp = 0.dp): Modifier {
    val glass = LocalGlass.current
    val theme = LocalCarTheme.current
    val look = glassLook()
    val clear = look?.clear?.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && glass != null && glass.shown && glass.readable }
    val tint = clear?.tint ?: glassTint()
    val edge = theme.cardBorder > 0.dp
    val light = look?.gradient
    val flow = look?.flow?.let { rememberFlowPainter(it) }
    val time = LocalFlowTime.current
    // The bar has them faint, for its icons, and the one pane above it gets there.
    val calms = theme.onePane
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.graphicsLayer { }.then(if (melts == null) Modifier.clip(shape) else Modifier).drawWithContent {
        // Whole pixels, or the row of half ones it would begin with shows as a line.
        val far = if (melts == null) Offset.Zero else round(MELT_OUT.toPx()).let { if (melts == Melts.SIDE) Offset(it, 0f) else Offset(0f, it) }
        val whole = Rect(-far.x, -far.y, size.width, size.height)
        val end = size.height - under.toPx()
        if (melts != null) drawContext.canvas.saveLayer(whole, Paint())
        inset(-far.x, -far.y, 0f, 0f) {
            clipRect {
                val here = at - far
                if (glass != null && glass.shown && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    glass.picture
                    translate(glass.origin.x - here.x, glass.origin.y - here.y) { drawEnlarged(if (clear != null) glass.colored else glass.frosted) }
                }
                drawRect(tint)
                if (flow != null) with(flow) {
                    // From where the map begins: a car's margins don't shift them.
                    val origin = glass?.origin ?: Offset.Zero
                    draw(here - origin, time.value, calm = if (!calms) Float.MAX_VALUE else (at - origin).y + if (bar) 0f else end)
                }
            }
        }
        if (light != null) clipRect(whole.left, whole.top, whole.right, whole.bottom) {
            val dark = Color.Black.copy(alpha = light.shade)
            // The bar goes on as the pane above it ends.
            if (bar) drawRect(dark, whole.topLeft, whole.size) else {
                drawLight(light, null, Offset(size.width, 0f), Size(size.width * 1.5f, end))
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, dark), endY = end), whole.topLeft, whole.size)
            }
        }
        if (melts != null) {
            if (melts == Melts.SIDE) drawRect(Brush.horizontalGradient(*MELT, startX = -far.x, endX = 0f), whole.topLeft, Size(far.x, whole.height), blendMode = BlendMode.DstIn)
            else drawRect(Brush.verticalGradient(*MELT, startY = -far.y, endY = 0f), whole.topLeft, Size(whole.width, far.y), blendMode = BlendMode.DstIn)
            if (covered > 0.dp) round(size.width - covered.toPx()).let { drawRect(Color.Black, Offset(it, -far.y), Size(size.width - it, far.y), blendMode = BlendMode.Clear) }
            drawContext.canvas.restore()
        }
        if (edge) drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.07f), Color.Transparent), endY = size.height * 0.45f))
        drawContent()
        // Half of the stroke is clipped off.
        if (edge) drawOutline(shape.createOutline(size, layoutDirection, this),
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.10f))), style = Stroke(2.dp.toPx()))
    }
}

/**
 * What scrolls in [list] fades at an end where it goes on: on one pane there is no edge there for it to
 * go under, and text cut off in the middle of the glass looks broken.
 */
internal fun Modifier.fadesOut(list: ScrollableState, row: Boolean): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val far = FADE.toPx()
    val (before, after) = if (row && layoutDirection == LayoutDirection.Rtl) list.canScrollForward to list.canScrollBackward else list.canScrollBackward to list.canScrollForward
    val inward = listOf(Color.Transparent, Color.Black)
    if (row) {
        if (before) drawRect(Brush.horizontalGradient(inward, 0f, far), size = Size(far, size.height), blendMode = BlendMode.DstIn)
        if (after) drawRect(Brush.horizontalGradient(inward, size.width, size.width - far), Offset(size.width - far, 0f), Size(far, size.height), blendMode = BlendMode.DstIn)
    } else {
        if (before) drawRect(Brush.verticalGradient(inward, 0f, far), size = Size(size.width, far), blendMode = BlendMode.DstIn)
        if (after) drawRect(Brush.verticalGradient(inward, size.height, size.height - far), Offset(0f, size.height - far), Size(size.width, far), blendMode = BlendMode.DstIn)
    }
}

private val FADE = 28.dp
