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
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarStyle
import net.prototux.aare.ui.car.CarStyles
import net.prototux.aare.ui.car.accentOptions
import net.prototux.aare.ui.car.label
import net.prototux.aare.ui.car.style
import net.prototux.aare.ui.car.styleSwatch
import net.prototux.aare.ui.home.CarPicture
import net.prototux.aare.ui.home.nightFor
import net.prototux.aare.ui.home.rememberPictureParts
import net.prototux.aare.ui.theme.CarAccents
import net.prototux.aare.ui.theme.CarThemes
import net.prototux.aare.ui.theme.label

/**
 * Every theme as the car's own screen in it. One tap uses it, in the car too; what a theme lets change is one level
 * below, in [ThemeDetails].
 */
@Composable
internal fun ThemePage(settings: Settings, openDetails: () -> Unit) {
    var used by remember { mutableStateOf(settings.look.style) }
    val dark = isSystemInDarkTheme()
    var night by rememberSaveable { mutableStateOf(nightFor(settings, dark)) }
    val undo = LocalUndoOffer.current
    val replaced = stringResource(R.string.theme_mix_replaced)
    val use = { new: CarStyle ->
        val before = used
        used = new
        settings.look.style = new
        // A theme on another layout has no picture to come back by.
        if (before !in CarStyles.all && new != before) undo?.show(replaced) { used = before; settings.look.style = before }
    }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (used !in CarStyles.all) {
            Heading(stringResource(R.string.theme_yours))
            Themes(listOf(used), used, night, settings, use)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading(stringResource(R.string.theme_built_in), Modifier.weight(1f))
            IconButton(onClick = { night = !night }) {
                Icon(if (night) Icons.Rounded.DarkMode else Icons.Rounded.LightMode,
                    stringResource(if (night) R.string.theme_pictures_by_day else R.string.theme_pictures_by_night))
            }
        }
        Themes(CarStyles.shownFirst, used, night, settings, use)
        Rows {
            SettingsRow(Page.THEME_DETAILS.icon, stringResource(R.string.theme_customize, CarThemes.byId(used.themeId).label()),
                "${stringResource(R.string.setup_choice_accent)} · ${stringResource(R.string.setup_choice_layout)}", openDetails)
        }
        val older = CarStyles.shownLast
        Folded(stringResource(R.string.theme_older), older.firstOrNull { it == used }?.label() ?: stringResource(R.string.theme_older_line), listOf(R.string.theme_older)) {
            Themes(older, used, night, settings, use)
        }
    }
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 4.dp).spotlight(text), style = MaterialTheme.typography.titleMedium)
}

/** The pictures of [styles], two in a row. */
@Composable
private fun Themes(styles: List<CarStyle>, used: CarStyle, night: Boolean, settings: Settings, use: (CarStyle) -> Unit) {
    val car = rememberLastCar(settings)
    val parts = rememberPictureParts(settings, 0)
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        styles.chunked(2).forEachIndexed { row, pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEachIndexed { i, style ->
                    Tile(style.label(), style == used, Modifier.weight(1f), { use(style) }) {
                        CarPicture(car, settings, 0, PICTURE, Modifier.fillMaxWidth().height(PICTURE), parts, style, night, turn = (row * 2 + i) * 2)
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Tile(name: String, used: Boolean, modifier: Modifier, onUse: () -> Unit, picture: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Box(modifier.clip(shape).background(scheme.surfaceContainer).then(if (used) Modifier.border(2.dp, scheme.primary, shape) else Modifier)) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            picture()
            Row(Modifier.padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (used) Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = scheme.primary)
            }
        }
        // Over the picture, so that nothing in it gets the touch.
        Box(Modifier.matchParentSize().selectable(used, role = Role.RadioButton, onClick = onUse).semantics { contentDescription = name })
    }
}

/** What the theme in use lets change. The picture above shows it at once. */
@Composable
internal fun ThemeDetails(settings: Settings) {
    var style by remember { mutableStateOf(settings.look.style) }
    var accent by remember { mutableStateOf(settings.look.carAccent) }
    val set = { s: CarStyle, a: String -> style = s; accent = a; settings.look.style = s; settings.look.carAccent = a }
    val own = CarStyles.of(style.themeId)
    val undo = LocalUndoOffer.current
    val reset = stringResource(R.string.theme_reset)
    Section(CarThemes.byId(style.themeId).label()) {
        SettingText(stringResource(CarThemes.byId(style.themeId).aboutRes))
        Spacer(Modifier.height(16.dp))
        Select(stringResource(R.string.setup_choice_accent), accentOptions(), accent, ::styleSwatch) { set(style, it) }
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.setup_choice_layout), CarLayout.entries.map { it.id to stringResource(it.labelRes) }, style.layout.id) {
            set(style.copy(layout = CarLayout.byId(it)), accent)
        }
        if (style != own || accent != CarAccents.THEME) OutlinedButton(onClick = {
            val (oldStyle, oldAccent) = style to accent
            set(own, CarAccents.THEME)
            undo?.show(reset) { set(oldStyle, oldAccent) }
        }, modifier = Modifier.padding(top = 12.dp)) { Text(reset) }
    }
}

private val PICTURE = 96.dp
