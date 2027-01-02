package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay
import net.prototux.aare.media.formatTime
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.Numbers
import net.prototux.aare.ui.theme.ProgressLook
import net.prototux.aare.ui.theme.SegmentFont
import net.prototux.aare.ui.theme.digits
import net.prototux.aare.ui.theme.running

/** How high [look] is drawn; [line]: how high a plain line is there. */
internal fun trackProgressHeight(look: ProgressLook, line: Dp): Dp = when (look) {
    ProgressLook.WAVE -> 18.dp
    ProgressLook.BLOCKS -> 20.dp
    ProgressLook.TUBE -> 18.dp
    // The ring is around the play button; where that can't be, there's a line.
    ProgressLook.LINE, ProgressLook.RING -> line
}

/**
 * How far a track is ([fraction], 0..1, read while drawing), as the theme draws it. [moving]: the track runs on its own;
 * false while it's paused or the user moves it, when only a change of [fraction] draws anything.
 */
@Composable
internal fun TrackProgress(look: ProgressLook, fraction: () -> Float, moving: Boolean, modifier: Modifier = Modifier, line: Dp = 6.dp) {
    val color = LocalCarColors.current.running
    val place = modifier.fillMaxWidth().height(trackProgressHeight(look, line))
    when (look) {
        ProgressLook.LINE, ProgressLook.RING -> LinearProgressIndicator(
            progress = fraction,
            modifier = place.clip(RoundedCornerShape(line / 2)),
            color = color,
        )
        ProgressLook.WAVE -> WaveProgress(fraction, moving, color, place.forward())
        ProgressLook.BLOCKS -> BlockProgress(fraction, color, place.forward())
        ProgressLook.TUBE -> TubeProgress(fraction, color, place.forward())
    }
}

/** Runs from the right where the text does. */
@Composable
private fun Modifier.forward(): Modifier = if (LocalLayoutDirection.current == LayoutDirection.Rtl) scale(-1f, 1f) else this

/** What isn't played yet, as a share of the running colour. */
private const val REST = 0.3f

// ---------------------------------------------------------------- wave

/** How long the wave takes for one of its lengths: calm, as it's beside a map. */
private const val WAVE_PERIOD_NS = 2_000_000_000f
/** More than from beat to beat at 60 Hz and than two at 90, less than two at 60: 30 pictures a second on any screen. */
private const val WAVE_APART_NS = 25_000_000L
/** Sleeps this long after a picture, so the beats that are left out don't wake the screen's clock either. */
private const val WAVE_REST_MS = 20L
private val WAVE_LENGTH = 32.dp
private val WAVE_LINE = 6.dp

/**
 * The played part is a wave, the rest a line. While [moving] it's drawn 30 times a second, which is enough to glide:
 * each redraw is a new picture for the car's video. It rests while the car shows its own screen.
 */
@Composable
private fun WaveProgress(fraction: () -> Float, moving: Boolean, color: Color, modifier: Modifier) {
    val latest by rememberUpdatedState(fraction)
    var played by remember { mutableFloatStateOf(Snapshot.withoutReadObservation { fraction() }) }
    var phase by remember { mutableFloatStateOf(0f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(moving, lifecycle) {
        if (!moving) snapshotFlow { latest() }.collect { played = it }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val pace = WavePace()
            while (true) {
                val step = withFrameNanos(pace::step)
                if (step > 0f) {
                    phase = (phase + step) % 1f
                    played = latest()
                    delay(WAVE_REST_MS)
                }
            }
        }
    }
    val drawing = remember(color) {
        Modifier.drawWithCache {
            val stroke = WAVE_LINE.toPx().coerceAtMost(size.height)
            val amp = ((size.height - stroke) / 2).coerceIn(0f, 5.dp.toPx())
            val length = WAVE_LENGTH.toPx()
            val mid = size.height / 2
            // One length longer than the bar: moving it is a shift, the path stays the same.
            val wave = Path().apply {
                moveTo(0f, mid)
                val step = length / 16
                for (i in 1..ceil((size.width + length) / step).toInt()) lineTo(i * step, mid + waveHeight(i * step, length) * amp)
            }
            val style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val rest = color.copy(alpha = color.alpha * REST)
            val end = size.width - stroke / 2
            onDrawBehind {
                val at = (size.width * played).coerceIn(0f, end)
                val from = at + stroke * 2
                if (from < end) drawLine(rest, Offset(from, mid), Offset(end, mid), stroke, StrokeCap.Round)
                drawCircle(color, stroke / 2, Offset(end, mid))
                if (at > stroke / 2) {
                    val shift = phase * length
                    clipRect(right = at) { translate(left = -shift) { drawPath(wave, color, style = style) } }
                    drawCircle(color, stroke / 2, Offset(at, mid + waveHeight(at + shift, length) * amp))
                }
            }
        }
    }
    // A layer of its own: the card around it isn't drawn again each time.
    Spacer(modifier.graphicsLayer().then(drawing))
}

/** Moves the wave by the time that went by, so a picture that comes late doesn't slow it down. */
internal class WavePace {
    private var drawnAt: Long? = null

    /** How many of its lengths the wave moves on with the screen's [beat] (in nanoseconds); 0 when this one is left out. */
    fun step(beat: Long): Float {
        val last = drawnAt
        if (last != null && beat - last < WAVE_APART_NS) return 0f
        drawnAt = beat
        return if (last == null) 0f else (beat - last) / WAVE_PERIOD_NS
    }
}

/** The wave at [x], -1..1. */
internal fun waveHeight(x: Float, length: Float): Float = sin(x / length * 2 * PI).toFloat()

// ---------------------------------------------------------------- blocks

private val BLOCK_PITCH = 13.5.dp

/** How many blocks a bar of [width] has. */
internal fun trackBlocks(width: Dp): Int = (width / BLOCK_PITCH).roundToInt().coerceIn(6, 80)

/** How many of [blocks] are lit: one from the start on, all only at the very end. */
internal fun playedBlocks(fraction: Float, blocks: Int): Int = ceil(fraction.coerceIn(0f, 1f) * blocks - 0.001f).toInt().coerceIn(0, blocks)

@Composable
private fun BlockProgress(fraction: () -> Float, color: Color, modifier: Modifier) {
    val latest by rememberUpdatedState(fraction)
    val drawing = remember(color) {
        Modifier.drawWithCache {
            val blocks = trackBlocks(size.width.toDp())
            // Redrawn when the next one lights up, not each time the position changes.
            val lit by derivedStateOf { playedBlocks(latest(), blocks) }
            val pitch = size.width / blocks
            val block = Size(pitch * 0.74f, size.height)
            // The last one ends at the bar's end.
            val spread = (size.width - block.width) / (blocks - 1)
            val corner = CornerRadius(2.dp.toPx())
            val off = color.copy(alpha = color.alpha * 0.16f)
            onDrawBehind {
                for (i in 0 until blocks) drawRoundRect(if (i < lit) color else off, Offset(i * spread, 0f), block, corner)
            }
        }
    }
    Spacer(modifier.then(drawing))
}

// ---------------------------------------------------------------- tube

@Composable
private fun TubeProgress(fraction: () -> Float, color: Color, modifier: Modifier) {
    val latest by rememberUpdatedState(fraction)
    val empty = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f)
    val drawing = remember(color, empty) {
        Modifier.drawWithCache {
            val round = CornerRadius(size.height / 2)
            val fill = Brush.verticalGradient(listOf(color, lerp(color, Color.Black, 0.45f)))
            val shineTop = size.height * 0.1f
            val shineHeight = size.height * 0.4f
            val shine = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.1f)), startY = shineTop, endY = shineTop + shineHeight)
            val inset = size.height * 0.22f
            onDrawBehind {
                drawRoundRect(empty, cornerRadius = round)
                val f = latest()
                if (f > 0f) {
                    // Never narrower than it is high: that would cut its round ends.
                    val w = (size.width * f).coerceAtLeast(size.height).coerceAtMost(size.width)
                    drawRoundRect(fill, size = Size(w, size.height), cornerRadius = round)
                    if (w > inset * 2) drawRoundRect(shine, Offset(inset, shineTop), Size(w - inset * 2, shineHeight), CornerRadius(shineHeight / 2))
                }
            }
        }
    }
    Spacer(modifier.then(drawing))
}

// ---------------------------------------------------------------- ring

private val RING_LINE = 5.dp
/** How far a button keeps from the ring around it. */
internal val RING_ROOM = 8.dp

/** The ring around a round play button, from the top on. */
@Composable
internal fun Modifier.trackRing(fraction: () -> Float): Modifier {
    val latest by rememberUpdatedState(fraction)
    val color = LocalCarColors.current.running
    return then(
        remember(color) {
            Modifier.drawWithCache {
                val w = RING_LINE.toPx()
                val side = (size.minDimension - w).coerceAtLeast(0f)
                val at = Offset((size.width - side) / 2, (size.height - side) / 2)
                val round = Size(side, side)
                val style = Stroke(w, cap = StrokeCap.Round)
                val rest = color.copy(alpha = color.alpha * REST)
                onDrawBehind {
                    drawArc(rest, 0f, 360f, useCenter = false, topLeft = at, size = round, style = style)
                    val f = latest()
                    if (f > 0f) drawArc(color, -90f, 360f * f, useCenter = false, topLeft = at, size = round, style = style)
                }
            }
        },
    )
}

// ---------------------------------------------------------------- times

/** A time of a track in the theme's digits; [plain]: its colour where the theme has none for digits. */
@Composable
internal fun TrackTime(ms: Long, style: TextStyle, plain: Color, modifier: Modifier = Modifier) {
    val colors = LocalCarColors.current
    val text = formatTime(ms)
    if (LocalCarSkin.current.numbers != Numbers.SEGMENTS) {
        Text(text, modifier, style = style, color = if (colors.display != null) colors.digits else plain)
        return
    }
    val segments = style.copy(fontFamily = SegmentFont, letterSpacing = 0.sp)
    val shown = segmentDigits(text)
    Box(modifier) {
        // The unlit segments behind.
        Text(unlitDigits(shown), style = segments.copy(shadow = null), color = colors.digits.copy(alpha = 0.12f), maxLines = 1)
        Text(shown, style = segments, color = colors.digits, maxLines = 1)
    }
}

/** The display font has only 0 to 9, and a time can be written in another language's digits. */
internal fun segmentDigits(text: String): String =
    buildString(text.length) { for (c in text) append(if (c.isDigit()) '0' + Character.digit(c, 10) else c) }

internal fun unlitDigits(text: String): String = text.map { if (it.isDigit()) '8' else it }.joinToString("")
