package net.prototux.aare.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import net.prototux.aare.R

/** AARE's drawn name: the two As share one bar. The letters follow the theme, the bar is AARE's own accent. */
@Composable
internal fun AareName(dark: Boolean, modifier: Modifier = Modifier) {
    val letters = remember { NAME_LETTERS.map(::pathOf) }
    val bar = remember { pathOf(NAME_BAR) }
    val ink = if (dark) Color.White else Color(0xFF14161C)
    val accent = colorResource(R.color.logo_dash)
    val name = stringResource(R.string.app_name)
    Canvas(modifier.aspectRatio(NAME_WIDTH / NAME_HEIGHT).clearAndSetSemantics { contentDescription = name }) {
        val k = size.height / NAME_HEIGHT
        scale(k, k, Offset.Zero) {
            for (l in letters) drawPath(l, ink, style = Stroke(NAME_STROKE, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(bar, accent)
        }
    }
}

/** Before the first car: AARE's logo, the A that is a road, standing on hills at night, or by day when the phone is light. */
@Composable
internal fun LogoScene(dark: Boolean, modifier: Modifier = Modifier) {
    val road = remember { pathOf(LOGO_ROAD) }
    val dashes = remember { pathOf(LOGO_DASHES) }
    val far = remember { pathOf("M0 128Q50 84 104 116T206 108 340 96V190H0z") }
    val near = remember { pathOf("M0 152Q90 128 170 142T340 134V190H0z") }
    val sky = HomeSky.of(dark)
    val line = listOf(colorResource(R.color.logo_line_start), colorResource(R.color.logo_line_end))
    val dash = colorResource(R.color.logo_dash)
    Canvas(modifier) {
        val across = size.width / SCENE_WIDTH
        val k = minOf(across, size.height / SCENE_HEIGHT)
        // The hills reach from side to side whatever the height; the rest keeps its shape, in the middle.
        val scene: DrawScope.(DrawScope.() -> Unit) -> Unit = { draw ->
            withTransform({ translate((size.width - SCENE_WIDTH * k) / 2, 0f); scale(k, k, Offset.Zero); translate(0f, -SCENE_TOP) }) { draw() }
        }
        scene {
            if (dark) for ((x, y, r) in STARS) drawCircle(Color.White, r, Offset(x, y))
            else drawCircle(Color(0xFFFFD27A), 21f, Offset(270f, 52f))
        }
        withTransform({ scale(across, size.height / SCENE_HEIGHT, Offset.Zero); translate(0f, -SCENE_TOP) }) {
            drawPath(far, sky.farHill)
            drawPath(near, sky.nearHill)
        }
        scene { logo(road, dashes, line, dash) }
    }
}

/** The launcher icon's drawing, 170 wide in the middle of the scene. */
private fun DrawScope.logo(road: Path, dashes: Path, line: List<Color>, dash: Color) {
    val k = 170f / LOGO_CROP
    translate(85f - LOGO_INSET * k, 20f - LOGO_INSET * k) {
        scale(k, k, Offset.Zero) {
            val brush = Brush.linearGradient(line, Offset(45.98f, 32.35f), Offset(62.02f, 75.65f))
            drawPath(road, brush)
            drawPath(road, brush, style = Stroke(1.44f, join = StrokeJoin.Round))
            drawPath(dashes, dash)
        }
    }
}

/** The big card's sky and hills. */
internal class HomeSky(val top: Color, val bottom: Color, val farHill: Color, val nearHill: Color) {
    companion object {
        private val NIGHT = HomeSky(Color(0xFF0B0E1A), Color(0xFF1D2B52), Color(0xFF131A33), Color(0xFF0E1428))
        private val DAY = HomeSky(Color(0xFFDFEAF6), Color(0xFFF7FAFC), Color(0xFFCFDBE6), Color(0xFFBCCBD9))
        fun of(dark: Boolean) = if (dark) NIGHT else DAY
    }
}

private fun pathOf(data: String): Path = PathParser().parsePathString(data).toPath()

private const val NAME_WIDTH = 159f
private const val NAME_HEIGHT = 40f
private const val NAME_STROKE = 9.4f
private val NAME_LETTERS = listOf(
    "M4.7 35.3L14.2 9.2Q15.9 4.7 20.5 4.7T26.8 9.2L36.3 35.3",
    "M49.2 35.3L58.7 9.2Q60.4 4.7 65 4.7T71.3 9.2L80.8 35.3",
    "M95.2 35.3V4.7H109A8.7 8.7 0 0 1 109 22.1H95.2M107.5 23L116.5 35.3",
    "M155 4.7H133.2V35.3H155M133.5 20H151.5",
)
private const val NAME_BAR = "M1.92 29.2L4.61 21.8H80.89L83.58 29.2Z"

private const val SCENE_WIDTH = 340f
private const val SCENE_HEIGHT = 164f
private const val SCENE_TOP = 18f
private val STARS = listOf(
    Triple(48f, 34f, 1.5f), Triple(96f, 62f, 1.1f), Triple(262f, 30f, 1.6f),
    Triple(305f, 70f, 1.2f), Triple(222f, 56f, 1f), Triple(22f, 80f, 1f),
)

/** What a launcher shows of the icon's 108 x 108: the middle 72. */
private const val LOGO_INSET = 18f
private const val LOGO_CROP = 72f

/** The paths of drawable-v26/ic_launcher_foreground.xml, drawn here because older Android can't draw its gradient. BrandArtTest compares them. */
internal const val LOGO_ROAD =
    "M28.76,73.33L47.07,37.64L48.09,35.71L48.31,35.38L48.71,34.86L49.15,34.39L49.84,33.81L50.59,33.32L51.27,32.98L52.12,32." +
        "68L52.99,32.5L53.87,32.43L54.76,32.47L55.64,32.62L56.49,32.88L56.96,33.08L57.41,33.32L58.16,33.81L58.85,34.39L59.29,34" +
        ".86L59.69,35.38L59.91,35.71L60.93,37.64L79.24,73.33L70.93,73.33L57.65,37.05L57.39,36.56L57.11,36.16L56.72,35.74L56.27," +
        "35.38L55.7,35.05L55.24,34.86L54.59,34.71L54.17,34.67L53.83,34.67L53.41,34.71L52.93,34.82L52.3,35.05L51.87,35.29L51.47," +
        "35.58L51.05,35.97L50.61,36.56L50.35,37.05L37.07,73.33z"
internal const val LOGO_DASHES =
    "M52.95,43.17L55.05,43.17Q55.61,43.17 55.69,43.73L55.75,46.62Q55.83,47.18 55.27,47.18L52.73,47.18Q52.17,47.18 52.25,46." +
        "62L52.31,43.73Q52.39,43.17 52.95,43.17zM52.46,51.59L55.54,51.59Q56.26,51.59 56.34,52.32L56.57,57.29Q56.65,58.01 55.92," +
        "58.01L52.08,58.01Q51.35,58.01 51.43,57.29L51.66,52.32Q51.74,51.59 52.46,51.59zM51.47,63.22L56.53,63.22Q57.26,63.22 57." +
        "34,63.94L57.89,73.33Q57.97,74.05 57.25,74.05L50.75,74.05Q50.03,74.05 50.11,73.33L50.66,63.94Q50.74,63.22 51.47,63.22z"
