package net.prototux.aare.ui.car

import android.animation.ValueAnimator
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import net.prototux.aare.audio.VoiceLevel
import net.prototux.aare.ui.theme.glassLook

/*
 * An assistant that listens, as Android Auto shows it: a light on the lower edge of its bar that breathes while it
 * waits, and gets wider and brighter with the voice. It moves while driving too: the driver has just asked for it,
 * it is over in seconds, and that it moves is what says "speak now" without having to be read.
 */

/** What the assistant does now, for its light. */
internal enum class Voice { QUIET, LISTENS, SPEAKS }

/** How an assistant's light moves. Read it only while drawing: it changes all the time. */
@Stable
internal class VoicePulse {
    /** Seconds it has moved for. */
    var time by mutableFloatStateOf(0f)
        private set
    /** How far it is on, 0 to 1: it comes and goes softly. */
    var on by mutableFloatStateOf(0f)
        private set
    /** How strong it is, 0 to 1: the voice, or a slow breath while there is none. */
    var swell by mutableFloatStateOf(0f)
        private set

    /** [seconds] on, while the microphone hears [level] (0 to 1; null when AARE doesn't hear it). */
    fun step(seconds: Float, voice: Voice, level: Float?) {
        time += seconds
        on = if (voice == Voice.QUIET && on < 0.01f) 0f else on.towards(if (voice == Voice.QUIET) 0f else 1f, seconds, 0.12f)
        val breath = 0.5f - 0.5f * cos(time * 2 * PI.toFloat() / if (voice == Voice.SPEAKS) 1.5f else 2.4f)
        val to = when {
            voice == Voice.SPEAKS -> 0.30f + 0.30f * breath
            level == null -> 0.18f + 0.32f * breath
            else -> maxOf(level, 0.10f + 0.12f * breath)
        }
        // Up with the voice, and down slower, so that it doesn't flicker between the words.
        swell = swell.towards(to, seconds, if (to > swell) 0.05f else 0.24f)
    }

    /** On or off without moving. */
    fun still(voice: Voice) { on = if (voice == Voice.QUIET) 0f else 1f; swell = 0.4f }

    /** Most of the way to [to] in [pace] seconds, the same at any frame rate. */
    private fun Float.towards(to: Float, seconds: Float, pace: Float) = this + (to - this) * (1 - exp(-seconds / pace))
}

@Composable
internal fun rememberVoicePulse(voice: Voice): VoicePulse {
    val pulse = remember { VoicePulse() }
    LaunchedEffect(voice) {
        // A phone with animations turned off: the light is there, and still.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) { pulse.still(voice); return@LaunchedEffect }
        if (voice == Voice.QUIET && pulse.on == 0f) return@LaunchedEffect
        var last = withFrameNanos { it }
        do {
            withFrameNanos { at ->
                pulse.step(((at - last) / 1e9f).coerceIn(0f, 0.1f), voice, VoiceLevel.now())
                last = at
            }
        } while (voice != Voice.QUIET || pulse.on > 0f)
    }
    return pulse
}

/** The light's colors: a theme's own mix, a little lighter than as glass, or shades of its accent. */
@Composable
private fun lightColors(): List<Color> {
    val accent = MaterialTheme.colorScheme.primary
    val flow = glassLook()?.flow ?: return listOf(accent, lerp(accent, Color.White, 0.35f), accent)
    return listOf(flow.two, flow.rim, flow.one).map { lerp(it, Color.White, 0.22f) }
}

/** The light on the lower edge of what this is, behind what is on it. Clip it to its shape first. */
@Composable
internal fun Modifier.assistantLight(pulse: VoicePulse): Modifier {
    val colors = lightColors()
    val dark = MaterialTheme.colorScheme.surfaceContainerHighest.luminance() < 0.5f
    val core = if (dark) Color.White else colors[1]
    return drawWithCache {
        // Drawn once, a hundred pixels to each side, and made as large as it is now each time.
        val unit = 100f
        val glows = colors.map { Brush.radialGradient(0f to it, 0.35f to it.copy(alpha = 0.55f), 1f to it.copy(alpha = 0f), center = Offset.Zero, radius = unit) }
        val line = Brush.horizontalGradient(0f to colors[0].copy(alpha = 0f), 0.22f to colors[0], 0.5f to core, 0.78f to colors[2], 1f to colors[2].copy(alpha = 0f),
            startX = -unit, endX = unit)
        val thin = 3.dp.toPx()
        onDrawBehind {
            val on = pulse.on
            if (on == 0f) return@onDrawBehind
            val swell = pulse.swell
            val t = pulse.time
            val half = size.width * (0.16f + 0.34f * swell) * (0.6f + 0.4f * on)
            val middle = size.width / 2 + size.width * 0.03f * sin(t * 0.8f)
            glows.forEachIndexed { i, glow ->
                // Beside each other, each on its own way a little.
                val x = middle + half * (0.62f * (i - 1) + 0.16f * sin(t * (1.1f + 0.35f * i) + i * 2.1f))
                val high = size.height * (0.30f + 0.55f * swell) * (0.88f + 0.12f * sin(t * (1.7f + 0.4f * i) + i))
                withTransform({ translate(x, size.height); scale(half * 0.86f / unit, high / unit, Offset.Zero) }) {
                    drawCircle(glow, unit, Offset.Zero, alpha = on * (0.42f + 0.28f * swell) * if (dark) 1f else 0.7f)
                }
            }
            withTransform({ translate(middle, size.height); scale(half * 1.25f / unit, 1f, Offset.Zero) }) {
                drawRect(line, Offset(-unit, -thin), Size(2 * unit, thin), alpha = on * (0.70f + 0.30f * swell))
            }
        }
    }
}

/** Rings that go out from a disc of [core] of this one's width in its middle, fading, farther with the voice. */
internal fun Modifier.voiceRings(pulse: VoicePulse, color: Color, core: Float): Modifier = drawBehind {
    val on = pulse.on
    if (on == 0f) return@drawBehind
    val r = size.minDimension / 2 * core
    val swell = pulse.swell
    drawCircle(color, r * (1.04f + 0.24f * swell), alpha = on * 0.30f)
    for (i in 0 until RINGS) {
        val way = (pulse.time / RING_SECONDS + i.toFloat() / RINGS) % 1f
        val left = 1 - way
        drawCircle(color, r * (1f + (0.38f + 0.34f * swell) * (1 - left * left)), alpha = on * left * left * (0.22f + 0.30f * swell))
    }
}

private const val RINGS = 2
private const val RING_SECONDS = 2.2f

/** An assistant's bar comes up from the edge it lies on. */
@Composable
internal fun Modifier.comesUp(): Modifier {
    val up = remember { Animatable(0f) }
    LaunchedEffect(Unit) { up.animateTo(1f, tween(280, easing = LinearOutSlowInEasing)) }
    return graphicsLayer { translationY = (1 - up.value) * size.height * 0.5f; alpha = up.value }
}
