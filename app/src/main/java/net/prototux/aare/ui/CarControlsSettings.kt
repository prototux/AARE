package net.prototux.aare.ui

import android.view.KeyEvent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.CarKeyAction
import net.prototux.aare.car.KeyHolds
import net.prototux.aare.car.carKeyLabelRes

private const val CAR_BUTTON_DEFAULT = "default"

/**
 * The Bluetooth LE knob (knob.BleKnob), for head units without one: find it, pick it (which
 * pairs with it, as AARE only connects to a paired knob), forget it. AARE connects to the one
 * picked while it projects.
 */
@Composable
internal fun BleKnobCard(settings: Settings) {
    val ctx = LocalContext.current
    var address by remember { mutableStateOf(settings.controls.bleKnobAddress) }
    var name by remember { mutableStateOf(settings.controls.bleKnobName) }
    val connected by net.prototux.aare.knob.BleKnob.connected.collectAsState()
    var bonded by remember(address) { mutableStateOf(address?.let { net.prototux.aare.knob.BleKnob.bonded(ctx, it) } ?: false) }
    var pairing by remember { mutableStateOf<net.prototux.aare.knob.BleKnobPairing?>(null) }
    var pairFailed by remember { mutableStateOf(false) }
    var scanner by remember { mutableStateOf<net.prototux.aare.knob.BleKnobScanner?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val found = remember { androidx.compose.runtime.mutableStateListOf<Pair<String, String?>>() }
    fun scan() {
        found.clear(); failed = false; scanning = true
        scanner = net.prototux.aare.knob.BleKnobScanner(ctx,
            onFound = { a, n -> found += a to n },
            onDone = { started -> scanning = false; if (!started) failed = true },
        ).also { it.start() }
    }
    // Saved once it's paired: AARE takes no events from an unpaired knob.
    fun pair(a: String, n: String?) {
        pairFailed = false
        pairing = net.prototux.aare.knob.BleKnobPairing(ctx, a) { ok ->
            pairing = null
            if (ok) {
                settings.controls.bleKnobAddress = a; settings.controls.bleKnobName = n; address = a; name = n; bonded = true
            } else {
                pairFailed = true
            }
        }.also { it.start() }
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) scan() else failed = true
    }
    DisposableEffect(Unit) { onDispose { scanner?.stop(); pairing?.cancel() } }
    // Paired some other way meanwhile (the knob asked, Android's own dialog): told by its connection.
    LaunchedEffect(connected, address) {
        address?.let { bonded = net.prototux.aare.knob.BleKnob.bonded(ctx, it) }
        if (bonded) pairFailed = false
    }
    Section(stringResource(R.string.ble_knob_title)) {
        Text(stringResource(R.string.ble_knob_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        address?.let { a ->
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.ble_knob_picked, name ?: a, a), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(when {
                    !bonded -> R.string.ble_knob_not_bonded
                    connected -> R.string.ble_knob_connected
                    else -> R.string.ble_knob_not_connected
                }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.ble_knob_buttons_hint), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Row {
                // Paired again by its address: while AARE is connected to it, it doesn't advertise,
                // so Find knob wouldn't list it.
                if (!bonded) {
                    TextButton(enabled = pairing == null, onClick = { pair(a, name) }) { Text(stringResource(R.string.ble_knob_pair)) }
                }
                TextButton(onClick = {
                    settings.controls.bleKnobAddress = null; settings.controls.bleKnobName = null; address = null; name = null
                }) { Text(stringResource(R.string.ble_knob_forget)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(enabled = !scanning && pairing == null, onClick = {
            pairFailed = false
            if (net.prototux.aare.knob.BleKnobScanner.permitted(ctx)) scan()
            else permissions.launch(net.prototux.aare.knob.BleKnobScanner.permissions())
        }) {
            Text(stringResource(when {
                pairing != null -> R.string.ble_knob_pairing
                scanning -> R.string.ble_knob_scanning
                else -> R.string.ble_knob_scan
            }))
        }
        found.forEach { (a, n) ->
            Row(Modifier.fillMaxWidth().clickable {
                scanner?.stop()
                found.clear()
                pair(a, n)
            }.padding(vertical = 10.dp)) {
                Text("${n ?: a}  ·  $a", style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (pairFailed) {
            Text(stringResource(R.string.ble_knob_pair_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (failed) {
            Text(stringResource(R.string.ble_knob_scan_failed), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } else if (!scanning && scanner != null && found.isEmpty() && address == null && pairing == null && !pairFailed) {
            Text(stringResource(R.string.ble_knob_none_found), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Lets the user remap a key the car has sent (SessionInput.onKey) to one of AARE's own actions. */
@Composable
internal fun CarButtonsCard(settings: Settings) {
    val seen = remember { settings.controls.carKeysSeen }
    var map by remember { mutableStateOf(settings.controls.carKeyMap) }
    var holds by remember { mutableStateOf(settings.controls.carKeyHoldMap) }
    val options = listOf(CAR_BUTTON_DEFAULT to stringResource(R.string.setup_car_button_default)) +
        CarKeyAction.entries.map { it.id to stringResource(it.labelRes) }
    Section(stringResource(R.string.setup_section_car_buttons)) {
        Text(stringResource(R.string.setup_car_buttons_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (seen.isEmpty()) {
            Text(stringResource(R.string.setup_car_buttons_empty), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        } else {
            Text(stringResource(R.string.setup_car_buttons_hold_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp))
        }
        val ctx = LocalContext.current
        // A readable name for each key ("Back", "Button 1"), the stored one ("KEYCODE_…") for the rest.
        val labelled = seen.map { (code, name) ->
            val res = carKeyLabelRes(code)
            code to when {
                res == null -> name.removePrefix("KEYCODE_")
                code in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16 -> ctx.getString(res, code - KeyEvent.KEYCODE_BUTTON_1 + 1)
                else -> ctx.getString(res)
            }
        }
        // That many actions don't fit a row of Choices: drop-downs, one for pressing and one for holding.
        labelled.sortedBy { (_, label) -> label }.forEach { (code, label) ->
            Spacer(Modifier.height(16.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge)
            SelectField(stringResource(R.string.setup_car_button_press), options, map[code] ?: CAR_BUTTON_DEFAULT) { choice ->
                map = if (choice == CAR_BUTTON_DEFAULT) map - code else map + (code to choice)
                settings.controls.carKeyMap = map
            }
            if (KeyHolds.canHold(code)) {
                Spacer(Modifier.height(4.dp))
                SelectField(stringResource(R.string.setup_car_button_hold), options, holds[code] ?: CAR_BUTTON_DEFAULT) { choice ->
                    holds = if (choice == CAR_BUTTON_DEFAULT) holds - code else holds + (code to choice)
                    settings.controls.carKeyHoldMap = holds
                }
            }
        }
    }
}
