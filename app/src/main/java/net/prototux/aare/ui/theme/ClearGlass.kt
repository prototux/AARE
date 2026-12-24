package net.prototux.aare.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

/**
 * Colored glass one can see through: the map behind it is dimmed and takes on the glass's [color], as
 * light through a tinted window does, in place of a coat of paint that hides it (`GlassLook.tint`).
 * The dimming is a curve: a white map comes out dark enough for white text, while the difference
 * between a road and the ground around it, light on a day map and dark on a night one, stays visible.
 */
@Immutable
data class ClearGlass(
    /** What the glass lets through of red, green and blue; over 1: more than its share. */
    val color: Triple<Float, Float, Float>,
    /** Over the map, translucent: the glass's own tone, all there is of it over a black one. */
    val tint: Color,
    /** How much of the map's own color is left: 1 as it is, more for a stronger one. */
    val saturation: Float = 1.5f,
    /** The curve's three numbers: the default dims, for white text on it; (1, 0, 0) leaves the map as light as it is. */
    val curve: Triple<Float, Float, Float> = Triple(0.85f, -1.30f, 0.91f),
) {
    /** The brightness (0..1) that [luma] (0..1) comes out with. The shader's own copy: [SHADER]. */
    private fun dimmed(luma: Float) = luma * (curve.first + luma * (curve.second + luma * curve.third))

    /** It dims the map, for light text on it. */
    val dims: Boolean get() = curve != Triple(1f, 0f, 0f)

    /** What [map] looks like through the glass: what the shader and the tint over it draw, for the contrast checks. */
    fun through(map: Color): Color {
        val luma = map.red * 0.2126f + map.green * 0.7152f + map.blue * 0.0722f
        val to = dimmed(luma)
        fun channel(c: Float, glass: Float) = ((if (luma > 0.001f) to * (1 + saturation * (c / luma - 1)) else 0f) * glass).coerceIn(0f, 1f)
        return tint.compositeOver(Color(channel(map.red, color.first), channel(map.green, color.second), channel(map.blue, color.third)))
    }

    companion object {
        /** The lightest that a map is where glass that [dims] it sets in little by little, under text already. A night map is no lighter as it is. */
        const val SETTING_IN = 0.32f

        /** What [map] looks like there: the shader's own copy is [SETTING_IN_SHADER]. */
        fun settingIn(map: Color): Color {
            val k = (SETTING_IN / maxOf(map.red, map.green, map.blue, 0.001f)).coerceAtMost(1f)
            return Color(map.red * k, map.green * k, map.blue * k)
        }

        /** [settingIn], for a `RuntimeShader` (Android 13 and later). */
        const val SETTING_IN_SHADER = """
            uniform shader map;
            half4 main(float2 at) {
                float3 c = map.eval(at).rgb;
                return half4(half3(c * min(1.0, $SETTING_IN / max(max(c.r, c.g), max(c.b, 0.001)))), 1.0);
            }
        """

        /** [through] without the tint, for a `RuntimeShader` (Android 13 and later). */
        const val SHADER = """
            uniform shader map;
            uniform float3 curve;
            uniform float3 glass;
            uniform float saturation;
            half4 main(float2 at) {
                float3 c = map.eval(at).rgb;
                float luma = dot(c, float3(0.2126, 0.7152, 0.0722));
                float to = luma * (curve.x + luma * (curve.y + luma * curve.z));
                float3 seen = to * (1.0 + saturation * (c / max(luma, 0.001) - 1.0)) * glass;
                return half4(half3(clamp(seen, 0.0, 1.0)), 1.0);
            }
        """
    }
}
