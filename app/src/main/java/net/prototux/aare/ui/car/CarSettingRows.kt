package net.prototux.aare.ui.car

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import net.prototux.aare.media.CircleButton
import net.prototux.aare.media.Pill
import net.prototux.aare.ui.theme.LocalCarDimens

/** The rows of a settings section on the card they share. */
@Composable
internal fun SettingsCard(spacing: Dp = 20.dp, rows: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer)
        .padding(horizontal = 22.dp, vertical = if (spacing > 8.dp) 18.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(spacing), content = rows)

/** One line that says why something isn't there now. */
@Composable
internal fun SettingsNote(icon: ImageVector, text: String, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

/**
 * A pressable row of a [SettingsCard]. The knob's highlight reaches a little past the row's text on
 * both sides, into the card's margin, so its frame doesn't touch the letters.
 */
@Composable
private fun Modifier.settingRow(enabled: Boolean = true, onClick: () -> Unit): Modifier = fillMaxWidth()
    .layout { measurable, constraints ->
        val extra = ROW_MARGIN.roundToPx()
        val row = measurable.measure(constraints.offset(horizontal = 2 * extra))
        layout(row.width - 2 * extra, row.height) { row.place(-extra, 0) }
    }
    .heightIn(min = LocalCarDimens.current.touchTarget)
    .carClickable(RoundedCornerShape(16.dp), enabled = enabled, onClick = onClick)
    .padding(horizontal = ROW_MARGIN)

private val ROW_MARGIN = 12.dp

@Composable
internal fun SwitchRow(title: String, checked: Boolean, enabled: Boolean = true, hint: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.settingRow(enabled) { onChange(!checked) }.semantics { role = Role.Switch; toggleableState = ToggleableState(checked) },
        verticalAlignment = Alignment.CenterVertically) {
        RowText(title, hint, enabled, Modifier.weight(1f))
        // Only shows the state: the row is what's pressed, so the knob stops once per row and not
        // again on the switch. See the allowlist in CarScreenReachabilityCheckTest.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A row that opens a page of more settings. */
@Composable
internal fun EntryRow(title: String, subtitle: String, enabled: Boolean = true, onClick: () -> Unit) {
    Row(Modifier.settingRow(enabled, onClick),
        verticalAlignment = Alignment.CenterVertically) {
        RowText(title, subtitle, enabled, Modifier.weight(1f))
        if (enabled) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
    }
}

@Composable
private fun RowText(title: String, hint: String?, enabled: Boolean, modifier: Modifier) = Column(modifier.padding(top = 8.dp, bottom = 8.dp, end = 12.dp)) {
    val scheme = MaterialTheme.colorScheme
    Text(title, style = MaterialTheme.typography.titleMedium, color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
    if (hint != null) Text(hint, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
}

/** A few choices, all in sight: they wrap onto a second line rather than hide past the edge. */
@Composable
internal fun Choice(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium)
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { (value, label) ->
                // Outlined: on the section's card the others would hardly show.
                val outline = if (value == selected) Modifier else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.large)
                Pill(label, selected = value == selected, height = LocalCarDimens.current.touchTarget, modifier = outline, onClick = { onSelect(value) })
            }
        }
    }
}

/**
 * A long list of choices as one row with the current value; tapping it (or the knob's press) unfolds
 * every option below, one full-size row each, and picking one folds it again. The car screen's
 * stand-in for a drop-down: a pop-up menu is awkward with the knob, and a row of pills can't show
 * eleven labels at arm's length.
 */
@Composable
internal fun CarSelect(title: String, options: List<Pair<String, String>>, selected: String, swatch: (String) -> List<Color> = { emptyList() }, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val rowHeight = LocalCarDimens.current.touchTarget
    Column {
        Row(Modifier.settingRow { open = !open },
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(options.firstOrNull { it.first == selected }?.second.orEmpty(), style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary)
            }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        if (open) options.forEach { (value, label) ->
            Row(Modifier.fillMaxWidth().heightIn(min = rowHeight).carClickable(MaterialTheme.shapes.medium) { onSelect(value); open = false }
                .padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                swatch(value).takeIf { it.isNotEmpty() }?.let { Swatch(it, 32.dp); Spacer(Modifier.width(16.dp)) }
                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (value == selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** A value changed in steps with - and + buttons rather than a slider: the knob and the D-pad press buttons. */
@Composable
internal fun StepRow(title: String, value: String, lessLabel: String, moreLabel: String, canLess: Boolean, canMore: Boolean, less: () -> Unit, more: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        CircleButton(Icons.Rounded.Remove, lessLabel, enabled = canLess, onClick = less)
        Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(96.dp), textAlign = TextAlign.Center)
        CircleButton(Icons.Rounded.Add, moreLabel, enabled = canMore, onClick = more)
    }
}
