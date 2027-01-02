package net.prototux.aare.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.QuirkChoice
import net.prototux.aare.car.QuirkSettings

@Composable
internal fun VehicleOverridesCard() {
    val ctx = LocalContext.current
    val settings = remember { Settings(ctx) }
    var carFixes by remember { mutableStateOf(settings.link.builtInCarFixes) }
    val file = remember { net.prototux.aare.car.VehicleOverrides.file(ctx) }
    var count by remember { mutableIntStateOf(net.prototux.aare.car.VehicleOverrides.ruleCount(ctx)) }
    var problem by remember { mutableStateOf(net.prototux.aare.car.VehicleOverrides.problem(ctx)) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } }
        }.onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_SHORT).show() }
        count = net.prototux.aare.car.VehicleOverrides.ruleCount(ctx)
        problem = net.prototux.aare.car.VehicleOverrides.problem(ctx)
    }
    Section(stringResource(R.string.vehicles_section_title)) {
        SettingText(stringResource(R.string.vehicles_hint))
        Spacer(Modifier.height(8.dp))
        Toggle(stringResource(R.string.vehicles_builtin_fixes_title), stringResource(R.string.vehicles_builtin_fixes_subtitle), carFixes) {
            carFixes = it; settings.link.builtInCarFixes = it
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.vehicles_rule_count, count), style = MaterialTheme.typography.bodyMedium)
        problem?.let { p ->
            Text(
                if (p.line != null && p.column != null) stringResource(R.string.vehicles_malformed_at, p.line, p.column, p.reason)
                else stringResource(R.string.vehicles_malformed, p.reason),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
        }
        Text(file.absolutePath, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        Row {
            TextButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text(stringResource(R.string.vehicles_import)) }
            TextButton(onClick = {
                runCatching { file.parentFile?.mkdirs(); file.writeText(net.prototux.aare.car.VehicleOverrides.template()) }
                    .onFailure { Toast.makeText(ctx, it.message, Toast.LENGTH_SHORT).show() }
                count = net.prototux.aare.car.VehicleOverrides.ruleCount(ctx)
                problem = net.prototux.aare.car.VehicleOverrides.problem(ctx)
                Toast.makeText(ctx, file.absolutePath, Toast.LENGTH_LONG).show()
            }) { Text(stringResource(R.string.vehicles_template)) }
        }
    }
}

/** One vehicles.json quirk, with its choice for one car (see VehicleOverrides.effective). */
@Composable
private fun QuirkRow(title: String, subtitle: String, value: QuirkChoice, onLabel: String, offLabel: String, onSelect: (QuirkChoice) -> Unit) {
    Column(Modifier.fillMaxWidth().spotlight(title).padding(vertical = 10.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        SettingText(subtitle)
        Spacer(Modifier.height(6.dp))
        val options = listOf(QuirkChoice.AUTOMATIC to stringResource(R.string.quirks_automatic), QuirkChoice.ON to onLabel, QuirkChoice.OFF to offLabel)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (v, label) ->
                SegmentedButton(selected = v == value, onClick = { onSelect(v) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) {
                    Text(label, maxLines = 1, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

/**
 * "Car quirks": every vehicles.json quirk that has a clear on/off meaning, overridable for one car
 * (kept with its [headUnits] in KnownHeadUnits, so Forget clears it). Automatic keeps what the
 * built-in car fixes and the user's vehicles.json say for it; On/Off force it. Only what is changed
 * here is written, so two head units of a car keep what else they have apart.
 */
@Composable
internal fun CarQuirksCard(headUnits: List<String>) {
    val known = KnownHeadUnits(LocalContext.current)
    val undo = LocalUndoOffer.current
    var q by remember(headUnits) { mutableStateOf(known.quirks(headUnits.first())) }
    val changed = q.changed
    Folded(
        stringResource(R.string.quirks_section_title),
        if (changed == 0) stringResource(R.string.quirks_all_automatic) else stringResource(R.string.quirks_changed, changed), SettingsIndex.CAR_FIXES,
    ) {
        SettingText(stringResource(R.string.quirks_hint))
        val message = stringResource(R.string.quirks_reset)
        if (changed > 0) OutlinedButton(onClick = {
            val before = headUnits.associateWith(known::quirks)
            before.forEach { (unit, had) -> known.setQuirks(unit, QuirkSettings(wireless = had.wireless)) }
            q = known.quirks(headUnits.first())
            undo?.show(message) { for ((headUnit, quirks) in before) known.setQuirks(headUnit, quirks); q = known.quirks(headUnits.first()) }
        }, modifier = Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.quirks_reset)) }
        CarQuirkRows(q) { change -> headUnits.forEach { known.setQuirks(it, change(known.quirks(it))) }; q = change(q) }
    }
}

/** How many fixes aren't on Automatic. Wireless has its own place on the car's page. */
private val QuirkSettings.changed: Int
    get() = copy(wireless = QuirkChoice.AUTOMATIC).byName().values.count { it != QuirkChoice.AUTOMATIC } + if (askProjectionSeconds != null) 1 else 0

/** Whether AARE may connect to this car wirelessly: the one of its fixes that is a choice, not a repair. */
@Composable
internal fun CarWirelessRow(headUnits: List<String>) {
    val known = KnownHeadUnits(LocalContext.current)
    var wireless by remember(headUnits) {
        mutableStateOf(headUnits.map { known.quirks(it).wireless }.firstOrNull { it != QuirkChoice.AUTOMATIC } ?: QuirkChoice.AUTOMATIC)
    }
    QuirkRow(stringResource(R.string.quirks_wireless_title), stringResource(R.string.quirks_wireless_subtitle), wireless,
        stringResource(R.string.quirks_wireless_allow), stringResource(R.string.quirks_wireless_block)) { choice ->
        wireless = choice
        headUnits.forEach { known.setQuirks(it, known.quirks(it).copy(wireless = choice)) }
    }
}

/** [set] changes the one fix that was tapped. */
@Composable
private fun CarQuirkRows(q: QuirkSettings, set: ((QuirkSettings) -> QuirkSettings) -> Unit) {
    val on = stringResource(R.string.quirks_on)
    val off = stringResource(R.string.quirks_off)
    QuirkRow(stringResource(R.string.quirks_pixel_aspect_title), stringResource(R.string.quirks_pixel_aspect_subtitle), q.pixelAspect, on, off) { choice ->
        set { it.copy(pixelAspect = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_video_resolutions_title), stringResource(R.string.quirks_video_resolutions_subtitle), q.videoResolutions, on, off) { choice ->
        set { it.copy(videoResolutions = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_single_channel_capture_title), stringResource(R.string.quirks_single_channel_capture_subtitle), q.singleChannelCapture, on, off) { choice ->
        set { it.copy(singleChannelCapture = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_wifi_media_silence_title), stringResource(R.string.quirks_wifi_media_silence_subtitle), q.wifiMediaStartSilence, on, off) { choice ->
        set { it.copy(wifiMediaStartSilence = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_wifi_guidance_silence_title), stringResource(R.string.quirks_wifi_guidance_silence_subtitle), q.wifiGuidanceStartSilence, on, off) { choice ->
        set { it.copy(wifiGuidanceStartSilence = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_media_on_gain_transient_title), stringResource(R.string.quirks_media_on_gain_transient_subtitle), q.mediaOnGainTransient, on, off) { choice ->
        set { it.copy(mediaOnGainTransient = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_pause_on_guidance_only_title), stringResource(R.string.quirks_pause_on_guidance_only_subtitle), q.pauseOnGuidanceOnly, on, off) { choice ->
        set { it.copy(pauseOnGuidanceOnly = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_ask_again_when_refused_title), stringResource(R.string.quirks_ask_again_when_refused_subtitle), q.askAgainWhenRefused, on, off) { choice ->
        set { it.copy(askAgainWhenRefused = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_changing_wifi_title), stringResource(R.string.quirks_changing_wifi_subtitle), q.changingWifi, on, off) { choice ->
        set { it.copy(changingWifi = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_force_electric_title), stringResource(R.string.quirks_force_electric_subtitle), q.forceElectric, on, off) { choice ->
        set { it.copy(forceElectric = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_exit_to_car_title), stringResource(R.string.quirks_exit_to_car_subtitle), q.exitToCar, on, off) { choice ->
        set { it.copy(exitToCar = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_mic_setup_title), stringResource(R.string.quirks_mic_setup_subtitle), q.micSetup, on, off) { choice ->
        set { it.copy(micSetup = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_video_headers_once_title), stringResource(R.string.quirks_video_headers_once_subtitle), q.videoHeadersOnce, on, off) { choice ->
        set { it.copy(videoHeadersOnce = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_start_video_on_focus_title), stringResource(R.string.quirks_start_video_on_focus_subtitle), q.startVideoOnFocus, on, off) { choice ->
        set { it.copy(startVideoOnFocus = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_keep_awake_sound_title), stringResource(R.string.quirks_keep_awake_sound_subtitle), q.keepAwakeSound, on, off) { choice ->
        set { it.copy(keepAwakeSound = choice) }
    }
    QuirkRow(stringResource(R.string.quirks_touch_as_sent_title), stringResource(R.string.quirks_touch_as_sent_subtitle), q.touchOnVisibleArea, on, off) { choice ->
        set { it.copy(touchOnVisibleArea = choice) }
    }
    AskProjectionRow(q.askProjectionSeconds) { seconds -> set { it.copy(askProjectionSeconds = seconds) } }
}

/** "Ask to be shown at connection": Automatic (null), Off (0), or how many seconds to keep asking. */
@Composable
private fun AskProjectionRow(value: Int?, onSelect: (Int?) -> Unit) {
    Column(Modifier.fillMaxWidth().spotlight(stringResource(R.string.quirks_ask_projection_title)).padding(vertical = 10.dp)) {
        Text(stringResource(R.string.quirks_ask_projection_title), style = MaterialTheme.typography.bodyLarge)
        SettingText(stringResource(R.string.quirks_ask_projection_subtitle))
        Spacer(Modifier.height(6.dp))
        val options = listOf<Pair<Int?, String>>(null to stringResource(R.string.quirks_automatic), 0 to stringResource(R.string.quirks_off)) +
            QuirkSettings.ASK_PROJECTION_CHOICES.map { it to stringResource(R.string.quirks_seconds, it) }
        // Chips, not segments: five segments squeeze "Automatic" out on a narrow phone; chips wrap.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (v, label) ->
                FilterChip(selected = v == value, onClick = { onSelect(v) }, label = { Text(label, maxLines = 1) })
            }
        }
    }
}
