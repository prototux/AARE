package net.prototux.aare.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.audio.SoundOutput
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.ui.car.CarStyles
import net.prototux.aare.ui.car.label
import net.prototux.aare.ui.car.ownStyleOf
import net.prototux.aare.ui.car.setStyleOf
import net.prototux.aare.ui.car.styleSwatch
import net.prototux.aare.ui.layout.DashLayoutPhoneEditor
import net.prototux.aare.ui.layout.rememberDashLayouts
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.theme.ThemeStore

/** The car a page is for when none was picked (a search, *Fix a problem*): the one connected last. Null before the first drive. */
internal fun lastCar(settings: Settings, known: KnownHeadUnits): String? {
    val cars = settings.cars.knownCars
    return settings.cars.lastHeadUnit?.let(known::carName)?.takeIf { it in cars } ?: cars.maxByOrNull { it.value }?.key
}

/**
 * Everything AARE keeps for the car called [name] in the car list, top to bottom. A choice goes to each of its head
 * units: a car that doesn't say its Bluetooth address is one over USB and another one wirelessly. [refresh] counts up
 * when they may have changed. [startOver] when its choices did, all at once: taking back its trust forgets them.
 */
internal fun carCards(
    settings: Settings, name: String?, refresh: Int, startOver: () -> Unit, open: (Page, String?) -> Unit, onForgotten: () -> Unit,
): List<@Composable () -> Unit> =
    if (name == null) listOf { NoCarYet() }
    else listOf(
        { CarConnectionCard(settings, name, headUnitsOf(name, refresh), startOver, open) },
        { CarSoundCard(name, refresh) },
        { CarDisplayCard(settings, name, refresh) },
        { CarDashboardCard(settings, name) },
        { CarCalibration(settings, name, refresh) },
        { CarFixesPart(name, refresh) },
        { ForgetCar(settings, name, onForgotten) },
    )

/** A paired car that never connected, by its Bluetooth [address]: what can be chosen before the first time. */
internal fun newCarCards(settings: Settings, address: String, startOver: () -> Unit, open: (Page, String?) -> Unit): List<@Composable () -> Unit> =
    listOf { CarConnectionCard(settings, null, remember(address) { listOf(address) }, startOver, open) }

@Composable
internal fun headUnitsOf(name: String, refresh: Int): List<String> {
    val ctx = LocalContext.current
    return remember(name, refresh) { KnownHeadUnits(ctx).addressesOf(name) }
}

@Composable
private fun NoCarYet() = Section(stringResource(R.string.quirks_section_title)) {
    Text(stringResource(R.string.quirks_no_car), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun CarSoundCard(name: String, refresh: Int) {
    val headUnits = headUnitsOf(name, refresh)
    val known = KnownHeadUnits(LocalContext.current)
    var output by remember(headUnits) { mutableStateOf(headUnits.firstNotNullOfOrNull(known::soundOutput)) }
    Section(stringResource(R.string.settings_page_sound_title)) {
        if (headUnits.isEmpty()) Text(stringResource(R.string.car_page_after_connecting), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else ForThisCar(R.string.sound_output_title, SoundOutput.entries.map { it.id to stringResource(outputName(it)) }, output?.id) { id ->
            output = SoundOutput.byId(id)
            headUnits.forEach { known.setSoundOutput(it, output) }
        }
    }
}

@Composable
private fun CarDisplayCard(settings: Settings, name: String, refresh: Int) = Section(stringResource(R.string.setup_page_car_screen_title)) {
    CarThemeChoice(settings, name)
    CarNightChoice(settings, name, refresh)
}

@Composable
private fun CarThemeChoice(settings: Settings, name: String) {
    val own by ThemeStore.own.collectAsState()
    val styles = remember(own) { CarStyles.choices }
    var theme by remember(own) { mutableStateOf(settings.look.ownStyleOf(name)?.themeId) }
    ForThisCar(R.string.setup_choice_theme, styles.map { it.themeId to it.label() }, theme, ::styleSwatch) { id ->
        theme = id
        settings.look.setStyleOf(name, id)
    }
}

/** For a car that always says it is day, or night. As on the *Display* page, only with colours that follow day and night. */
@Composable
private fun CarNightChoice(settings: Settings, name: String, refresh: Int) {
    val headUnits = headUnitsOf(name, refresh)
    val known = KnownHeadUnits(LocalContext.current)
    if (headUnits.isEmpty() || settings.look.carTheme != LookPrefs.THEME_AUTO) return
    var source by remember(headUnits) { mutableStateOf(headUnits.firstNotNullOfOrNull(known::nightSource)) }
    ForThisCar(R.string.setup_choice_night_source, nightSources(), source) { id ->
        source = id
        headUnits.forEach { known.setNightSource(it, id) }
    }
    Text(stringResource(R.string.connect_as_next), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** A choice for this car, or the one made for every car ([id] null). */
@Composable
internal fun ForThisCar(
    title: Int, options: List<Pair<String, String>>, id: String?, swatch: (String) -> List<Color> = { emptyList() }, onPick: (String?) -> Unit,
) {
    Spacer(Modifier.height(6.dp))
    Select(stringResource(title), listOf(EVERY_CAR to stringResource(R.string.car_page_as_every_car)) + options, id ?: EVERY_CAR, swatch) { picked ->
        onPick(picked.takeIf { it != EVERY_CAR })
    }
}

private const val EVERY_CAR = "every_car"

/** The dashboard every car shares (*Display > Dashboard*), or layouts of this car's own, one list per screen size it had. */
@Composable
private fun CarDashboardCard(settings: Settings, name: String) {
    val layouts by rememberDashLayouts(settings)
    Section(stringResource(R.string.setup_section_dashboard)) {
        if (layouts.headUnitsByName(name).isEmpty()) {
            Text(stringResource(R.string.dash_layout_phone_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Section
        }
        val own = layouts.hasOwn(name)
        ForThisCar(R.string.dash_mode_title, listOf(OWN to stringResource(R.string.dash_mode_own)), OWN.takeIf { own }) { picked ->
            settings.dashboard.dashboardLayouts = layouts.setOwn(name, picked == OWN).toJson()
        }
        if (own) {
            Spacer(Modifier.height(12.dp))
            DashLayoutPhoneEditor(settings) { it.headUnitsByName(name) }
        }
    }
}

private const val OWN = "own"

@Composable
private fun CarCalibration(settings: Settings, name: String, refresh: Int) {
    val headUnits = headUnitsOf(name, refresh)
    if (headUnits.isEmpty()) return
    val state by ProjectionService.state.collectAsState()
    val known = KnownHeadUnits(LocalContext.current)
    val connected = state.connected && settings.cars.lastHeadUnit?.let(known::carName) == name
    TouchCalibrationCard(name, headUnits, connected)
}

@Composable
private fun CarFixesPart(name: String, refresh: Int) {
    val headUnits = headUnitsOf(name, refresh)
    if (headUnits.isEmpty()) NoCarYet() else CarQuirksCard(headUnits)
}

@Composable
private fun ForgetCar(settings: Settings, name: String, onForgotten: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { asking = true }, modifier = Modifier.padding(horizontal = 18.dp)) { Text(stringResource(R.string.car_page_forget)) }
    if (asking) AskToForget(stringResource(R.string.setup_forget_car_title, name), R.string.setup_forget_car_body, { asking = false }) { settings.forgetCar(name); onForgotten() }
}

@Composable
internal fun AskToForget(title: String, body: Int, close: () -> Unit, forget: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text(title) },
    text = { Text(stringResource(body)) },
    confirmButton = { TextButton(onClick = { close(); forget() }) { Text(stringResource(R.string.setup_action_forget)) } },
    dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.common_cancel)) } },
)
