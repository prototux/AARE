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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.TableRows
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R

/** The Layout tab: quick switch star, corners, background, gap, border, density, rail, new column or row. */
@Composable
internal fun LayoutTab(edit: PhoneLayoutEdit, pickImage: (ImagePickTarget) -> Unit) {
    val key = edit.key
    val activeSaved = edit.activeSaved

    QuickSwitchRow(edit)

    LayoutCornerSlider(activeSaved?.cornerDp) { corner ->
        edit.editLayoutSetting { s, id -> s.setLayoutCorner(key, id, corner) }
    }

    LayoutBackground(edit, pickImage)

    SpacingSlider(R.string.dash_layout_gap_title, R.string.dash_layout_gap_hint, activeSaved?.gapDp) { dp ->
        edit.editLayoutSetting { s, id -> s.setLayoutGap(key, id, dp) }
    }

    SpacingSlider(R.string.dash_layout_border_title, R.string.dash_layout_border_hint, activeSaved?.marginDp) { dp ->
        edit.editLayoutSetting { s, id -> s.setLayoutMargin(key, id, dp) }
    }

    DensitySlider(activeSaved?.densityDpi, edit.entry.carDensityDpi) { dpi ->
        edit.editLayoutSetting { s, id -> s.setLayoutDensity(key, id, dpi) }
    }

    HideRailRow(edit)

    HorizontalDivider()

    AddEdgeButtons(edit.ui)
}

@Composable
private fun QuickSwitchRow(edit: PhoneLayoutEdit) {
    val key = edit.key
    val starred = edit.activeSaved?.favorite == true
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { edit.editLayoutSetting { s, id -> s.setFavorite(key, id, !starred) } }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            null,
            tint = if (starred) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.dash_layout_quick_switch_title),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = starred,
            onCheckedChange = { checked -> edit.editLayoutSetting { s, id -> s.setFavorite(key, id, checked) } },
        )
    }
}

/** The background colour and picture of every card that has none of its own. */
@Composable
private fun LayoutBackground(edit: PhoneLayoutEdit, pickImage: (ImagePickTarget) -> Unit) {
    val key = edit.key
    val activeSaved = edit.activeSaved
    val layoutHasImage = activeSaved?.cardImageId != null
    CardColorPicker(
        title = stringResource(if (layoutHasImage) R.string.dash_layout_bg_tint_title else R.string.dash_layout_card_bg_title),
        opacityTitle = stringResource(if (layoutHasImage) R.string.dash_layout_bg_tint_strength else R.string.dash_layout_bg_opacity),
        colorArgb = activeSaved?.cardColorArgb,
        defaultLabel = stringResource(R.string.dash_layout_bg_theme),
        onChange = { argb -> edit.editLayoutSetting { s, id -> s.setLayoutCardColor(key, id, argb) } },
        imageId = activeSaved?.cardImageId,
        inheritedPictureLabel = null,
        importingImage = edit.ui.importingImage,
        onPickImage = { pickImage(ImagePickTarget.Layout) },
        onRemoveImage = { edit.editLayoutSetting { s, id -> s.setLayoutCardImage(key, id, null) } },
    )
}

@Composable
private fun HideRailRow(edit: PhoneLayoutEdit) {
    val key = edit.key
    val hideRail = edit.activeSaved?.hideRail == true
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { edit.editLayoutSetting { s, id -> s.setLayoutHideRail(key, id, !hideRail) } }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.dash_layout_hide_rail_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(R.string.dash_layout_hide_rail_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = hideRail,
            onCheckedChange = { checked -> edit.editLayoutSetting { s, id -> s.setLayoutHideRail(key, id, checked) } },
        )
    }
}

@Composable
private fun AddEdgeButtons(ui: PhoneEditorUi) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = { ui.cardPickerMode = CardPickerMode.ADD_COLUMN },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.ViewColumn, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.dash_layout_add_column), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        FilledTonalButton(
            onClick = { ui.cardPickerMode = CardPickerMode.ADD_ROW },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.TableRows, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.dash_layout_add_row), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
