package net.prototux.aare.ui.car

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import net.prototux.aare.R
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * The car screen while AARE starts: a spinning ASCII ring, falling petals and the title, in
 * Catppuccin Mocha. It keeps the picture moving (a still screen looks frozen in the car, and some
 * encoders stop sending frames) until the apps are shown, then fades out. At least [MIN_MS].
 */
@Composable
fun BootSplash(ready: Boolean, modifier: Modifier = Modifier) {
    var minDone by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(MIN_MS); minDone = true }
    AnimatedVisibility(!(ready && minDone), modifier, enter = EnterTransition.None, exit = fadeOut(tween(600))) {
        var t by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it }
            while (true) withFrameMillis { t = (it - start) / 1000f }
        }
        val mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 14.sp, letterSpacing = 0.sp)
        Box(Modifier.fillMaxSize().background(BASE), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(asciiFrame(t), style = mono)
                Title(t)
                val spin = SPINNER[(t * 10).toInt() % SPINNER.length]
                Text("[ $spin ] " + stringResource(if (ready) R.string.boot_ready else R.string.boot_loading),
                    style = mono.copy(fontSize = 15.sp, color = SUBTEXT))
            }
        }
    }
}

/** "AARE" with a red and a blue copy off to the sides, jumping apart for a blink now and then. */
@Composable
private fun Title(t: Float) {
    val glitch = (t % 2.7f) < 0.12f
    val d = if (glitch) 5.dp else 1.5.dp
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 44.sp, letterSpacing = 14.sp)
    Box {
        Text(TITLE, style = style.copy(color = RED.copy(alpha = 0.85f)), modifier = Modifier.offset(x = -d, y = if (glitch) 1.dp else 0.dp))
        Text(TITLE, style = style.copy(color = SKY.copy(alpha = 0.85f)), modifier = Modifier.offset(x = d))
        Text(TITLE, style = style.copy(color = TEXT))
    }
}

/** One frame: a shaded torus turning on two axes, with petals drifting down through it. */
internal fun asciiFrame(t: Float): AnnotatedString {
    val z = FloatArray(W * H)
    val lum = IntArray(W * H) { -1 }
    val a = t * 0.9f; val b = t * 0.5f
    val ca = cos(a); val sa = sin(a); val cb = cos(b); val sb = sin(b)
    var th = 0f
    while (th < TAU) {
        val ct = cos(th); val st = sin(th)
        var ph = 0f
        while (ph < TAU) {
            val cp = cos(ph); val sp = sin(ph)
            val cx = R2 + R1 * ct; val cy = R1 * st
            val x = cx * (cb * cp + sa * sb * sp) - cy * ca * sb
            val y = cx * (sb * cp - sa * cb * sp) + cy * ca * cb
            val ooz = 1f / (K2 + ca * cx * sp + cy * sa)
            val xp = (W / 2 + K1 * 2f * ooz * x).toInt()
            val yp = (H / 2 - K1 * ooz * y).toInt()
            val l = cp * ct * sb - ca * ct * sp - sa * st + cb * (ca * st - ct * sa * sp)
            if (xp in 0 until W && yp in 0 until H && l > 0) {
                val i = yp * W + xp
                if (ooz > z[i]) { z[i] = ooz; lum[i] = (l * 8).toInt().coerceIn(0, SHADES.length - 1) }
            }
            ph += 0.02f
        }
        th += 0.07f
    }
    val petals = HashMap<Int, Char>()
    for (p in 0 until PETALS) {
        val speed = 2.5f + (p * 7 % 5)
        val y = floor((t * speed + p * 3.7f) % (H + 4)).toInt() - 2
        val x = ((p * 13 % W) + sin(t * 0.8f + p) * 3f).toInt()
        if (x in 0 until W && y in 0 until H) petals[y * W + x] = PETAL[(p + (t * 4).toInt()) % PETAL.length]
    }
    return buildAnnotatedString {
        for (row in 0 until H) {
            for (col in 0 until W) {
                val i = row * W + col
                val petal = petals[i]
                when {
                    lum[i] >= 0 -> pushStyle(SpanStyle(color = RING[lum[i] * RING.size / SHADES.length])).also { append(SHADES[lum[i]]) }
                    petal != null -> pushStyle(SpanStyle(color = PINK)).also { append(petal) }
                    else -> { append(' '); continue }
                }
                pop()
            }
            if (row < H - 1) append('\n')
        }
    }
}

private const val MIN_MS = 1800L
private const val TITLE = "AARE"
private const val W = 64
private const val H = 24
private const val TAU = 6.2832f
private const val R1 = 1f
private const val R2 = 2f
private const val K2 = 5f
private const val K1 = W * K2 * 3 / (8 * (R1 + R2)) / 2f
private const val SHADES = ".,-~:;=!*#\$@"
private const val PETAL = "*'`,"
private const val PETALS = 14
private const val SPINNER = "|/-\\"

// Catppuccin Mocha
private val BASE = Color(0xFF1E1E2E)
private val TEXT = Color(0xFFCDD6F4)
private val SUBTEXT = Color(0xFFA6ADC8)
private val RED = Color(0xFFF38BA8)
private val SKY = Color(0xFF89DCEB)
private val PINK = Color(0xFFF5C2E7)
private val RING = listOf(Color(0xFF585B70), Color(0xFF7F849C), Color(0xFF9399B2), Color(0xFFB4BEFE), Color(0xFFCBA6F7), Color(0xFFF5C2E7))
