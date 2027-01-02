package net.prototux.aare.ui.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import net.prototux.aare.R
import net.prototux.aare.ui.car.CARD_SWATCHES
import net.prototux.aare.ui.car.opacityOf
import net.prototux.aare.ui.car.readableOn
import net.prototux.aare.ui.car.rememberCardImage
import net.prototux.aare.ui.car.withOpacity

/** Shared grid of preset [CARD_SWATCHES] used by both background/tint and visualizer bar colour pickers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColorSwatchGrid(colorArgb: Int?, onSelect: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CARD_SWATCHES.forEach { swatch ->
            val selected = colorArgb != null && (colorArgb and 0x00FFFFFF) == (swatch and 0x00FFFFFF)
            val swatchHex = "#%06X".format(swatch and 0x00FFFFFF)
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(swatch))
                    .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .semantics { contentDescription = swatchHex }
                    .selectable(selected = selected, role = Role.RadioButton) {
                        onSelect(swatch)
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = readableOn(Color(swatch)) ?: MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * Shared background colour and picture picker for both the Card style panel and the Layout tab:
 * a null/default choice ("Layout's" or "Theme"), round preset swatches, a "Custom…" HSV dialog,
 * an opacity / tint-strength slider (enabled only when a colour is set), and a Picture row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CardColorPicker(
    title: String,
    opacityTitle: String,
    colorArgb: Int?,
    defaultLabel: String,
    onChange: (Int?) -> Unit,
    imageId: String?,
    inheritedPictureLabel: String?,
    importingImage: Boolean,
    onPickImage: () -> Unit,
    onRemoveImage: () -> Unit,
) {
    var customOpen by remember { mutableStateOf(false) }
    val customSelected = isCustomCardColor(colorArgb)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(
                selected = colorArgb == null,
                onClick = { onChange(null) },
                label = { Text(defaultLabel) },
            )
            FilterChip(
                selected = customSelected,
                onClick = { customOpen = true },
                label = { Text(stringResource(R.string.dash_layout_bg_custom)) },
                leadingIcon = if (customSelected && colorArgb != null) {
                    {
                        Box(
                            Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(withOpacity(colorArgb, 100)))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
                        )
                    }
                } else null,
            )
        }
        ColorSwatchGrid(colorArgb = colorArgb, onSelect = { swatch -> onChange(pickSwatchColor(colorArgb, swatch)) })
        val opacityEnabled = colorArgb != null
        val savedOpacity = colorArgb?.let(::opacityOf) ?: 100
        var opacityPos by remember(colorArgb) { mutableFloatStateOf(savedOpacity.toFloat()) }
        val shownPct = opacityPos.roundToInt().coerceIn(0, 100)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                opacityTitle,
                style = MaterialTheme.typography.bodyMedium,
                color = if (opacityEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(R.string.dash_layout_percent_value, shownPct),
                style = MaterialTheme.typography.titleSmall,
                color = if (opacityEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = opacityPos,
            onValueChange = { opacityPos = it },
            onValueChangeFinished = {
                if (colorArgb != null) {
                    val pct = opacityPos.roundToInt().coerceIn(0, 100)
                    if (pct != savedOpacity) onChange(withOpacity(colorArgb, pct))
                }
            },
            valueRange = 0f..100f,
            enabled = opacityEnabled,
        )
        CardPictureRow(
            imageId = imageId,
            inheritedLabel = inheritedPictureLabel,
            importing = importingImage,
            onChoose = onPickImage,
            onRemove = onRemoveImage,
        )
    }
    if (customOpen) {
        CustomColorDialog(
            initialArgb = colorArgb,
            onConfirm = { picked ->
                customOpen = false
                onChange(picked)
            },
            onDismiss = { customOpen = false },
        )
    }
}

/** Picture chooser row under Background/Tint: header + optional thumbnail, Choose… and Remove buttons. */
@Composable
private fun CardPictureRow(
    imageId: String?,
    inheritedLabel: String?,
    importing: Boolean,
    onChoose: () -> Unit,
    onRemove: () -> Unit,
) {
    val thumb = rememberCardImage(imageId)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.dash_layout_picture_title),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (imageId != null) {
                Box(
                    Modifier
                        .size(44.dp, 28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .let { if (thumb != null) it.paint(BitmapPainter(thumb), contentScale = ContentScale.Crop) else it }
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)),
                )
            } else if (inheritedLabel != null) {
                Text(
                    inheritedLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = onChoose,
                enabled = !importing,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(stringResource(R.string.dash_layout_picture_choose))
            }
            if (imageId != null) {
                TextButton(
                    onClick = onRemove,
                    enabled = !importing,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(stringResource(R.string.dash_layout_remove))
                }
            }
        }
    }
}

private val HUE_RAINBOW = listOf(
    Color(0xFFFF0000), Color(0xFFFFFF00), Color(0xFF00FF00),
    Color(0xFF00FFFF), Color(0xFF0000FF), Color(0xFFFF00FF), Color(0xFFFF0000),
)

/** Compact HSV custom colour picker, keeping the caller's non-zero opacity (100 % when none was set). */
@Composable
internal fun CustomColorDialog(
    initialArgb: Int?,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val startHsv = remember(initialArgb) { argbToHsv(initialArgb ?: DEFAULT_CUSTOM_COLOR) }
    val opacity = remember(initialArgb) { initialArgb?.let(::opacityOf)?.takeIf { it > 0 } ?: 100 }
    var hue by remember(initialArgb) { mutableFloatStateOf(startHsv.hue) }
    var sat by remember(initialArgb) { mutableFloatStateOf(startHsv.saturation) }
    var value by remember(initialArgb) { mutableFloatStateOf(startHsv.value) }
    val previewOpaque = hsvToArgb(hue, sat, value, opacityPercent = 100)
    val previewFinal = withOpacity(previewOpaque, opacity)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dash_layout_bg_custom_title)) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(previewOpaque))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "#%06X".format(previewOpaque and 0x00FFFFFF),
                        style = MaterialTheme.typography.titleSmall,
                        color = readableOn(Color(previewOpaque)) ?: MaterialTheme.colorScheme.onSurface,
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.dash_layout_color_hue), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.dash_layout_color_hue_value, hue.roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Brush.horizontalGradient(HUE_RAINBOW)))
                Slider(value = hue, onValueChange = { hue = it }, valueRange = 0f..360f)

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.dash_layout_color_saturation), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.dash_layout_percent_value, (sat * 100f).roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = sat, onValueChange = { sat = it }, valueRange = 0f..1f)

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.dash_layout_color_brightness), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.dash_layout_percent_value, (value * 100f).roundToInt()), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Slider(value = value, onValueChange = { value = it }, valueRange = 0f..1f)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(previewFinal) }) { Text(stringResource(R.string.common_ok)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}

/** Starting colour when opening Custom… from Theme / Layout's (saturated enough for Hue to show right away). */
private const val DEFAULT_CUSTOM_COLOR = 0xFF1F3A5F.toInt()
