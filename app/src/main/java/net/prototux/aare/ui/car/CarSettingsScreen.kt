package net.prototux.aare.ui.car

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.ui.theme.LocalCarDimens

/** The parts of the car's settings. Only [parkedOnly] ones wait for the car to stop. */
internal enum class CarSettingsSection(val title: Int, val parkedOnly: Boolean) {
    DRIVING(R.string.setup_section_driving, parkedOnly = false),
    LOOK(R.string.setup_section_look, parkedOnly = true),
    DASHBOARD(R.string.setup_section_dashboard, parkedOnly = true),
}

/** The section shown when [picked] was the last one chosen: while driving, the one that is allowed then. */
internal fun sectionShown(picked: CarSettingsSection, drivingRestricted: Boolean): CarSettingsSection =
    if (drivingRestricted && picked.parkedOnly) CarSettingsSection.DRIVING else picked

/**
 * Passenger mode lifts every limit of driving, so the car screen turns it on only while parked: one tap on the
 * move would open typing, video and the long lists to the driver. Turning it off is always possible.
 */
internal fun passengerSwitchable(on: Boolean, drivingRestricted: Boolean): Boolean = on || !drivingRestricted

/**
 * The car's own settings app: what drivers change from the car. The rest stays in AARE on the phone.
 * While driving, only what is quick and safe to change then ([CarSettingsSection.DRIVING]).
 */
@Composable
internal fun CarSettingsScreen(
    settings: Settings,
    modifier: Modifier,
    picked: CarSettingsSection,
    onPick: (CarSettingsSection) -> Unit,
    drivingRestricted: Boolean = false,
    /** This car's name in the car list: it may have a theme of its own. */
    car: String? = null,
    /** The layout editor can open now: parked (or Passenger mode), and the car's screen is known. */
    layoutEditorAllowed: Boolean = false,
    /** The Personalize layout row shows at all: not in the Classic look, which has no dashboard. */
    layoutEditorShown: Boolean = true,
    onPersonalizeLayout: () -> Unit = {},
) {
    var visuals by remember { mutableStateOf(false) }
    if (visuals && !drivingRestricted) {
        // The car's Back comes here first (BackHandlers), then the settings app.
        BackHandler { visuals = false }
        CarVisualsSettings(settings, modifier, onBack = { visuals = false })
        return
    }
    val section = sectionShown(picked, drivingRestricted)
    Column(
        modifier.background(MaterialTheme.colorScheme.background).padding(start = 28.dp, end = 28.dp, top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Header(section, drivingRestricted, onPick)
        // Each section starts at its top.
        key(section) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (drivingRestricted) SettingsNote(Icons.Rounded.Lock, stringResource(R.string.car_settings_while_moving))
                when (section) {
                    CarSettingsSection.DRIVING -> DrivingSection(settings, drivingRestricted) { visuals = true }
                    CarSettingsSection.LOOK -> LookSection(settings, car)
                    CarSettingsSection.DASHBOARD -> DashboardSection(settings, layoutEditorAllowed, layoutEditorShown, onPersonalizeLayout)
                }
            }
        }
    }
}

/** The title with the sections next to it, or under it where there is no room for both. */
@Composable
private fun Header(section: CarSettingsSection, drivingRestricted: Boolean, onPick: (CarSettingsSection) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val title: @Composable (Modifier) -> Unit = {
            Text(stringResource(R.string.setup_app_entry_settings), it, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (maxWidth >= 760.dp) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            title(Modifier.weight(1f))
            Sections(section, drivingRestricted, fill = false, onPick)
        } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            title(Modifier)
            Sections(section, drivingRestricted, fill = true, onPick)
        }
    }
}

/** The sections, one of them open; the ones that wait for the car to stop have a lock. [fill]: over the whole width. */
@Composable
private fun Sections(section: CarSettingsSection, drivingRestricted: Boolean, fill: Boolean, onPick: (CarSettingsSection) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        (if (fill) Modifier.fillMaxWidth() else Modifier).clip(CircleShape).background(scheme.surfaceContainer).padding(6.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (tab in CarSettingsSection.entries) {
            val open = tab == section
            val locked = drivingRestricted && tab.parkedOnly
            val color = when { open -> scheme.onPrimaryContainer; locked -> scheme.onSurfaceVariant; else -> scheme.onSurface }
            Row(
                (if (fill) Modifier.weight(1f) else Modifier).height(LocalCarDimens.current.touchTarget).clip(CircleShape)
                    .background(if (open) scheme.primaryContainer else Color.Transparent)
                    .semantics { role = Role.Tab; selected = open }
                    .carClickable(CircleShape, enabled = !locked) { onPick(tab) }.padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                if (locked) Icon(Icons.Rounded.Lock, null, tint = color, modifier = Modifier.padding(end = 10.dp).size(24.dp))
                Text(stringResource(tab.title), style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
