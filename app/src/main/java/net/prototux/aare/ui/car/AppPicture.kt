package net.prototux.aare.ui.car

import android.content.pm.ApplicationInfo
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.ui.theme.IconDrawing
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.OpenMark
import net.prototux.aare.ui.theme.appIconFilter
import net.prototux.aare.ui.theme.running

/** Whether the theme draws [app] without the picture it came with: an app that has none still gets its symbol. */
@Composable
internal fun hasPicture(app: CarAppEntry): Boolean = app.icon != null || LocalCarSkin.current.icons.drawing == IconDrawing.SYMBOL

/**
 * [app]'s icon as the theme draws it: its own picture, also in shades of the accent, or a one-colour
 * symbol, in [tint] if given; with a frame or a shine. Nothing for an app without one ([hasPicture]).
 * [open]: the app on the screen, which a theme may mark with the frame.
 */
@Composable
internal fun AppPicture(app: CarAppEntry, size: Dp, tint: Color? = null, open: Boolean = false) {
    val skin = LocalCarSkin.current
    val shape = LocalCarTheme.current.appIcon
    val symbol = skin.icons.drawing == IconDrawing.SYMBOL
    val framed = skin.icons.frame && size >= SMALLEST_FRAMED
    val marked = open && skin.openApp == OpenMark.FRAME
    if (!symbol && !framed && !marked && !skin.icons.gloss) {
        app.icon?.let { Image(it.asImageBitmap(), app.label, Modifier.size(size).clip(shape), colorFilter = appIconFilter()) }
        return
    }
    val shine = skin.icons.gloss && !symbol
    Box(
        Modifier.size(size).clip(shape).then(if (shine) Modifier.glossy() else Modifier).then(if (framed || marked) Modifier.iconFrame(marked) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (symbol) SymbolIcon(app, size, framed, tint ?: symbolColor(framed, marked))
        else app.icon?.let { Image(it.asImageBitmap(), app.label, Modifier.size(size), colorFilter = appIconFilter()) }
    }
}

/** In the theme's own colour for them, else lit in the accent inside a frame and in the text's without one; the open app's in the colour of its frame. */
@Composable
private fun symbolColor(framed: Boolean, marked: Boolean): Color = when {
    marked -> LocalCarColors.current.running
    else -> LocalCarColors.current.icon ?: if (framed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
}

/** The app's own one-colour icon, or else the symbol for what it is. */
@Composable
private fun SymbolIcon(app: CarAppEntry, size: Dp, framed: Boolean, tint: Color) {
    val facts = rememberAppIconFacts(app)
    val own = facts?.oneColor
    // An app's own icon has room around it, as its mask needs; a symbol fills its square.
    if (own != null) Icon(own, app.label, Modifier.size(size * if (framed) 0.9f else 1f), tint)
    else Icon(
        appSymbol(app.kind, app.isNavigation, app.packageName, facts?.carCategories.orEmpty(), facts?.category ?: ApplicationInfo.CATEGORY_UNDEFINED).icon,
        app.label, Modifier.size(size * if (framed) 0.56f else 0.7f), tint,
    )
}

/** The frame around an app's icon, in the shape of the theme's icons; [marked]: thicker, lit and filled, for the open app. */
@Composable
internal fun Modifier.iconFrame(marked: Boolean): Modifier {
    val shape = LocalCarTheme.current.appIcon
    if (!marked) return border(2.dp, MaterialTheme.colorScheme.outline, shape)
    val lit = LocalCarColors.current.running
    return background(lit.copy(alpha = 0.16f), shape).border(3.dp, lit, shape)
}

/** Light falling on the upper part, over what's drawn: put it after the clip. */
internal fun Modifier.glossy(): Modifier = drawWithCache {
    val light = Path().apply {
        moveTo(0f, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width, size.height * 0.4f)
        quadraticTo(size.width / 2, size.height * 0.58f, 0f, size.height * 0.46f)
        close()
    }
    val brush = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.1f)), endY = size.height * 0.52f)
    onDrawWithContent {
        drawContent()
        drawPath(light, brush)
    }
}

/** Under this size a frame would be all there is to see. */
private val SMALLEST_FRAMED = 40.dp
