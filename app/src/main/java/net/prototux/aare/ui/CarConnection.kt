package net.prototux.aare.ui

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.PinnedHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.CarProtocol
import net.prototux.aare.car.VehicleOverrides
import net.prototux.aare.car.WirelessUse
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.transport.wireless.CarCompanion
import net.prototux.aare.transport.wireless.WirelessConnector

/**
 * How AARE connects to one car: when, and as what; its one-tap wireless and its trust. [name] is null for a paired car
 * that never connected: [headUnits] is its Bluetooth address then. [onForgotten]: taking back its trust also put what was
 * chosen for it back to the start.
 */
@Composable
internal fun CarConnectionCard(settings: Settings, name: String?, headUnits: List<String>, onForgotten: () -> Unit, open: (Page, String?) -> Unit) {
    val ctx = LocalContext.current
    // Only a car with a Bluetooth address is told apart before it connects.
    val paired = remember(headUnits) { headUnits.filter(BluetoothAdapter::checkBluetoothAddress) }
    val known = remember { KnownHeadUnits(ctx) }
    var use by remember(paired) { mutableStateOf(paired.map(known::wirelessUse).firstOrNull { it != WirelessUse.BY_ITSELF } ?: WirelessUse.BY_ITSELF) }
    val wireless = settings.link.wireless
    Section(stringResource(R.string.setup_section_connecting)) {
        val last = if (name == null) stringResource(R.string.car_not_connected_yet_text) else settings.cars.knownCars[name]?.let { lastConnected(it) }
        if (last != null) Text(last, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (paired.isNotEmpty()) {
            WirelessUseChoice(paired, wireless, use) { picked ->
                use = picked
                paired.forEach { known.setWirelessUse(it, picked) }
                // The car may be connected right now, and waiting for just this.
                if (wireless && picked.allows(asked = false)) ProjectionService.probeWireless(ctx)
            }
            if (!wireless) WirelessIsOff(open)
            ConnectAs(settings, paired)
            if (wireless) OneTapWireless(paired, offered = use.allows(asked = false))
        }
        TrustedRow(headUnits) {
            // Only its trust is taken back: it stays this car's head unit, or its page would lose everything else.
            if (name != null) headUnits.filter { known.carName(it) == null }.forEach { known.name(it, name) }
            onForgotten()
        }
    }
}

@Composable
private fun Small(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, Modifier.padding(top = 6.dp), color = color, style = MaterialTheme.typography.bodySmall)

/** When AARE connects to the car wirelessly, what that means, and the button to do it now. */
@Composable
private fun WirelessUseChoice(paired: List<String>, wireless: Boolean, use: WirelessUse, onPick: (WirelessUse) -> Unit) {
    val ctx = LocalContext.current
    val knownNotToWork = remember(paired) { KnownHeadUnits(ctx).let { known -> paired.any { known.knownNotToWork(ctx, it) } } }
    val leftOut = use == WirelessUse.BY_ITSELF && knownNotToWork
    Spacer(Modifier.height(6.dp))
    Select(stringResource(R.string.quirks_wireless_title), WirelessUse.offered(use, knownNotToWork).map { it.name to stringResource(it.title) }, use.name) {
        onPick(WirelessUse.valueOf(it))
    }
    // Not folded behind "More": what a cable does belongs to the choice.
    Small(stringResource(if (leftOut) R.string.car_wireless_cant_hint else use.hint))
    if (wireless && use.allows(asked = true) && !leftOut) ConnectNow(paired)
}

/** By the rules in vehicles.json, and unless it did work once. */
private fun KnownHeadUnits.knownNotToWork(ctx: Context, address: String): Boolean =
    skipWireless(address) { VehicleOverrides.forHeadUnit(ctx, it)?.wireless == false } != null

/** Connects to this car on the user's word, whatever is chosen for when AARE does it by itself. */
@Composable
private fun ConnectNow(paired: List<String>) {
    val ctx = LocalContext.current
    val state by ProjectionService.state.collectAsState()
    var tapped by remember(paired) { mutableStateOf(false) }
    if (state.connected) return
    Spacer(Modifier.height(10.dp))
    Pill(stringResource(R.string.home_connect), null) {
        tapped = true
        // One car can have had two Bluetooth addresses (another head unit): the one that is there now, else the newest.
        ProjectionService.startWireless(ctx, paired.firstOrNull { nearNow(ctx, it) } ?: paired.first(), asked = true)
    }
    val error = state.lastError
    when {
        !tapped -> Unit
        error != null -> Small(stringResource(R.string.setup_status_last_error, error), MaterialTheme.colorScheme.error)
        state.running -> Small(state.status, MaterialTheme.colorScheme.primary)
    }
}

/** Whether the phone has a Bluetooth connection to the car at [address]. False when Android doesn't say. */
internal fun nearNow(ctx: Context, address: String): Boolean = runCatching {
    ctx.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(address)?.let(WirelessConnector::isConnected)
}.getOrNull() == true

@Composable
private fun ConnectAs(settings: Settings, paired: List<String>) {
    val ctx = LocalContext.current
    val known = remember { KnownHeadUnits(ctx) }
    var protocol by remember(paired) { mutableStateOf(paired.firstNotNullOfOrNull(known::protocol)) }
    ForThisCar(R.string.connect_as_title, CarProtocol.entries.map { it.id to stringResource(it.title) }, protocol?.id) { id ->
        protocol = CarProtocol.byId(id)
        paired.forEach { known.setProtocol(it, protocol) }
        // A car that is connected right now may be one that the new choice makes a car.
        if (settings.link.wireless) ProjectionService.probeWireless(ctx)
    }
}

@Composable
private fun WirelessIsOff(open: (Page, String?) -> Unit) {
    val wireless = stringResource(R.string.setup_toggle_wireless_title)
    Small(stringResource(R.string.car_wireless_off))
    TextButton(onClick = { open(Page.CONNECTION, wireless) }) { Text(stringResource(Page.CONNECTION.titleRes)) }
}

/**
 * One-tap wireless: a car associated as a companion device starts AARE when its Bluetooth connects. For a car already
 * used wirelessly: its Bluetooth address is a trusted head unit's key. Not [offered] for one that AARE leaves alone,
 * but an association from before can still be taken back.
 */
@Composable
private fun OneTapWireless(paired: List<String>, offered: Boolean) {
    val ctx = LocalContext.current
    if (!CarCompanion.supported(ctx)) return
    var cars by remember { mutableStateOf(CarCompanion.cars(ctx)) }
    var failure by remember { mutableStateOf<String?>(null) }
    // The association's own callback reports the result; this only notices a dismissed dialog.
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { cars = CarCompanion.cars(ctx) }
    val associated = cars.filter { it.address in paired }
    if (associated.isEmpty() && !offered) return
    val trusted = remember(paired) { PinnedHeadUnits(ctx).let { pins -> paired.firstOrNull { pins.get(it).isNotEmpty() } } }
    val title = stringResource(R.string.setup_section_companion)
    Row(Modifier.fillMaxWidth().spotlight(title).padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (associated.isEmpty() && trusted == null) Small(stringResource(R.string.setup_companion_empty))
            else SettingText(stringResource(R.string.setup_companion_hint))
        }
        if (associated.isNotEmpty()) TextButton(onClick = { associated.forEach { CarCompanion.remove(ctx, it) }; cars = CarCompanion.cars(ctx) }) {
            Text(stringResource(R.string.setup_action_forget))
        } else if (trusted != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) TextButton(onClick = {
            failure = null
            CarCompanion.associate(ctx, trusted,
                onPending = { confirm.launch(IntentSenderRequest.Builder(it).build()) },
                onDone = { ok, why -> cars = CarCompanion.cars(ctx); failure = if (ok) null else why.orEmpty() })
        }) { Text(stringResource(R.string.setup_action_associate)) }
    }
    failure?.let { Small(stringResource(R.string.setup_companion_failed, it), MaterialTheme.colorScheme.error) }
}

/** What the car showed to be trusted, and taking that back ([onForgotten]). Trusting one is asked when it connects. */
@Composable
private fun TrustedRow(headUnits: List<String>, onForgotten: () -> Unit) {
    val ctx = LocalContext.current
    val pinned = remember { PinnedHeadUnits(ctx) }
    val pins = remember(headUnits) { pinned.all - pinsOfNoCar(pinned.all, headUnits).keys }
    var asking by remember { mutableStateOf(false) }
    if (pins.isEmpty()) return
    val title = stringResource(R.string.car_page_trusted)
    Row(Modifier.fillMaxWidth().spotlight(title).padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            val fingerprint = stringResource(R.string.setup_sha256_fingerprint)
            Small(pins.values.flatten().distinct().joinToString { fingerprint.format(it.take(16)) })
        }
        TextButton(onClick = { asking = true }) { Text(stringResource(R.string.setup_action_forget)) }
    }
    if (asking) AskToForget(stringResource(R.string.car_page_forget_trusted_title), R.string.car_page_forget_trusted_body, { asking = false }) {
        pins.keys.forEach(pinned::forget)
        onForgotten()
    }
}

private val WirelessUse.title get() = when (this) {
    WirelessUse.BY_ITSELF -> R.string.car_wireless_by_itself
    WirelessUse.BY_ITSELF_ANYWAY -> R.string.car_wireless_anyway
    WirelessUse.WHEN_ASKED -> R.string.car_wireless_when_asked
    WirelessUse.NEVER -> R.string.car_wireless_never
}

private val WirelessUse.hint get() = when (this) {
    WirelessUse.BY_ITSELF -> R.string.car_wireless_by_itself_hint
    WirelessUse.BY_ITSELF_ANYWAY -> R.string.car_wireless_anyway_hint
    WirelessUse.WHEN_ASKED -> R.string.car_wireless_when_asked_hint
    WirelessUse.NEVER -> R.string.car_wireless_never_hint
}
