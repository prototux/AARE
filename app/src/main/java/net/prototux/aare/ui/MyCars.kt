package net.prototux.aare.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.PinnedHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.CarProtocols
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.transport.wireless.WirelessConnector

/** A line of *My cars*. [id] opens its page: the name of a car that connected, else ([lastConnected] null) its Bluetooth address. */
internal data class ListedCar(val id: String, val name: String, val lastConnected: Long?)

/**
 * The cars that connected ([known]: when, by name), the last one first, then the [paired] ones (address and name) that
 * never did. [carName]: the name the head unit at an address is known by.
 */
internal fun listedCars(known: Map<String, Long>, paired: List<Pair<String, String>>, carName: (String) -> String?): List<ListedCar> =
    known.entries.sortedByDescending { it.value }.map { ListedCar(it.key, it.key, it.value) } +
        paired.filter { (address, _) -> carName(address).let { it == null || it !in known } }
            .sortedBy { it.second.lowercase() }.map { (address, name) -> ListedCar(address, name, null) }

/** Which car a page opened for [id] is about: a car that was listed by its address has a name once it has connected. */
internal fun carOpened(id: String, known: Map<String, Long>, carName: (String) -> String?): String =
    if (id in known) id else carName(id)?.takeIf { it in known } ?: id

/** The trusted head units ([pins], by key) that are none of [headUnits]: no car's page has them. */
internal fun pinsOfNoCar(pins: Map<String, Set<String>>, headUnits: Collection<String>): Map<String, Set<String>> {
    val listed = headUnits.mapTo(HashSet()) { it.uppercase() }
    return pins.filterKeys { it.removePrefix(WirelessConnector.WPP_PIN_PREFIX).uppercase() !in listed }
}

/** The list of cars, each with a page, and the trusted head units that belong to none of them. */
@Composable
internal fun MyCars(settings: Settings, refresh: Int, openCar: (String) -> Unit) {
    val ctx = LocalContext.current
    val known = remember { KnownHeadUnits(ctx) }
    val pinned = remember { PinnedHeadUnits(ctx) }
    var pins by remember { mutableStateOf(pinned.all) }
    // A head unit trusted from the notification while this screen is open shows up right away.
    DisposableEffect(pinned) { onDispose(pinned.listen { pins = pinned.all }) }
    val state by ProjectionService.state.collectAsState()
    val cars = remember(refresh, state.connected, pins) { listedCars(settings.cars.knownCars, pairedCars(ctx), known::carName) }
    val others = pinsOfNoCar(pins, cars.flatMap { if (it.lastConnected == null) listOf(it.id) else known.addressesOf(it.name) })
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Section(stringResource(R.string.setup_section_your_cars)) {
            if (cars.isEmpty()) Text(stringResource(R.string.setup_cars_empty), style = MaterialTheme.typography.bodyMedium)
            cars.forEach { CarLine(it) { openCar(it.id) } }
        }
        if (others.isNotEmpty()) OtherHeadUnits(others) { pinned.forget(it); pins = pinned.all }
    }
}

@Composable
private fun CarLine(car: ListedCar, onClick: () -> Unit) {
    val connected = car.lastConnected != null
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.DirectionsCar, null, tint = if (connected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(car.name, style = MaterialTheme.typography.bodyLarge)
            Text(car.lastConnected?.let { lastConnected(it) } ?: stringResource(R.string.car_not_connected_yet),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun lastConnected(time: Long): String =
    stringResource(R.string.setup_car_last_connected, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(time))

/** Trusted without a car to show them with: the developer server, or a car that left before it said what it is. */
@Composable
private fun OtherHeadUnits(pins: Map<String, Set<String>>, onForget: (String) -> Unit) {
    val ctx = LocalContext.current
    // The one "Forget" was pressed for (its key), asked about first.
    var forgetting by remember { mutableStateOf<String?>(null) }
    Section(stringResource(R.string.setup_section_trusted_head_units)) {
        SettingText(stringResource(R.string.setup_trusted_head_units_hint), warns = true)
        val fingerprint = stringResource(R.string.setup_sha256_fingerprint)
        pins.entries.sortedBy { it.key }.forEach { (key, shas) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(headUnitLabel(ctx, key), style = MaterialTheme.typography.bodyLarge)
                    Text(shas.joinToString { fingerprint.format(it.take(16)) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { forgetting = key }) { Text(stringResource(R.string.setup_action_forget)) }
            }
        }
    }
    forgetting?.let { key ->
        AskToForget(stringResource(R.string.setup_forget_car_title, headUnitLabel(ctx, key)), R.string.setup_forget_trusted_body, { forgetting = null }) { onForget(key) }
    }
}

/** Address and name of each paired device that is a car, or may be one. */
@SuppressLint("MissingPermission") // CarProtocols.paired finds none without it, and a name that can't be read is left out
private fun pairedCars(context: Context): List<Pair<String, String>> {
    val known = KnownHeadUnits(context)
    return CarProtocols(context).paired(context).map { d ->
        d.address to (known.carName(d.address)?.ifBlank { null } ?: runCatching { d.name }.getOrNull()?.ifBlank { null } ?: d.address)
    }
}

/** A head unit's key as the user knows it: the paired car's name, the USB accessory, or the developer server. */
@SuppressLint("MissingPermission") // wrapped: without BLUETOOTH_CONNECT the address is shown
internal fun headUnitLabel(ctx: Context, key: String): String = when {
    key == "tcp" -> ctx.getString(R.string.huserver_label)
    key.startsWith("usb:") -> key.removePrefix("usb:").replace('|', ' ').trim().ifBlank { key }
    // The certificate the paired car showed for WPP over TCP (see WirelessConnector); a protocol name, not translated.
    key.startsWith(WirelessConnector.WPP_PIN_PREFIX) -> headUnitLabel(ctx, key.removePrefix(WirelessConnector.WPP_PIN_PREFIX)) + " (WPP)"
    else -> runCatching { ctx.getSystemService(BluetoothManager::class.java)?.adapter?.getRemoteDevice(key)?.name }.getOrNull() ?: key
}
