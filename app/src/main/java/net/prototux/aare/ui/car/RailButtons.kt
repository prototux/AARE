package net.prototux.aare.ui.car

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.prototux.aare.R

/** A button at the driver's end of the rail or taskbar (Settings.bar.railButtons), chosen and ordered by the user. */
enum class RailEndButton(
    /** Stored in the settings: never change it once released. */
    val id: String,
) {
    /** The voice assistant. */
    MIC("mic"),
    /** The app list, or home from anywhere else: always there, the only way home on a car with touch alone. */
    APPS("apps"),
    /** The dashboard's layout picker, for cars with no button to open it. */
    LAYOUTS("layouts");

    companion object {
        /** As before this could be chosen: the voice button in the corner, then Apps/Home. */
        val DEFAULT = listOf(MIC, APPS)

        /** The buttons of a saved list of ids, the one in the corner first: unknown ids dropped, each once, [APPS] always. */
        fun parse(ids: List<String>): List<RailEndButton> =
            ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }.distinct().withButton(APPS, true)
    }
}

/** This order with [button] shown (added at the end) or hidden; [RailEndButton.APPS] can't be. */
internal fun List<RailEndButton>.withButton(button: RailEndButton, shown: Boolean): List<RailEndButton> = when {
    button in this -> if (shown || button == RailEndButton.APPS) this else this - button
    else -> if (shown) this + button else this
}

/**
 * The buttons drawn now, the one in the corner first. The layouts' only with a layout to pick; the
 * voice button, when left out, comes back while it's the one that stops the assistant ([stopNeeded]), and the layouts'
 * is there with a theme that brings some ([themeLayouts]).
 */
internal fun List<RailEndButton>.forDisplay(canPickLayout: Boolean, stopNeeded: Boolean, themeLayouts: Boolean = false): List<RailEndButton> =
    withButton(RailEndButton.LAYOUTS, canPickLayout && (RailEndButton.LAYOUTS in this || themeLayouts)).withButton(RailEndButton.MIC, RailEndButton.MIC in this || stopNeeded)

/** The buttons at the rail's end, for the car's and the phone's settings: like [RailWidgetsEditor], the first one is the corner's. */
@Composable
internal fun RailButtonsEditor(order: List<RailEndButton>, rowHeight: Dp, onChange: (List<RailEndButton>) -> Unit) {
    Column {
        Text(stringResource(R.string.rail_buttons_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.rail_buttons_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        (order + RailEndButton.entries.filter { it !in order }).forEach { button ->
            val i = order.indexOf(button)
            val shown = i >= 0
            val fixed = button == RailEndButton.APPS
            Row(Modifier.fillMaxWidth().heightIn(min = rowHeight), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).heightIn(min = rowHeight)
                        .then(if (fixed) Modifier else Modifier.carClickable(RectangleShape) { onChange(order.withButton(button, !shown)) }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = shown, onCheckedChange = null, enabled = !fixed)
                    Spacer(Modifier.width(12.dp))
                    val label = stringResource(button.label)
                    Text(if (fixed) "$label / ${stringResource(R.string.dash_menu_home)}" else label, style = MaterialTheme.typography.bodyLarge)
                }
                if (shown) {
                    IconButton(onClick = { onChange(order.movedBy(i, -1)) }, enabled = i > 0, modifier = Modifier.size(rowHeight)) {
                        Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.common_up))
                    }
                    IconButton(onClick = { onChange(order.movedBy(i, 1)) }, enabled = i < order.lastIndex, modifier = Modifier.size(rowHeight)) {
                        Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.common_down))
                    }
                }
            }
        }
    }
}

private val RailEndButton.label: Int
    @StringRes get() = when (this) {
        RailEndButton.MIC -> R.string.assistant_mic_label
        RailEndButton.APPS -> R.string.dash_menu_apps
        RailEndButton.LAYOUTS -> R.string.rail_button_layouts
    }
