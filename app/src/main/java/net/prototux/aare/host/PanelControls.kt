package net.prototux.aare.host

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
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
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.BatteryWarmUp
import net.prototux.aare.car.CarData
import net.prototux.aare.car.usesFahrenheit
import net.prototux.aare.media.Pill
import net.prototux.aare.permissions.Capability
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.HOME_BUTTON
import net.prototux.aare.ui.car.NotificationsScreen
import net.prototux.aare.ui.car.PanelButton
import net.prototux.aare.ui.car.PanelButtonsEditor
import net.prototux.aare.ui.car.PanelTile
import net.prototux.aare.ui.car.outsideTemperatureLabel
import net.prototux.aare.ui.car.panelChoice
import net.prototux.aare.ui.car.panelOrder
import net.prototux.aare.ui.theme.LocalCarDimens

/** What is in the control panel, and on the notifications' own page: the buttons and the notifications, or the choice of the buttons. */
@Composable
internal fun PanelPage(runtime: CarRuntime, modifier: Modifier) {
    val ui = runtime.ui
    val controls = rememberPhoneControls(runtime)
    var choosing by remember { mutableStateOf(false) }
    // A list to read and sort: not on the road.
    if (!choosing || ui.drivingRestricted) {
        NotificationsScreen(ui, runtime.actions, panelTiles(runtime, controls), modifier, onEdit = if (ui.drivingRestricted) null else ({ choosing = true }))
        return
    }
    BackHandler { choosing = false }
    Column(modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.panel_edit), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Pill(stringResource(R.string.dash_layout_done), selected = false, single = true, onClick = { choosing = false })
        }
        PanelButtonsEditor(panelOrder(runtime.settings.panelButtons, ui.home.buttons), ui.home.buttons, LocalCarDimens.current.touchTarget, { panelNote(it, runtime.settings) }) {
            runtime.settings.panelButtons = panelChoice(it, ui.home.buttons)
        }
    }
}

/** What [button] needs before it is in the panel, if that isn't there now. */
@Composable
internal fun panelNote(button: PanelButton, settings: Settings): String? {
    val context = LocalContext.current
    return when (button) {
        PanelButton.WARM_UP -> if (BatteryWarmUp.current.collectAsState().value == null) R.string.panel_note_warm_up else null
        PanelButton.DO_NOT_DISTURB -> if (!Capability.DO_NOT_DISTURB.granted(context)) R.string.panel_note_dnd else null
        PanelButton.CAR_DATA -> if (!settings.carDataApp) R.string.panel_note_car_data else null
        else -> null
    }?.let { stringResource(it) }
}

/** The phone's own switches while the panel is up. */
private class PhoneControls(private val context: Context, private val scope: CoroutineScope, private val tell: (Int, Int) -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val cameras = context.getSystemService(CameraManager::class.java)

    /** Goes up with every change of a setting or a switch: reading it has the tiles drawn again. */
    var changes by mutableIntStateOf(0)

    /** Null on a phone without one, or while an app has the camera. */
    var torch by mutableStateOf<Boolean?>(null)
        private set
    private var torchCamera: String? = null

    val ringer: Int get() = audio.ringerMode
    fun switchRinger() = attempt(R.string.panel_ringer) {
        audio.ringerMode = if (audio.ringerMode == AudioManager.RINGER_MODE_NORMAL) AudioManager.RINGER_MODE_VIBRATE else AudioManager.RINGER_MODE_NORMAL
    }

    val quiet: Boolean get() = notifications.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL
    fun switchQuiet() = attempt(R.string.panel_dnd) {
        val on = quiet
        notifications.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        // Android 15 lets an app end only what it began, and says nothing.
        if (on) scope.launch { delay(700); if (quiet) tell(R.string.panel_dnd, R.string.panel_dnd_from_phone) }
    }

    fun switchTorch() = attempt(R.string.panel_flashlight) { torchCamera?.let { cameras.setTorchMode(it, torch != true) } }

    private fun attempt(name: Int, change: () -> Unit) { runCatching(change).onFailure { tell(name, R.string.panel_refused) } }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { changes++ }
    }
    private val torches = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (torchCamera == null) torchCamera = cameraId
            if (cameraId == torchCamera) torch = enabled
        }
        override fun onTorchModeUnavailable(cameraId: String) { if (cameraId == torchCamera) torch = null }
    }

    fun start() {
        val filter = IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION).apply { addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED) }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        runCatching { cameras?.registerTorchCallback(torches, null) }
    }

    fun stop() {
        context.unregisterReceiver(receiver)
        runCatching { cameras?.unregisterTorchCallback(torches) }
    }
}

@Composable
private fun rememberPhoneControls(runtime: CarRuntime): PhoneControls {
    val scope = rememberCoroutineScope()
    val controls = remember(runtime) {
        val context = runtime.context
        PhoneControls(context, scope) { title, text -> runtime.notice(context.getString(title), context.getString(text)) }
    }
    DisposableEffect(controls) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> controls.changes++ }
        runtime.settings.registerListener(listener)
        controls.start()
        onDispose { runtime.settings.unregisterListener(listener); controls.stop() }
    }
    return controls
}

/** The panel's buttons in the user's order, as they are now. One that could do nothing is left out. */
@Composable
private fun panelTiles(runtime: CarRuntime, phone: PhoneControls): List<PanelTile> {
    val ui = runtime.ui
    val settings = runtime.settings
    // The settings and the phone's switches aren't states to be told of by themselves.
    @Suppress("UNUSED_EXPRESSION") phone.changes
    return panelOrder(settings.panelButtons, ui.home.buttons).mapNotNull { id ->
        val button = PanelButton.byId(id)
        if (button != null) tile(button, runtime, phone)
        else ui.home.buttons.firstOrNull { HOME_BUTTON + it.id == id }?.let { action ->
            PanelTile(id, action.label, Icons.Rounded.Home, busy = action.running, asks = action.takeIf { it.confirm }) { runtime.actions.runHomeAction(action.id) }
        }
    }
}

/** What each button does; null while it can't. */
@Composable
private fun tile(button: PanelButton, runtime: CarRuntime, phone: PhoneControls): PanelTile? {
    val ui = runtime.ui
    val settings = runtime.settings
    val label = stringResource(button.label)
    fun switch(on: Boolean, value: String? = null, set: (Boolean) -> Unit) = PanelTile(button.id, label, button.icon, on, value) { set(!on) }
    fun app(kind: CarAppKind) = ui.apps.firstOrNull { it.kind == kind }?.let { app ->
        PanelTile(button.id, if (kind == CarAppKind.EXIT) app.label else label, button.icon) { ui.panelOpen = false; runtime.actions.openApp(app) }
    }
    return when (button) {
        PanelButton.WARM_UP -> BatteryWarmUp.current.collectAsState().value?.let { warmUp ->
            val on by warmUp.on.collectAsState()
            val temperature by remember { CarData.state.map { it.energyModel?.value?.batteryTemperatureC }.distinctUntilChanged() }.collectAsState(CarData.state.value.energyModel?.value?.batteryTemperatureC)
            switch(on, temperature?.let { outsideTemperatureLabel(it, usesFahrenheit()) }, warmUp::set)
        }
        PanelButton.CAR_SCREEN -> app(CarAppKind.EXIT)
        PanelButton.CAR_DATA -> app(CarAppKind.CAR_DATA)
        PanelButton.RINGER -> {
            val silent = phone.ringer != AudioManager.RINGER_MODE_NORMAL
            val value = when (phone.ringer) { AudioManager.RINGER_MODE_NORMAL -> null; AudioManager.RINGER_MODE_VIBRATE -> R.string.panel_ringer_vibrates; else -> R.string.panel_ringer_silent }
            PanelTile(button.id, label, if (silent) Icons.Rounded.Vibration else Icons.AutoMirrored.Rounded.VolumeUp, !silent, value?.let { stringResource(it) }, run = phone::switchRinger)
        }
        PanelButton.DO_NOT_DISTURB -> if (Capability.DO_NOT_DISTURB.granted(runtime.context)) switch(phone.quiet) { phone.switchQuiet() } else null
        PanelButton.FLASHLIGHT -> phone.torch?.let { switch(it) { phone.switchTorch() } }
        PanelButton.COLORS -> {
            val (icon, value, next) = when (settings.carTheme) {
                Settings.THEME_DARK -> Triple(Icons.Rounded.DarkMode, R.string.setup_choice_dark, Settings.THEME_LIGHT)
                Settings.THEME_LIGHT -> Triple(Icons.Rounded.LightMode, R.string.setup_choice_light, Settings.THEME_AUTO)
                else -> Triple(Icons.Rounded.Contrast, R.string.setup_choice_colors_auto, Settings.THEME_DARK)
            }
            PanelTile(button.id, label, icon, value = stringResource(value)) { settings.carTheme = next }
        }
        PanelButton.READ_ALOUD -> switch(settings.readMessagesAloud) { settings.readMessagesAloud = it }
        PanelButton.BANNERS -> switch(settings.messageBanners) { settings.messageBanners = it }
        PanelButton.APPS_BESIDE -> if (ui.layout.floats) switch(ui.sharesScreen, set = runtime.actions::setSharesScreen) else null
        PanelButton.PASSENGER -> switch(settings.ignoreDriving) { settings.ignoreDriving = it }
        PanelButton.SETTINGS -> app(CarAppKind.SETTINGS)
    }
}
