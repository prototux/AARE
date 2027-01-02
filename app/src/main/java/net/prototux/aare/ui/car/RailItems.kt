package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.BarForm
import net.prototux.aare.ui.theme.ButtonFill
import net.prototux.aare.ui.theme.IconDrawing
import net.prototux.aare.ui.theme.LocalCarColors
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarSkin
import net.prototux.aare.ui.theme.OpenMark
import net.prototux.aare.ui.theme.running

@Composable
internal fun RailButton(
    icon: ImageVector, label: String, selected: Boolean, look: RailLook,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) = RailButton(selected, look, onLongClick, onClick) { tint -> Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(look.iconSize)) }

/** A rail button with a [picture] of its own, drawn in the colour it's given. */
@Composable
internal fun RailButton(selected: Boolean, look: RailLook, onLongClick: (() -> Unit)?, onClick: () -> Unit, picture: @Composable (Color) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    RailItem(selected, look, lamp = false, onLongClick, null, onClick) {
        if (look.onShelf) Standing(look.touch) { ShelfTile(it, scheme.surfaceContainerHighest) { picture(scheme.onSurface) } }
        else picture(buttonInk(selected, look))
    }
}

/** The colour of a button's symbol: a plain bar's are quieter than its apps, a floating one's as clear as the rest. */
@Composable
private fun buttonInk(selected: Boolean, look: RailLook): Color {
    val scheme = MaterialTheme.colorScheme
    val mark = LocalCarSkin.current.openApp
    return when {
        selected && mark == OpenMark.TINT -> scheme.onPrimaryContainer
        selected && mark == OpenMark.FILLED -> scheme.onPrimary
        selected && mark == OpenMark.FRAME -> LocalCarColors.current.running
        look.bar.form == BarForm.STRIP -> scheme.onSurfaceVariant
        else -> scheme.onSurface
    }
}

@Composable
internal fun RailApp(
    app: CarAppEntry?, fallback: ImageVector, selected: Boolean, look: RailLook,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    if (app == null || !hasPicture(app)) {
        // No custom icon to show "open beside" on; a rare fallback (an app without one at all).
        RailButton(fallback, app?.label ?: "", selected, look, onClick = onClick)
        return
    }
    val skin = LocalCarSkin.current
    val tint = MaterialTheme.colorScheme.onPrimary.takeIf { selected && skin.openApp == OpenMark.FILLED }
    // A symbol in the open app's frame is as large as the others, which have none.
    val frame = skin.icons.frame || skin.openApp == OpenMark.FRAME && skin.icons.drawing == IconDrawing.SYMBOL
    RailItem(selected, look, lamp = true, onLongClick, stringResource(R.string.car_split_open_beside), onClick) {
        if (look.onShelf) Standing(look.touch) { AppPicture(app, it, tint, open = selected) }
        else AppPicture(app, if (frame) look.frameSize else look.logoSize, tint, open = selected)
    }
}

/** A button of the rail: its whole touch target, with the theme's mark while it's [selected]. */
@Composable
private fun RailItem(
    selected: Boolean, look: RailLook, lamp: Boolean,
    onLongClick: (() -> Unit)?, onLongClickLabel: String?, onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    // On a shelf the icon reaches the top of the button: rounder corners would cut its own off.
    val shape = if (look.onShelf) MaterialTheme.shapes.small else MaterialTheme.shapes.medium
    Box(
        Modifier.size(look.touch).openMark(selected, look.edge, look.onShelf, lamp).clip(shape).background(openFill(selected))
            .carClickable(shape, onLongClick = onLongClick, onLongClickLabel = onLongClickLabel, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/**
 * The voice button: as the theme fills it ([BarLook.voice][net.prototux.aare.ui.theme.BarLook.voice]), else round in a
 * strip, only its symbol in a pill, and a tile on a shelf. While it listens or stops it's filled in all of them.
 */
@Composable
internal fun MicButton(
    listening: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize,
    /** The assistant is on and this button stops it (Settings.assistant.assistantStopStyle): red, with a stop icon. */
    stop: Boolean = false,
    form: BarForm = BarForm.STRIP,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val idle = if (form == BarForm.PILL) Color.Transparent else scheme.surfaceContainerHigh
    val bg = when { stop -> scheme.error; listening -> scheme.primary; else -> idle }
    val fg = when { stop -> scheme.onError; listening -> scheme.onPrimary; else -> scheme.primary }
    if (form == BarForm.SHELF) {
        // Lit all the time there, so listening turns it around.
        val fill = when { stop -> scheme.error; listening -> scheme.onPrimary; else -> scheme.primary }
        val ink = when { stop -> scheme.onError; listening -> scheme.primary; else -> scheme.onPrimary }
        Box(Modifier.size(size).clip(MaterialTheme.shapes.small).carClickable(MaterialTheme.shapes.small, onClick = onClick)) {
            Standing(size) { ShelfTile(it, fill) { MicSymbol(stop, ink, iconSize) } }
        }
        return
    }
    val asked = LocalCarSkin.current.bar.voice
    if (asked != null) {
        // Lit all the time as well where it's in the accent.
        val lit = asked == ButtonFill.FILLED || asked == ButtonFill.GLOSS
        val active = if (lit) scheme.onPrimary to scheme.primary else scheme.primary to scheme.onPrimary
        val (fill, ink) = when {
            stop -> scheme.error to scheme.onError
            listening -> active
            lit -> scheme.primary to scheme.onPrimary
            asked == ButtonFill.LIGHT -> scheme.onSurface to scheme.inverseOnSurface
            else -> Color.Transparent to scheme.onSurface
        }
        Box(
            Modifier.size(size).clip(CircleShape).background(fill)
                .then(if (asked == ButtonFill.GLOSS) Modifier.glossy() else Modifier)
                .then(if (asked == ButtonFill.OUTLINED) Modifier.border(3.dp, scheme.onSurface.copy(alpha = 0.55f), CircleShape) else Modifier)
                .carClickable(CircleShape, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { MicSymbol(stop, ink, iconSize) }
        return
    }
    Box(
        Modifier.size(size).clip(CircleShape).background(bg).carClickable(CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { MicSymbol(stop, fg, iconSize) }
}

@Composable
private fun MicSymbol(stop: Boolean, tint: Color, size: Dp) {
    if (stop) Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.assistant_stop), tint = tint, modifier = Modifier.size(size))
    else Icon(Icons.Rounded.Mic, contentDescription = stringResource(R.string.assistant_mic_label), tint = tint, modifier = Modifier.size(size))
}
