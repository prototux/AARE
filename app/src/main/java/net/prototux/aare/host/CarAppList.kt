package net.prototux.aare.host

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.ui.input.key.key
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.car.shown
import net.prototux.aare.home.HomeHub
import net.prototux.aare.launch.isNavigationApp
import net.prototux.aare.launch.isStandaloneNavigation
import net.prototux.aare.media.pickDefaultMediaApp
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.ui.car.CarAppEntry
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.orderKey

/** The apps on the car screen: the phone's car, media and messaging apps, AARE's own and the launched ones. */
internal class CarAppList(
    shared: RuntimeShared,
    private val hosted: HostedApps,
    private val phoneScreenAllowed: Boolean,
) : RuntimePart(shared) {
    /** Hands the screen back to the car's own UI; null (no "Exit to car" entry) without a head unit. Set before [CarRuntime.start]. */
    var exitToCar: (() -> Unit)? = null

    /** The "Exit to car" entry's label after the car (see ExitLabel), or null for the generic one. Main thread, then [refresh]. */
    var exitLabel: String? = null

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    /** A calendar app's icon shows today's date (dynamicCalendarIcon): redrawn when the clock or the time zone changes. */
    private val dateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refresh()
            scheduleMidnightRefresh()
        }
    }

    private var midnightRefresh: Job? = null

    /** Redraws the app list just after every midnight, for as long as the car is connected. */
    private fun scheduleMidnightRefresh() {
        midnightRefresh?.cancel()
        midnightRefresh = scope.launch {
            while (true) {
                delay(msUntilNextDay(System.currentTimeMillis()))
                refresh()
            }
        }
    }

    /** Follows installed and removed apps, and the date on a calendar app's icon. */
    fun watch() {
        context.registerReceiver(packageReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        context.registerReceiver(dateReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        scheduleMidnightRefresh()
    }

    fun stopWatching() {
        runCatching { context.unregisterReceiver(packageReceiver) }
        runCatching { context.unregisterReceiver(dateReceiver) }
        midnightRefresh?.cancel()
        midnightRefresh = null
    }

    /** Rescans car apps (package manager work and icons on a background thread). */
    fun refresh() {
        scope.launch {
            val (found, messaging) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                CarAppCatalog.query(context) to AndroidAutoApps.messagingApps(context)
            }
            apply(found, messaging)
        }
    }

    private fun apply(found: List<CarAppInfo>, messaging: List<PhoneApp>) {
        val hidden = settings.apps.hiddenApps
        val assistantPkg = assistantPackage()
        hosted.carApps.clear()
        val entries = ArrayList<CarAppEntry>()
        for (app in found) {
            val id = CarRuntime.carId(app)
            hosted.carApps[id] = app
            val kind = when {
                app.isNavigation -> CarAppKind.NAVIGATION
                app.packageName == assistantPkg -> CarAppKind.ASSISTANT
                else -> CarAppKind.TEMPLATED
            }
            if (!CarRuntime.inAppList(app.packageName, kind, hidden)) continue
            entries += CarAppEntry(id, app.packageName, app.label, app.icon, kind, onDashboard = AppQuirks.dashboardNavigationSupported(app.packageName, app.versionCode))
        }
        val messagingOnly = AndroidAutoApps.messagingOnly(messaging)
        for (m in media.apps.value) {
            // An app that has a car UI of its own is shown once, as that; a messaging app, as messaging.
            if (!CarRuntime.inAppList(m.packageName, CarAppKind.MEDIA, hidden) || m.packageName in messagingOnly || entries.any { it.packageName == m.packageName }) continue
            entries += CarAppEntry(CarRuntime.mediaId(m.packageName), m.packageName, m.label, m.icon, CarAppKind.MEDIA)
        }
        // Built in, like Android Auto's: calls, the car-side settings and notifications. Always in
        // the list, even when the user hid Phone or Notifications: the bell, the notification card,
        // the call card, the rail's phone button and the steering-wheel call key all open them from
        // here. Hiding them (keyed by their fixed id, see launcherHidden below) only takes them off
        // the app grid.
        entries += CarAppEntry(CarRuntime.PHONE_ID, context.packageName, context.getString(R.string.setup_app_entry_phone), builtinIcon(R.drawable.ic_car_phone), CarAppKind.PHONE)
        entries += CarAppEntry(CarRuntime.SETTINGS_ID, context.packageName, context.getString(R.string.setup_app_entry_settings), builtinIcon(R.drawable.ic_car_settings), CarAppKind.SETTINGS)
        entries += CarAppEntry(CarRuntime.NOTIFICATIONS_ID, context.packageName, context.getString(R.string.setup_app_entry_notifications), builtinIcon(R.drawable.ic_car_notifications), CarAppKind.NOTIFICATIONS)
        if (settings.apps.phoneScreen && phoneScreenAllowed) {
            entries += CarAppEntry(CarRuntime.PHONE_SCREEN_ID, context.packageName, context.getString(R.string.phone_section_title), builtinIcon(R.drawable.ic_phone_screen), CarAppKind.PHONE_SCREEN)
        }
        // Ordinary phone apps the user allowed onto the car screen (parked only by default; needs root/Shizuku).
        // Listed even when the package is hidden (see inAppList).
        if (settings.apps.standaloneApps && Privileged.now(context).appLauncher) {
            val rules = settings.apps.standaloneDrivingRules
            for (pkg in settings.apps.standaloneAppPackages) {
                val info = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
                val label = context.packageManager.getApplicationLabel(info).toString()
                // A calendar app shows today's date on its icon, like it does on the phone's own home screen.
                val icon = dynamicCalendarIcon(context, pkg, 128)
                    ?: runCatching { context.packageManager.getApplicationIcon(info).toBitmap(128, 128) }.getOrNull()
                entries += CarAppEntry(CarRuntime.standaloneId(pkg), pkg, label, icon, CarAppKind.STANDALONE,
                    isNavigation = isStandaloneNavigation(rules[pkg], isNavigationApp(info)))
            }
        }
        if (settings.apps.browser) {
            entries += CarAppEntry(CarRuntime.BROWSER_ID, context.packageName, context.getString(R.string.browser_app_label), builtinIcon(R.drawable.ic_car_browser), CarAppKind.BROWSER)
        }
        if (HomeHub.config.value.hasContent) {
            entries += CarAppEntry(CarRuntime.HOME_ID, context.packageName, context.getString(R.string.home_app_label), builtinIcon(R.drawable.ic_car_home), CarAppKind.HOME)
        }
        // The OBD2 app: only with the adapter setting on, so turning that off removes it all.
        if (settings.extras.obdAdapter) {
            entries += CarAppEntry(CarRuntime.OBD_ID, context.packageName, context.getString(R.string.obd_app_label), builtinIcon(R.drawable.ic_car_obd), CarAppKind.OBD)
        }
        if (settings.extras.carDataApp) {
            entries += CarAppEntry(CarRuntime.CAR_DATA_ID, context.packageName, context.getString(R.string.car_data_app_label), builtinIcon(R.drawable.ic_car_data), CarAppKind.CAR_DATA)
        }
        if (settings.videos.videos) {
            entries += CarAppEntry(CarRuntime.VIDEOS_ID, context.packageName, context.getString(R.string.videos_app_label), builtinIcon(R.drawable.ic_car_videos), CarAppKind.VIDEOS)
        }
        for (m in messaging) {
            if (!CarRuntime.inAppList(m.packageName, CarAppKind.MESSAGING, hidden) || entries.any { it.packageName == m.packageName }) continue
            entries += CarAppEntry(CarRuntime.messagingId(m.packageName), m.packageName, m.label, m.icon, CarAppKind.MESSAGING)
        }
        // The order chosen on the phone first, then alphabetical.
        val order = settings.apps.appOrder.withIndex().associate { (i, k) -> k to i }
        entries.sortWith(compareBy<CarAppEntry>({ order[orderKey(it)] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
        // Not an app, so outside the user's order: always last, like Android Auto's "Exit".
        if (exitToCar != null) {
            entries += CarAppEntry(CarRuntime.EXIT_ID, context.packageName, exitLabel ?: context.getString(R.string.dash_menu_exit_to_car),
                builtinIcon(R.drawable.ic_car_exit), CarAppKind.EXIT)
        }
        ui.apps.clear()
        ui.apps.addAll(entries)
        // A launched app whose rule is no longer "navigation" gives up the navigation slot.
        if (ui.app(ui.activeNavAppId)?.isNavigation == false) ui.activeNavAppId = null
        ui.launcherHidden = CarRuntime.launcherHiddenIds(hidden)
        // Restore the last navigation and media apps, so the dashboard isn't empty. Not a navigation app that
        // finished itself: its map card would stay blank instead of offering the picker.
        if (ui.activeNavAppId == null) {
            // A hosted app first when the same package is also launched as a phone app.
            val nav = entries.filter { it.isNavigation && it.id !in hosted.finished }.sortedBy { it.kind != CarAppKind.NAVIGATION }
            ui.activeNavAppId = (nav.firstOrNull { it.packageName == settings.apps.lastNavApp } ?: nav.singleOrNull())?.id
        }
        if (ui.activeMediaAppId == null) {
            val mediaEntries = entries.filter { it.kind == CarAppKind.MEDIA }
            val lastPicked = mediaEntries.firstOrNull { it.packageName == settings.apps.lastMediaApp }
            // Only when the user never chose one and nothing is already playing: don't fight the
            // "what's playing" pick (set elsewhere as playback starts) or override a real choice.
            val fallback = if (lastPicked == null && settings.apps.lastMediaApp == null && media.playback.value == null)
                pickDefaultMediaApp(mediaEntries.map { it.packageName })?.let { pkg -> mediaEntries.firstOrNull { it.packageName == pkg } }
            else null
            ui.activeMediaAppId = (lastPicked ?: fallback)?.id
        }
    }

    /** The chosen assistant's package, or the phone's default assistant. */
    fun assistantPackage(): String? = settings.assistant.assistantPackage ?: Assistants.phoneDefault(context)

    /** How [Settings.apps.appOrder] names an entry: its package, or its id for AARE's own apps. */
    private fun orderKey(e: CarAppEntry) = e.orderKey(context.packageName)

    private fun builtinIcon(res: Int) = ContextCompat.getDrawable(context, res)?.toBitmap(128, 128)
}
