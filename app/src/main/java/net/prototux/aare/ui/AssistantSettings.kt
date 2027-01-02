package net.prototux.aare.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.host.AssistantApp
import net.prototux.aare.host.Assistants
import net.prototux.aare.host.CarAppCatalog
import net.prototux.aare.settings.AssistantPrefs

/** Which assistant the steering-wheel voice button opens: the phone's default, or one picked here. */
@Composable
internal fun AssistantCard(settings: Settings) {
    val ctx = LocalContext.current
    val choices = remember { Assistants.query(ctx, CarAppCatalog.query(ctx)) }
    val phoneDefault = remember { Assistants.phoneDefault(ctx) }
    var chosen by remember { mutableStateOf(settings.assistant.assistantPackage) }
    var onCarScreen by remember { mutableStateOf(settings.assistant.assistantOnCarScreen) }
    val launcherAvailable = rememberPrivileged().appLauncher
    fun choose(pkg: String?) { chosen = pkg; settings.assistant.assistantPackage = pkg }
    Section(stringResource(R.string.assistant_settings_title)) {
        val defaultLabel = phoneDefault?.let { pkg -> choices.firstOrNull { it.packageName == pkg }?.label ?: Assistants.label(ctx, pkg) ?: pkg }
        AssistantRow(
            title = stringResource(R.string.assistant_same_as_phone),
            subtitle = defaultLabel ?: stringResource(R.string.assistant_no_default),
            app = null, selected = chosen == null, onSelect = { choose(null) },
        )
        val hasCarAppSubtitle = stringResource(R.string.assistant_has_car_app_subtitle)
        val opensOnCarScreenSubtitle = stringResource(R.string.assistant_opens_on_car_screen)
        val opensOnPhoneSubtitle = stringResource(R.string.assistant_opens_on_phone)
        choices.forEach { app ->
            AssistantRow(
                title = app.label,
                subtitle = when {
                    app.hasCarApp -> hasCarAppSubtitle
                    onCarScreen && launcherAvailable -> opensOnCarScreenSubtitle
                    else -> opensOnPhoneSubtitle
                },
                app = app, selected = chosen == app.packageName, onSelect = { choose(app.packageName) },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.assistant_hint),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (launcherAvailable) {
            Spacer(Modifier.height(8.dp))
            Toggle(
                stringResource(R.string.assistant_car_screen_toggle_title),
                stringResource(R.string.assistant_car_screen_toggle_subtitle),
                onCarScreen,
            ) { onCarScreen = it; settings.assistant.assistantOnCarScreen = it }
        }
        var stopStyle by remember { mutableStateOf(settings.assistant.assistantStopStyle) }
        Spacer(Modifier.height(8.dp))
        Select(stringResource(R.string.assistant_stop_style_title), listOf(
            AssistantPrefs.ASSISTANT_STOP_VOICE_BUTTON to stringResource(R.string.assistant_stop_style_voice_button),
            AssistantPrefs.ASSISTANT_STOP_RED_RESTART to stringResource(R.string.assistant_stop_style_red_restart),
            AssistantPrefs.ASSISTANT_STOP_RED_STOP to stringResource(R.string.assistant_stop_style_red_stop),
        ), stopStyle) { stopStyle = it; settings.assistant.assistantStopStyle = it }
        var links by remember { mutableStateOf(settings.assistant.assistantLinks) }
        Spacer(Modifier.height(8.dp))
        Toggle(stringResource(R.string.assistant_links_title), stringResource(R.string.assistant_links_subtitle), links) {
            links = it; settings.assistant.assistantLinks = it
        }
    }
}

@Composable
private fun AssistantRow(title: String, subtitle: String, app: AssistantApp?, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onSelect).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onSelect)
        Spacer(Modifier.width(8.dp))
        app?.icon?.let {
            Image(it.asImageBitmap(), null, Modifier.size(40.dp).clip(CircleShape))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- certificates
