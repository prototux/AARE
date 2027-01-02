package net.prototux.aare.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.ui.car.CarStyle
import net.prototux.aare.ui.car.CarStyles
import net.prototux.aare.ui.car.label
import net.prototux.aare.ui.car.style
import net.prototux.aare.ui.home.CarPicture
import net.prototux.aare.ui.home.nightFor
import net.prototux.aare.ui.home.rememberPictureParts
import net.prototux.aare.ui.theme.OwnTheme
import net.prototux.aare.ui.theme.ThemeStore
import net.prototux.aare.ui.theme.label

/**
 * Every theme as the car's own screen in it: the user's own, then the built-in ones. One tap uses it, in the car too; what
 * a theme lets change is one level below, in [ThemeDetails].
 */
@Composable
internal fun ThemePage(settings: Settings, openDetails: () -> Unit) {
    val inUse = rememberThemeInUse(settings)
    var file by rememberSaveable(stateSaver = OpenedFile.Saver) { mutableStateOf<OpenedFile?>(null) }
    val refused = file?.takeIf { it.refused != null }
    if (refused != null) {
        RefusedFile(refused, inUse.spec.label()) { file = null }
        return
    }
    val own by ThemeStore.own.collectAsState()
    val dark = isSystemInDarkTheme()
    var night by rememberSaveable { mutableStateOf(nightFor(settings, dark)) }
    val act = rememberThemeActions()
    val grid = ThemeGrid(settings, inUse.style, night, act)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ThemeNoticeCard(settings)
        file?.ignored?.let { names -> Section(file?.name) { SettingText(stringResource(R.string.theme_ignored, names)) } }
        // A layout or an accent that there was no room on the phone to keep as a theme (ThemeStore) is listed as it is.
        val yours = own.map { it.style } + listOfNotNull(inUse.style.takeIf { inUse.own == null && it !in CarStyles.all })
        if (yours.isNotEmpty()) {
            Heading(stringResource(R.string.theme_yours))
            Themes(yours, grid)
        }
        BrokenThemes()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(stringResource(R.string.theme_built_in), Modifier.weight(1f))
            IconButton(onClick = { night = !night }) {
                Icon(if (night) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                    stringResource(if (night) R.string.theme_pictures_by_day else R.string.theme_pictures_by_night))
            }
        }
        Themes(CarStyles.shownFirst, grid)
        Rows {
            SettingsRow(Page.THEME_DETAILS.icon, stringResource(R.string.theme_customize, inUse.spec.label()),
                listOf(R.string.theme_page_skin, R.string.setup_choice_layout, R.string.theme_page_options).map { stringResource(it) }.joinToString(" · "), openDetails)
        }
        val older = CarStyles.shownLast
        Folded(stringResource(R.string.theme_older), older.firstOrNull { it == inUse.style }?.label() ?: stringResource(R.string.theme_older_line), listOf(R.string.theme_older)) {
            Themes(older, grid)
        }
        OpenThemeRow { file = it }
    }
}

/** What every picture on the page needs. */
private class ThemeGrid(val settings: Settings, val used: CarStyle, val night: Boolean, val act: (ThemeAction, OwnTheme) -> Unit)

/** Own themes whose file can't be read any more: nothing to show of them, but why, and a way to be rid of them. */
@Composable
private fun BrokenThemes() {
    val broken by ThemeStore.broken.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    for (theme in broken) Section(theme.name.ifEmpty { theme.id }) {
        SettingText(stringResource(R.string.theme_broken, theme.reason))
        TextButton(onClick = { scope.launch { ThemeStore.deleteBroken(context, theme.id) } }) { Text(stringResource(R.string.home_delete)) }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 4.dp).spotlight(text), style = MaterialTheme.typography.titleMedium)
}

/** The pictures of [styles], two in a row. */
@Composable
private fun Themes(styles: List<CarStyle>, grid: ThemeGrid) {
    val settings = grid.settings
    val car = rememberLastCar(settings)
    val parts = rememberPictureParts(settings, 0)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        styles.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { i, style ->
                    val own = ThemeStore.find(style.themeId)
                    val menu: (@Composable (Modifier) -> Unit)? = if (own == null) null else ({ at -> ThemeMenu(own, grid.act, at) })
                    Tile(style.label(), style == grid.used, Modifier.weight(1f), { settings.look.style = style }, menu) {
                        CarPicture(car, settings, 0, PICTURE, Modifier.fillMaxWidth().height(PICTURE), parts, style, grid.night, turn = (row * 2 + i) * 2)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Tile(name: String, used: Boolean, modifier: Modifier, onUse: () -> Unit, menu: (@Composable (Modifier) -> Unit)?, picture: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Box(modifier.clip(shape).background(scheme.surfaceContainer).then(if (used) Modifier.border(2.dp, scheme.primary, shape) else Modifier)) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            picture()
            Row(Modifier.padding(start = 4.dp, end = if (menu == null) 4.dp else 40.dp).heightIn(min = if (menu == null) 0.dp else 32.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (used) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = scheme.primary)
            }
        }
        // Over the picture, so that nothing in it gets the touch.
        Box(Modifier.matchParentSize().selectable(used, role = Role.RadioButton, onClick = onUse).semantics { contentDescription = name })
        menu?.invoke(Modifier.align(Alignment.BottomEnd))
    }
}

private val PICTURE = 96.dp
