package net.prototux.aare.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.core.os.ConfigurationCompat
import java.text.BreakIterator
import java.util.Locale
import net.prototux.aare.R

/**
 * What a setting does, under its title: the first sentence, and the rest once *More* is tapped. A
 * text that's short anyway shows whole, and so does one that [warns]: a warning is never behind a
 * tap, in any language. [chip]: a few words on when it applies or what it needs.
 */
@Composable
internal fun SettingText(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodySmall, chip: Int? = null, warns: Boolean = false) {
    val locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()
    val lead = remember(text, locale, warns) { if (warns) null else leadOf(text, locale) }
    var whole by rememberSaveable(text) { mutableStateOf(false) }
    Column(modifier) {
        Text(if (whole || lead == null) text else lead, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (lead != null || chip != null) Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (chip != null) Text(
                stringResource(chip),
                Modifier.padding(vertical = 6.dp).padding(end = 4.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // Tall enough to hit without changing the switch of the row it is in, its word in line with the text above.
            if (lead != null) Text(
                stringResource(if (whole) R.string.setting_less else R.string.setting_more),
                Modifier.offset(x = if (chip == null) (-8).dp else 0.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { whole = !whole }.heightIn(min = 40.dp).wrapContentHeight().padding(horizontal = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/**
 * The start of [text] to show alone: its first sentence, or the first few while they're as short
 * as "Optional.". Null if the whole text is short, or if what would be left out isn't worth a tap.
 */
internal fun leadOf(text: String, locale: Locale): String? {
    if (text.length <= SHOWN_WHOLE) return null
    val sentences = BreakIterator.getSentenceInstance(locale).apply { setText(text) }
    var end = sentences.next()
    while (end != BreakIterator.DONE && text.take(end).trim().length < MIN_LEAD) end = sentences.next()
    if (end == BreakIterator.DONE || text.length - end < MIN_REST) return null
    return text.take(end).trim()
}

private const val SHOWN_WHOLE = 115
private const val MIN_LEAD = 30
private const val MIN_REST = 30
