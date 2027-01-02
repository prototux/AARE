package net.prototux.aare.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

/**
 * How AARE connects, for every car: wireless and Bluetooth, the picture, location, and what only some cars need. What
 * one car does differently is on its own page ([CarConnectionCard]).
 */
@Composable
internal fun ConnectionSettings(settings: Settings, refresh: Int, expert: Boolean) {
    var wireless by remember { mutableStateOf(settings.link.wireless) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        ConnectingSection(settings, wireless) { wireless = it; settings.link.wireless = it }
        VideoSection(settings, expert)
        LocationSection(settings, refresh)
        MoreSection(settings, wireless, refresh)
        AndroidAutoCard(refresh)
    }
}

@Composable
private fun ConnectingSection(settings: Settings, wireless: Boolean, onWireless: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    Section(stringResource(R.string.setup_section_connecting)) {
        Toggle(stringResource(R.string.setup_toggle_wireless_title), stringResource(R.string.setup_toggle_wireless_subtitle), wireless) { onWireless(it); if (it) ProjectionService.probeWireless(ctx) }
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
    }
}

/** What most cars connect without. */
private val MORE = listOf(
    R.string.setup_choice_wireless_compat, R.string.setup_toggle_wpp_over_tcp_title, R.string.setup_toggle_auto_pair_title,
    R.string.setup_toggle_companion_shizuku_title, R.string.setup_bt_address_label,
)

@Composable
private fun MoreSection(settings: Settings, wireless: Boolean, refresh: Int) {
    val ctx = LocalContext.current
    var wppOverTcp by remember { mutableStateOf(settings.link.wppOverTcp) }
    var wirelessCompat by remember { mutableStateOf(settings.link.wirelessCompatibility) }
    var autoPair by remember { mutableStateOf(settings.link.autoPairCarBluetooth) }
    var shizukuWifi by remember { mutableStateOf(settings.link.companionWifiShizuku) }
    var btAddr by remember { mutableStateOf(settings.link.phoneBluetoothAddress) }
    val oneTap = remember(refresh) { CarCompanion.cars(ctx).isNotEmpty() }
    Folded(stringResource(R.string.connection_more_title), stringResource(R.string.connection_more_line), MORE) {
        if (wireless) {
            Choices(stringResource(R.string.setup_choice_wireless_compat), listOf(
                HandshakeChoice.AUTO to stringResource(R.string.setup_choice_wireless_compat_auto),
                HandshakeChoice.BUILT_IN to stringResource(R.string.setup_choice_wireless_compat_builtin),
                HandshakeChoice.ADAPTER to stringResource(R.string.setup_choice_wireless_compat_adapter),
            ), wirelessCompat) { wirelessCompat = it; settings.link.wirelessCompatibility = it }
            SettingText(stringResource(R.string.setup_hint_wireless_compat))
            Spacer(Modifier.height(8.dp))
            // Needs Android 11, and the standard order of the setup messages.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wirelessCompat != HandshakeChoice.ADAPTER) {
                Toggle(stringResource(R.string.setup_toggle_wpp_over_tcp_title), stringResource(R.string.setup_toggle_wpp_over_tcp_subtitle), wppOverTcp) {
                    wppOverTcp = it; settings.link.wppOverTcp = it
                    // Either way: off drops what was stored (the cars' Wi-Fi passwords too), on gives cars that failed before another try.
                    net.prototux.aare.transport.wireless.WppTcpConfigs(ctx).forgetAll()
                }
            }
            // For the cars with one-tap wireless, which is on each car's page.
            if (oneTap) Toggle(stringResource(R.string.setup_toggle_companion_shizuku_title), stringResource(R.string.setup_toggle_companion_shizuku_subtitle), shizukuWifi, chip = R.string.chip_shizuku) {
                shizukuWifi = it; settings.link.companionWifiShizuku = it
            }
        }
        Toggle(stringResource(R.string.setup_toggle_auto_pair_title), stringResource(R.string.setup_toggle_auto_pair_subtitle), autoPair, chip = R.string.chip_shizuku) {
            autoPair = it; settings.link.autoPairCarBluetooth = it
        }
        Spacer(Modifier.height(8.dp))
        // Nothing to type once AARE has read it itself.
        if (btAddr.isEmpty() && settings.link.phoneBluetoothAddressRead.isNotEmpty()) PhoneAddressFound()
        else OutlinedTextField(btAddr, { btAddr = it; settings.link.phoneBluetoothAddress = it.trim() }, Modifier.fillMaxWidth().spotlight(stringResource(R.string.setup_bt_address_label)),
            label = { Text(stringResource(R.string.setup_bt_address_label)) },
            supportingText = { Text(stringResource(R.string.setup_bt_address_hint)) },
            singleLine = true)
    }
}

@Composable
private fun PhoneAddressFound() = Column(Modifier.fillMaxWidth().spotlight(stringResource(R.string.setup_bt_address_label))) {
    Text(stringResource(R.string.setup_bt_address_label), style = MaterialTheme.typography.bodyLarge)
    Text(stringResource(R.string.setup_bt_address_found), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Builds without the check (stores that update the app themselves) have nothing to set here. */
@Composable
internal fun UpdatesSection(settings: Settings) {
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

private val LOCATION = listOf(
    R.string.setup_toggle_location_for_car_apps_title, R.string.setup_toggle_location_on_title, R.string.setup_toggle_location_off_title,
    R.string.setup_toggle_location_off_always_title, R.string.setup_toggle_car_gps_title, R.string.setup_check_mock_location_title,
    R.string.setup_check_background_location_title,
)

@Composable
private fun LocationSection(settings: Settings, refresh: Int) {
    val ctx = LocalContext.current
    var carGps by remember { mutableStateOf(settings.driving.carGpsForPhone) }
    // Read here, not in the lambda below, so coming back from Developer options re-checks it.
    @Suppress("UNUSED_EXPRESSION") refresh
    val mockAllowed = Capability.MOCK_LOCATION.granted(ctx)
    val backgroundLocation = Capability.BACKGROUND_LOCATION.granted(ctx)
    Folded(stringResource(R.string.setup_section_location), stringResource(R.string.connection_location_line), LOCATION) {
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
private fun VideoSection(settings: Settings, expert: Boolean) {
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
        if (!expert) return@Section
        Toggle(stringResource(R.string.setup_toggle_force_h264_title), stringResource(R.string.setup_toggle_force_h264_subtitle), forceH264) { forceH264 = it; settings.video.forceH264 = it }
        if (forceH264) {
            Toggle(stringResource(R.string.setup_toggle_software_h264_title), stringResource(R.string.setup_toggle_software_h264_subtitle), softwareH264, chip = R.string.chip_next_connection) {
                softwareH264 = it; settings.video.softwareH264Encoder = it
            }
        }
        Toggle(stringResource(R.string.setup_toggle_constant_bitrate_title), stringResource(R.string.setup_toggle_constant_bitrate_subtitle), constantBitrate, chip = R.string.chip_next_connection) {
            constantBitrate = it; settings.video.constantBitrateVideo = it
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
