package net.prototux.aare.ui.car

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.ui.theme.LocalCarDimens
import net.prototux.aare.ui.theme.LocalCarTheme
import net.prototux.aare.ui.theme.appIconFilter

@Composable
internal fun RailButton(
    icon: ImageVector, label: String, selected: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) = RailButton(selected, size, onLongClick, onClick) { tint -> Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(iconSize)) }

/** A rail button with a [picture] of its own, drawn in the colour it's given. */
@Composable
internal fun RailButton(selected: Boolean, size: Dp, onLongClick: (() -> Unit)?, onClick: () -> Unit, picture: @Composable (Color) -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        Modifier.size(size).clip(MaterialTheme.shapes.medium).background(bg).carClickable(MaterialTheme.shapes.medium, onLongClick = onLongClick, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        picture(fg)
    }
}

@Composable
internal fun RailApp(
    app: CarAppEntry?, fallback: ImageVector, selected: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize, logoSize: Dp = 48.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    if (app?.icon == null) {
        // No custom icon to show "open beside" on; a rare fallback (an app without one at all).
        RailButton(fallback, app?.label ?: "", selected, size, iconSize, onClick = onClick)
        return
    }
    val ring = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Box(
        Modifier.size(size).clip(MaterialTheme.shapes.medium).background(ring).carClickable(MaterialTheme.shapes.medium,
            onLongClick = onLongClick, onLongClickLabel = stringResource(R.string.car_split_open_beside), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(app.icon.asImageBitmap(), app.label, Modifier.size(logoSize).clip(LocalCarTheme.current.appIcon), colorFilter = appIconFilter())
    }
}

@Composable
internal fun MicButton(
    listening: Boolean,
    size: Dp = LocalCarDimens.current.touchTarget, iconSize: Dp = LocalCarDimens.current.iconSize,
    /** The assistant is on and this button stops it (Settings.assistant.assistantStopStyle): red, with a stop icon. */
    stop: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val bg = when { stop -> scheme.error; listening -> scheme.primary; else -> scheme.surfaceContainerHigh }
    val fg = when { stop -> scheme.onError; listening -> scheme.onPrimary; else -> scheme.primary }
    Box(
        Modifier.size(size).clip(CircleShape).background(bg).carClickable(CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (stop) Icon(Icons.Rounded.Stop, contentDescription = stringResource(R.string.assistant_stop), tint = fg, modifier = Modifier.size(iconSize))
        else Icon(Icons.Rounded.Mic, contentDescription = stringResource(R.string.assistant_mic_label), tint = fg, modifier = Modifier.size(iconSize))
    }
}
