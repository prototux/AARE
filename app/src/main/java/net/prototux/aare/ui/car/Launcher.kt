package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.host.templates.CarKeyboard
import net.prototux.aare.host.templates.CarTextField
import net.prototux.aare.host.templates.KeyboardMode
import net.prototux.aare.host.templates.KeyboardSink
import net.prototux.aare.host.templates.titleText
import net.prototux.aare.ui.theme.AppsForm
import net.prototux.aare.ui.theme.LocalCarSkin

/** The launcher's search box: apps matching [query] by label, case-insensitive; all of them when blank. */
internal fun filterLauncherApps(apps: List<CarAppEntry>, query: String): List<CarAppEntry> =
    if (query.isBlank()) apps else apps.filter { it.label.contains(query, ignoreCase = true) }

@Composable
internal fun Launcher(state: CarUiState, actions: CarActions, modifier: Modifier) = AppListBackdrop(state, modifier) { LauncherContent(state, actions, it) }

@Composable
private fun LauncherContent(state: CarUiState, actions: CarActions, modifier: Modifier) {
    var query by remember { mutableStateOf("") }
    var keyboardWanted by remember { mutableStateOf(false) }
    val keyboard = keyboardWanted && !state.drivingRestricted
    // The keyboard is parked-only, like every other car keyboard (SearchTemplateView): driving
    // starting mid-search hides it, but the typed filter stays so results don't jump as it closes.
    LaunchedEffect(state.drivingRestricted) { if (state.drivingRestricted) keyboardWanted = false }
    val apps = filterLauncherApps(state.launcherApps, query)
    // The list has the whole screen, and the search a button in its corner until it's used.
    if (state.appListStyle == AppListStyle.LIST && query.isEmpty() && !keyboard) {
        Box(modifier) {
            AppList(apps, state.appListLook, actions::openApp, onBack = if (launcherHasBack(state.layout)) actions::goHome else null)
            if (!state.drivingRestricted) Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                RoundIcon(Icons.Rounded.Search, stringResource(R.string.launcher_search_hint), filled = false) { keyboardWanted = true }
            }
        }
        return
    }
    Column(modifier) {
        CarTextField(
            value = query,
            hint = stringResource(R.string.launcher_search_hint),
            editing = keyboard,
            onFocus = { if (!state.drivingRestricted) keyboardWanted = true },
            onClear = { query = "" },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            leadingIcon = Icons.Rounded.Search,
        )
        if (keyboard) {
            val sink = remember {
                object : KeyboardSink {
                    override fun type(text: String) { query += text }
                    override fun backspace() { if (query.isNotEmpty()) query = query.dropLast(1) }
                    override fun submit() { keyboardWanted = false }
                    override fun hide() { keyboardWanted = false }
                }
            }
            CarKeyboard(KeyboardMode.Text, sink, Icons.Rounded.Search)
        }
        if (state.appListStyle == AppListStyle.LIST) {
            AppList(apps, state.appListLook, actions::openApp, Modifier.weight(1f))
            return@Column
        }
        val look = LocalCarSkin.current.apps
        if (look.form == AppsForm.PAGES) {
            AppPages(apps, actions::openApp, Modifier.weight(1f).fillMaxWidth())
            return@Column
        }
        if (customGrid(look)) {
            ThemedAppGrid(apps, state.driverOnRight, actions::openApp, Modifier.weight(1f).fillMaxWidth())
            return@Column
        }
        val capitals = LocalCarSkin.current.capitals
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (apps.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(stringResource(R.string.common_no_items), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            // Already in the user's order (CarRuntime.applyApps).
            items(apps, key = { it.id }) { app ->
                Column(
                    Modifier.clip(MaterialTheme.shapes.medium).carClickable(MaterialTheme.shapes.medium) { actions.openApp(app) }.padding(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AppIcon(app, 80)
                    Spacer(Modifier.height(10.dp))
                    Text(titleText(app.label, capitals), style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
