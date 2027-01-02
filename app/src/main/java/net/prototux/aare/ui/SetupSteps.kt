package net.prototux.aare.ui

import android.app.Activity
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import java.text.DateFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.audio.SoundOutput
import net.prototux.aare.cert.CertificateSetup
import net.prototux.aare.cert.CertificateStore
import net.prototux.aare.permissions.Capability
import net.prototux.aare.permissions.SetupChecklist
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.setup.SetupPermissions
import net.prototux.aare.setup.ShizukuSetupClient
import rikka.shizuku.Shizuku

/** What a drive needs ([all]), what it still needs ([rows], empty once it's all there), and how each is asked for ([allow]). */
internal class SetupSteps(
    val all: List<SetupChecklist.Row>,
    /** The certificate is there and kept up to date; the step alone is also done when skipped. */
    val certificateReady: Boolean,
    val certificate: CertificateSetup.Download,
    val skipCertificate: () -> Unit,
    private val ask: (SetupChecklist.Item) -> Unit,
) {
    val rows: List<SetupChecklist.Row> = SetupChecklist.unfinished(all)

    fun allow(item: SetupChecklist.Item) = ask(item)

    /** Shizuku can grant what's missing in one go. */
    val shizuku: Boolean get() = rows.any { it.item == SetupChecklist.Item.SHIZUKU_GRANT }
}

/**
 * The setup checklist for the home screen. [soundThroughCar] false: the user has the sound play elsewhere, so nothing
 * has to carry it to the car. [openSound]: where sound is set up on phones where one tap can't do it.
 */
@Composable
internal fun rememberSetupSteps(
    state: ProjectionService.State, refresh: Int, soundThroughCar: Boolean, recheck: () -> Unit, openSound: () -> Unit,
): SetupSteps {
    val ctx = LocalContext.current
    val activity = ctx as? android.app.Activity
    val settings = remember { Settings(ctx) }
    fun rationale(p: String) = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, p)
    // The rationale of each permission just before the request, and the ones asked for in an earlier one.
    var rationaleBefore by remember { mutableStateOf(emptySet<String>()) }
    var askedBefore by remember { mutableStateOf(emptySet<String>()) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        recheck()
        // Denied twice, a permission is no longer asked for: the request answers at once and the button
        // would seem dead, so open AARE's system settings to grant it there.
        val blocked = activity != null && result.filterValues { !it }.keys.any {
            permissionBlocked(it in rationaleBefore, rationale(it), it in askedBefore)
        }
        if (blocked) ctx.startSafely(appDetails(ctx))
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) ProjectionService.giveAudioConsent(ctx, r.resultCode, data)
        recheck()
    }
    val runtimePerms = SetupPermissions.forSdk(Build.VERSION.SDK_INT)
    @Suppress("UNUSED_EXPRESSION") refresh
    val privileged = rememberPrivileged()
    // The consent from the collected service state, so the card follows it.
    val certificate by CertificateSetup.download.collectAsState()
    val certificateValid = remember(refresh, certificate) { CertificateStore(ctx).hasValidGoogleCertificate() }
    val certificateReady = certificateValid && settings.app.certAutoUpdate
    val certificateDone = SetupChecklist.certificateDone(certificateValid, settings.app.certAutoUpdate, settings.app.certStepSkipped)
    val rows = SetupChecklist.all(privileged, soundThroughCar, certificateDone) {
        if (it == Capability.SCREEN_CAPTURE) state.audioCapture else it.granted(ctx)
    }
    (certificate as? CertificateSetup.Download.Done)?.let { CertificateReady(it) }
    // Shown even once everything is granted: the result is the confirmation.
    var granted by remember { mutableStateOf<List<ShizukuSetupClient.Item>?>(null) }
    granted?.let { ShizukuGrantResult(it) { granted = null } }
    val scope = rememberCoroutineScope()
    var granting by remember { mutableStateOf(false) }
    fun grantWithShizuku() {
        if (granting) return
        granting = true
        Toast.makeText(ctx, R.string.shizuku_setup_working, Toast.LENGTH_SHORT).show()
        scope.launch {
            val result = withContext(Dispatchers.IO) { ShizukuSetupClient(ctx).grantAll() }
            granting = false
            if (result == null) Toast.makeText(ctx, R.string.shizuku_setup_helper_failed, Toast.LENGTH_LONG).show()
            else granted = result
            recheck()
        }
    }
    val skipCertificate = {
        settings.app.certStepSkipped = true
        CertificateSetup.acknowledge()
        recheck()
    }
    return SetupSteps(rows, certificateReady, certificate, skipCertificate) { item ->
        when (item) {
            SetupChecklist.Item.CERTIFICATE -> CertificateSetup.start(ctx)
            SetupChecklist.Item.SHIZUKU_GRANT -> grantWithShizuku()
            SetupChecklist.Item.PERMISSIONS -> {
                rationaleBefore = runtimePerms.filter(::rationale).toSet()
                askedBefore = settings.app.requestedPermissions
                settings.app.requestedPermissions = askedBefore + runtimePerms
                permissions.launch(runtimePerms.toTypedArray())
            }
            SetupChecklist.Item.NOTIFICATION_ACCESS -> ctx.openFix(Capability.NOTIFICATION_LISTENER)
            SetupChecklist.Item.AUDIO -> {
                // Before Android 10 the consent alone carries no sound: the sound page says what does.
                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Capability.SCREEN_CAPTURE.fixIntent(ctx) else null
                if (intent == null) return@SetupSteps openSound()
                if (Build.VERSION.SDK_INT >= 34 && settings.sound.keepNotificationsWhileCapturing) {
                    // Android's own app list doesn't say any app will do: tell them over it.
                    Toast.makeText(ctx, R.string.audio_capture_pick_any_app, Toast.LENGTH_LONG).show()
                }
                consent.launch(intent)
            }
        }
    }
}

/** The setup, to go through again from the About page: what is allowed, and a button for what isn't. */
@Composable
internal fun SetupAgainCard(settings: Settings, state: ProjectionService.State, refresh: Int, recheck: () -> Unit, openSound: () -> Unit) {
    val ctx = LocalContext.current
    val throughCar = remember(refresh, state.connected) { lastOutput(ctx, settings).throughCar }
    val setup = rememberSetupSteps(state, refresh, throughCar, recheck, openSound)
    Section(stringResource(R.string.setup_again_title)) {
        Text(stringResource(R.string.setup_again_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        for (row in setup.all) {
            val name = when (row.item) {
                SetupChecklist.Item.SHIZUKU_GRANT -> continue
                SetupChecklist.Item.CERTIFICATE -> {
                    CertificateRow(setup)
                    continue
                }
                SetupChecklist.Item.PERMISSIONS -> R.string.setup_again_permissions
                SetupChecklist.Item.NOTIFICATION_ACCESS -> R.string.setup_again_notifications
                SetupChecklist.Item.AUDIO -> R.string.setup_again_sound
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(name), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                if (row.done) Icon(Icons.Rounded.Check, stringResource(R.string.setup_again_allowed), tint = MaterialTheme.colorScheme.primary)
                else FilledTonalButton(onClick = { setup.allow(row.item) }) { Text(stringResource(R.string.home_allow)) }
            }
        }
        if (setup.shizuku) OutlinedButton(onClick = { setup.allow(SetupChecklist.Item.SHIZUKU_GRANT) }) { Text(stringResource(R.string.home_allow_with_shizuku)) }
    }
}

/** The certificate in [SetupAgainCard]: skipped or not, it can still be downloaded from here. */
@Composable
private fun CertificateRow(setup: SetupSteps) {
    val download = setup.certificate
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.setup_again_certificate), style = MaterialTheme.typography.bodyLarge)
            if (!setup.certificateReady) {
                val failed = download as? CertificateSetup.Download.Failed
                Text(stringResource(failed?.message ?: R.string.home_next_certificate), style = MaterialTheme.typography.bodySmall,
                    color = if (failed != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (setup.certificateReady) Icon(Icons.Rounded.Check, stringResource(R.string.setup_again_ready), tint = MaterialTheme.colorScheme.primary)
        else FilledTonalButton(onClick = { setup.allow(SetupChecklist.Item.CERTIFICATE) }, enabled = download != CertificateSetup.Download.Running) {
            Text(stringResource(if (download == CertificateSetup.Download.Running) R.string.cert_action_downloading else R.string.setup_again_download))
        }
    }
}

/** That the certificate step worked, as the screen has already moved on to the next one. */
@Composable
private fun CertificateReady(done: CertificateSetup.Download.Done) {
    AlertDialog(
        onDismissRequest = CertificateSetup::acknowledge,
        title = { Text(stringResource(R.string.cert_setup_done_title)) },
        text = { Text(stringResource(R.string.cert_setup_done_text, DateFormat.getDateInstance().format(done.notAfter))) },
        confirmButton = { TextButton(onClick = CertificateSetup::acknowledge) { Text(stringResource(R.string.common_ok)) } },
    )
}

/** Where the sound plays in the last car: its own choice, else the one for every car. */
internal fun lastOutput(ctx: Context, settings: Settings): SoundOutput =
    settings.cars.lastHeadUnit?.let { KnownHeadUnits(ctx).soundOutput(it) } ?: settings.sound.soundOutput

/** What "Grant AARE's permissions with Shizuku" did, one line per permission. */
@Composable
private fun ShizukuGrantResult(items: List<ShizukuSetupClient.Item>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.shizuku_setup_result_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (items.isEmpty()) Text(stringResource(R.string.shizuku_setup_nothing_to_grant))
                items.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (item.ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning, null, Modifier.size(20.dp),
                            tint = if (item.ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(item.label, style = MaterialTheme.typography.bodyMedium)
                            if (!item.ok) Text(stringResource(R.string.shizuku_setup_not_granted, item.detail),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_ok)) } },
    )
}

/**
 * Whether a permission the request just denied can no longer be asked for (main setup row). Since Android 11,
 * backing out of the dialog also denies with no rationale, as before any request: so it counts as refused for
 * good only if the rationale went from shown to gone (refused a second time), or it was asked for in an earlier
 * request and still has none (blocked back then).
 */
internal fun permissionBlocked(rationaleBefore: Boolean, rationaleAfter: Boolean, askedBefore: Boolean): Boolean =
    !rationaleAfter && (rationaleBefore || askedBefore)

/** AARE's page in the system settings, where every permission and access can be granted by hand. */
internal fun appDetails(ctx: Context) = Capability.appDetails(ctx)

/** Opens the screen that grants [capability] ([Capability.fixIntent]), else AARE's app settings. */
internal fun Context.openFix(capability: Capability) {
    val details = appDetails(this)
    val screen = capability.fixIntent(this) ?: details
    startSafely(screen, details.takeUnless { screen.action == it.action })
}

internal const val SHIZUKU_REQUEST = 42
