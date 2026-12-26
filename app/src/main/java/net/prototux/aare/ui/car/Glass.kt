package net.prototux.aare.ui.car

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.layer.CompositingStrategy as LayerStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.CardGradient
import net.prototux.aare.ui.theme.ClearGlass
import net.prototux.aare.ui.theme.GlassLook
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.LocalFlowOrigin
import net.prototux.aare.ui.theme.LocalFlowTime
import net.prototux.aare.ui.theme.glassLook
import net.prototux.aare.ui.theme.glassy
import net.prototux.aare.ui.theme.onePane
import net.prototux.aare.ui.theme.rememberFlowPainter
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round

/**
 * What lies behind the glass of the cards, in a theme with such ([glassy]): the picture [glassSource] draws, kept blurred so a card over
 * it can draw its own part of that ([glass]). It works on what Compose draws itself, a launched
 * app's TextureView included. A hosted app's map is a SurfaceView, a hole in the window: the
 * cards over it are tinted glass without the blur.
 *
 * The blur is the costly part, and the map moves all the time. So there is one for all the cards, of a
 * picture [GLASS_SCALE] times smaller each way: the [map][Owner.map], [frosted][Owner.frosted]. Where the glass of cards sets in, the map isn't
 * blurred at once: a [soft][Owner.soft] picture of it, a little blurred, turns into that one. Both together are what is [behind][Owner.behind], also as clear glass
 * colors it ([colored][Owner.colored]), or first only no lighter than text on it allows ([settingIn][Owner.settingIn]). Drawn large again it looks the same, a blur having no detail to lose.
 * Where glass lies only along the bottom, they are of that part of the screen alone ([reach]).
 */
internal class Glass {
    /** The screens with a picture behind the glass. */
    private val screens = Newest<Owner, Shown>()
    private class Shown(val readable: Boolean, val room: MapRoom, val reach: Dp)
    /** Whose picture is behind it now. */
    val owner: Owner? get() = screens.key
    /** Something is behind the glass now: a map, not an app's page. */
    val shown: Boolean get() = owner != null
    /**
     * Goes up with each new picture on Android 12 and older, where a layer doesn't see that one drawn
     * in it has changed. Later versions draw the glass anew in the same frame; this would cost a second.
     */
    var picture by mutableIntStateOf(0)

    /**
     * One screen's picture: two overlap while the car fades between them, and the one leaving takes only its own away.
     * Each has layers of its own. In the same ones, the last to draw was seen on both, and that may be the one leaving:
     * the other stayed black until its app drew itself again, which a list to choose from doesn't do by itself.
     */
    class Owner private constructor(internal val map: GraphicsLayer, internal val soft: GraphicsLayer, internal val frosted: GraphicsLayer, internal val behind: GraphicsLayer,
        internal val colored: GraphicsLayer, internal val settingIn: GraphicsLayer) {
        var origin by mutableStateOf(Offset.Zero)

        companion object {
            @Composable operator fun invoke(): Owner {
                val layers = List(6) { rememberGraphicsLayer() }
                return remember { Owner(layers[0], layers[1], layers[2], layers[3], layers[4], layers[5]) }
            }
        }
    }
    /** What is behind can be read back and blurred: not a hosted app's map. */
    val readable: Boolean get() = screens.value?.readable == true
    /** What the cards and the bar over it take from it. */
    val room: MapRoom get() = screens.value?.room ?: MapRoom(0.dp, 0.dp)
    /**
     * How far up from the bottom there is glass; [Dp.Infinity]: anywhere. The farthest of all the screens here: while
     * one fades into the next, the cards of both lie on the picture of the one that comes.
     */
    val reach: Dp get() = screens.values.maxOfOrNull { it.reach } ?: Dp.Infinity
    /** [anywhere]: there is glass outside of the [room] too. */
    fun show(by: Owner, readable: Boolean, room: MapRoom, anywhere: Boolean = false) =
        screens.put(by, Shown(readable, room, if (anywhere || room.right > 0.dp) Dp.Infinity else room.bottom))
    fun hide(by: Owner) = screens.remove(by)
}

/**
 * What the screens ([K]) say that are there now: that of the [newest][value] counts, and when it goes, that of the one before it. A
 * fade into the next screen can turn back half way, and then it is the older one that stays.
 */
internal class Newest<K : Any, V : Any> {
    private val all = mutableStateListOf<Pair<K, V>>()
    val key: K? get() = all.lastOrNull()?.first
    val value: V? get() = all.lastOrNull()?.second
    val values: List<V> get() = all.map { it.second }
    fun put(key: K, value: V) { remove(key); all += key to value }
    fun remove(key: K) { all.removeAll { it.first === key } }
}

/** The glass the cards here are made of; null: they have the theme's own plain background. */
internal val LocalGlass = staticCompositionLocalOf<Glass?> { null }

@Composable
internal fun rememberGlass(): Glass = remember { Glass() }

/**
 * What is drawn here shows through the cards made of [glass]. In a layer of its own, as they are: a
 * new picture redraws the glass, and that mustn't redraw the picture, and so on without end.
 *
 * The picture leaves [beside] empty on the right and [below] at the bottom, where the cards and the
 * bar float: its outermost [STRIP_SOURCE], mirrored and drawn out, goes on there, so that it seems to
 * run on under them. Only that much of it, as a launched app keeps its buttons out of its margin: a
 * mirror image of the whole showed them in the gaps, like buttons hidden under the cards.
 *
 * Any [other] app has no such margin. Its buttons, mirrored, were ghosts of themselves right under them; so of
 * that one it is the very edge alone that goes on, and turns into the theme's own dark over [MELT_OUT]: a
 * player's line along the edge would else be drawn out to a broad band.
 *
 * Under [cards] on the one pane it gets out of focus little by little, over [FOCUS]; under the bar alone at once.
 *
 * [reach]: how far up the glass is now, still on its way to [Glass.reach].
 */
@Composable
internal fun Modifier.glassSource(glass: Glass, owner: Glass.Owner, beside: () -> Dp, below: () -> Dp, reach: () -> Dp, other: Boolean = false, cards: Boolean = true): Modifier {
    val clear = glassLook()?.clear
    val dark = backdropColor()
    val slowly = cards && !other && LocalCarTheme.current.onePane
    val radius = with(LocalDensity.current) { CLEAR_BLUR.toPx() } / GLASS_SCALE
    val blur = remember(radius) { blurEffect(radius) }
    val little = with(LocalDensity.current) { SOFT_BLUR.toPx() } / BEHIND_SCALE
    val softly = remember(little) { blurEffect(little) }
    val color = remember(clear) { if (clear != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) colorEffect(clear) else null }
    val settingIn = remember(color != null) { if (color != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) settingInEffect() else null }
    return onGloballyPositioned { owner.origin = it.positionInRoot() }.graphicsLayer { }.drawWithContent {
        // Over the picture's last row, which may be half a pixel.
        val right = beside().let { if (it > 0.dp) floor(size.width - it.toPx()) - 1f else size.width }
        val bottom = below().let { if (it > 0.dp) floor(size.height - it.toPx()) - 1f else size.height }
        val source = (if (other) EDGE_SOURCE else STRIP_SOURCE).toPx()
        val (acrossBy, downBy) = size.width / source to size.height / source
        // What is blurred into it from this side of the edge: no button there either.
        val near = if (other) radius * GLASS_SCALE * 3 else 0f
        // Dp have no size in pixels while a layer is recorded.
        val out = MELT_OUT.toPx()
        val focus = FOCUS.toPx() / BEHIND_SCALE
        val margin = STRIP_SOURCE.toPx() / BEHIND_SCALE
        val far = STRIP_SOURCE.toPx()
        // Blurred is only what glass lies on, and a little more: the blur takes from beyond what is seen of it.
        val glassy = maxOf(glass.reach, reach())
        val top = if (glassy == Dp.Infinity || right < size.width) 0 else
            (minOf(bottom - far, size.height - glassy.toPx() - out) - radius * GLASS_SCALE * 4).toInt().coerceAtLeast(0) / TOP_STEP * TOP_STEP
        owner.map.record { this@drawWithContent.drawContent() }
        fun DrawScope.drawnOutSideways() {
            clipRect(right = right, bottom = bottom) { drawLayer(owner.map) }
            if (right == size.width) return
            if (other) clipRect(left = right - near, right = right, bottom = bottom) { scale(acrossBy, 1f, Offset(right, 0f)) { drawLayer(owner.map) } }
            clipRect(left = right, bottom = bottom) {
                scale(-acrossBy, 1f, Offset(right, 0f)) { drawLayer(owner.map) }
                if (other) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, dark), right, right + out))
            }
        }
        val whole = size
        /** Draws a picture [by] times smaller each way, all of it in [draw], of which only what is below [top] is kept, and above [end]. */
        fun GraphicsLayer.recordSmall(by: Float, end: Float = Float.MAX_VALUE, draw: DrawScope.() -> Unit) {
            val all = IntSize(ceil(whole.width / by).toInt(), ceil(whole.height / by).toInt())
            val from = (top / by).toInt()
            val to = if (end < all.height) ceil(end).toInt().coerceAtLeast(from + 1) else all.height
            topLeft = IntOffset(0, from)
            record(size = IntSize(all.width, to - from)) { inset(0f, -from.toFloat(), 0f, (to - all.height).toFloat()) { draw() } }
        }
        fun DrawScope.drawnOut() {
            // To its very edge, which the blur would else darken: a fraction of a pixel wider than to scale.
            scale(size.width / whole.width, size.height / whole.height, Offset.Zero) {
                inset(0f, 0f, size.width - whole.width, size.height - whole.height) {
                    drawnOutSideways()
                    if (bottom < size.height) {
                        if (other) clipRect(top = bottom - near, bottom = bottom) { scale(1f, downBy, Offset(0f, bottom)) { drawnOutSideways() } }
                        clipRect(top = bottom) {
                            scale(1f, -downBy, Offset(0f, bottom)) { drawnOutSideways() }
                            if (other) drawRect(Brush.verticalGradient(listOf(Color.Transparent, dark), bottom, bottom + out))
                        }
                    }
                }
            }
        }
        owner.frosted.renderEffect = blur
        owner.frosted.recordSmall(GLASS_SCALE) { drawnOut() }
        val focuses = slowly && (right < size.width || bottom < size.height)
        // Under a row nothing is in focus any more past that.
        val focused = if (right < size.width || bottom == size.height) Float.MAX_VALUE else bottom / BEHIND_SCALE + focus
        if (focuses) {
            owner.soft.compositingStrategy = LayerStrategy.Offscreen
            owner.soft.renderEffect = softly
            owner.soft.recordSmall(BEHIND_SCALE, focused + little * 4) { drawnOut() }
        }
        owner.behind.compositingStrategy = LayerStrategy.Offscreen
        owner.behind.recordSmall(BEHIND_SCALE) {
            scale(GLASS_SCALE / BEHIND_SCALE, Offset.Zero) { drawLayer(owner.frosted) }
            if (focuses) {
                drawContext.canvas.saveLayer(Rect(0f, top / BEHIND_SCALE, size.width, minOf(size.height, ceil(focused))), PLAIN)
                drawLayer(owner.soft)
                val less = Array(6) { val t = it / 5f; t to Color.Black.copy(alpha = 1 - t * t * (3 - 2 * t)) }
                val (x, y) = right / BEHIND_SCALE to bottom / BEHIND_SCALE
                if (right < whole.width) drawRect(Brush.horizontalGradient(*less, startX = x, endX = x + focus), blendMode = BlendMode.DstIn)
                // Beside a column there is the bar alone.
                if (bottom < whole.height) drawRect(if (right < whole.width) Brush.verticalGradient(*less, startY = y - margin, endY = y) else Brush.verticalGradient(*less, startY = y, endY = y + focus), blendMode = BlendMode.DstIn)
                drawContext.canvas.restore()
            }
        }
        if (color != null) {
            owner.colored.renderEffect = color
            owner.colored.recordSmall(BEHIND_SCALE) { drawLayer(owner.behind) }
            owner.settingIn.renderEffect = settingIn
            owner.settingIn.recordSmall(BEHIND_SCALE) { drawLayer(owner.behind) }
        }
        clipRect(right = right, bottom = bottom) { drawLayer(owner.map) }
        // Between the cards, where they are apart, and where the one pane sets in.
        if (right < size.width) clipRect(left = right, bottom = bottom) { drawEnlarged(owner.behind) }
        if (bottom < size.height) clipRect(top = bottom) { drawEnlarged(owner.behind) }
        // It gets there little by little, over its margin: a pane that sets in slowly would show where it ends.
        if (!other) {
            val inward = listOf(Color.Transparent, Color.Black)
            if (right < size.width) drawFrostedTowards(owner, Rect(right - far, 0f, right, bottom), Brush.horizontalGradient(inward, right - far, right))
            if (bottom < size.height) drawFrostedTowards(owner, Rect(0f, bottom - far, size.width, bottom), Brush.verticalGradient(inward, bottom - far, bottom))
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S_V2) Snapshot.withoutReadObservation { glass.picture++ }
    }
}

/** How much smaller the blurred picture is than what it is of. More would let thin roads flicker as they move. */
private const val GLASS_SCALE = 4f
/** The same of what is made of it: finer, for the part that is in focus still. */
private const val BEHIND_SCALE = 2f
/** In what steps the part that is blurred gets higher: with each pixel, as cards open, it would need a new buffer. Whole pixels in each of the smaller pictures. */
private const val TOP_STEP = 32
/** How far under the cards the map gets out of focus. */
private val FOCUS = 60.dp
/** The blur it starts with there: without, thin roads and cut off names went on as sharp lines. */
private val SOFT_BLUR = 2.dp

/** What is behind the glass over the sharp picture in [part], as much of it as [mask] lets through. */
private fun DrawScope.drawFrostedTowards(owner: Glass.Owner, part: Rect, mask: Brush) {
    drawContext.canvas.saveLayer(part, PLAIN)
    clipRect(part.left, part.top, part.right, part.bottom) { drawEnlarged(owner.behind) }
    drawRect(mask, part.topLeft, part.size, blendMode = BlendMode.DstIn)
    drawContext.canvas.restore()
}

/** For layers drawn as they are. */
private val PLAIN = Paint()

private fun DrawScope.drawEnlarged(layer: GraphicsLayer) = scale(BEHIND_SCALE, Offset.Zero) { drawLayer(layer) }

/** What a card over a map is made of: the tint of the theme's glass, or its card color where it has none. */
@Composable
internal fun glassTint(): Color {
    val scheme = MaterialTheme.colorScheme
    glassLook()?.let { return it.tint }
    return scheme.surfaceContainer.compositeOver(backdropColor())
}

/** The theme's background: a glass theme's scheme has a transparent one. */
@Composable
internal fun backdropColor(): Color {
    val theme = LocalCarTheme.current
    val scheme = MaterialTheme.colorScheme
    return (if (scheme == theme.night) theme.nightBackdrop else theme.dayBackdrop).firstOrNull() ?: scheme.background
}

/**
 * Clear glass shows the map: less of a blur. Measured, even none at all costs the same, so the look
 * decides: from 4 dp down the roads, drawn out sideways, are sharp lines that strike the text through.
 */
private val CLEAR_BLUR = 8.dp
/** What goes on under the cards: the map in a launched app's margin, short of the shadows of its buttons. */
private val STRIP_SOURCE = EDGE_MARGIN - 4.dp
/** What goes on of any other app. */
private val EDGE_SOURCE = 2.dp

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

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun settingInEffect(): RenderEffect =
    android.graphics.RenderEffect.createRuntimeShaderEffect(RuntimeShader(ClearGlass.SETTING_IN_SHADER), "map").asComposeRenderEffect()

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
 * How a pane sets in without an edge, on its left [side] or else at its top: it reaches [out] over what is
 * beside it, which is seen through it at first, then less and less, until [into] the pane nothing of it is. Over
 * a map that is nearly up to the text on it; at once under the bar, where a page ends, or a list of Waze's:
 * nothing may be seen of its cut off line.
 *
 * That is not yet all of the glass where it dims a map: until [slowly] it is the blurred map still, only no lighter than
 * the text on it allows ([ClearGlass.settingIn]), that turns into the glass with all its colors.
 */
internal data class Melt(val side: Boolean, val into: Dp = 0.dp, val slowly: Dp = 0.dp, val out: Dp = MELT_OUT) {
    /** Nothing before [from], all of it past [end]: slow at both ends, or a line shows where it begins; slower at the first over what is [sharp]. */
    fun brush(from: Float, end: Float, sharp: Boolean): Brush {
        val stops = Array(11) { val t = it / 10f; t to Color.Black.copy(alpha = (t * t * (3 - 2 * t)).pow(if (sharp) 1.3f else 1f)) }
        return if (side) Brush.horizontalGradient(*stops, startX = from, endX = end) else Brush.verticalGradient(*stops, startY = from, endY = end)
    }

    /** The first [length] pixels of [whole], from its left or its top. */
    fun begin(whole: Rect, length: Float) = if (side) Rect(whole.left, whole.top, whole.left + length, whole.bottom) else Rect(whole.left, whole.top, whole.right, whole.top + length)
}

/** Thin still where a launched app's buttons are ([EDGE_MARGIN]). */
internal val MELT_OUT = 28.dp

/**
 * The one pane under all the cards, or, as [bar], its part under the bar, where its light has faded. Nothing
 * in themes whose cards have their own. It goes on [under] the bar for so much of its height: where both
 * [melt] into the map, in the corner between them, it is round and soft then.
 */
@Composable
internal fun Modifier.pane(bar: Boolean = false, melt: Melt? = null, under: Dp = 0.dp): Modifier =
    if (LocalCarTheme.current.onePane) frosted(RectangleShape, bar, melt, under) else this

@Composable
private fun Modifier.frosted(shape: Shape, bar: Boolean = false, melt: Melt? = null, under: Dp = 0.dp): Modifier {
    val glass = LocalGlass.current
    val owner = glass?.owner
    val theme = LocalCarTheme.current
    val look = glassLook()
    val clear = look?.clear?.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && owner != null && glass.readable }
    val tint = clear?.tint ?: glassTint()
    val edge = theme.cardBorder > 0.dp
    val light = look?.gradient
    val flow = look?.flow?.let { rememberFlowPainter(it) }
    val time = LocalFlowTime.current
    val begins = LocalFlowOrigin.current
    // The bar has them faint, for its icons, and the one pane above it gets there.
    val calms = theme.onePane
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.graphicsLayer { }.then(if (melt == null) Modifier.clip(shape) else Modifier).drawWithContent {
        // Whole pixels, or the row of half ones it would begin with shows as a line.
        val far = if (melt == null) Offset.Zero else round(melt.out.toPx()).let { if (melt.side) Offset(it, 0f) else Offset(0f, it) }
        val whole = Rect(-far.x, -far.y, size.width, size.height)
        val end = size.height - under.toPx()
        // On the map, not on a page of the same screen or under Android 13; and by no more than there is of the pane, short of the bar.
        val slowly = if (melt == null || clear?.dims != true) 0f else round(minOf(melt.slowly.toPx(), if (melt.side) size.width else end))
        fun DrawScope.behind(layer: GraphicsLayer) {
            val here = at - far
            translate(owner!!.origin.x - here.x, owner.origin.y - here.y) { drawEnlarged(layer) }
        }
        fun DrawScope.itself() {
            if (look != null && owner != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                glass.picture
                behind(if (clear != null) owner.colored else owner.behind)
            }
            drawRect(tint)
            if (flow != null) with(flow) {
                val origin = begins.value
                draw(at - far - origin, time.value, calm = if (!calms) Float.MAX_VALUE else (at - origin).y + if (bar) 0f else end)
            }
        }
        // The bar's, where the cards' own goes on under it, doesn't.
        val melts = melt != null && (far != Offset.Zero || melt.into > 0.dp)
        if (melts) drawContext.canvas.saveLayer(whole, PLAIN)
        inset(-far.x, -far.y, 0f, 0f) {
            if (melt == null || slowly <= 0f) clipRect { itself() } else {
                val all = Rect(Offset.Zero, size)
                val first = melt.begin(all, far.x + far.y + slowly)
                clipRect(if (melt.side) first.right else 0f, if (melt.side) 0f else first.bottom) { itself() }
                clipRect(first.left, first.top, first.right, first.bottom) { behind(owner!!.settingIn) }
                drawContext.canvas.saveLayer(first, PLAIN)
                clipRect(first.left, first.top, first.right, first.bottom) { itself() }
                drawRect(melt.brush(0f, far.x + far.y + slowly, sharp = false), first.topLeft, first.size, blendMode = BlendMode.DstIn)
                drawContext.canvas.restore()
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
        if (melts) {
            val into = melt.into.toPx()
            val first = melt.begin(whole, far.x + far.y + into)
            drawRect(melt.brush(-far.x - far.y, into, sharp = true), first.topLeft, first.size, blendMode = BlendMode.DstIn)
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
internal fun Modifier.fadesOut(list: ScrollableState, row: Boolean, fade: Dp = FADE): Modifier = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
    drawContent()
    val far = fade.toPx()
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
