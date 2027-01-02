package net.prototux.aare.ui

import android.bluetooth.BluetoothAdapter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dashboard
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.PinnedHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.audio.SoundOutput
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.settings.LookPrefs
import net.prototux.aare.ui.car.DashLayoutStore

/** The car a page is for when none was picked (a search, *Fix a problem*): the one connected last. Null before the first drive. */
internal fun lastCar(settings: Settings, known: KnownHeadUnits): String? {
    val cars = settings.cars.knownCars
    return settings.cars.lastHeadUnit?.let(known::carName)?.takeIf { it in cars } ?: cars.maxByOrNull { it.value }?.key
}

/**
 * Everything AARE keeps for the car called [name] in the car list, top to bottom. A choice goes to each of its head
 * units: a car that doesn't say its Bluetooth address is one over USB and another one wirelessly. [refresh] counts up
 * when they may have changed ([recheck]): taking back its trust forgets a head unit.
 */
internal fun carCards(
    settings: Settings, name: String?, refresh: Int, recheck: () -> Unit, open: (Page, String?) -> Unit, onForgotten: () -> Unit,
): List<@Composable () -> Unit> =
    if (name == null) listOf { NoCarYet() }
    else listOf(
        { CarConnectionCard(settings, name, refresh, recheck) },
        { CarSoundCard(name, refresh) },
        { CarNightCard(settings, name, refresh) },
        { CarScreenRows(settings, name, refresh, open) },
        { CarCalibration(settings, name, refresh) },
        { CarFixesPart(name, refresh) },
        { ForgetCar(settings, name, onForgotten) },
    )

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
private fun CarConnectionCard(settings: Settings, name: String, refresh: Int, recheck: () -> Unit) {
    val ctx = LocalContext.current
    val headUnits = headUnitsOf(name, refresh)
    val last = settings.cars.knownCars[name]
    Section(stringResource(R.string.setup_section_connecting)) {
        if (last != null) Text(
            stringResource(R.string.setup_car_last_connected, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(last)),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (headUnits.isEmpty()) return@Section
        CarWirelessRow(headUnits)
        // Only a car with a Bluetooth address is told apart before it connects.
        val paired = headUnits.filter(BluetoothAdapter::checkBluetoothAddress)
        if (paired.isNotEmpty()) {
            val known = remember { KnownHeadUnits(ctx) }
            var protocol by remember(headUnits) { mutableStateOf(paired.firstNotNullOfOrNull(known::protocol)) }
            ForThisCar(R.string.connect_as_title, CarProtocol.entries.map { it.id to stringResource(it.title) }, protocol?.id) { id ->
                protocol = CarProtocol.byId(id)
                paired.forEach { known.setProtocol(it, protocol) }
                // A car that is connected right now may be one that the new choice makes a car.
                if (settings.link.wireless) ProjectionService.probeWireless(ctx)
            }
        }
        TrustedRow(headUnits, recheck)
    }
}

/** What the car showed to be trusted, and taking that back. Trusting one is asked when it connects. */
@Composable
private fun TrustedRow(headUnits: List<String>, recheck: () -> Unit) {
    val ctx = LocalContext.current
    val pinned = remember { PinnedHeadUnits(ctx) }
    val pins = remember(headUnits) { pinned.all.filterKeys { k -> headUnits.any { it.equals(k.removePrefix("wpp:"), ignoreCase = true) } } }
    var asking by remember { mutableStateOf(false) }
    if (pins.isEmpty()) return
    val title = stringResource(R.string.car_page_trusted)
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            val fingerprint = stringResource(R.string.setup_sha256_fingerprint)
            Text(pins.values.flatten().distinct().joinToString { fingerprint.format(it.take(16)) },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { asking = true }) { Text(stringResource(R.string.setup_action_forget)) }
    }
    if (asking) AskToForget(stringResource(R.string.car_page_forget_trusted_title), R.string.car_page_forget_trusted_body, { asking = false }) { pins.keys.forEach(pinned::forget); recheck() }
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

/** For a car that always says it is day, or night. As on the *Display* page, only with colours that follow day and night. */
@Composable
private fun CarNightCard(settings: Settings, name: String, refresh: Int) {
    val headUnits = headUnitsOf(name, refresh)
    val known = KnownHeadUnits(LocalContext.current)
    if (headUnits.isEmpty() || settings.look.carTheme != LookPrefs.THEME_AUTO) return
    var source by remember(headUnits) { mutableStateOf(headUnits.firstNotNullOfOrNull(known::nightSource)) }
    Section(stringResource(R.string.setup_page_car_screen_title)) {
        ForThisCar(R.string.setup_choice_night_source, nightSources(), source) { id ->
            source = id
            headUnits.forEach { known.setNightSource(it, id) }
        }
        Text(stringResource(R.string.connect_as_next), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A choice for this car, or the one made for every car ([id] null). */
@Composable
private fun ForThisCar(title: Int, options: List<Pair<String, String>>, id: String?, onPick: (String?) -> Unit) {
    Spacer(Modifier.height(6.dp))
    Select(stringResource(title), listOf(EVERY_CAR to stringResource(R.string.car_page_as_every_car)) + options, id ?: EVERY_CAR) { picked ->
        onPick(picked.takeIf { it != EVERY_CAR })
    }
}

private const val EVERY_CAR = "every_car"

/** What is set for this car's screen on the *Dashboard* page. */
@Composable
private fun CarScreenRows(settings: Settings, name: String, refresh: Int, open: (Page, String?) -> Unit) {
    val headUnits = headUnitsOf(name, refresh)
    val layout = remember(refresh) { DashLayoutStore.fromJson(settings.dashboard.dashboardLayouts).let { s -> s.headUnitsByName(name).firstNotNullOfOrNull { s.forHeadUnit(it).activeLayout?.name } } }
    Rows {
        val layoutTitle = stringResource(R.string.dash_mode_title)
        SettingsRow(Icons.Rounded.Dashboard, layoutTitle, layout ?: stringResource(R.string.quirks_automatic)) { open(Page.DASHBOARD, layoutTitle) }
    }
}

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
private fun AskToForget(title: String, body: Int, close: () -> Unit, forget: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text(title) },
    text = { Text(stringResource(body)) },
    confirmButton = { TextButton(onClick = { close(); forget() }) { Text(stringResource(R.string.setup_action_forget)) } },
    dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.common_cancel)) } },
)
