package net.prototux.aare.ui

import android.content.SharedPreferences
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.SettingsBackup
import net.prototux.aare.root.Root
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.ui.theme.ThemeStore
import net.prototux.aare.video.CaptureFolder
import net.prototux.aare.video.CarScreenshot

/**
 * Root for the whole app (see Root): off until the user turns it on, which asks the root manager
 * once. Before that AARE only looks for su, to say whether there is any. Allowed but refused by su
 * since (in this run) shows as off and refused, so turning it on asks again.
 */
/** The switch for [ExpertPart]. [onChange]: they are on this page too. */
@Composable
internal fun ExpertCard(settings: Settings, onChange: () -> Unit) {
    var expert by remember { mutableStateOf(settings.app.expertSettings) }
    Section(null) {
        Toggle(stringResource(R.string.expert_toggle_title), stringResource(R.string.expert_toggle_subtitle), expert) {
            expert = it; settings.app.expertSettings = it; onChange()
        }
    }
}

@Composable
internal fun RootCard(settings: Settings) {
    val ctx = LocalContext.current
    val privileged = rememberPrivileged()
    var allowed by remember { mutableStateOf(settings.app.rootAllowed) }
    var asking by remember { mutableStateOf(false) }
    var refused by remember { mutableStateOf(false) }
    // No answer in time (a prompt left open) isn't a refusal: say so, and root stays unmarked.
    var noAnswer by remember { mutableStateOf(false) }
    val found = remember { Root.found() }
    val usable = allowed && !privileged.rootRefused
    Section(stringResource(R.string.root_title)) {
        Toggle(stringResource(R.string.root_toggle_title), stringResource(when {
            asking -> R.string.root_asking
            usable -> R.string.root_allowed
            refused || privileged.rootRefused -> R.string.root_refused
            noAnswer -> R.string.root_no_answer
            found -> R.string.root_found
            else -> R.string.root_not_found
        }), usable) { on ->
            if (!on) {
                Root.forbid(ctx)
                allowed = false
            } else if (!asking) {
                asking = true
                refused = false
                noAnswer = false
                Root.ask(ctx) { granted ->
                    asking = false
                    allowed = granted
                    // Root.ask marks a clear no in Privileged before calling back; anything else timed out.
                    refused = !granted && Privileged.state.value.rootRefused
                    noAnswer = !granted && !refused
                }
            }
        }
    }
}

/** Android Auto's developer "head unit server": for the desktop head unit and other test tools. */
@Composable
internal fun HeadUnitServerSettings(settings: Settings) {
    val ctx = LocalContext.current
    var huServer by remember { mutableStateOf(settings.server.headUnitServer) }
    var lan by remember { mutableStateOf(settings.server.headUnitServerLan) }
    // The service switches the LAN option off when a session ends: pick that up.
    val connected = ProjectionService.state.collectAsState().value.connected
    LaunchedEffect(connected) { lan = settings.server.headUnitServerLan }
    var lanOnce by remember { mutableStateOf(settings.server.headUnitServerLanOnce) }
    var mirror by remember { mutableStateOf(settings.server.headUnitServerMirror) }
    var localhost by remember { mutableStateOf(settings.server.headUnitServerLocalhost) }
    Section(stringResource(R.string.huserver_label)) {
        Toggle(stringResource(R.string.huserver_label), stringResource(R.string.huserver_toggle_subtitle), huServer) {
            huServer = it; settings.server.headUnitServer = it
            // Off only closes the listener: the service stays for a session, a wireless attempt or the
            // audio consent, and goes away by itself when it has nothing left.
            ProjectionService.startIdleIfEnabled(ctx)
        }
        if (huServer) Toggle(stringResource(R.string.huserver_toggle_network_title), stringResource(R.string.huserver_toggle_network_subtitle), lan, warns = true) {
            lan = it; settings.server.headUnitServerLan = it
            ProjectionService.startIdleIfEnabled(ctx)
        }
        if (huServer) Toggle(stringResource(R.string.huserver_toggle_lanonce_title), stringResource(R.string.huserver_toggle_lanonce_subtitle), lanOnce) {
            lanOnce = it; settings.server.headUnitServerLanOnce = it
        }
        if (huServer) Toggle(stringResource(R.string.huserver_toggle_mirror_title), stringResource(R.string.huserver_toggle_mirror_subtitle), mirror, warns = true) {
            mirror = it; settings.server.headUnitServerMirror = it
        }
        if (huServer) Toggle(stringResource(R.string.huserver_toggle_localhost_title), stringResource(R.string.huserver_toggle_localhost_subtitle), localhost, warns = true) {
            localhost = it; settings.server.headUnitServerLocalhost = it
            ProjectionService.startIdleIfEnabled(ctx)
        }
    }
}

/** Car screen capture, for demos and bug reports: a video while the switch is on, or one picture. */
@Composable
internal fun CarCaptureCard(settings: Settings) {
    val live by CarScreenshot.live.collectAsState()
    var record by remember { mutableStateOf(settings.video.recordCarScreen) }
    // The car switches it off when it disconnects: shown here even with this page open.
    DisposableEffect(Unit) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "record_car_screen") record = settings.video.recordCarScreen }
        settings.registerListener(listener)
        onDispose { settings.unregisterListener(listener) }
    }
    val ctx = LocalContext.current
    var folder by remember { mutableStateOf(CaptureFolder.chosen(ctx)) }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null && CaptureFolder.choose(ctx, tree)) folder = tree
    }
    Section(stringResource(R.string.capture_section_title)) {
        Toggle(stringResource(R.string.setup_toggle_record_screen_title), stringResource(R.string.setup_toggle_record_screen_subtitle), record) {
            record = it; settings.video.recordCarScreen = it
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(if (live) R.string.capture_screenshot_hint else R.string.capture_screenshot_hint_offline),
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            FilledTonalButton(onClick = { CarScreenshot.take() }, enabled = live) {
                Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.capture_screenshot))
            }
        }
        // Where they go: AARE's folder, or one the user picks.
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.capture_folder_title), style = MaterialTheme.typography.bodyLarge)
                Text(folder?.let { CaptureFolder.label(it) } ?: stringResource(R.string.capture_folder_default),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (folder != null) TextButton(onClick = { CaptureFolder.choose(ctx, null); folder = null }) {
                Text(stringResource(R.string.capture_folder_reset))
            }
            TextButton(onClick = { pickFolder.launch(folder) }) { Text(stringResource(R.string.capture_folder_choose)) }
        }
    }
}

/**
 * Exports the settings SettingsBackup allows to a JSON file the user picks (SAF), and imports one
 * back, with a confirmation before overwriting. What's left out and why is documented on
 * SettingsBackup itself. The file is read and parsed off the main thread, with a size limit;
 * [onImported] then has every card re-read the new values.
 */
@Composable
internal fun SettingsBackupCard(settings: Settings, onImported: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val json = SettingsBackup.export(settings.all, ThemeStore.forBackup(ctx)).toString(2)
                    ctx.contentResolver.openOutputStream(uri)!!.use { it.write(json.toByteArray()) }
                }.onFailure { DiagLog.add("settings export failed: ${it.javaClass.simpleName}") }.isSuccess
            }
            if (!ok) Toast.makeText(ctx, R.string.setup_backup_export_failed, Toast.LENGTH_LONG).show()
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImport = uri
    }
    Section(stringResource(R.string.setup_section_backup)) {
        SettingText(stringResource(R.string.setup_backup_hint))
        Spacer(Modifier.height(8.dp))
        Row {
            TextButton(onClick = { export.launch("aare-settings.json") }) { Text(stringResource(R.string.setup_backup_export)) }
            TextButton(onClick = { import.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text(stringResource(R.string.setup_backup_import)) }
        }
    }
    pendingImport?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.setup_backup_import_confirm_title)) },
            text = { Text(stringResource(R.string.setup_backup_import_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    scope.launch {
                        val imported = withContext(Dispatchers.IO) {
                            // On failure, log only the kind: a JSON error's message quotes the whole file.
                            runCatching {
                                val bytes = ctx.contentResolver.openInputStream(uri)!!.use { SettingsBackup.readLimited(it) }
                                SettingsBackup.import(org.json.JSONObject(bytes.toString(Charsets.UTF_8)))
                            }.onFailure { DiagLog.add("settings import failed: ${it.javaClass.simpleName}") }.getOrNull()
                        }
                        if (imported == null) {
                            Toast.makeText(ctx, R.string.setup_backup_import_failed, Toast.LENGTH_LONG).show()
                            return@launch
                        }
                        ThemeStore.restore(ctx, imported.themes) { settings.restore(imported.values) }
                        if (imported.skipped.isNotEmpty()) DiagLog.add("settings import skipped ${imported.skipped.size}: ${imported.skipped.joinToString(limit = 10)}")
                        if (imported.blocked.isNotEmpty()) DiagLog.add("settings import left blocked keys unchanged: ${imported.blocked.joinToString()}")
                        val done = (if (imported.skipped.isEmpty()) ctx.getString(R.string.setup_backup_import_done)
                        else ctx.getString(R.string.setup_backup_import_done_skipped, imported.skipped.size)) +
                            (if (imported.blocked.isEmpty()) ""
                            else "\n" + ctx.getString(R.string.setup_backup_import_blocked, imported.blocked.joinToString()))
                        Toast.makeText(ctx, done, Toast.LENGTH_LONG).show()
                        onImported()
                    }
                }) { Text(stringResource(R.string.setup_backup_import_confirm_action)) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text(stringResource(R.string.common_cancel)) } },
        )
    }
}

/** What this connection agreed on, for a question or a bug report: how, the video, and which certificate. Nothing without a car. */
@Composable
internal fun ConnectionNowCard(state: ProjectionService.State) {
    if (!state.connected) return
    val lines = listOf(state.status, state.transport, state.video, stringResource(R.string.setup_status_certificate, state.certificate))
    Section(stringResource(R.string.settings_section_connection_now)) {
        Text(lines.filter { it.isNotBlank() }.joinToString("\n"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
