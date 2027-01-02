package net.prototux.aare.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.ui.car.CarLayout
import net.prototux.aare.ui.car.CarStyles
import net.prototux.aare.ui.car.accentOptions
import net.prototux.aare.ui.car.style
import net.prototux.aare.ui.car.styleSwatch
import net.prototux.aare.ui.home.CarPicture
import net.prototux.aare.ui.theme.FontFace
import net.prototux.aare.ui.theme.IconShape
import net.prototux.aare.ui.theme.OwnTheme
import net.prototux.aare.ui.theme.ThemeStore
import net.prototux.aare.ui.theme.freeName
import net.prototux.aare.ui.theme.label

/** The pages that change the theme in use, as the theme page lists them: each with what is on it. */
private val PARTS = listOf(
    Page.THEME_SKIN to R.string.theme_page_skin_line, Page.THEME_LAYOUT to R.string.theme_page_layout_line, Page.THEME_OPTIONS to R.string.theme_page_options_line,
)

/** The car's screen in the theme these pages change: a car with a theme of its own shows another one. */
@Composable
internal fun ThemePicture(settings: Settings) {
    val theme = rememberThemeInUse(settings)
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CarPicture(rememberLastCar(settings), settings, 0, 190.dp, Modifier.fillMaxWidth(), style = theme.style)
        Spacer(Modifier.height(6.dp))
        Text("${theme.spec.label()} · ${stringResource(R.string.look_picture_hint)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** What the theme in use is, what can be changed in it, and what can be done with an own one. */
@Composable
internal fun ThemeDetails(settings: Settings, open: (Page) -> Unit) {
    val theme = rememberThemeInUse(settings)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Section(theme.spec.label()) {
            if (theme.own == null) BuiltInText(settings, theme) else OwnText(theme.own, theme.base.label())
        }
        Rows {
            for ((page, line) in PARTS) SettingsRow(page.icon, stringResource(page.titleRes), stringResource(line)) { open(page) }
        }
        theme.own?.let { OwnThemeRows(it) }
    }
}

@Composable
private fun BuiltInText(settings: Settings, theme: ThemeInUse) {
    val own by ThemeStore.own.collectAsState()
    SettingText(stringResource(theme.base.aboutRes))
    Spacer(Modifier.height(8.dp))
    SettingText(stringResource(R.string.theme_stays, freeName(stringResource(R.string.theme_my_copy, theme.base.label()), own.map { it.file.name })))
    own.lastOrNull { it.original == null && it.file.base == theme.base.id }?.let { copy ->
        TextButton(onClick = { settings.look.style = copy.style }) { Text(stringResource(R.string.theme_use_instead, copy.file.name)) }
    }
}

@Composable
private fun OwnText(theme: OwnTheme, base: String) {
    val changes = theme.file.changesFrom(theme.start)
    val text = if (theme.original == null) R.plurals.theme_copy_of else R.plurals.theme_from_file
    SettingText(pluralStringResource(text, changes, changes, base))
    val made = listOfNotNull(theme.file.author.takeIf { it.isNotBlank() }?.let { stringResource(R.string.theme_made_by, it) },
        theme.file.licence.takeIf { it.isNotBlank() }?.let { stringResource(R.string.theme_licence, it) })
    if (made.isNotEmpty()) SettingText(made.joinToString(" · "))
}

/** Colours, letters, icons and background. */
@Composable
internal fun ThemeSkin(settings: Settings) {
    val theme = rememberThemeInUse(settings)
    val edits = rememberThemeEdits()
    Groups(ThemeWords.skin, theme, edits, first = {
        Section(stringResource(R.string.theme_group_colors)) { Spaced { Colors(theme, edits) } }
    }) { group ->
        when (group) {
            R.string.theme_group_text -> Letters(theme, edits)
            R.string.theme_group_icons -> Select(stringResource(R.string.theme_icons_shape),
                listOf(AS_THEME to stringResource(R.string.accent_theme), IconShape.ROUND.id to stringResource(R.string.theme_shape_round),
                    IconShape.ROUNDED.id to stringResource(R.string.theme_shape_rounded), IconShape.SQUARE.id to stringResource(R.string.theme_shape_square)),
                theme.file.iconShape?.id ?: AS_THEME) { id -> edits.change { f, _ -> f.copy(iconShape = IconShape.entries.firstOrNull { it.id == id }) } }
        }
    }
}

@Composable
private fun Colors(theme: ThemeInUse, edits: ThemeEdits) {
    val accent = theme.file.accentId
    Item { Select(stringResource(R.string.setup_choice_accent), accentOptions(accent), accent, ::styleSwatch, edits::accent) }
    // A theme in one colour has nothing else in it.
    if (theme.base.singleColor == null) Item {
        Choices(stringResource(R.string.theme_accent_for), listOf(ONLY to stringResource(R.string.theme_accent_only), EVERYTHING to stringResource(R.string.theme_accent_everything)),
            if (theme.file.oneColor) EVERYTHING else ONLY) { edits.change { f, start -> f.inOneColor(it == EVERYTHING, start) } }
    }
}

@Composable
private fun Letters(theme: ThemeInUse, edits: ThemeEdits) {
    Item {
        Select(stringResource(R.string.theme_font), listOf(AS_THEME to stringResource(R.string.accent_theme)) + FontFace.entries.map { it.id to stringResource(it.nameRes) },
            theme.file.font?.id ?: AS_THEME) { id -> edits.change { f, _ -> f.copy(font = FontFace.entries.firstOrNull { it.id == id }) } }
    }
    Flag(stringResource(R.string.theme_italic), theme.file.italic ?: theme.base.font.italic) { on -> edits.change { f, _ -> f.copy(italic = on.takeIf { it != theme.base.font.italic }) } }
}

private val FontFace.nameRes: Int get() = when (this) {
    FontFace.SYSTEM -> R.string.theme_font_system
    FontFace.ROUND -> R.string.theme_font_round
    FontFace.NEUTRAL -> R.string.theme_font_neutral
    FontFace.CONDENSED -> R.string.theme_font_narrow
    FontFace.MONO -> R.string.theme_font_typewriter
}

/** The bar, the map, the home screen and the app list. */
@Composable
internal fun ThemeLayoutPage(settings: Settings) {
    val theme = rememberThemeInUse(settings)
    val edits = rememberThemeEdits()
    Groups(ThemeWords.layout, theme, edits) { group ->
        when (group) {
            R.string.theme_group_bar -> if (settings.bar.railPosition != BarPrefs.RAIL_AUTO) SettingText(stringResource(R.string.theme_bar_place_own))
            R.string.theme_group_map -> Item {
                Choices(stringResource(R.string.theme_home), CarLayout.entries.map { it.id to stringResource(it.homeRes) }, theme.file.layout.id) { id ->
                    edits.change { f, _ -> f.copy(home = CarLayout.byId(id).takeIf { it != CarStyles.of(f.base).layout }) }
                }
            }
        }
    }
}

private val CarLayout.homeRes: Int get() = when (this) {
    CarLayout.TASKBAR -> R.string.theme_home_cards
    CarLayout.DOCK -> R.string.theme_home_pages
    CarLayout.CLASSIC -> R.string.setup_layout_classic
}

/** Cards, music, route, messages and movement. */
@Composable
internal fun ThemeOptions(settings: Settings) {
    val theme = rememberThemeInUse(settings)
    val edits = rememberThemeEdits()
    Groups(ThemeWords.options, theme, edits) { group ->
        if (group == R.string.theme_group_cards) Item {
            val sizes = listOf(R.string.accent_theme to null, R.string.theme_none to 0, R.string.theme_corners_small to 10, R.string.theme_corners_large to 26)
            // A file can have any size: then the closest one.
            val now = theme.file.corners?.let { c -> sizes.drop(1).minBy { kotlin.math.abs(it.second!! - c) } } ?: sizes[0]
            Select(stringResource(R.string.theme_corners), sizes.mapIndexed { i, (text, _) -> i.toString() to stringResource(text) }, sizes.indexOf(now).toString()) { picked ->
                edits.change { f, _ -> f.copy(corners = sizes[picked.toInt()].second) }
            }
        }
    }
}

/** What no [SkinWords] is about, by its title, for the search. */
internal val MORE_SKIN = listOf(R.string.theme_group_colors, R.string.setup_choice_accent, R.string.theme_accent_for, R.string.theme_font, R.string.theme_italic, R.string.theme_icons_shape)
internal val MORE_LAYOUT = listOf(R.string.theme_home)
internal val MORE_OPTIONS = listOf(R.string.theme_corners)

/** A section for each of [groups], after [first]; [more] comes first in the one with that title. */
@Composable
private fun Groups(groups: List<WordGroup>, theme: ThemeInUse, edits: ThemeEdits, first: @Composable () -> Unit = {}, more: @Composable (group: Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        first()
        for (group in groups) Section(stringResource(group.title)) {
            Spaced {
                more(group.title)
                for (words in group.words) SkinRow(words, theme, edits)
            }
        }
    }
}

/** One choice of the theme: a switch, segments, or a list when there are more than three. */
@Composable
private fun <T : Any> SkinRow(words: SkinWords<T>, theme: ThemeInUse, edits: ThemeEdits) {
    val now = words.key.get(theme.spec.skin)
    val title = stringResource(words.title)
    fun set(value: T) = edits.change { f, _ -> f.with(words.key, value) }
    if (words.choices.isEmpty()) {
        // Only switches have no words: see ThemeWordsTest.
        @Suppress("UNCHECKED_CAST")
        Flag(title, now as Boolean) { set(it as T) }
        return
    }
    val options = words.choices.mapIndexed { i, w -> i.toString() to stringResource(w.text, w.number) }
    val pick = { i: String -> set(words.choices[i.toInt()].value) }
    Item {
        if (options.size <= 3) Choices(title, options, words.indexOf(now).toString(), pick)
        else Select(title, options, words.indexOf(now).toString(), onSelect = pick)
    }
}

@Composable
private fun Spaced(content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { content() }

@Composable
private fun Item(content: @Composable () -> Unit) = Column { content() }

@Composable
private fun Flag(title: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().spotlight(title).toggleable(on, role = Role.Switch, onValueChange = onChange), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = on, onCheckedChange = null)
    }
}

/** A choice left as the theme has it. */
private const val AS_THEME = "theme"
private const val ONLY = "only"
private const val EVERYTHING = "everything"
