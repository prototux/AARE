package net.prototux.aare.ui.car

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.faces.FaceStore
import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.theme.LocalCarDimens

/** What may change on the move: messages, sound, and Passenger mode as far as [passengerSwitchable] lets it. */
@Composable
internal fun DrivingSection(settings: Settings, drivingRestricted: Boolean, onVisuals: () -> Unit) {
    var banners by remember { mutableStateOf(settings.messages.messageBanners) }
    var aloud by remember { mutableStateOf(settings.messages.readMessagesAloud) }
    var audio by remember { mutableStateOf(settings.sound.carAudio) }
    var passenger by remember { mutableStateOf(settings.driving.ignoreDriving) }
    SettingsCard(spacing = 0.dp) {
        SwitchRow(stringResource(R.string.setup_switch_message_notifications), banners) { banners = it; settings.messages.messageBanners = it }
        HorizontalDivider()
        SwitchRow(stringResource(R.string.msg_toggle_read_aloud_title), aloud) { aloud = it; settings.messages.readMessagesAloud = it }
        HorizontalDivider()
        SwitchRow(stringResource(R.string.setup_switch_audio_next_connection), audio) { audio = it; settings.sound.carAudio = it }
        HorizontalDivider()
        val allowed = passengerSwitchable(passenger, drivingRestricted)
        SwitchRow(stringResource(R.string.setup_toggle_passenger_title), passenger, enabled = allowed,
            hint = stringResource(if (allowed) R.string.car_settings_passenger_hint else R.string.car_settings_passenger_parked)) {
            passenger = it; settings.driving.ignoreDriving = it
        }
        HorizontalDivider()
        EntryRow(stringResource(R.string.visuals_title), when {
            drivingRestricted -> stringResource(R.string.dash_layout_personalize_parked)
            !settings.visualizer.visualizerAnywhere -> stringResource(R.string.visuals_entry_off)
            else -> stringResource(R.string.visuals_entry_on, stringResource(R.string.visualizer_toggle_title))
        }, enabled = !drivingRestricted, onClick = onVisuals)
    }
}

/** How the car screen looks: colors, bar, style, app list. */
@Composable
internal fun LookSection(settings: Settings) = SettingsCard {
    var theme by remember { mutableStateOf(settings.look.carTheme) }
    var rail by remember { mutableStateOf(settings.bar.railPosition) }
    var themeId by remember { mutableStateOf(settings.look.carThemeId) }
    var layoutId by remember { mutableStateOf(settings.look.carLayoutId) }
    var accent by remember { mutableStateOf(settings.look.carAccent) }
    var darkBar by remember { mutableStateOf(settings.bar.darkBar) }
    var hideBar by remember { mutableStateOf(settings.bar.hideBar) }
    var railWidgets by remember { mutableStateOf(RailWidget.parse(settings.bar.railWidgets)) }
    var railButtons by remember { mutableStateOf(RailEndButton.parse(settings.bar.railButtons)) }
    var appList by remember { mutableStateOf(settings.apps.appListStyle) }
    var appLook by remember { mutableStateOf(AppListLook.parse(settings.apps.appListLook)) }
    Choice(stringResource(R.string.setup_choice_colors), listOf(LookPrefs.THEME_AUTO to stringResource(R.string.setup_choice_colors_auto), LookPrefs.THEME_DARK to stringResource(R.string.setup_choice_dark), LookPrefs.THEME_LIGHT to stringResource(R.string.setup_choice_light)), theme) {
        theme = it; settings.look.carTheme = it
    }
    CarSelect(stringResource(R.string.setup_choice_bar), listOf(BarPrefs.RAIL_AUTO to stringResource(R.string.setup_choice_bar_auto), BarPrefs.RAIL_LEFT to stringResource(R.string.setup_choice_left), BarPrefs.RAIL_RIGHT to stringResource(R.string.setup_choice_right), BarPrefs.RAIL_BOTTOM to stringResource(R.string.setup_choice_bottom)), rail) {
        rail = it; settings.bar.railPosition = it
    }
    // These bring their own spacing.
    Column {
        StyleChoices(
            themeId, layoutId, accent,
            choice = { title, options, selected, onSelect -> Choice(title, options, selected, onSelect) },
            select = { title, options, selected, onSelect -> CarSelect(title, options, selected, ::styleSwatch, onSelect) },
            onChange = { t, l -> themeId = t; layoutId = l; settings.look.carThemeId = t; settings.look.carLayoutId = l },
            onAccent = { accent = it; settings.look.carAccent = it },
        )
    }
    Choice(stringResource(R.string.app_list_style_title), listOf(AppListStyle.GRID.id to stringResource(R.string.app_list_style_grid), AppListStyle.LIST.id to stringResource(R.string.app_list_style_list)), appList) {
        appList = it; settings.apps.appListStyle = it
    }
    if (appList == AppListStyle.LIST.id) Column {
        AppListLookChoices(appLook, parts = false, { title, options, selected, onSelect -> CarSelect(title, options, selected, ::styleSwatch, onSelect) }) {
            appLook = it; settings.apps.appListLook = it.id
        }
    }
    SwitchRow(stringResource(R.string.setup_switch_dark_bar), darkBar) { darkBar = it; settings.bar.darkBar = it }
    SwitchRow(stringResource(R.string.setup_switch_hide_bar), hideBar) { hideBar = it; settings.bar.hideBar = it }
    RailWidgetsEditor(railWidgets, LocalCarDimens.current.touchTarget) { railWidgets = it; settings.bar.railWidgets = it.map(RailWidget::id) }
    RailButtonsEditor(railButtons, LocalCarDimens.current.touchTarget) { railButtons = it; settings.bar.railButtons = it.map(RailEndButton::id) }
}

/** What the dashboard shows, and the way into its layout editor. */
@Composable
internal fun DashboardSection(settings: Settings, layoutEditorAllowed: Boolean, layoutEditorShown: Boolean, onPersonalizeLayout: () -> Unit) = SettingsCard {
    var cards by remember { mutableStateOf(DashCard.parse(settings.dashboard.dashboardCards)) }
    var mapBig by remember { mutableStateOf(settings.dashboard.dashboardMapBig) }
    var takeTurns by remember { mutableStateOf(settings.dashboard.dashboardTakeTurns) }
    var rotate by remember { mutableStateOf(settings.dashboard.dashboardRotateSeconds) }
    var agendaCount by remember { mutableStateOf(settings.dashboard.calendarAgendaCount) }
    // The user's cards, listed by their names (read by the car's runtime already).
    val own by FaceStore.own.collectAsState()
    val ownCards = remember(own) { own.mapNotNull { f -> f.spec?.let { FaceCard(f.id).id to it.name } }.toMap() }
    if (layoutEditorShown) EntryRow(
        stringResource(R.string.dash_layout_personalize),
        stringResource(if (layoutEditorAllowed) R.string.dash_layout_personalize_hint else R.string.dash_layout_personalize_parked),
        enabled = layoutEditorAllowed, onClick = onPersonalizeLayout,
    )
    DashboardCardsEditor(cards, LocalCarDimens.current.touchTarget, available = DashCard.entries.filter { it != DashCard.CAR || settings.extras.obdAdapter }, own = ownCards,
        mapBig = mapBig, takeTurns = takeTurns) {
        cards = it; settings.dashboard.dashboardCards = it.map(DashItem::id)
    }
    SwitchRow(stringResource(R.string.dash_map_big_title), mapBig) { mapBig = it; settings.dashboard.dashboardMapBig = it }
    SwitchRow(stringResource(R.string.dash_take_turns_title), takeTurns) { takeTurns = it; settings.dashboard.dashboardTakeTurns = it }
    if (takeTurns) {
        CarSelect(stringResource(R.string.dash_rotate_title), rotateOptions(rotate), rotate.toString()) { rotate = it.toInt(); settings.dashboard.dashboardRotateSeconds = rotate }
    }
    Choice(stringResource(R.string.setup_choice_agenda_count), (1..5).map { it.toString() to it.toString() }, agendaCount.toString()) {
        agendaCount = it.toInt(); settings.dashboard.calendarAgendaCount = it.toInt()
    }
}
