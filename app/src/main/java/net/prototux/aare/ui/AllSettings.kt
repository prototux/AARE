package net.prototux.aare.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings

/**
 * Every settings page, in groups, or what the search finds in them. [open] gets the page and, for a search result, the
 * title of the setting to show there. [query] is kept by the caller, so that Back from a result leads to the results.
 */
@Composable
internal fun AllSettings(settings: Settings, query: String, onQuery: (String) -> Unit, open: (Page, String?) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SearchField(query, onQuery)
        if (query.isNotBlank()) Found(query) { page, setting -> keyboard?.hide(); open(page, setting) }
        else for (group in PageGroup.entries) {
            Text(stringResource(group.titleRes), Modifier.padding(start = 18.dp, top = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Rows {
                for (p in Page.entries.filter { it.group == group }) {
                    val line = if (p == Page.CONNECT_AS) stringResource(settings.link.protocol.title) else p.subtitleRes?.let { stringResource(it) }
                    SettingsRow(p.icon, stringResource(p.titleRes), line) { open(p, null) }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    TextField(
        query, onQuery, Modifier.fillMaxWidth(),
        placeholder = { Text(stringResource(R.string.settings_search)) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = if (query.isEmpty()) null else ({ IconButton({ onQuery("") }) { Icon(Icons.Rounded.Close, stringResource(R.string.common_clear)) } }),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun Found(query: String, open: (Page, String?) -> Unit) {
    val ctx = LocalContext.current
    // The titles in the phone's language, read again when it changes.
    val language = LocalConfiguration.current
    val pages = remember(language) { Page.entries.associateWith { ctx.getString(it.titleRes) } }
    val settings = remember(language) {
        SettingsIndex.titles.flatMap { (p, titles) -> titles.map { SettingHit(p, ctx.getString(it)) } } +
            PROBLEMS.map { SettingHit(Page.FIX, ctx.getString(it.title)) }
    }
    val hits = remember(query, settings) { searchSettings(query, pages, settings) }
    if (hits.isEmpty()) Text(stringResource(R.string.settings_search_nothing, query.trim()), Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    else Rows {
        for (hit in hits) SettingsRow(hit.page.icon, hit.title ?: pages.getValue(hit.page), hit.title?.let { pages.getValue(hit.page) }) { open(hit.page, hit.title) }
    }
}

/** A rounded card of [SettingsRow]s. */
@Composable
internal fun Rows(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer).padding(vertical = 6.dp)) { content() }
}

/** A line that opens something: an icon, what it is, and [line] under it. */
@Composable
internal fun SettingsRow(icon: ImageVector?, title: String, line: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (line != null) Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
