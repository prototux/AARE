package net.prototux.aare.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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

/** Signing in to a Jellyfin server for the car's Videos app. The password is sent once and not kept. */
@Composable
internal fun JellyfinSettings(settings: Settings) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf(net.prototux.aare.player.JellyfinAccount.load(settings)) }
    var server by remember {
        mutableStateOf(settings.videos.jellyfinServer?.ifBlank { null } ?: net.prototux.aare.player.JellyfinClient.DEFAULT_SERVER)
    }
    var allowLanHttp by remember { mutableStateOf(settings.videos.jellyfinAllowLanHttp) }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.jellyfin_title), style = MaterialTheme.typography.titleSmall)
        val a = account
        if (a != null) {
            Text(stringResource(R.string.jellyfin_signed_in, a.userName, a.serverLabel), style = MaterialTheme.typography.bodyMedium)
            androidx.compose.material3.OutlinedButton(onClick = {
                net.prototux.aare.player.JellyfinAccount.clear(settings)
                DiagLog.add("jellyfin: signed out")
                account = null
            }) { Text(stringResource(R.string.jellyfin_sign_out)) }
            if (a.server.startsWith("http://", ignoreCase = true)) {
                Toggle(
                    stringResource(R.string.jellyfin_http_lan_title),
                    stringResource(R.string.jellyfin_http_lan_subtitle),
                    allowLanHttp,
                ) {
                    allowLanHttp = it
                    settings.videos.jellyfinAllowLanHttp = it
                    account = net.prototux.aare.player.JellyfinAccount.load(settings)
                }
            }
            var maxKbps by remember { mutableIntStateOf(settings.videos.jellyfinMaxKbps) }
            Choices(stringResource(R.string.jellyfin_quality_title), listOf(0, 8_000, 4_000, 2_000).map {
                "$it" to if (it == 0) stringResource(R.string.jellyfin_quality_original) else "${it / 1000} Mbps"
            }, "$maxKbps") { maxKbps = it.toInt(); settings.videos.jellyfinMaxKbps = maxKbps }
            Text(stringResource(R.string.jellyfin_quality_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        Text(stringResource(R.string.jellyfin_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(value = server, onValueChange = { server = it }, label = { Text(stringResource(R.string.jellyfin_server_label)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri))
        val refusal = net.prototux.aare.player.JellyfinClient.plainHttpRefusal(server, allowLanHttp)
        if (refusal != null) {
            Text(refusal.userMessage(ctx), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Toggle(
            stringResource(R.string.jellyfin_http_lan_title),
            stringResource(R.string.jellyfin_http_lan_subtitle),
            allowLanHttp,
        ) { allowLanHttp = it; settings.videos.jellyfinAllowLanHttp = it }
        OutlinedTextField(value = user, onValueChange = { user = it }, label = { Text(stringResource(R.string.jellyfin_user_label)) },
            singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = password, onValueChange = { password = it }, label = { Text(stringResource(R.string.jellyfin_password_label)) },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password))
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        val serverOk = net.prototux.aare.player.JellyfinClient.hasValidServer(server) && refusal == null
        androidx.compose.material3.Button(enabled = !busy && serverOk && user.isNotBlank(), onClick = {
            busy = true; error = null
            val s = server; val u = user; val p = password; val lan = allowLanHttp
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { net.prototux.aare.player.JellyfinClient.signIn(s, u, p, settings.link.instanceId, lan) }
                }
                busy = false
                result.onSuccess {
                    it.save(settings)
                    // No server or user name: people post this log in issues.
                    DiagLog.add("jellyfin: signed in")
                    password = ""
                    account = it
                }.onFailure {
                    // The message never holds the password or the token (JellyfinClient).
                    error = (it as? net.prototux.aare.player.PlainHttpRefused)?.userMessage(ctx) ?: it.message ?: it.javaClass.simpleName
                    // The class only: a message can name the server.
                    DiagLog.add("jellyfin: sign-in failed (${it.javaClass.simpleName})")
                }
            }
        }) { Text(stringResource(if (busy) R.string.jellyfin_signing_in else R.string.jellyfin_sign_in)) }
    }
}
