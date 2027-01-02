package net.prototux.aare.ui

import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.permissions.Capability
import net.prototux.aare.permissions.SetupChecklist
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.setup.SetupPermissions
import net.prototux.aare.setup.ShizukuSetupClient
import rikka.shizuku.Shizuku

@Composable
internal fun Setup(state: ProjectionService.State, refresh: Int, recheck: () -> Unit, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as? android.app.Activity
    val settings = remember { Settings(ctx) }
    fun rationale(p: String) = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, p)
    // The rationale of each permission just before the request, and the ones asked for in an earlier one.
    var rationaleBefore by remember { mutableStateOf(emptySet<String>()) }
    var askedBefore by remember { mutableStateOf(emptySet<String>()) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        recheck()
        // Denied twice, a permission is no longer asked for: the request answers at once and the row
        // would seem dead, so open AARE's system settings to grant it there.
        val blocked = activity != null && result.filterValues { !it }.keys.any {
            permissionBlocked(it in rationaleBefore, rationale(it), it in askedBefore)
        }
        if (blocked) ctx.startSafely(appDetails(ctx))
    }
    val runtimePerms = SetupPermissions.forSdk(Build.VERSION.SDK_INT)
    @Suppress("UNUSED_EXPRESSION") refresh
    val privileged = rememberPrivileged()
    // The consent from the collected service state, so the card follows it.
    val rows = SetupChecklist.rows(privileged) { if (it == Capability.SCREEN_CAPTURE) state.audioCapture else it.granted(ctx) }
    // Shown even once everything is granted: the result is the confirmation.
    var granted by remember { mutableStateOf<List<ShizukuSetupClient.Item>?>(null) }
    granted?.let { ShizukuGrantResult(it) { granted = null } }
    if (rows.isEmpty()) return

    val scope = rememberCoroutineScope()
    var granting by remember { mutableStateOf(false) }
    Section(stringResource(R.string.setup_finish_title)) {
        for (row in rows) when (row.item) {
            SetupChecklist.Item.SHIZUKU_GRANT -> Check(stringResource(R.string.shizuku_setup_title),
                stringResource(if (granting) R.string.shizuku_setup_working else R.string.shizuku_setup_subtitle), row.done) {
                if (granting) return@Check
                granting = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) { ShizukuSetupClient(ctx).grantAll() }
                    granting = false
                    if (result == null) Toast.makeText(ctx, R.string.shizuku_setup_helper_failed, Toast.LENGTH_LONG).show()
                    else granted = result
                    recheck()
                }
            }
            SetupChecklist.Item.PERMISSIONS ->
                Check(stringResource(R.string.setup_check_permissions_title), stringResource(R.string.setup_check_permissions_subtitle), row.done) {
                    rationaleBefore = runtimePerms.filter(::rationale).toSet()
                    askedBefore = settings.app.requestedPermissions
                    settings.app.requestedPermissions = askedBefore + runtimePerms
                    permissions.launch(runtimePerms.toTypedArray())
                }
            SetupChecklist.Item.NOTIFICATION_ACCESS -> Check(stringResource(R.string.setup_check_notification_access_title),
                stringResource(R.string.setup_check_notification_access_subtitle), row.done) { ctx.openFix(Capability.NOTIFICATION_LISTENER) }
            SetupChecklist.Item.AUDIO ->
                Check(stringResource(R.string.audio_settings_title), stringResource(R.string.setup_check_audio_subtitle), row.done) { open(Page.AUDIO) }
        }
    }
}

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
