package net.prototux.aare.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.AndroidAutoApps
import net.prototux.aare.host.PhoneApp
import net.prototux.aare.permissions.Capability

/** Other apps whose notifications show in the car: those picked, and all of them to pick from. */
@Composable
private fun NoticeApps(settings: Settings) {
    val ctx = LocalContext.current
    var picked by remember { mutableStateOf(settings.messages.noticeApps) }
    var choosing by remember { mutableStateOf(false) }
    val apps by produceState<List<LaunchableApp>?>(null) { value = withContext(Dispatchers.IO) { launchableApps(ctx) } }
    Section(stringResource(R.string.notice_apps_title)) {
        Text(stringResource(R.string.notice_apps_subtitle), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val list = apps
        if (choosing && list == null) Text(stringResource(R.string.setup_app_list_loading), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 12.dp))
        list.orEmpty().filter { choosing || it.pkg in picked }.forEach { app ->
            AppRow(app.icon, app.label, app.pkg, app.pkg in picked) { on ->
                picked = if (on) picked + app.pkg else picked - app.pkg
                settings.messages.noticeApps = picked
            }
        }
        TextButton({ choosing = !choosing }) { Text(stringResource(if (choosing) R.string.notice_apps_done else R.string.notice_apps_choose)) }
    }
}

@Composable
internal fun MessageSettings(settings: Settings, refresh: Int) {
    val ctx = LocalContext.current
    var banners by remember { mutableStateOf(settings.messages.messageBanners) }
    var groups by remember { mutableStateOf(settings.messages.groupMessages) }
    var aloud by remember { mutableStateOf(settings.messages.readMessagesAloud) }
    var dnd by remember { mutableStateOf(settings.messages.dndWhileDriving) }
    var autoReply by remember { mutableStateOf(settings.messages.autoReply) }
    var voiceReply by remember { mutableStateOf(settings.messages.voiceReply) }
    var replyText by remember { mutableStateOf(settings.messages.autoReplyText) }
    @Suppress("UNUSED_EXPRESSION") refresh
    val access = Capability.NOTIFICATION_LISTENER.granted(ctx)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Section(stringResource(R.string.msg_settings_title)) {
        if (!access) Check(stringResource(R.string.setup_check_notification_access_title), stringResource(R.string.msg_check_notification_access_subtitle), false) {
            ctx.openFix(Capability.NOTIFICATION_LISTENER)
        }
        Toggle(stringResource(R.string.msg_toggle_banners_title), stringResource(R.string.msg_toggle_banners_subtitle), banners) { banners = it; settings.messages.messageBanners = it }
        Toggle(stringResource(R.string.msg_toggle_group_title), stringResource(R.string.msg_toggle_group_subtitle), groups) { groups = it; settings.messages.groupMessages = it }
        Toggle(stringResource(R.string.msg_toggle_read_aloud_title), stringResource(R.string.msg_toggle_read_aloud_subtitle), aloud) { aloud = it; settings.messages.readMessagesAloud = it }
        // Which apps' messages show in the car: all of them until one is switched off.
        val apps by produceState(emptyList<PhoneApp>()) { value = withContext(Dispatchers.IO) { AndroidAutoApps.messagingApps(ctx) } }
        var muted by remember { mutableStateOf(settings.messages.mutedMessageApps) }
        if (apps.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.msg_apps_title), style = MaterialTheme.typography.titleSmall)
            apps.forEach { app ->
                Toggle(app.label, stringResource(R.string.msg_apps_subtitle), app.packageName !in muted) { on ->
                    muted = if (on) muted - app.packageName else muted + app.packageName
                    settings.messages.mutedMessageApps = muted
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.msg_hint_apps),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    NoticeApps(settings)
    Section(stringResource(R.string.msg_section_while_driving)) {
        Toggle(stringResource(R.string.msg_toggle_dnd_title), stringResource(R.string.msg_toggle_dnd_subtitle), dnd) {
            dnd = it; settings.messages.dndWhileDriving = it
        }
        if (dnd) Check(stringResource(R.string.msg_check_dnd_access_title), stringResource(R.string.msg_check_dnd_access_subtitle), Capability.DO_NOT_DISTURB.granted(ctx)) {
            ctx.openFix(Capability.DO_NOT_DISTURB)
        }
        Toggle(stringResource(R.string.msg_toggle_autoreply_title), stringResource(R.string.msg_toggle_autoreply_subtitle), autoReply) {
            autoReply = it; settings.messages.autoReply = it
        }
        if (autoReply) OutlinedTextField(replyText, { replyText = it; settings.messages.autoReplyText = it }, Modifier.fillMaxWidth().padding(top = 8.dp),
            label = { Text(stringResource(R.string.msg_autoreply_field_label)) }, singleLine = true)
        Toggle(stringResource(R.string.msg_toggle_voice_reply_title), stringResource(R.string.msg_toggle_voice_reply_subtitle), voiceReply) {
            voiceReply = it; settings.messages.voiceReply = it
        }
    }
    }
}
