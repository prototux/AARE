package net.prototux.aare.ui

import android.content.SharedPreferences
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.home.HomeStore
import net.prototux.aare.host.AndroidAutoApps
import net.prototux.aare.host.CarAppCatalog
import net.prototux.aare.host.CarAppInfo
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.host.PhoneApp
import net.prototux.aare.host.UnsupportedCarApp
import net.prototux.aare.settings.BarPrefs
import net.prototux.aare.ui.car.RailButtonsEditor
import net.prototux.aare.ui.car.RailEndButton
import net.prototux.aare.ui.car.movedAmong
import net.prototux.aare.ui.car.railGapDp
import net.prototux.aare.ui.car.withKey

/** Everything the car's launcher lists, as it groups it. */
private class LauncherLists(val carApps: List<CarAppInfo>, val media: List<PhoneApp>, val messaging: List<PhoneApp>, val launched: List<LaunchableApp>)

@Composable
internal fun AppsCard(settings: Settings) {
    val ctx = LocalContext.current
    var hidden by remember { mutableStateOf(settings.apps.hiddenApps) }
    var phoneScreen by remember { mutableStateOf(settings.apps.phoneScreen) }
    var browser by remember { mutableStateOf(settings.apps.browser) }
    var browserUrl by remember { mutableStateOf(settings.apps.browserUrl) }
    var videos by remember { mutableStateOf(settings.videos.videos) }
    var videoWindow by remember { mutableStateOf(settings.videos.videoSmallWindow) }
    var videosAllowed by remember { mutableStateOf(net.prototux.aare.player.LocalVideos.granted(ctx)) }
    val videoPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        videosAllowed = ok
        // Refused for good (no rationale left after a refusal): Android won't ask again, so open
        // AARE's settings to allow it there.
        val activity = ctx as? android.app.Activity
        if (!ok && activity != null && !ActivityCompat.shouldShowRequestPermissionRationale(activity, net.prototux.aare.player.LocalVideos.permission)) {
            ctx.startSafely(appDetails(ctx))
        }
    }
    // Same rules as the car's launcher (CarRuntime.applyApps): an app with a car app shows once, as that.
    // The launched phone apps are picked further down the page: loaded again when that changes.
    var picks by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "standalone_apps" || key == "standalone_app_pkgs") picks++ }
        settings.registerListener(listener)
        onDispose { settings.unregisterListener(listener) }
    }
    val launcher = rememberPrivileged().appLauncher
    val lists by produceState<LauncherLists?>(null, picks, launcher) {
        value = withContext(Dispatchers.IO) {
            val car = CarAppCatalog.query(ctx)
            val carPkgs = car.mapTo(HashSet()) { it.packageName }
            val messaging = AndroidAutoApps.messagingApps(ctx)
            val messagingOnly = AndroidAutoApps.messagingOnly(messaging)
            val media = AndroidAutoApps.mediaApps(ctx).filter { it.packageName !in carPkgs && it.packageName !in messagingOnly }
            val shown = carPkgs + media.map { it.packageName }
            val messages = messaging.filter { it.packageName !in shown }
            // Every pick, also one whose package has a native entry: launcherCandidates keeps it
            // when that entry is hidden, as the car does (CarRuntime.inAppList).
            val launched = if (settings.apps.standaloneApps && launcher) settings.apps.standaloneAppPackages else emptySet()
            LauncherLists(car, media, messages, if (launched.isEmpty()) emptyList() else launchableApps(ctx).filter { it.pkg in launched })
        }
    }
    fun toggle(pkg: String, visible: Boolean) {
        hidden = if (visible) hidden - pkg else hidden + pkg
        settings.apps.hiddenApps = hidden
    }
    val l = lists
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Section(stringResource(R.string.setup_section_app_list)) {
            Text(stringResource(R.string.setup_app_list_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (l == null) {
                Text(stringResource(R.string.setup_app_list_loading), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 12.dp))
                return@Section
            }
            AppGroup(stringResource(R.string.setup_app_group_nav))
            if (l.carApps.isEmpty()) Text(stringResource(R.string.setup_app_list_no_nav), style = MaterialTheme.typography.bodyMedium)
            val navigationKind = stringResource(R.string.setup_app_kind_navigation)
            val genericKind = stringResource(R.string.setup_app_kind_generic)
            l.carApps.forEach { app ->
                val kind = if (app.isNavigation) navigationKind
                    else app.categories.firstOrNull()?.substringAfterLast('.')?.lowercase()?.replaceFirstChar { it.uppercase() } ?: genericKind
                AppRow(app.icon, app.label, kind, app.packageName !in hidden) { toggle(app.packageName, it) }
            }
            if (l.media.isNotEmpty()) {
                AppGroup(stringResource(R.string.setup_app_group_media))
                val mediaKind = stringResource(R.string.setup_app_kind_media)
                l.media.forEach { app -> AppRow(app.icon, app.label, mediaKind, app.packageName !in hidden) { toggle(app.packageName, it) } }
            }
            if (l.messaging.isNotEmpty()) {
                AppGroup(stringResource(R.string.setup_app_group_messaging))
                val messagingKind = stringResource(R.string.setup_app_kind_messaging)
                l.messaging.forEach { app -> AppRow(app.icon, app.label, messagingKind, app.packageName !in hidden) { toggle(app.packageName, it) } }
            }
            AppGroup(stringResource(R.string.setup_app_group_aare))
            // Phone and Notifications are built in (CarRuntime.applyApps), so they have no package
            // to key on; hiddenApps takes their fixed ids instead, like it already does for every
            // other app here. Settings isn't offered: hiding it would lock the user out of the
            // car-side settings from the car itself.
            AppRow(null, stringResource(R.string.setup_app_entry_phone), stringResource(R.string.setup_app_builtin_subtitle), CarRuntime.PHONE_ID !in hidden) { toggle(CarRuntime.PHONE_ID, it) }
            AppRow(null, stringResource(R.string.setup_app_entry_notifications), stringResource(R.string.setup_app_builtin_subtitle), CarRuntime.NOTIFICATIONS_ID !in hidden) { toggle(CarRuntime.NOTIFICATIONS_ID, it) }
            AppRow(null, stringResource(R.string.phone_section_title), stringResource(R.string.phone_app_row_subtitle), phoneScreen) { phoneScreen = it; settings.apps.phoneScreen = it }
            AppRow(null, stringResource(R.string.browser_app_label), stringResource(R.string.browser_app_row_subtitle), browser) { browser = it; settings.apps.browser = it }
            if (browser) {
                OutlinedTextField(
                    value = browserUrl, onValueChange = { browserUrl = it; settings.apps.browserUrl = it },
                    label = { Text(stringResource(R.string.browser_url_label)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Text(stringResource(R.string.browser_hint_parked), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
            AppRow(null, stringResource(R.string.videos_app_label), stringResource(R.string.videos_app_row_subtitle), videos) { videos = it; settings.videos.videos = it }
            if (videos) {
                Check(stringResource(R.string.videos_check_permission_title), stringResource(R.string.videos_check_permission_subtitle), videosAllowed) {
                    videoPermission.launch(net.prototux.aare.player.LocalVideos.permission)
                }
                Toggle(stringResource(R.string.videos_small_window_title), stringResource(R.string.videos_small_window_subtitle), videoWindow) {
                    videoWindow = it; settings.videos.videoSmallWindow = it
                }
                JellyfinSettings(settings)
            }
        }
        if (l != null) AppOrder(settings, l, hidden, phoneScreen, browser, videos)
        if (l != null) RailAppsSection(settings, l, hidden, phoneScreen, browser, videos)
        StandaloneAppsSection(settings, ctx)
        val unsupported by produceState(emptyList<UnsupportedCarApp>(), l) {
            if (l != null) value = withContext(Dispatchers.IO) { AndroidAutoApps.unsupported(ctx, l.carApps.map { it.packageName }) }
        }
        if (unsupported.isNotEmpty()) {
            Section(stringResource(R.string.setup_section_unsupported_apps)) {
                unsupported.forEach { UnsupportedRow(it) }
            }
        }
        Text(stringResource(R.string.setup_hint_allowlist),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Everything the car launcher can list, keyed as `CarRuntime.orderKey` does (packages, or the
 * built-in apps' ids): shared by the launcher's own order ([AppOrder]) and the rail's ([RailAppsSection]).
 */
@Composable
private fun launcherCandidates(l: LauncherLists, hidden: Set<String>, phoneScreen: Boolean, browser: Boolean, videos: Boolean): List<Triple<String, String, android.graphics.Bitmap?>> {
    val ctx = LocalContext.current
    val homeApp = remember { HomeStore(ctx).load().hasContent }
    val native = buildList {
        l.carApps.forEach { add(Triple(it.packageName, it.label, it.icon)) }
        l.media.forEach { add(Triple(it.packageName, it.label, it.icon)) }
        l.messaging.forEach { add(Triple(it.packageName, it.label, it.icon)) }
    }.filter { it.first !in hidden }
    // A launched app is listed even when its package is hidden (CarRuntime.inAppList), and once per
    // package: when a visible native entry has the same key, that one stands for both.
    val taken = native.mapTo(HashSet()) { it.first }
    val launched = l.launched.filter { it.pkg !in taken }.map { Triple(it.pkg, it.label, it.icon) }
    return native + launched + listOfNotNull(
        if (CarRuntime.PHONE_ID !in hidden) Triple(CarRuntime.PHONE_ID, stringResource(R.string.setup_app_entry_phone), null) else null,
        // Settings is always in the car's list (never hidden): always in this order too.
        Triple(CarRuntime.SETTINGS_ID, stringResource(R.string.setup_app_entry_settings), null),
        if (CarRuntime.NOTIFICATIONS_ID !in hidden) Triple(CarRuntime.NOTIFICATIONS_ID, stringResource(R.string.setup_app_entry_notifications), null) else null,
        if (phoneScreen) Triple(CarRuntime.PHONE_SCREEN_ID, stringResource(R.string.phone_section_title), null) else null,
        if (browser) Triple(CarRuntime.BROWSER_ID, stringResource(R.string.browser_app_label), null) else null,
        if (videos) Triple(CarRuntime.VIDEOS_ID, stringResource(R.string.videos_app_label), null) else null,
        if (homeApp) Triple(CarRuntime.HOME_ID, stringResource(R.string.home_app_label), null) else null,
    )
}

/** The order of the car's app list: the visible apps, sorted by dragging. */
@Composable
private fun AppOrder(settings: Settings, l: LauncherLists, hidden: Set<String>, phoneScreen: Boolean, browser: Boolean, videos: Boolean) {
    val all = launcherCandidates(l, hidden, phoneScreen, browser, videos)
    var order by remember { mutableStateOf(settings.apps.appOrder) }
    val index = order.withIndex().associate { (i, k) -> k to i }
    val sorted = all.sortedWith(compareBy({ index[it.first] ?: Int.MAX_VALUE }, { it.second.lowercase() }))
    fun move(i: Int, by: Int) {
        val merged = order.movedAmong(sorted.map { it.first }, i, by)
        order = merged; settings.apps.appOrder = merged
    }
    Section(stringResource(R.string.setup_section_app_order)) {
        val drag = remember { RowDrag() }
        sorted.forEachIndexed { i, (key, label, icon) -> key(key) {
            SortableRow(key, i, sorted.size, drag, Modifier.padding(vertical = 4.dp), move = { move(i, it) }) {
                if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(32.dp).clip(CircleShape))
                else Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer))
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
        } }
    }
}

/**
 * The rail's own, shorter app list, picked on the phone: a switch per candidate (the same ones the
 * launcher order lists) to put it on the rail, and dragging to order the chosen ones. Nothing chosen
 * (the default): the rail keeps its built-in set (today's behaviour) — see CarShell.RailContent.
 */
@Composable
private fun RailAppsSection(settings: Settings, l: LauncherLists, hidden: Set<String>, phoneScreen: Boolean, browser: Boolean, videos: Boolean) {
    val candidates = launcherCandidates(l, hidden, phoneScreen, browser, videos)
    var compact by remember { mutableStateOf(settings.bar.compactRail) }
    var spacing by remember { mutableStateOf(settings.bar.railSpacing) }
    var chosen by remember { mutableStateOf(settings.bar.railApps) }
    var buttons by remember { mutableStateOf(RailEndButton.parse(settings.bar.railButtons)) }
    fun setChosen(keys: List<String>) { chosen = keys; settings.bar.railApps = keys }
    val chosenIndex = chosen.withIndex().associate { (i, k) -> k to i }
    val sorted = candidates.sortedWith(compareBy({ chosenIndex[it.first] ?: Int.MAX_VALUE }, { it.second.lowercase() }))
    Section(stringResource(R.string.setup_section_car_rail)) {
        Text(stringResource(R.string.setup_car_rail_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        Toggle(stringResource(R.string.setup_toggle_compact_rail_title), stringResource(R.string.setup_toggle_compact_rail_subtitle), compact) {
            compact = it; settings.bar.compactRail = it
        }
        Spacer(Modifier.height(8.dp))
        val gap = spacing ?: railGapDp(compact, bottom = settings.bar.railPosition == BarPrefs.RAIL_BOTTOM)
        fun setSpacing(dp: Int?) { spacing = dp; settings.bar.railSpacing = dp }
        Text(stringResource(R.string.setup_rail_spacing), style = MaterialTheme.typography.bodyLarge)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { setSpacing(gap - 1) }, enabled = gap > 0) { Text("\u2212") }
            Text(stringResource(R.string.setup_rail_spacing_dp, gap), style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center, modifier = Modifier.width(80.dp))
            OutlinedButton(onClick = { setSpacing(gap + 1) }, enabled = gap < 40) { Text("+") }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { setSpacing(null) }, enabled = spacing != null) { Text(stringResource(R.string.setup_rail_spacing_reset)) }
        }
        Spacer(Modifier.height(8.dp))
        RailButtonsEditor(buttons, 48.dp) { buttons = it; settings.bar.railButtons = it.map(RailEndButton::id) }
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.dash_menu_apps), style = MaterialTheme.typography.titleMedium)
        val drag = remember { RowDrag() }
        val shownChosen = sorted.map { it.first }.filter { it in chosenIndex }
        sorted.forEach { (key, label, icon) -> key(key) {
            val i = shownChosen.indexOf(key)
            val on = i >= 0
            SortableRow(key, i, shownChosen.size, drag, Modifier.clickable { setChosen(chosen.withKey(key, !on)) }.padding(vertical = 4.dp),
                sortable = on, move = { setChosen(chosen.movedAmong(shownChosen, i, it)) }) {
                Switch(checked = on, onCheckedChange = { setChosen(chosen.withKey(key, it)) })
                Spacer(Modifier.width(12.dp))
                if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(32.dp).clip(CircleShape))
                else Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer))
                Spacer(Modifier.width(12.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            }
        } }
    }
}

@Composable
private fun AppGroup(title: String) {
    Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
}

@Composable
internal fun AppRow(icon: android.graphics.Bitmap?, label: String, kind: String, visible: Boolean, onVisible: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onVisible(!visible) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(40.dp).clip(CircleShape))
        else Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Text(label.take(1), color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(kind, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = visible, onCheckedChange = onVisible)
    }
}

@Composable
private fun UnsupportedRow(app: UnsupportedCarApp) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        app.icon?.let { Image(it.asImageBitmap(), null, Modifier.size(40.dp).clip(CircleShape)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyLarge)
            Text(app.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ---------------------------------------------------------------- assistant
