package net.prototux.aare.ui

import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.permissions.Capability
import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.DashLayoutStore
import net.prototux.aare.ui.car.RailWidget
import net.prototux.aare.ui.car.RailWidgetsEditor
import net.prototux.aare.ui.car.StyleChoices
import net.prototux.aare.ui.car.styleSwatch
import net.prototux.aare.ui.home.CarPicture
import net.prototux.aare.ui.home.HomeCar
import net.prototux.aare.ui.home.homeCars
import net.prototux.aare.ui.theme.CarTextSize

@Composable
internal fun CarScreenSettings(settings: Settings, refresh: Int, openDashboard: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        LookSection(settings)
        Rows { SettingsRow(Page.DASHBOARD.icon, stringResource(Page.DASHBOARD.titleRes), stringResource(R.string.dash_page_subtitle), openDashboard) }
        CustomizeSection(settings)
        DrivingSection(settings)
        PhoneScreenSection(settings, refresh)
    }
}

/**
 * The car's screen as these settings draw it, for the car connected last. It stays above the page, so that a change is
 * seen where it is made.
 */
@Composable
internal fun DisplayPicture(settings: Settings) {
    val ctx = LocalContext.current
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(settings) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> changes++ }
        settings.registerListener(listener)
        onDispose { settings.unregisterListener(listener) }
    }
    val car = remember {
        val cars = homeCars(settings.cars.knownCars, DashLayoutStore.fromJson(settings.dashboard.dashboardLayouts))
        val last = lastCar(settings, KnownHeadUnits(ctx))
        cars.firstOrNull { it.name == last?.trim() } ?: HomeCar("", null)
    }
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        CarPicture(car, settings, changes, 190.dp, Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(listOf(car.name, stringResource(R.string.look_picture_hint)).filter { it.isNotEmpty() }.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LookSection(settings: Settings) {
    var theme by remember { mutableStateOf(settings.look.carTheme) }
    var nightSource by remember { mutableStateOf(settings.look.nightSource) }
    var themeId by remember { mutableStateOf(settings.look.carThemeId) }
    var layoutId by remember { mutableStateOf(settings.look.carLayoutId) }
    var accent by remember { mutableStateOf(settings.look.carAccent) }
    var textSize by remember { mutableStateOf(settings.look.carTextSize) }
    var controlSize by remember { mutableStateOf(settings.look.carControlSize) }
    Section(stringResource(R.string.setup_section_look)) {
        StyleChoices(
            themeId, layoutId, accent,
            choice = { title, options, selected, onSelect -> Choices(title, options, selected, onSelect) },
            onChange = { t, l -> themeId = t; layoutId = l; settings.look.carThemeId = t; settings.look.carLayoutId = l },
            onAccent = { accent = it; settings.look.carAccent = it },
            select = { title, options, selected, onSelect -> Select(title, options, selected, ::styleSwatch, onSelect) },
        )
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.setup_choice_colors), listOf(LookPrefs.THEME_AUTO to stringResource(R.string.setup_choice_colors_auto), LookPrefs.THEME_DARK to stringResource(R.string.setup_choice_dark), LookPrefs.THEME_LIGHT to stringResource(R.string.setup_choice_light)), theme) {
            theme = it; settings.look.carTheme = it
        }
        // Only matters with "Car's day/night": a fixed theme has no night mode to source.
        if (theme == LookPrefs.THEME_AUTO) {
            Spacer(Modifier.height(12.dp))
            Choices(stringResource(R.string.setup_choice_night_source), nightSources(), nightSource) { nightSource = it; settings.look.nightSource = it }
        }
        Spacer(Modifier.height(12.dp))
        val sizeOptions = listOf(
            CarTextSize.SMALLEST.id to stringResource(R.string.setup_choice_size_smallest),
            CarTextSize.SMALLER.id to stringResource(R.string.setup_choice_size_smaller),
            CarTextSize.DEFAULT.id to stringResource(R.string.setup_choice_size_default),
            CarTextSize.LARGER.id to stringResource(R.string.setup_choice_size_larger),
            CarTextSize.LARGEST.id to stringResource(R.string.setup_choice_size_largest),
        )
        // Text and control size are independent settings (one changes the font scale, the
        // other CarDimens' touch targets), so a user who needs only one doesn't grow both.
        Select(stringResource(R.string.setup_choice_text_size), sizeOptions, textSize) { textSize = it; settings.look.carTextSize = it }
        Spacer(Modifier.height(12.dp))
        Select(stringResource(R.string.setup_choice_control_size), sizeOptions, controlSize) { controlSize = it; settings.look.carControlSize = it }
    }
}

/** Where night mode can come from, for every car here and for one on its page. */
@Composable
internal fun nightSources(): List<Pair<String, String>> = listOf(
    LookPrefs.NIGHT_SOURCE_CAR to stringResource(R.string.setup_choice_night_source_car),
    LookPrefs.NIGHT_SOURCE_LIGHT_SENSOR to stringResource(R.string.setup_choice_night_source_light_sensor),
    LookPrefs.NIGHT_SOURCE_SUNSET to stringResource(R.string.setup_choice_night_source_sunset),
)

/** What the bar, the app list and the split screen do: folded, since most never change it. */
@Composable
private fun CustomizeSection(settings: Settings) {
    var rail by remember { mutableStateOf(settings.bar.railPosition) }
    var chrome by remember { mutableStateOf(settings.look.carChrome) }
    var darkBar by remember { mutableStateOf(settings.bar.darkBar) }
    var hideBar by remember { mutableStateOf(settings.bar.hideBar) }
    var splitScreen by remember { mutableStateOf(settings.look.splitScreen) }
    var railWidgets by remember { mutableStateOf(RailWidget.parse(settings.bar.railWidgets)) }
    var appList by remember { mutableStateOf(settings.apps.appListStyle) }
    var appLook by remember { mutableStateOf(net.prototux.aare.ui.car.AppListLook.parse(settings.apps.appListLook)) }
    Folded(stringResource(R.string.look_customize), stringResource(R.string.look_customize_line), CUSTOMIZE) {
        Select(stringResource(R.string.setup_choice_bar), listOf(BarPrefs.RAIL_AUTO to stringResource(R.string.setup_choice_bar_auto), BarPrefs.RAIL_LEFT to stringResource(R.string.setup_choice_left), BarPrefs.RAIL_RIGHT to stringResource(R.string.setup_choice_right), BarPrefs.RAIL_BOTTOM to stringResource(R.string.setup_choice_bottom)), rail) {
            rail = it; settings.bar.railPosition = it
        }
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.app_list_style_title), listOf(net.prototux.aare.ui.car.AppListStyle.GRID.id to stringResource(R.string.app_list_style_grid), net.prototux.aare.ui.car.AppListStyle.LIST.id to stringResource(R.string.app_list_style_list)), appList) {
            appList = it; settings.apps.appListStyle = it
        }
        Text(stringResource(R.string.app_list_style_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (appList == net.prototux.aare.ui.car.AppListStyle.LIST.id) {
            Spacer(Modifier.height(12.dp))
            net.prototux.aare.ui.car.AppListLookChoices(appLook, parts = true, { title, options, selected, onSelect -> Select(title, options, selected, ::styleSwatch, onSelect) }) {
                appLook = it; settings.apps.appListLook = it.id
            }
            Text(stringResource(R.string.app_list_look_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Choices(stringResource(R.string.setup_choice_status_items), listOf(LookPrefs.CHROME_AUTO to stringResource(R.string.setup_choice_status_items_auto), LookPrefs.CHROME_SHOW to stringResource(R.string.setup_choice_status_items_show), LookPrefs.CHROME_HIDE to stringResource(R.string.setup_choice_status_items_hide)), chrome) {
            chrome = it; settings.look.carChrome = it
        }
        Text(stringResource(R.string.setup_hint_status_items), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Toggle(stringResource(R.string.setup_toggle_dark_bar_title), stringResource(R.string.setup_toggle_dark_bar_subtitle), darkBar) { darkBar = it; settings.bar.darkBar = it }
        Toggle(stringResource(R.string.setup_toggle_hide_bar_title), stringResource(R.string.setup_toggle_hide_bar_subtitle), hideBar) { hideBar = it; settings.bar.hideBar = it }
        Toggle(stringResource(R.string.setup_toggle_split_screen_title), stringResource(R.string.setup_toggle_split_screen_subtitle), splitScreen) {
            splitScreen = it; settings.look.splitScreen = it
        }
        Spacer(Modifier.height(12.dp))
        RailWidgetsEditor(railWidgets, 48.dp) { railWidgets = it; settings.bar.railWidgets = it.map(RailWidget::id) }
    }
}

/** What is folded under *Customize*: a search for one of them opens it. */
private val CUSTOMIZE = listOf(
    R.string.setup_choice_bar, R.string.app_list_style_title, R.string.setup_choice_status_items, R.string.setup_toggle_dark_bar_title,
    R.string.setup_toggle_hide_bar_title, R.string.setup_toggle_split_screen_title,
)

@Composable
private fun DrivingSection(settings: Settings) {
    var passenger by remember { mutableStateOf(settings.driving.ignoreDriving) }
    Section(stringResource(R.string.setup_section_driving)) {
        Toggle(stringResource(R.string.setup_toggle_passenger_title), stringResource(R.string.setup_toggle_passenger_subtitle), passenger, warns = true) {
            passenger = it; settings.driving.ignoreDriving = it
        }
    }
}

@Composable
private fun PhoneScreenSection(settings: Settings, refresh: Int) {
    val ctx = LocalContext.current
    var phoneScreen by remember { mutableStateOf(settings.apps.phoneScreen) }
    @Suppress("UNUSED_EXPRESSION") refresh
    val touch = Capability.ACCESSIBILITY_TOUCH.granted(ctx)
    Section(stringResource(R.string.phone_section_title)) {
        Toggle(stringResource(R.string.phone_toggle_enable_title), stringResource(R.string.phone_toggle_enable_subtitle), phoneScreen) {
            phoneScreen = it; settings.apps.phoneScreen = it
        }
        if (phoneScreen) {
            Check(stringResource(R.string.phone_check_touch_title), stringResource(R.string.phone_check_touch_subtitle), touch) {
                ctx.openFix(Capability.ACCESSIBILITY_TOUCH)
            }
            Text(stringResource(R.string.phone_hint_touch_capture),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
