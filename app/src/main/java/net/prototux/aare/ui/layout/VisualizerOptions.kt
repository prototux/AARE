package net.prototux.aare.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.audio.Mix
import net.prototux.aare.ui.car.BARS_SPECTRUM
import net.prototux.aare.ui.car.BARS_THEME
import net.prototux.aare.ui.car.decodeColor
import net.prototux.aare.ui.car.encodeColor
import net.prototux.aare.ui.car.withOpacity

/** Visualizer channel choice: Left / Mono / Right. */
@Composable
internal fun VisualizerChannelPicker(channel: Mix, onChange: (Mix) -> Unit) {
    val options = listOf(
        Mix.LEFT to R.string.dash_layout_viz_channel_left,
        Mix.MONO to R.string.dash_layout_viz_channel_mono,
        Mix.RIGHT to R.string.dash_layout_viz_channel_right,
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.dash_layout_viz_channel_title), style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { idx, (mix, labelRes) ->
                SegmentedButton(
                    selected = channel == mix,
                    onClick = { onChange(mix) },
                    shape = SegmentedButtonDefaults.itemShape(index = idx, count = options.size),
                    label = { Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        Text(
            stringResource(R.string.dash_layout_viz_channel_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Visualizer per-card bar colours: App's setting, Spectrum, Theme, or a chosen colour. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VisualizerBarColorsPicker(barColors: String?, onChange: (String?) -> Unit) {
    var colorDialogOpen by remember { mutableStateOf(false) }
    val customArgb = barColors?.let(::decodeColor)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.dash_layout_viz_bars_title), style = MaterialTheme.typography.titleSmall)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = barColors == null,
                onClick = { onChange(null) },
                label = { Text(stringResource(R.string.dash_layout_viz_bars_app)) },
            )
            FilterChip(
                selected = barColors == BARS_SPECTRUM,
                onClick = { onChange(BARS_SPECTRUM) },
                label = { Text(stringResource(R.string.dash_layout_viz_bars_spectrum)) },
            )
            FilterChip(
                selected = barColors == BARS_THEME,
                onClick = { onChange(BARS_THEME) },
                label = { Text(stringResource(R.string.dash_layout_viz_bars_theme)) },
            )
            FilterChip(
                selected = customArgb != null,
                onClick = { colorDialogOpen = true },
                label = { Text(stringResource(R.string.dash_layout_viz_bars_color)) },
                leadingIcon = if (customArgb != null) {
                    {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(withOpacity(customArgb, 100)))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                    }
                } else null,
            )
        }
    }
    if (colorDialogOpen) {
        BarColorPickerDialog(
            currentArgb = customArgb,
            onPick = { argb ->
                colorDialogOpen = false
                onChange(encodeColor(withOpacity(argb, 100)))
            },
            onDismiss = { colorDialogOpen = false },
        )
    }
}

/** Swatch + Custom HSV colour picker dialog for visualizer bar colours. */
@Composable
private fun BarColorPickerDialog(
    currentArgb: Int?,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var customOpen by remember { mutableStateOf(false) }
    val customSelected = isCustomCardColor(currentArgb)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_viz_bars_title)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ColorSwatchGrid(colorArgb = currentArgb, onSelect = onPick)
                FilterChip(
                    selected = customSelected,
                    onClick = { customOpen = true },
                    label = { Text(stringResource(R.string.dash_layout_bg_custom)) },
                    leadingIcon = if (customSelected && currentArgb != null) {
                        {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(withOpacity(currentArgb, 100)))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                            )
                        }
                    } else null,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
    if (customOpen) {
        CustomColorDialog(
            initialArgb = currentArgb,
            onConfirm = { picked ->
                customOpen = false
                onPick(picked)
            },
            onDismiss = { customOpen = false },
        )
    }
}
