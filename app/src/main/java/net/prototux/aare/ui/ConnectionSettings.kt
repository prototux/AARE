package net.prototux.aare.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.BuildConfig
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.UpdateChecker
import net.prototux.aare.permissions.Capability
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.setup.ShizukuSetup
import net.prototux.aare.setup.ShizukuSetupClient
import net.prototux.aare.transport.wireless.CarCompanion
import net.prototux.aare.transport.wireless.HandshakeChoice
import rikka.shizuku.Shizuku

@Composable
internal fun ConnectionSettings(settings: Settings, refresh: Int) {
    var wireless by remember { mutableStateOf(settings.link.wireless) }
    val ctx = LocalContext.current
    val pinned = remember { net.prototux.aare.PinnedHeadUnits(ctx) }
    var pins by remember { mutableStateOf(pinned.all) }
    // A head unit trusted from the notification while this screen is open shows up right away.
    DisposableEffect(pinned) { onDispose(pinned.listen { pins = pinned.all }) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ConnectingSection(settings, wireless) { wireless = it; settings.link.wireless = it }
        if (wireless && CarCompanion.supported(ctx)) CompanionCars(settings, pins.keys)
        AndroidAutoCard(refresh)
        // Builds without the check (stores that update the app themselves) have nothing to set here.
        UpdatesSection(settings)
        LocationSection(settings, refresh)
        VideoSection(settings)
        KnownCarsSection(settings)
        TrustedHeadUnitsSection(pins) { pinned.forget(it); pins = pinned.all }
    }
}

@Composable
private fun ConnectingSection(settings: Settings, wireless: Boolean, onWireless: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    var wppOverTcp by remember { mutableStateOf(settings.link.wppOverTcp) }
    var wirelessCompat by remember { mutableStateOf(settings.link.wirelessCompatibility) }
    var resume by remember { mutableStateOf(settings.sound.resumeMedia) }
    var pauseWhileRecording by remember { mutableStateOf(settings.sound.pauseWhileRecording) }
    var pauseForCarMic by remember { mutableStateOf(settings.sound.pauseForCarMic) }
    var listenChime by remember { mutableStateOf(settings.sound.listenChime) }
    var pauseWhileAppTalks by remember { mutableStateOf(settings.sound.pauseWhileAppTalks) }
    var callsOnSpeaker by remember { mutableStateOf(settings.calls.callsOnPhoneSpeaker) }
    var resumeAfterCall by remember { mutableStateOf(settings.calls.resumeAfterCall) }
    var callsToCar by remember { mutableStateOf(settings.calls.callsToCar) }
    var autoPair by remember { mutableStateOf(settings.link.autoPairCarBluetooth) }
    var btAddr by remember { mutableStateOf(settings.link.phoneBluetoothAddress) }
    Section(stringResource(R.string.setup_section_connecting)) {
        Toggle(stringResource(R.string.setup_toggle_wireless_title), stringResource(R.string.setup_toggle_wireless_subtitle), wireless) { onWireless(it); if (it) ProjectionService.probeWireless(ctx) }
        if (wireless) {
            Choices(stringResource(R.string.setup_choice_wireless_compat), listOf(
                HandshakeChoice.AUTO to stringResource(R.string.setup_choice_wireless_compat_auto),
                HandshakeChoice.BUILT_IN to stringResource(R.string.setup_choice_wireless_compat_builtin),
                HandshakeChoice.ADAPTER to stringResource(R.string.setup_choice_wireless_compat_adapter),
            ), wirelessCompat) { wirelessCompat = it; settings.link.wirelessCompatibility = it }
            Text(stringResource(R.string.setup_hint_wireless_compat), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            // Needs Android 11, and the standard order of the setup messages.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wirelessCompat != HandshakeChoice.ADAPTER) {
                Toggle(stringResource(R.string.setup_toggle_wpp_over_tcp_title), stringResource(R.string.setup_toggle_wpp_over_tcp_subtitle), wppOverTcp) {
                    wppOverTcp = it; settings.link.wppOverTcp = it
                    // Either way: off drops what was stored (the cars' Wi-Fi passwords too), on gives cars that failed before another try.
                    net.prototux.aare.transport.wireless.WppTcpConfigs(ctx).forgetAll()
                }
            }
        }
        Toggle(stringResource(R.string.setup_toggle_resume_music_title), stringResource(R.string.setup_toggle_resume_music_subtitle), resume) { resume = it; settings.sound.resumeMedia = it }
        Toggle(stringResource(R.string.setup_toggle_pause_while_recording_title), stringResource(R.string.setup_toggle_pause_while_recording_subtitle), pauseWhileRecording) {
            pauseWhileRecording = it; settings.sound.pauseWhileRecording = it
        }
        Toggle(stringResource(R.string.setup_toggle_pause_for_car_mic_title), stringResource(R.string.setup_toggle_pause_for_car_mic_subtitle), pauseForCarMic) {
            pauseForCarMic = it; settings.sound.pauseForCarMic = it
        }
        Toggle(stringResource(R.string.setup_toggle_listen_chime_title), stringResource(R.string.setup_toggle_listen_chime_subtitle), listenChime) {
            listenChime = it; settings.sound.listenChime = it
        }
        Toggle(stringResource(R.string.setup_toggle_pause_while_app_talks_title), stringResource(R.string.setup_toggle_pause_while_app_talks_subtitle), pauseWhileAppTalks) {
            pauseWhileAppTalks = it; settings.sound.pauseWhileAppTalks = it
        }
        Toggle(stringResource(R.string.setup_toggle_calls_speaker_title), stringResource(R.string.setup_toggle_calls_speaker_subtitle), callsOnSpeaker) {
            callsOnSpeaker = it; settings.calls.callsOnPhoneSpeaker = it
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Toggle(stringResource(R.string.setup_toggle_resume_after_call_title), stringResource(R.string.setup_toggle_resume_after_call_subtitle), resumeAfterCall) {
                resumeAfterCall = it; settings.calls.resumeAfterCall = it
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !callsOnSpeaker) {
            Toggle(stringResource(R.string.setup_toggle_calls_to_car_title), stringResource(R.string.setup_toggle_calls_to_car_subtitle), callsToCar) {
                callsToCar = it; settings.calls.callsToCar = it
            }
        }
        var bluetoothOn by remember { mutableStateOf(settings.calls.bluetoothOnInCar) }
        Toggle(stringResource(R.string.setup_toggle_bluetooth_on_title), stringResource(R.string.setup_toggle_bluetooth_on_subtitle), bluetoothOn) {
            bluetoothOn = it; settings.calls.bluetoothOnInCar = it
        }
        if (bluetoothOn) {
            var bluetoothOff by remember { mutableStateOf(settings.calls.bluetoothOffAfterCar) }
            Toggle(stringResource(R.string.setup_toggle_bluetooth_off_title), stringResource(R.string.setup_toggle_bluetooth_off_subtitle), bluetoothOff) {
                bluetoothOff = it; settings.calls.bluetoothOffAfterCar = it
            }
        }
        Toggle(stringResource(R.string.setup_toggle_auto_pair_title), stringResource(R.string.setup_toggle_auto_pair_subtitle), autoPair) {
            autoPair = it; settings.link.autoPairCarBluetooth = it
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(btAddr, { btAddr = it; settings.link.phoneBluetoothAddress = it.trim() }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.setup_bt_address_label)) },
            supportingText = { Text(stringResource(R.string.setup_bt_address_hint)) },
            singleLine = true)
    }
}

@Composable
private fun UpdatesSection(settings: Settings) {
    val ctx = LocalContext.current
    var checkUpdates by remember { mutableStateOf(settings.app.checkUpdates) }
    // What "Check now" found, shown next to it; [checking] while it asks.
    var updateStatus by remember { mutableStateOf<String?>(null) }
    val checking = stringResource(R.string.update_checking)
    if (BuildConfig.UPDATE_CHECK) Section(stringResource(R.string.setup_section_updates)) {
        Toggle(stringResource(R.string.setup_toggle_updates_title), stringResource(R.string.setup_toggle_updates_subtitle), checkUpdates) {
            checkUpdates = it; settings.app.checkUpdates = it; UpdateChecker.refresh(ctx, force = it)
            updateStatus = null
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(enabled = checkUpdates && updateStatus != checking, onClick = {
                updateStatus = checking
                UpdateChecker.checkNow(ctx) { r ->
                    updateStatus = when {
                        r.version == null -> ctx.getString(R.string.update_check_failed)
                        r.newer -> ctx.getString(R.string.update_check_available, r.version)
                        else -> ctx.getString(R.string.update_check_latest, BuildConfig.VERSION_NAME)
                    }
                }
            }) { Text(stringResource(R.string.update_check_now)) }
            updateStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun LocationSection(settings: Settings, refresh: Int) {
    val ctx = LocalContext.current
    var carGps by remember { mutableStateOf(settings.driving.carGpsForPhone) }
    // Read here, not in the Section's lambda, so coming back from Developer options re-checks it.
    @Suppress("UNUSED_EXPRESSION") refresh
    val mockAllowed = Capability.MOCK_LOCATION.granted(ctx)
    val backgroundLocation = Capability.BACKGROUND_LOCATION.granted(ctx)
    Section(stringResource(R.string.setup_section_location)) {
        val locationPrivileged = rememberPrivileged()
        if (locationPrivileged.locationBridge) {
            var bridge by remember { mutableStateOf(settings.driving.locationForCarApps) }
            Toggle(stringResource(R.string.setup_toggle_location_for_car_apps_title), stringResource(R.string.setup_toggle_location_for_car_apps_subtitle), bridge) {
                bridge = it; settings.driving.locationForCarApps = it
            }
        }
        if (locationPrivileged.locationSwitch) {
            var locationOn by remember { mutableStateOf(settings.driving.locationOnInCar) }
            Toggle(stringResource(R.string.setup_toggle_location_on_title), stringResource(R.string.setup_toggle_location_on_subtitle), locationOn) {
                locationOn = it; settings.driving.locationOnInCar = it
            }
            var locationOff by remember { mutableStateOf(settings.driving.locationOffAfterCar) }
            Toggle(stringResource(R.string.setup_toggle_location_off_title), stringResource(R.string.setup_toggle_location_off_subtitle), locationOff) {
                locationOff = it; settings.driving.locationOffAfterCar = it
            }
            if (locationOff) {
                var offAlways by remember { mutableStateOf(settings.driving.locationOffAlways) }
                Toggle(stringResource(R.string.setup_toggle_location_off_always_title), stringResource(R.string.setup_toggle_location_off_always_subtitle), offAlways) {
                    offAlways = it; settings.driving.locationOffAlways = it
                }
            }
        }
        Toggle(stringResource(R.string.setup_toggle_car_gps_title), stringResource(R.string.setup_toggle_car_gps_subtitle), carGps) {
            carGps = it; settings.driving.carGpsForPhone = it
        }
        if (carGps) Check(stringResource(R.string.setup_check_mock_location_title), stringResource(R.string.setup_check_mock_location_subtitle), mockAllowed) {
            ctx.openFix(Capability.MOCK_LOCATION)
        }
        if (Capability.BACKGROUND_LOCATION.appliesOn(Build.VERSION.SDK_INT)) {
            Check(stringResource(R.string.setup_check_background_location_title), stringResource(R.string.setup_check_background_location_subtitle),
                backgroundLocation) { ctx.openFix(Capability.BACKGROUND_LOCATION) }
        }
    }
}

@Composable
private fun VideoSection(settings: Settings) {
    var fps60 by remember { mutableStateOf(settings.video.prefer60fps) }
    var maxH by remember { mutableIntStateOf(settings.video.maxVideoHeight) }
    var forceH264 by remember { mutableStateOf(settings.video.forceH264) }
    var softwareH264 by remember { mutableStateOf(settings.video.softwareH264Encoder) }
    var constantBitrate by remember { mutableStateOf(settings.video.constantBitrateVideo) }
    Section(stringResource(R.string.setup_section_video)) {
        Toggle(stringResource(R.string.setup_toggle_60fps_title), stringResource(R.string.setup_toggle_60fps_subtitle), fps60) { fps60 = it; settings.video.prefer60fps = it }
        Choices(stringResource(R.string.setup_choice_max_resolution), listOf(480, 720, 1080, 1440).map { "$it" to "${it}p" }, "$maxH") {
            maxH = it.toInt(); settings.video.maxVideoHeight = maxH
        }
        Text(stringResource(R.string.setup_hint_lower_resolution), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Toggle(stringResource(R.string.setup_toggle_force_h264_title), stringResource(R.string.setup_toggle_force_h264_subtitle), forceH264) { forceH264 = it; settings.video.forceH264 = it }
        if (forceH264) {
            Toggle(stringResource(R.string.setup_toggle_software_h264_title), stringResource(R.string.setup_toggle_software_h264_subtitle), softwareH264) {
                softwareH264 = it; settings.video.softwareH264Encoder = it
            }
        }
        Toggle(stringResource(R.string.setup_toggle_constant_bitrate_title), stringResource(R.string.setup_toggle_constant_bitrate_subtitle), constantBitrate) {
            constantBitrate = it; settings.video.constantBitrateVideo = it
        }
    }
}

@Composable
private fun KnownCarsSection(settings: Settings) {
    var cars by remember { mutableStateOf(settings.cars.knownCars) }
    // The car "Forget" was pressed for, asked about first.
    var forgetting by remember { mutableStateOf<String?>(null) }
    Section(stringResource(R.string.setup_section_your_cars)) {
        if (cars.isEmpty()) Text(stringResource(R.string.setup_cars_empty), style = MaterialTheme.typography.bodyMedium)
        cars.entries.sortedByDescending { it.value }.forEach { (name, time) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.setup_car_last_connected, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(time)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { forgetting = name }) { Text(stringResource(R.string.setup_action_forget)) }
            }
        }
        forgetting?.let { name ->
            AlertDialog(
                onDismissRequest = { forgetting = null },
                title = { Text(stringResource(R.string.setup_forget_car_title, name)) },
                text = { Text(stringResource(R.string.setup_forget_car_body)) },
                confirmButton = {
                    TextButton(onClick = { settings.forgetCar(name); cars = settings.cars.knownCars; forgetting = null }) {
                        Text(stringResource(R.string.setup_action_forget))
                    }
                },
                dismissButton = { TextButton(onClick = { forgetting = null }) { Text(stringResource(R.string.common_cancel)) } },
            )
        }
    }
}

@Composable
private fun TrustedHeadUnitsSection(pins: Map<String, Set<String>>, onForget: (String) -> Unit) {
    val ctx = LocalContext.current
    Section(stringResource(R.string.setup_section_trusted_head_units)) {
        Text(stringResource(R.string.setup_trusted_head_units_hint),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (pins.isEmpty()) Text(stringResource(R.string.setup_trusted_head_units_empty), style = MaterialTheme.typography.bodyMedium)
        // The trusted head unit "Forget" was pressed for (its key), asked about first.
        var forgettingPin by remember { mutableStateOf<String?>(null) }
        forgettingPin?.let { key ->
            AlertDialog(
                onDismissRequest = { forgettingPin = null },
                title = { Text(stringResource(R.string.setup_forget_car_title, headUnitLabel(ctx, key))) },
                text = { Text(stringResource(R.string.setup_forget_trusted_body)) },
                confirmButton = {
                    TextButton(onClick = { onForget(key); forgettingPin = null }) {
                        Text(stringResource(R.string.setup_action_forget))
                    }
                },
                dismissButton = { TextButton(onClick = { forgettingPin = null }) { Text(stringResource(R.string.common_cancel)) } },
            )
        }
        pins.entries.sortedBy { it.key }.forEach { (key, shas) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(headUnitLabel(ctx, key), style = MaterialTheme.typography.bodyLarge)
                    // stringResource can't run inside joinToString's lambda: get the template once, format each.
                    val fpTemplate = stringResource(R.string.setup_sha256_fingerprint)
                    Text(shas.joinToString { fpTemplate.format(it.take(16)) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { forgettingPin = key }) { Text(stringResource(R.string.setup_action_forget)) }
            }
        }
    }
}

/**
 * One-tap wireless: cars associated as companion devices start the wireless connection when their
 * Bluetooth connects, and can have their Wi-Fi approved through Shizuku. Offered for the cars
 * already used wirelessly: their Bluetooth address is a trusted head unit's key.
 */
@Composable
private fun CompanionCars(settings: Settings, trustedKeys: Set<String>) {
    val ctx = LocalContext.current
    var cars by remember { mutableStateOf(CarCompanion.cars(ctx)) }
    var shizukuWifi by remember { mutableStateOf(settings.link.companionWifiShizuku) }
    var failure by remember { mutableStateOf<String?>(null) }
    // The association's own callback reports the result; this only notices a dismissed dialog.
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { cars = CarCompanion.cars(ctx) }
    val candidates = trustedKeys.map { it.uppercase() }.filter { android.bluetooth.BluetoothAdapter.checkBluetoothAddress(it) && cars.none { c -> c.address == it } }.sorted()
    Section(stringResource(R.string.setup_section_companion)) {
        Text(stringResource(R.string.setup_companion_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        cars.forEach { car ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DirectionsCar, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Text(car.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                TextButton(onClick = { CarCompanion.remove(ctx, car); cars = CarCompanion.cars(ctx) }) { Text(stringResource(R.string.setup_action_forget)) }
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) candidates.forEach { address ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(headUnitLabel(ctx, address), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                TextButton(onClick = {
                    failure = null
                    CarCompanion.associate(ctx, address,
                        onPending = { confirm.launch(IntentSenderRequest.Builder(it).build()) },
                        onDone = { ok, why -> cars = CarCompanion.cars(ctx); failure = if (ok) null else why.orEmpty() })
                }) { Text(stringResource(R.string.setup_action_associate)) }
            }
        }
        if (cars.isEmpty() && candidates.isEmpty()) Text(stringResource(R.string.setup_companion_empty), style = MaterialTheme.typography.bodyMedium)
        failure?.let { Text(stringResource(R.string.setup_companion_failed, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        if (cars.isNotEmpty()) Toggle(stringResource(R.string.setup_toggle_companion_shizuku_title), stringResource(R.string.setup_toggle_companion_shizuku_subtitle), shizukuWifi) {
            shizukuWifi = it; settings.link.companionWifiShizuku = it
        }
    }
}

/**
 * Google's Android Auto answers the same cars: switch it off, and on again, through Shizuku
 * (pm disable-user / pm enable, never uninstalling it or clearing its data). Hidden when it isn't installed.
 */
@Composable
private fun AndroidAutoCard(refresh: Int) {
    val ctx = LocalContext.current
    val client = remember { ShizukuSetupClient(ctx) }
    var changed by remember { mutableIntStateOf(0) }
    val state = remember(refresh, changed) { client.androidAutoState() }
    if (state == ShizukuSetup.AndroidAutoState.NOT_INSTALLED) return
    val shizuku = rememberPrivileged().setupGrants
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    fun setEnabled(enabled: Boolean) {
        busy = true
        failure = null
        scope.launch {
            failure = withContext(Dispatchers.IO) { client.setAndroidAutoEnabled(enabled) }
            busy = false
            changed++
        }
    }
    Section(stringResource(R.string.aa_section_title)) {
        val enabled = state == ShizukuSetup.AndroidAutoState.ENABLED
        Text(stringResource(if (enabled) R.string.aa_state_enabled else R.string.aa_state_disabled), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        when {
            busy -> Text(stringResource(R.string.aa_working), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            !shizuku -> {
                Text(stringResource(R.string.aa_needs_shizuku), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = {
                    ctx.startSafely(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ShizukuSetup.ANDROID_AUTO, null)))
                }) { Text(stringResource(R.string.aa_app_info)) }
            }
            enabled -> Pill(stringResource(R.string.aa_action_disable), null) { confirm = true }
            else -> Pill(stringResource(R.string.aa_action_enable), null) { setEnabled(true) }
        }
        failure?.let {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.aa_failed, it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.aa_confirm_title)) },
        text = { Text(stringResource(R.string.aa_confirm_text)) },
        confirmButton = { TextButton(onClick = { confirm = false; setEnabled(false) }) { Text(stringResource(R.string.aa_confirm_action)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) } },
    )
}

/** A trusted head unit's key as the user knows it: the paired car's name, the USB accessory, or the developer server. */
@android.annotation.SuppressLint("MissingPermission") // wrapped: without BLUETOOTH_CONNECT the address is shown
private fun headUnitLabel(ctx: android.content.Context, key: String): String = when {
    key == "tcp" -> ctx.getString(R.string.huserver_label)
    key.startsWith("usb:") -> key.removePrefix("usb:").replace('|', ' ').trim().ifBlank { key }
    // The certificate the paired car showed for WPP over TCP (see WirelessConnector); a protocol name, not translated.
    key.startsWith("wpp:") -> headUnitLabel(ctx, key.removePrefix("wpp:")) + " (WPP)"
    else -> runCatching { ctx.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter?.getRemoteDevice(key)?.name }.getOrNull() ?: key
}
