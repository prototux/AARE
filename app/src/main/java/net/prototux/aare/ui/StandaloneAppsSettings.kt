package net.prototux.aare.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.launch.StandaloneDrivingRule
import net.prototux.aare.launch.effectiveDrivingRule
import net.prototux.aare.launch.isNavigationApp
import rikka.shizuku.Shizuku

/** Opt-in: launch ordinary phone apps on the car screen (parked only; needs root or Shizuku). */
@Composable
internal fun StandaloneAppsSection(settings: Settings, ctx: android.content.Context) {
    var enabled by remember { mutableStateOf(settings.apps.standaloneApps) }
    var keepAwake by remember { mutableStateOf(settings.apps.standaloneKeepScreenAwake) }
    var mediaVideo by remember { mutableStateOf(settings.videos.mediaVideo) }
    var allowed by remember { mutableStateOf(settings.apps.standaloneAppPackages) }
    var rules by remember { mutableStateOf(settings.apps.standaloneDrivingRules) }
    val available = rememberPrivileged(ctx).appLauncher
    Section(stringResource(R.string.standalone_section_title)) {
        Text(stringResource(R.string.standalone_section_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(8.dp))
        Toggle(stringResource(R.string.standalone_toggle_title), stringResource(R.string.standalone_toggle_subtitle), enabled) {
            enabled = it; settings.apps.standaloneApps = it
        }
        if (enabled && !available) {
            Text(stringResource(R.string.standalone_need_root), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
        if (enabled) {
            Toggle(
                stringResource(R.string.standalone_keep_awake_title),
                stringResource(R.string.standalone_keep_awake_subtitle),
                keepAwake,
            ) {
                keepAwake = it; settings.apps.standaloneKeepScreenAwake = it
            }
            Toggle(stringResource(R.string.standalone_media_video_title), stringResource(R.string.standalone_media_video_subtitle), mediaVideo) {
                mediaVideo = it; settings.videos.mediaVideo = it
            }
            val apps by produceState<List<LaunchableApp>?>(null) {
                value = withContext(Dispatchers.IO) { launchableApps(ctx) }
            }
            val list = apps
            if (list == null) {
                Text(stringResource(R.string.setup_app_list_loading), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 12.dp))
            } else {
                Spacer(Modifier.height(8.dp))
                list.forEach { (pkg, label, icon, navigation) ->
                    AppRow(icon, label, pkg, pkg in allowed) { on ->
                        allowed = if (on) allowed + pkg else allowed - pkg
                        settings.apps.standaloneAppPackages = allowed
                    }
                    if (pkg in allowed) {
                        DrivingRuleChoice(rules[pkg], navigation) { rule ->
                            rules = rules + (pkg to rule)
                            settings.apps.standaloneDrivingRules = rules
                        }
                    }
                }
            }
        }
    }
}

/**
 * What a launched app may do while driving. "Navigation" is offered to navigation apps only: any
 * other app a passenger wants to use while driving is what passenger mode is for.
 */
@Composable
private fun DrivingRuleChoice(rule: StandaloneDrivingRule?, navigation: Boolean, onSelect: (StandaloneDrivingRule) -> Unit) {
    val current = effectiveDrivingRule(rule, navigation)
    Column(Modifier.padding(start = 52.dp, bottom = 12.dp)) {
        Choices(
            stringResource(R.string.standalone_rule_title),
            StandaloneDrivingRule.offered(navigation).map { r ->
                r.key to stringResource(when (r) {
                    StandaloneDrivingRule.PARKED_ONLY -> R.string.standalone_rule_parked
                    StandaloneDrivingRule.AUDIO_ONLY -> R.string.standalone_rule_audio
                    StandaloneDrivingRule.NAVIGATION -> R.string.standalone_rule_navigation
                })
            },
            current.key,
        ) { key -> StandaloneDrivingRule.byKey(key)?.let(onSelect) }
        if (current == StandaloneDrivingRule.NAVIGATION) {
            Text(stringResource(R.string.standalone_rule_navigation_note),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** A launchable app for the standalone allow-list; [navigation]: it may be given the navigation rule. */
internal data class LaunchableApp(val pkg: String, val label: String, val icon: android.graphics.Bitmap?, val navigation: Boolean)

/** Every app with a launcher icon, except AARE itself, for the standalone allow-list. */
internal fun launchableApps(ctx: android.content.Context): List<LaunchableApp> {
    val pm = ctx.packageManager
    val intent = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(intent, 0)
        .mapNotNull { it.activityInfo?.packageName }
        .filter { it != ctx.packageName }
        .distinct()
        .mapNotNull { pkg ->
            val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return@mapNotNull null
            val icon = runCatching { pm.getApplicationIcon(info).toBitmap(96, 96) }.getOrNull()
            LaunchableApp(pkg, pm.getApplicationLabel(info).toString(), icon, isNavigationApp(info))
        }.sortedBy { it.label.lowercase() }
}
