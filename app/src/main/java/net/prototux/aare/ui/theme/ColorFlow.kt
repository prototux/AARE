package net.prototux.aare.ui.theme

import android.animation.ValueAnimator
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import net.prototux.aare.video.AppPictures
import net.prototux.aare.video.CAR_FPS

/**
 * Colors that rise and sink through dark glass like the wax of a lava lamp: slow blobs that stretch, meet,
 * mix their colors and part again. Between them nothing is drawn: there is the glass, and the map behind
 * it. [one], [two] and [rim] take turns from blob to blob. Text lies on them, so each is dark enough for it,
 * whatever its hue (`GlassThemeTest`): a pure blue is, a pure red almost, a yellow is not. A mix of two
 * is never lighter than the lighter one.
 */
@Immutable
data class ColorFlow(val one: Color, val two: Color, val rim: Color) {
    companion object {
        /**
         * The blobs, for a `RuntimeShader` (Android 13 and later). One place on the screen always has
         * the same part of them, whatever is drawn there: what meets on the screen goes on in each other.
         * They are in columns side by side, four in each, on any width of screen; one column is where the
         * cards are on an upright one.
         */
        internal const val SHADER = """
            uniform float2 at;       // where this is on the screen
            uniform float side;      // how many pixels count as 1
            uniform float time;      // seconds
            uniform float strength;
            uniform float calm;      // down from here they are fainter, for the bar's icons
            layout(color) uniform half4 one;
            layout(color) uniform half4 two;
            layout(color) uniform half4 rim;
            const float COLUMN = 0.44;
            const float MIDDLE = 0.82;
            half4 main(float2 here) {
                float2 p = (here + at) / side;
                // No blob is quite round.
                float2 q = p + float2(0.045 * sin(p.y * 5.3 + time * 0.08) + 0.020 * sin(p.y * 11.0 - time * 0.10 + p.x * 4.0),
                    0.040 * sin(p.x * 6.1 - time * 0.06 + 1.0));
                float column = floor((q.x - MIDDLE) / COLUMN + 0.5);
                float wax = 0.0;
                float2 slope = float2(0.0);
                float3 color = float3(0.0);
                for (int next = -1; next <= 1; next++) {
                    float c = column + float(next);
                    for (int i = 0; i < 4; i++) {
                        float n = float(i);
                        // Each has its own size, pace and way.
                        float own = fract(sin((c * 4.0 + n) * 12.9898 + 4.1) * 437.585);
                        float turn = time * (0.045 + 0.030 * fract(own * 57.31)) + 6.2832 * (n * 0.25 + 0.13 * own) + c * 1.9;
                        float2 blob = float2(MIDDLE + c * COLUMN + 0.10 * sin(turn * 0.73 + own * 6.0) + 0.04 * sin(n * 2.4),
                            0.48 - 0.60 * cos(turn) - 0.05 * cos(2.0 * turn + own));
                        float reach = 0.27 + 0.10 * own;
                        // On its way it is long and thin, and round again where it turns.
                        float pace = abs(sin(turn));
                        float2 off = (q - blob) * float2(1.0 + 0.22 * pace, 1.0 - 0.24 * pace) / reach;
                        float near = max(0.0, 1.0 - dot(off, off));
                        float much = near * near * near;
                        float which = mod(c + n, 3.0);
                        wax += much;
                        slope += near * near * off / reach;
                        color += much * float3(which < 0.5 ? one.rgb : (which < 1.5 ? two.rgb : rim.rgb));
                    }
                }
                color /= max(wax, 0.0001);
                // Lit from the side and above, with a sheen as of silk that follows the shape.
                slope *= 6.0;
                float lit = 0.80 - 0.34 * dot(slope, float2(0.50, 0.86)) / sqrt(dot(slope, slope) + 18.0);
                float sheen = 0.5 + 0.5 * sin(wax * 5.2 + 4.2 * q.x + 7.0 * q.y - time * 0.12);
                float light = pow(smoothstep(0.0, 0.52, wax), 1.35) * lit * (0.70 + 0.30 * sheen);
                light = min(light, 1.0) * strength * (1.0 - 0.42 * smoothstep(calm - 0.10, calm, p.y));
                return half4(half3(color) * half(light), half(light));
            }
        """
        /** What counts as 1: about the height of a car screen. The blobs keep their size on any. */
        internal val SIDE = 934.dp
    }
}

/** How far the colors of a [ColorFlow] have moved. Read it only while drawing: it changes all the time. */
val LocalFlowTime = staticCompositionLocalOf<State<Float>> { mutableFloatStateOf(0f) }

/**
 * Where the visible screen begins, in the whole picture sent to the car, whose margins it doesn't show. All that
 * draws a [ColorFlow] counts from there, or the colors of a page and of the bar under it don't meet.
 */
val LocalFlowOrigin = staticCompositionLocalOf<State<Offset>> { mutableStateOf(Offset.Zero) }

/**
 * The time for [LocalFlowTime] in seconds, going on while [moving], in a theme with such colors. A blob takes
 * the better part of a minute from the bottom to the top, a pixel at a time ([FlowPace]).
 */
@Composable
fun rememberFlowTime(moving: Boolean): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    // Not on a phone with animations turned off either.
    val runs = moving && glassLook()?.flow != null && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled())
    LaunchedEffect(runs) {
        if (!runs) return@LaunchedEffect
        val pace = FlowPace(withFrameNanos { it })
        while (true) {
            // By the frame's own time, so that a late one doesn't make them jerk; after a pause they go on from where they were.
            withFrameNanos { time.floatValue += (pace.step(it, AppPictures.drawnAt) / 1e9f).coerceIn(0f, 0.1f) }
        }
    }
    return time
}

/**
 * When the colors move on: 30 times a second, not in each of the car's 60 frames. They go less than a pixel at a
 * time, but all that lies on them is drawn and sent again with them, the whole screen. An app's map comes about
 * as often, so they move in the same frames as its pictures: in turns the two would make it 60 again.
 */
internal class FlowPace(private var last: Long) {
    /** How long to move on by in the frame of time [at], 0 for not in this one. An app's picture was last drawn in that of [pictureAt]. */
    fun step(at: Long, pictureAt: Long): Long {
        val since = at - last
        val turns = at - pictureAt in FRAME / 2..FRAME * 3 / 2
        if (since < FRAME * 3 / 2 || turns && since < FRAME * 5 / 2) return 0
        last = at
        return since
    }

    private companion object {
        const val FRAME = 1_000_000_000L / CAR_FPS
    }
}

/** Draws a [ColorFlow] in one place; take it from [rememberFlowPainter]. */
class FlowPainter internal constructor(private val flow: ColorFlow, private val layer: GraphicsLayer) {
    private val shader: Any? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) shaderOf(flow) else null
    private val brush: Brush? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ShaderBrush(shader as RuntimeShader) else null
    /** What [layer] shows now. */
    private var drawn: List<Any>? = null

    /**
     * Fills this with the part of the colors that is [at] this place on the screen; before Android 13
     * with a still gradient of them. They get fainter towards [calm], down the screen from its top, and
     * stay so below.
     *
     * The shader costs a lot for each pixel, and glass is drawn anew with each frame of the map behind it.
     * So it paints a picture [SCALE] times smaller each way, only when that changes; there is nothing
     * sharp in it to lose. A pixel more all around: enlarged, its outermost ones fade.
     */
    fun DrawScope.draw(at: Offset, time: Float, strength: Float = 1f, calm: Float = Float.MAX_VALUE) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && brush != null) {
            val now = listOf(at, time, strength, calm, size)
            if (now != drawn) {
                drawn = now
                val side = ColorFlow.SIDE.toPx()
                (shader as RuntimeShader).apply {
                    setFloatUniform("at", at.x / SCALE - 1f, at.y / SCALE - 1f)
                    setFloatUniform("side", side / SCALE)
                    setFloatUniform("time", time)
                    setFloatUniform("strength", strength)
                    setFloatUniform("calm", (calm / side).coerceAtMost(1000f))
                }
                layer.compositingStrategy = CompositingStrategy.Offscreen
                layer.record(size = IntSize(ceil(size.width / SCALE).toInt() + 2, ceil(size.height / SCALE).toInt() + 2)) { drawRect(brush) }
            }
            clipRect { translate(-SCALE, -SCALE) { scale(SCALE, Offset.Zero) { drawLayer(layer) } } }
        } else drawRect(Brush.linearGradient(0f to flow.two.copy(alpha = strength), 0.35f to flow.two.copy(alpha = 0f), 0.4f to flow.one.copy(alpha = 0f),
            0.72f to flow.one.copy(alpha = strength), 1f to flow.rim.copy(alpha = strength * 0.4f), start = Offset(size.width, 0f), end = Offset(0f, size.height)))
    }

    private companion object {
        const val SCALE = 4f

        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        fun shaderOf(flow: ColorFlow) = RuntimeShader(ColorFlow.SHADER).apply {
            setColorUniform("one", flow.one.toArgb())
            setColorUniform("two", flow.two.toArgb())
            setColorUniform("rim", flow.rim.toArgb())
        }
    }
}

@Composable
fun rememberFlowPainter(flow: ColorFlow): FlowPainter {
    val layer = rememberGraphicsLayer()
    return remember(flow, layer) { FlowPainter(flow, layer) }
}

/** [flow] behind a whole page, over [ink]: fainter than on the cards' glass, as there is more to read. */
@Composable
internal fun Modifier.flowBackdrop(flow: ColorFlow, ink: List<Color>): Modifier {
    val time = LocalFlowTime.current
    val origin = LocalFlowOrigin.current
    val painter = rememberFlowPainter(flow)
    var at by remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned { at = it.positionInRoot() }.drawWithCache {
        val under = Brush.linearGradient(ink)
        onDrawBehind {
            drawRect(under)
            with(painter) { draw(at - origin.value, time.value, strength = 0.62f) }
        }
    }
}
