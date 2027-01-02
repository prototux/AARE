package net.prototux.aare.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.prototux.aare.R

/**
 * A digital dashboard of the 80s: lit segments behind black glass at night, a grey-green liquid crystal display by day.
 * Green for what there is, amber for what is on; frames instead of cards, square corners, capitals, a fixed-width font
 * (the phone's own) with a soft glow at night. Numbers are on a seven-segment display ([SegmentFont]), which has no
 * letters for the rest. In one colour alone it is the older look: see [tinted].
 */
val RetroTheme: CarThemeSpec = run {
    fun TextStyle.terminal() = copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, letterSpacing = 0.5.sp)
    val typography = CarTypography.run {
        copy(
            displaySmall = displaySmall.terminal(),
            headlineMedium = headlineMedium.terminal(),
            headlineSmall = headlineSmall.terminal(),
            titleLarge = titleLarge.terminal(),
            titleMedium = titleMedium.terminal(),
            bodyLarge = bodyLarge.terminal(),
            bodyMedium = bodyMedium.terminal(),
            labelLarge = labelLarge.terminal(),
            labelMedium = labelMedium.terminal(),
        )
    }
    val square = RoundedCornerShape(2.dp)
    val night = Painted(AareTheme.night, AareTheme.nightColors, emptyList()).with(Retro80Night)
    val day = Painted(AareTheme.day, AareTheme.dayColors, emptyList()).with(Retro80Day)
    CarThemeSpec(
        id = "retro",
        name = "Back to the Retro",
        aboutRes = R.string.theme_about_retro,
        day = day.scheme,
        night = night.scheme,
        dayColors = day.colors,
        nightColors = night.colors,
        typography = typography.glowing(night.colors.display ?: night.scheme.onSurface),
        shapes = Shapes(extraSmall = RoundedCornerShape(0.dp), small = square, medium = square, large = square, extraLarge = square),
        appIcon = RoundedCornerShape(4.dp),
        dimens = CarDimens(cardRadius = 2.dp),
        glow = true,
        skin = Retro80Skin,
        layouts = Retro80Layouts,
    )
}
