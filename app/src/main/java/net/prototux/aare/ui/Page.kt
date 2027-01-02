package net.prototux.aare.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SettingsRemote
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.ui.graphics.vector.ImageVector
import net.prototux.aare.R

/** The groups of the All settings list, in order. */
internal enum class PageGroup(val titleRes: Int) {
    CONNECTING(R.string.setup_section_connecting),
    IN_THE_CAR(R.string.settings_group_in_the_car),
    HELP(R.string.settings_group_help),
}

/**
 * The settings pages, one per topic: listed in All settings under their [group], or opened from their [parent].
 * What each has on it, for the search, is in [SettingsIndex].
 */
internal enum class Page(
    val titleRes: Int, val subtitleRes: Int?, val icon: ImageVector, val group: PageGroup? = null, val parent: Page? = null,
) {
    CARS(R.string.settings_page_cars_title, R.string.settings_page_cars_subtitle, Icons.Rounded.DirectionsCar, PageGroup.CONNECTING),
    /** What holds for every car. */
    CONNECTION(R.string.settings_page_connection_title, R.string.settings_page_connection_subtitle, Icons.Rounded.Wifi, PageGroup.CONNECTING),
    /** Its line in the list is the choice itself. */
    CONNECT_AS(R.string.connect_as_title, null, Icons.Rounded.Link, PageGroup.CONNECTING),
    CAR_SCREEN(R.string.setup_page_car_screen_title, null, Icons.Rounded.Dashboard, PageGroup.IN_THE_CAR),
    APPS(R.string.setup_page_apps_title, null, Icons.Rounded.Apps, PageGroup.IN_THE_CAR),
    SOUND(R.string.settings_page_sound_title, null, Icons.AutoMirrored.Rounded.VolumeUp, PageGroup.IN_THE_CAR),
    ASSISTANT(R.string.assistant_settings_title, null, Icons.Rounded.Mic, PageGroup.IN_THE_CAR),
    MESSAGES(R.string.settings_page_messages_title, null, Icons.Rounded.Forum, PageGroup.IN_THE_CAR),
    KNOB(R.string.controls_page_title, null, Icons.Rounded.SettingsRemote, PageGroup.IN_THE_CAR),
    SMART_HOME(R.string.settings_page_smart_home_title, null, Icons.Rounded.Home, PageGroup.IN_THE_CAR),
    FIX(R.string.settings_page_fix_title, null, Icons.Rounded.Build, PageGroup.HELP),
    ADVANCED(R.string.setup_page_advanced_title, R.string.settings_page_advanced_subtitle, Icons.Rounded.Tune, PageGroup.HELP),
    ABOUT(R.string.settings_page_about_title, null, Icons.Rounded.Info, PageGroup.HELP),
    /** Its line on Display is the theme in use. */
    THEME(R.string.setup_choice_theme, null, Icons.Rounded.Palette, parent = CAR_SCREEN),
    /** Everything a theme lets change. */
    THEME_DETAILS(R.string.look_customize, null, Icons.Rounded.Tune, parent = THEME),
    THEME_SKIN(R.string.theme_page_skin, R.string.theme_page_skin_line, Icons.Rounded.Brush, parent = THEME_DETAILS),
    THEME_LAYOUT(R.string.setup_choice_layout, R.string.theme_page_layout_line, Icons.Rounded.Dashboard, parent = THEME_DETAILS),
    THEME_OPTIONS(R.string.theme_page_options, R.string.theme_page_options_line, Icons.Rounded.Widgets, parent = THEME_DETAILS),
    DASHBOARD(R.string.setup_section_dashboard, R.string.dash_page_subtitle, Icons.Rounded.Widgets, parent = CAR_SCREEN),
    FACES(R.string.faces_page_title, null, Icons.Rounded.Schedule, parent = DASHBOARD),
    VISUALS(R.string.visuals_title, null, Icons.Rounded.GraphicEq, parent = SOUND),
    /** One car of the list: its title is the car's name. */
    CAR(R.string.settings_page_cars_title, null, Icons.Rounded.DirectionsCar, parent = CARS),
    CAR_DATA(R.string.setup_page_car_data_title, R.string.setup_page_car_data_subtitle, Icons.Rounded.Speed, parent = CONNECTION),
}
