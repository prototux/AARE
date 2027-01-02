package net.prototux.aare.ui

import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.audio.CaptureMethod
import net.prototux.aare.audio.CaptureMethods
import net.prototux.aare.audio.CaptureOrder
import net.prototux.aare.audio.CaptureStatus
import net.prototux.aare.audio.CaptureStatus.Reason
import net.prototux.aare.audio.CaptureStatus.State
import net.prototux.aare.audio.SoundOutput
import net.prototux.aare.permissions.Capability
import net.prototux.aare.root.Root
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.tts.VoiceEngines
import rikka.shizuku.Shizuku

/**
 * The car audio page (the design chosen in docs/decisions.md): what you hear in the car and through
 * which method, the method selector, the methods in the order AARE tries them, why the others aren't
 * used, navigation voice, then the car microphone and the sound settings. Everything comes from
 * CaptureStatus.
 */
@Composable
internal fun AudioSettings(settings: Settings, state: ProjectionService.State, refresh: Int, recheck: () -> Unit, openVisuals: () -> Unit) {
    val ctx = LocalContext.current
    val live by CaptureStatus.live.collectAsState()
    var forced by remember { mutableStateOf(settings.sound.forcedCaptureMethod) }
    var voiceEnabled by remember { mutableStateOf(settings.sound.carVoice) }
    var mutePhone by remember { mutableStateOf(settings.sound.mutePhoneWhileCapturing) }
    var keepNotifications by remember { mutableStateOf(settings.sound.keepNotificationsWhileCapturing) }
    var captureDetails by remember { mutableStateOf(false) }
    if (captureDetails) PlaybackCaptureDetails { captureDetails = false }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == android.app.Activity.RESULT_OK && r.data != null) ProjectionService.giveAudioConsent(ctx, r.resultCode, r.data!!)
        recheck()
    }
    // Shizuku's answer to the permission request (and Shizuku starting or stopping) arrives here.
    val privileged = rememberPrivileged()
    @Suppress("UNUSED_EXPRESSION") refresh
    val voiceDefault = VoiceEngines.aareIsDefault(ctx)
    val voiceSpeaker = VoiceEngines.delegate(ctx, settings.sound.voiceEngine)
    val voiceReady = voiceEnabled && voiceDefault && voiceSpeaker != null
    val setup = CaptureMethods.setup(ctx, state.audioCapture, privileged)
    val report = CaptureStatus.report(setup, live, settings.sound.captureRefusals, forced)
    // The system app (Magisk module) is on its way out: shown only where it is installed.
    val shown = report.methods.filter { it.method != CaptureMethod.AUDIO_POLICY || setup.privileged }
    // Screen capture is offered only when nothing better can work, so nobody grants a right AARE won't use.
    val othersWork = shown.any { it.method != CaptureMethod.PLAYBACK_CAPTURE && (it.state == State.IN_USE || it.state == State.BACKUP) }
    val act = Actions(
        allowRoot = { Root.ask(ctx) { recheck() } },
        openShizuku = { ctx.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)?.let { ctx.startSafely(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
        allowShizuku = { runCatching { Shizuku.requestPermission(SHIZUKU_REQUEST) } },
        allowCapture = {
            // Android's own app list doesn't say any app will do: tell them over it.
            if (Build.VERSION.SDK_INT >= 34 && keepNotifications) {
                Toast.makeText(ctx, R.string.audio_capture_pick_any_app, Toast.LENGTH_LONG).show()
            }
            Capability.SCREEN_CAPTURE.fixIntent(ctx)?.let(consent::launch)
        },
        captureInfo = { captureDetails = true },
    )
    val known = remember { KnownHeadUnits(ctx) }
    val car = remember { settings.cars.lastHeadUnit?.takeIf { known.carName(it) != null } }
    var output by remember { mutableStateOf(settings.sound.soundOutput) }
    var carOutput by remember { mutableStateOf(car?.let(known::soundOutput)) }
    // How the sound gets to the car matters only while some car gets it through AARE.
    val throughAare = output.throughCar || carOutput?.throughCar == true
    var carAudio by remember { mutableStateOf(settings.sound.carAudio) }
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (throughAare && carAudio) StatusCard(report, voiceReady = voiceReady, mutePhone = mutePhone)
        SoundOutputSection(
            output, { output = it; settings.sound.soundOutput = it },
            car?.let { known.carName(it).orEmpty().ifBlank { it } }, carOutput, { carOutput = it; known.setSoundOutput(car.orEmpty(), it) },
            canHold = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && (privileged.shellAudioHelper || privileged.audioRoot),
        ) {
            if (!throughAare) return@SoundOutputSection
            Toggle(stringResource(R.string.audio_toggle_enable_title), stringResource(R.string.audio_toggle_enable_subtitle), carAudio) {
                carAudio = it; settings.sound.carAudio = it
            }
            // Nothing better can work: the one thing to tap is here, not only under the methods.
            if (carAudio && !othersWork && shown.any { it.needsConsent }) OutlinedButton(onClick = act.allowCapture) {
                Text(stringResource(R.string.audio_action_allow_capture))
            }
            Spacer(Modifier.height(12.dp))
        }
        MusicSection(settings)
        if (throughAare) CarVoiceSection(voiceEnabled, { voiceEnabled = it; settings.sound.carVoice = it }, voiceDefault, voiceSpeaker)
        CarMicSection(settings)
        VisualsEntry(settings, openVisuals)
        if (throughAare) Folded(
            stringResource(R.string.audio_how_title), forced?.let { stringResource(it.title) } ?: stringResource(R.string.audio_force_automatic), HOW_SETTINGS,
        ) {
            MethodChoice(shown, forced) { forced = it; settings.sound.forcedCaptureMethod = it }
            CaptureSwitches(
                settings = settings,
                audioCapture = state.audioCapture,
                mutePhone = mutePhone,
                onMutePhone = { mutePhone = it; settings.sound.mutePhoneWhileCapturing = it },
                keepNotifications = keepNotifications,
                onKeepNotifications = { keepNotifications = it; settings.sound.keepNotificationsWhileCapturing = it },
                allowCapture = act.allowCapture,
            )
            // Screen capture is (or would be) the method, and Android still asks for it after each restart.
            val consentTip = !othersWork && shown.any { it.method == CaptureMethod.PLAYBACK_CAPTURE } &&
                remember(state.audioCapture) { !CaptureMethods.consentWithoutAsking(ctx) }
            Part(R.string.audio_tried_title) {
                for (e in shown) TriedRow(
                    e, report.connected, offerCapture = !othersWork, allowCapture = act.allowCapture,
                    onInfo = if (e.method == CaptureMethod.PLAYBACK_CAPTURE) act.captureInfo else null,
                )
                if (consentTip) ConsentTip()
            }
            Part(if (report.active != null) R.string.audio_why_not_title else R.string.audio_what_needs_title) {
                for (e in shown.filter { it.method != report.active }) WhyNotRow(e, act, offerCapture = !othersWork)
            }
            Part(R.string.audio_about_title) {
                for ((t, b) in listOf(
                    R.string.audio_about_routing_title to R.string.audio_about_routing,
                    R.string.audio_about_recording_title to R.string.audio_about_recording,
                    R.string.audio_about_capture_title to R.string.audio_about_capture,
                )) Column(Modifier.padding(vertical = 6.dp)) {
                    Text(stringResource(t), style = MaterialTheme.typography.bodyLarge)
                    SettingText(stringResource(b))
                }
            }
        }
    }
}

/** What's folded away under *How AARE captures the sound*: it opens by itself for the search and *Fix a problem*. */
private val HOW_SETTINGS = listOf(
    R.string.audio_how_title, R.string.audio_tried_title, R.string.audio_about_title,
    R.string.audio_toggle_full_volume_title, R.string.audio_toggle_mute_phone_title, R.string.audio_toggle_keep_notifications_title,
)

private val CaptureStatus.Entry.needsConsent get() = method == CaptureMethod.PLAYBACK_CAPTURE && state == State.NEEDS_SETUP

@Composable
private fun MethodChoice(shown: List<CaptureStatus.Entry>, forced: CaptureMethod?, onForced: (CaptureMethod?) -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Warning, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.audio_force_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
    }
    Spacer(Modifier.height(8.dp))
    Select(null, listOf(AUTOMATIC to stringResource(R.string.audio_force_automatic)) + shown.map { it.method.name to stringResource(it.method.title) },
        forced?.name ?: AUTOMATIC) { v -> onForced(CaptureMethod.entries.firstOrNull { it.name == v }) }
}

/** One titled part of a folded section. */
@Composable
private fun Part(title: Int, content: @Composable () -> Unit) {
    val name = stringResource(title)
    Text(name, Modifier.padding(top = 20.dp, bottom = 4.dp).spotlight(name), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    content()
}

/** Where the sound plays: for every car, and for the one connected last ([carName], null before the first drive). [mainSwitch] comes first. */
@Composable
private fun SoundOutputSection(
    output: SoundOutput,
    onOutput: (SoundOutput) -> Unit,
    carName: String?,
    carOutput: SoundOutput?,
    onCarOutput: (SoundOutput?) -> Unit,
    canHold: Boolean,
    mainSwitch: @Composable () -> Unit,
) {
    val options = SoundOutput.entries.map { it.id to stringResource(outputName(it)) }
    Section(stringResource(R.string.sound_output_title)) {
        mainSwitch()
        Select(null, options, output.id) { id -> SoundOutput.byId(id)?.let(onOutput) }
        if (carName != null) {
            Spacer(Modifier.height(12.dp))
            Select(stringResource(R.string.quirks_for_car, carName), listOf(SAME to stringResource(R.string.sound_output_same)) + options,
                carOutput?.id ?: SAME) { onCarOutput(SoundOutput.byId(it)) }
        }
        Spacer(Modifier.height(8.dp))
        val shown = carOutput ?: output
        val hints = listOfNotNull(
            when (shown) {
                SoundOutput.CAR -> R.string.sound_output_hint_car
                SoundOutput.BLUETOOTH -> R.string.sound_output_hint_bluetooth
                SoundOutput.SPEAKER, SoundOutput.JACK -> R.string.sound_output_hint_phone
            },
            if (shown.throughCar) null else if (canHold) R.string.sound_output_hint_held else R.string.sound_output_hint_not_held,
            R.string.sound_output_hint_next,
        )
        for (h in hints) Text(stringResource(h), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The choice for one car that leaves it to the one for every car. */
private const val SAME = "same"

private fun outputName(o: SoundOutput): Int = when (o) {
    SoundOutput.CAR -> R.string.sound_output_car
    SoundOutput.BLUETOOTH -> R.string.sound_output_bluetooth
    SoundOutput.SPEAKER -> R.string.sound_output_speaker
    SoundOutput.JACK -> R.string.sound_output_jack
}

private class Actions(
    val allowRoot: () -> Unit,
    val openShizuku: () -> Unit,
    val allowShizuku: () -> Unit,
    val allowCapture: () -> Unit,
    val captureInfo: () -> Unit,
)

/** What screen-capture audio covers and what it doesn't, opened from the info button on its row. */
@Composable
private fun PlaybackCaptureDetails(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.audio_playback_details_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.audio_playback_details), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.audio_playback_details_adb), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
                ConsentCommand()
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) } },
    )
}

/**
 * The one adb command that lets Android give the screen-capture consent without asking (the
 * PROJECT_MEDIA app-op), which AARE then takes back by itself after a restart. Shown while it isn't set.
 */
@Composable
private fun ConsentTip() {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.secondaryContainer).padding(12.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Lightbulb, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.audio_consent_tip_title), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(stringResource(R.string.audio_consent_tip), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(6.dp))
            ConsentCommand()
        }
    }
}

/** [CONSENT_COMMAND], selectable, with a button that copies it. */
@Composable
private fun ConsentCommand() {
    val ctx = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        SelectionContainer(Modifier.weight(1f)) {
            Text(CONSENT_COMMAND, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        TextButton(onClick = {
            val clip = ctx.getSystemService(android.content.ClipboardManager::class.java)
            clip?.setPrimaryClip(android.content.ClipData.newPlainText("adb", CONSENT_COMMAND))
            Toast.makeText(ctx, R.string.audio_consent_tip_copied, Toast.LENGTH_SHORT).show()
        }) { Text(stringResource(R.string.audio_consent_tip_copy)) }
    }
}

private const val CONSENT_COMMAND = "adb shell appops set net.prototux.aare PROJECT_MEDIA allow"

/** What you hear in the car: three plain answers, then the method in use. */
@Composable
private fun StatusCard(report: CaptureStatus.Report, voiceReady: Boolean, mutePhone: Boolean) {
    val active = report.active
    val ok = active != null
    val bg = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
    val fg = if (ok) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(bg).padding(20.dp)) {
        Text(stringResource(if (report.connected) R.string.audio_status_title else R.string.audio_status_title_expected),
            style = MaterialTheme.typography.labelLarge, color = fg)
        Spacer(Modifier.height(8.dp))
        val split = active in CaptureOrder.POLICY
        val mixed = active == CaptureMethod.SHIZUKU
        val capture = active == CaptureMethod.PLAYBACK_CAPTURE
        Answer(stringResource(R.string.audio_status_working), if (ok) Mark.YES else Mark.NO, null, fg)
        Answer(
            stringResource(R.string.audio_status_apart),
            when {
                split -> Mark.YES
                mixed || (capture && voiceReady) -> Mark.PARTLY
                else -> Mark.NO
            },
            when {
                mixed -> stringResource(R.string.audio_status_apart_mixed)
                capture && voiceReady -> stringResource(R.string.audio_status_apart_voice)
                capture -> stringResource(R.string.audio_status_apart_none)
                else -> null
            }, fg)
        Answer(
            stringResource(R.string.audio_status_quiet),
            when {
                split || mixed -> Mark.YES
                capture && mutePhone -> Mark.PARTLY
                else -> Mark.NO
            },
            when {
                capture && mutePhone -> stringResource(R.string.audio_status_quiet_muted)
                capture -> stringResource(R.string.audio_status_quiet_not)
                else -> null
            },
            fg,
        )
        Spacer(Modifier.height(8.dp))
        val name = active?.let { stringResource(it.title) } ?: stringResource(R.string.audio_status_none)
        Text(stringResource(R.string.audio_status_active, name) + if (report.forced != null) " " + stringResource(R.string.audio_status_forced) else "",
            style = MaterialTheme.typography.bodyMedium, color = fg)
    }
}

private enum class Mark { YES, PARTLY, NO }

@Composable
private fun Answer(text: String, mark: Mark, note: String?, fg: Color) {
    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
        val (icon, tint) = when (mark) {
            Mark.YES -> Icons.Rounded.CheckCircle to fg
            // Works, not fully: neutral, not red.
            Mark.PARTLY -> Icons.Rounded.Contrast to fg.copy(alpha = 0.75f)
            Mark.NO -> Icons.Rounded.Cancel to MaterialTheme.colorScheme.error
        }
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = fg)
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = fg) }
        }
    }
}

/** One method in the order tried: its name and one status word (or the screen-capture authorization). */
@Composable
private fun TriedRow(
    e: CaptureStatus.Entry,
    connected: Boolean,
    offerCapture: Boolean,
    allowCapture: () -> Unit,
    onInfo: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val (icon, tint) = stateIcon(e.state)
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Text(stringResource(e.method.title), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (onInfo != null) {
            IconButton(onClick = onInfo) {
                Icon(Icons.Rounded.Info, stringResource(R.string.common_details), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (e.method == CaptureMethod.PLAYBACK_CAPTURE && offerCapture && e.state == State.NEEDS_SETUP) {
            OutlinedButton(onClick = allowCapture) { Text(stringResource(R.string.audio_action_allow_capture)) }
        } else {
            Text(stateWord(e, connected), style = MaterialTheme.typography.labelMedium, color = tint)
        }
    }
}

/** A method that isn't the one in use: what it needs, why it isn't used, and what to do about it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhyNotRow(e: CaptureStatus.Entry, act: Actions, offerCapture: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        val (icon, tint) = stateIcon(e.state)
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(e.method.title), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (e.method == CaptureMethod.PLAYBACK_CAPTURE) {
                    IconButton(onClick = act.captureInfo) {
                        Icon(Icons.Rounded.Info, stringResource(R.string.common_details), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(vertical = 4.dp)) {
                for (t in tags(e.method)) Text(stringResource(t), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 7.dp, vertical = 3.dp))
            }
            Text(whyText(e), style = MaterialTheme.typography.bodySmall, color = tint)
            val action: Pair<Int, () -> Unit>? = when (e.reason) {
                Reason.ROOT_NOT_ALLOWED -> R.string.audio_action_allow_root to act.allowRoot
                Reason.SHIZUKU_NOT_RUNNING -> R.string.audio_action_open_shizuku to act.openShizuku
                Reason.SHIZUKU_NOT_ALLOWED -> R.string.audio_action_allow_shizuku to act.allowShizuku
                Reason.NO_CONSENT -> if (offerCapture) R.string.audio_action_allow_capture to act.allowCapture else null
                else -> null
            }
            action?.let { (label, run) -> OutlinedButton(onClick = run, modifier = Modifier.padding(top = 4.dp)) { Text(stringResource(label)) } }
        }
    }
}

/**
 * Navigation voice through AARE's voice engine: whether it's on, whether AARE is the phone's voice
 * engine (the one step only the user can do, in the system settings), and which engine speaks.
 */
@Composable
private fun CarVoiceSection(
    enabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    isDefault: Boolean,
    speaker: VoiceEngines.Engine?,
) {
    val ctx = LocalContext.current
    Section(stringResource(R.string.voice_section_title)) {
        Toggle(stringResource(R.string.voice_toggle_title), stringResource(R.string.voice_toggle_subtitle), enabled, onChange = onEnabled)
        if (!enabled) return@Section
        Spacer(Modifier.height(4.dp))
        Check(
            stringResource(R.string.voice_default_title),
            if (isDefault) stringResource(R.string.voice_default_ready) else stringResource(R.string.voice_default_not_ready),
            isDefault,
        ) {
            runCatching { ctx.startActivity(VoiceEngines.settingsIntent()) }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            speaker?.let { stringResource(R.string.voice_speaks_with, it.label) } ?: stringResource(R.string.voice_no_engine),
            style = MaterialTheme.typography.bodyMedium,
            color = if (speaker == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A section folded by default, with [line] on what's set in it. Opened with a tap, or for a search that leads to one of [settings]. */
@Composable
private fun Folded(title: String, line: String, settings: List<Int>, content: @Composable () -> Unit) {
    val light = LocalSpotlight.current
    val wanted = light != null && settings.any { light.names(stringResource(it)) }
    var open by rememberSaveable(title, wanted) { mutableStateOf(wanted) }
    val state = stringResource(if (open) R.string.fix_open else R.string.fix_closed)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { open = !open }.semantics { stateDescription = state }.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).spotlight(title)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        }
        if (open) Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) { content() }
    }
}

@Composable
private fun CarMicSection(settings: Settings) {
    var carMic by remember { mutableStateOf(settings.sound.carMicForPhoneApps) }
    Section(stringResource(R.string.audio_section_car_mic)) {
        Toggle(stringResource(R.string.audio_toggle_car_mic_title), stringResource(R.string.audio_toggle_car_mic_subtitle), carMic, chip = R.string.chip_root_or_shizuku) {
            carMic = it; settings.sound.carMicForPhoneApps = it
        }
        if (carMic) {
            val ready = rememberPrivileged().carMic
            Text(stringResource(when {
                ready -> R.string.audio_car_mic_ready
                Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> R.string.audio_car_mic_needs_android10
                else -> R.string.audio_car_mic_needs_shizuku
            }), style = MaterialTheme.typography.bodyMedium, color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
        }
    }
}

/** What changes with the way the sound is captured: how loud it is sent, and what the phone does meanwhile. */
@Composable
private fun CaptureSwitches(
    settings: Settings,
    audioCapture: Boolean,
    mutePhone: Boolean,
    onMutePhone: (Boolean) -> Unit,
    keepNotifications: Boolean,
    onKeepNotifications: (Boolean) -> Unit,
    allowCapture: () -> Unit,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        var fullVolume by remember { mutableStateOf(settings.sound.carAudioFullVolume) }
        Toggle(stringResource(R.string.audio_toggle_full_volume_title), stringResource(R.string.audio_toggle_full_volume_subtitle), fullVolume, warns = true, chip = R.string.chip_next_connection) {
            fullVolume = it; settings.sound.carAudioFullVolume = it
        }
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Toggle(stringResource(R.string.audio_toggle_mute_phone_title), stringResource(R.string.audio_toggle_mute_phone_subtitle), mutePhone, onChange = onMutePhone)
    }
    if (Build.VERSION.SDK_INT >= 34) {
        Toggle(
            stringResource(R.string.audio_toggle_keep_notifications_title),
            stringResource(if (keepNotifications) R.string.audio_toggle_keep_notifications_on else R.string.audio_toggle_keep_notifications_off),
            keepNotifications,
            onChange = onKeepNotifications,
        )
        if (audioCapture) {
            Text(stringResource(R.string.audio_keep_notifications_next_time),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = allowCapture, modifier = Modifier.padding(top = 4.dp)) {
                Text(stringResource(R.string.audio_action_allow_capture))
            }
        }
    }
}

@Composable
private fun stateIcon(s: State): Pair<ImageVector, Color> = when (s) {
    State.IN_USE -> Icons.Rounded.CheckCircle to MaterialTheme.colorScheme.primary
    State.BACKUP -> Icons.Rounded.RadioButtonChecked to MaterialTheme.colorScheme.primary
    State.FAILED, State.REFUSED_LAST_DRIVE -> Icons.Rounded.Cancel to MaterialTheme.colorScheme.error
    State.NEEDS_SETUP -> Icons.Rounded.Warning to MaterialTheme.colorScheme.tertiary
    State.NOT_AVAILABLE, State.NOT_TRIED -> Icons.Rounded.RemoveCircleOutline to MaterialTheme.colorScheme.outline
}

@Composable
private fun stateWord(e: CaptureStatus.Entry, connected: Boolean): String = stringResource(when (e.state) {
    State.IN_USE -> if (connected) R.string.audio_state_in_use else R.string.audio_state_expected
    State.BACKUP -> R.string.audio_state_backup
    State.FAILED -> R.string.audio_state_failed
    State.REFUSED_LAST_DRIVE -> R.string.audio_state_refused
    State.NEEDS_SETUP -> R.string.audio_state_needs_setup
    State.NOT_AVAILABLE -> R.string.audio_state_not_available
    State.NOT_TRIED -> R.string.audio_state_not_tried
})

@Composable
private fun whyText(e: CaptureStatus.Entry): String = when (e.state) {
    State.FAILED -> e.detail?.let { stringResource(R.string.audio_why_failed, it) } ?: stringResource(R.string.audio_why_failed_unknown)
    State.REFUSED_LAST_DRIVE -> stringResource(R.string.audio_why_refused,
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(e.atMs ?: 0L)),
        e.detail ?: stringResource(R.string.audio_why_unknown))
    State.BACKUP -> stringResource(R.string.audio_why_backup)
    State.NOT_TRIED -> stringResource(R.string.audio_why_not_tried)
    State.IN_USE -> ""
    State.NEEDS_SETUP, State.NOT_AVAILABLE -> stringResource(when (e.reason) {
        Reason.NOT_SYSTEM_APP -> R.string.audio_why_not_system_app
        Reason.ANDROID_TOO_OLD -> R.string.audio_why_android_too_old
        Reason.NOT_ROOTED -> R.string.audio_why_not_rooted
        Reason.ROOT_NOT_ALLOWED -> R.string.audio_why_root_not_allowed
        Reason.SHIZUKU_NOT_INSTALLED -> R.string.audio_why_shizuku_not_installed
        Reason.SHIZUKU_NOT_RUNNING -> R.string.audio_why_shizuku_not_running
        Reason.SHIZUKU_NOT_ALLOWED -> R.string.audio_why_shizuku_not_allowed
        Reason.NO_CONSENT, null -> R.string.audio_why_no_consent
    })
}

/** What each method needs, as tags. */
private fun tags(m: CaptureMethod): List<Int> = when (m) {
    CaptureMethod.AUDIO_POLICY -> emptyList()
    CaptureMethod.ROOT_POLICY -> listOf(R.string.audio_tag_root, R.string.audio_tag_android12)
    CaptureMethod.SHIZUKU_POLICY -> listOf(R.string.audio_tag_shizuku, R.string.audio_tag_android12)
    CaptureMethod.SHIZUKU -> listOf(R.string.audio_tag_root_or_shizuku, R.string.audio_tag_android12)
    CaptureMethod.PLAYBACK_CAPTURE -> listOf(R.string.audio_tag_authorization, R.string.audio_tag_android10)
}

private const val AUTOMATIC = "auto"
private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
