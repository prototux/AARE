package net.prototux.aare.ui.layout

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import net.prototux.aare.R
import net.prototux.aare.audio.Mix
import net.prototux.aare.ui.car.ART_OPACITY_STEP
import net.prototux.aare.ui.car.DASH_CORNER_MAX
import net.prototux.aare.ui.car.DASH_CORNER_ROUND
import net.prototux.aare.ui.car.DASH_CORNER_STEP
import net.prototux.aare.ui.car.DEFAULT_CARD_BORDER
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.DashNode
import net.prototux.aare.ui.car.MAX_CARD_BORDER
import net.prototux.aare.ui.car.MAX_CARD_PAD
import net.prototux.aare.ui.car.cardTakesArt
import net.prototux.aare.ui.car.cardTakesColor
import net.prototux.aare.ui.car.clampArtOpacity
import net.prototux.aare.ui.car.cornerLabel
import net.prototux.aare.ui.car.dashCardIcon
import net.prototux.aare.ui.car.resolveCardImage

/** Secondary panel for one card's visual style: background/picture/tint, corners, padding, and visualizer options. */
@Composable
internal fun CardStyleDialog(
    leaf: DashNode.Leaf,
    layoutCornerDp: Int?,
    layoutColorArgb: Int?,
    layoutImageId: String?,
    importingImage: Boolean,
    onColorChange: (Int?) -> Unit,
    onPickImage: () -> Unit,
    onRemoveImage: () -> Unit,
    onCornerChange: (Int?) -> Unit,
    onPadChange: (Int) -> Unit,
    onChannelChange: (Mix) -> Unit,
    onBarColorsChange: (String?) -> Unit,
    onShowArtChange: (Boolean) -> Unit,
    onArtOpacityChange: (Int) -> Unit,
    onBorderChange: (Int?, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(dashCardIcon(leaf.cardId), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.dash_layout_card_style_title, slotLabel(leaf)))
            }
        },
        text = {
            val scroll = rememberScrollState()
            Column(
                Modifier.fillMaxWidth().scrollbar(scroll).verticalScroll(scroll).padding(end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // First: with the art on, the background under it matters less.
                if (leaf.cards.any(::cardTakesArt)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .toggleable(value = leaf.showArt, role = Role.Checkbox, onValueChange = onShowArtChange)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = leaf.showArt, onCheckedChange = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.dash_layout_card_show_art),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (leaf.showArt) ArtOpacitySlider(leaf.artOpacity, onArtOpacityChange)
                    HorizontalDivider()
                }
                if (cardTakesColor(leaf.cardId)) {
                    val hasPicture = resolveCardImage(leaf.imageId, layoutImageId) != null
                    CardColorPicker(
                        title = stringResource(if (hasPicture) R.string.dash_layout_bg_tint_title else R.string.dash_layout_bg_title),
                        opacityTitle = stringResource(if (hasPicture) R.string.dash_layout_bg_tint_strength else R.string.dash_layout_bg_opacity),
                        colorArgb = leaf.colorArgb,
                        defaultLabel = stringResource(if (layoutColorArgb != null && leaf.imageId == null) R.string.dash_layout_bg_layout else R.string.dash_layout_bg_theme),
                        onChange = onColorChange,
                        imageId = leaf.imageId,
                        inheritedPictureLabel = if (leaf.imageId == null && layoutImageId != null) stringResource(R.string.dash_layout_bg_layout) else null,
                        importingImage = importingImage,
                        onPickImage = onPickImage,
                        onRemoveImage = onRemoveImage,
                    )
                    HorizontalDivider()
                }
                CardCornerOptions(leaf.cornerDp, layoutCornerDp, onCornerChange)
                CardPadSlider(leaf.padDp, onPadChange)
                HorizontalDivider()
                CardBorderPicker(leaf.borderArgb, leaf.borderDp, onBorderChange)
                if (DashCard.VISUALIZER.id in leaf.cards) {
                    HorizontalDivider()
                    VisualizerChannelPicker(leaf.channel, onChannelChange)
                    VisualizerBarColorsPicker(leaf.barColors, onBarColorsChange)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.dash_layout_done)) }
        },
    )
}

/**
 * A card's own corners: a switch, and while it's on a slider from 0 to [DASH_CORNER_MAX] dp, then
 * Round. Off: the layout's ([layoutCornerDp]), which is also where the slider starts.
 */
@Composable
private fun CardCornerOptions(cornerDp: Int?, layoutCornerDp: Int?, onChange: (Int?) -> Unit) {
    val roundPos = DASH_CORNER_MAX / DASH_CORNER_STEP + 1
    fun toPos(dp: Int) = if (dp >= DASH_CORNER_ROUND) roundPos.toFloat() else (dp / DASH_CORNER_STEP).toFloat()
    fun toDp(pos: Float): Int = Math.round(pos).let { p -> if (p >= roundPos) DASH_CORNER_ROUND else p * DASH_CORNER_STEP }
    var pos by remember(cornerDp) { mutableFloatStateOf(toPos(cornerDp ?: 0)) }
    val start = layoutCornerDp ?: LocalThemeCorner.current.roundToInt()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable { onChange(if (cornerDp == null) start else null) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.RoundedCorner, null,
            tint = if (cornerDp != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.dash_layout_card_own_corners), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        if (cornerDp != null) {
            Text(cornerLabel(toDp(pos), R.string.dash_layout_corners_layout), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
        }
        Switch(checked = cornerDp != null, onCheckedChange = { on -> onChange(if (on) start else null) })
    }
    if (cornerDp != null) {
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val dp = toDp(pos); if (dp != cornerDp) onChange(dp) },
            valueRange = 0f..roundPos.toFloat(),
            steps = roundPos - 1,
        )
    }
}

private const val CARD_PAD_STEP = 4

/** The album art's strength, [ART_OPACITY_STEP]% to 100%. */
@Composable
private fun ArtOpacitySlider(percent: Int, onChange: (Int) -> Unit) {
    val steps = 100 / ART_OPACITY_STEP
    fun toPercent(pos: Float) = clampArtOpacity(pos.roundToInt() * ART_OPACITY_STEP)
    var pos by remember(percent) { mutableFloatStateOf(percent.toFloat() / ART_OPACITY_STEP) }
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_card_art_opacity), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(stringResource(R.string.dash_layout_percent_value, toPercent(pos)), style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val p = toPercent(pos); if (p != percent) onChange(p) },
            valueRange = 1f..steps.toFloat(),
            steps = steps - 2,
        )
    }
}

/** The line around a card: none or a colour, then its width (1..[MAX_CARD_BORDER] dp). */
@Composable
private fun CardBorderPicker(colorArgb: Int?, widthDp: Int, onChange: (Int?, Int) -> Unit) {
    val on = colorArgb != null && widthDp > 0
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.dash_layout_card_border_title), style = MaterialTheme.typography.titleSmall)
        FilterChip(selected = !on, onClick = { onChange(null, 0) }, label = { Text(stringResource(R.string.dash_layout_card_pad_none)) })
        ColorSwatchGrid(colorArgb = colorArgb.takeIf { on }, onSelect = { swatch ->
            onChange(swatch or (0xFF shl 24), if (on) widthDp else DEFAULT_CARD_BORDER)
        })
        if (on) {
            var pos by remember(widthDp) { mutableFloatStateOf(widthDp.toFloat()) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.dash_layout_card_border_width), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.dash_layout_spacing_value, pos.roundToInt()), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = pos,
                onValueChange = { pos = it },
                onValueChangeFinished = { val w = pos.roundToInt(); if (w != widthDp) onChange(colorArgb, w) },
                valueRange = 1f..MAX_CARD_BORDER.toFloat(),
                steps = MAX_CARD_BORDER - 2,
            )
        }
    }
}

/** Per-card padding inside its slot: 0 ("None") to [MAX_CARD_PAD] dp in steps of [CARD_PAD_STEP]. */
@Composable
private fun CardPadSlider(padDp: Int, onChange: (Int) -> Unit) {
    val maxStep = MAX_CARD_PAD / CARD_PAD_STEP
    fun toPos(dp: Int) = (dp.toFloat() / CARD_PAD_STEP).coerceIn(0f, maxStep.toFloat())
    fun toDp(pos: Float) = (pos.roundToInt() * CARD_PAD_STEP).coerceIn(0, MAX_CARD_PAD)
    var pos by remember(padDp) { mutableFloatStateOf(toPos(padDp)) }
    val shown = toDp(pos)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_layout_card_pad_title), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(
                if (shown == 0) stringResource(R.string.dash_layout_card_pad_none)
                else stringResource(R.string.dash_layout_spacing_value, shown),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Slider(
            value = pos,
            onValueChange = { pos = it },
            onValueChangeFinished = { val dp = toDp(pos); if (dp != padDp) onChange(dp) },
            valueRange = 0f..maxStep.toFloat(),
            steps = maxStep - 1,
        )
    }
}
