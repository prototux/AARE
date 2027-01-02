package net.prototux.aare.host

import android.telephony.TelephonyManager
import android.util.Log
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.key.key
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.prototux.aare.DiagLog
import net.prototux.aare.R
import net.prototux.aare.car.Calls
import net.prototux.aare.car.DashboardInfo
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.awaitCallEnd
import net.prototux.aare.car.shown
import net.prototux.aare.faces.FaceNeed
import net.prototux.aare.faces.FaceStore
import net.prototux.aare.home.HomeAction
import net.prototux.aare.home.HomeHub
import net.prototux.aare.launch.StandaloneDisplay
import net.prototux.aare.launch.StandalonePlaybackGuard
import net.prototux.aare.launch.standaloneDisplay
import net.prototux.aare.notify.CarNotificationListener
import net.prototux.aare.notify.PhoneGuidance
import net.prototux.aare.ui.car.CarAppKind
import net.prototux.aare.ui.car.CarCall
import net.prototux.aare.ui.car.DashCard
import net.prototux.aare.ui.car.HomeButton
import net.prototux.aare.ui.car.HomeTileUi
import net.prototux.aare.ui.car.HomeUi
import net.prototux.aare.ui.car.NowPlaying
import net.prototux.aare.ui.car.QueueTrack

/** What the car screen shows that changes by itself: music, calls, guidance, the weather, the calendar and the smart home. */
internal class CarFeeds(
    shared: RuntimeShared,
    private val notices: CarNotices,
    private val apps: CarAppList,
    private val primary: Boolean,
) : RuntimePart(shared) {
    /** Guidance from a navigation app on the phone (Google Maps, Waze…) changed, or ended (null). */
    var onPhoneGuidance: ((PhoneGuidance?) -> Unit)? = null

    private val playbackGuard = StandalonePlaybackGuard(context)

    /** Starts following them all, until the scope ends. */
    fun start() {
        scope.launch { media.apps.collectLatest { apps.refresh() } }
        scope.launch { watchCalls() }
        // Parked-only launched apps stay paused while driving (not in passenger mode), on screen or not.
        scope.launch {
            snapshotFlow { if (ui.drivingRestricted) parkedOnlyPackages() else emptySet() }
                .collect { playbackGuard.keepPaused(it) }
        }
        scope.launch { watchDashboardInfo() }
        // The user's cards: read once, then followed as they're imported or deleted on the phone.
        scope.launch {
            FaceStore.load(context)
            FaceStore.own.collect { all -> ui.faces = all.mapNotNull { f -> f.spec?.let { f.id to it } }.toMap() }
        }
        startHome()
        scope.launch {
            // A navigation app hosted on the car screen shows its own guidance. The list of apps comes in after the connection.
            val hosted = snapshotFlow { ui.apps.filter { it.kind == CarAppKind.NAVIGATION }.mapTo(HashSet()) { it.packageName } }
            CarNotificationListener.guidance.combine(hosted) { g, packages -> g?.takeUnless { it.packageName in packages } }.collect { shown ->
                ui.phoneGuidance = shown
                onPhoneGuidance?.invoke(shown)
            }
        }
        // Play on a card with nothing loaded starts the app the card names.
        media.startWith = { ui.app(ui.activeMediaAppId)?.let { app -> media.apps.value.firstOrNull { it.packageName == app.packageName } } }
        scope.launch {
            media.queue.collect { q ->
                ui.mediaQueue = q.map { QueueTrack(it.id, it.title, it.subtitle, it.current, it.art, it.artUri, it.artData, it.owner) }
            }
        }
        scope.launch {
            media.playback.collectLatest { p ->
                ui.nowPlaying = p?.let {
                    NowPlaying(CarRuntime.mediaId(it.packageName), it.title, listOf(it.artist, it.album).filter { s -> s.isNotBlank() }.joinToString(" · "),
                        it.art, it.playing, it.positionMs, it.durationMs, it.sampledAtMs)
                }
                if (p != null && ui.activeMediaAppId == null) ui.activeMediaAppId = CarRuntime.mediaId(p.packageName)
            }
        }
    }

    /** The smart home's hub is let go: the last car screen to leave stops it. */
    fun stopHome() = HomeHub.stop(this)

    fun releasePlaybackGuard() = playbackGuard.release()

    /**
     * The launched apps whose rule pauses them while driving. Not one that is also a hosted media app:
     * its sound is allowed while driving, through the car's media screen.
     */
    private fun parkedOnlyPackages(): Set<String> {
        val rules = settings.apps.standaloneDrivingRules
        val hostedMedia = ui.apps.filter { it.kind == CarAppKind.MEDIA }.mapTo(HashSet()) { it.packageName }
        return ui.apps.filter {
            it.kind == CarAppKind.STANDALONE && it.packageName !in hostedMedia &&
                standaloneDisplay(rules[it.packageName], drivingRestricted = true, navigation = it.isNavigation) == StandaloneDisplay.PAUSED
        }.mapTo(HashSet()) { it.packageName }
    }

    /** The weather for the bar's clock, the weather card, or a clock style or card of the user's that shows it. */
    private fun weatherWanted() = ui.weatherInBar || ui.dashboardUses(DashCard.WEATHER) || FaceNeed.WEATHER in ui.dashboardFaceNeeds()

    /** The calendar for its card, or a clock style or card of the user's that shows the next event. */
    private fun calendarWanted() = ui.dashboardUses(DashCard.CALENDAR) || FaceNeed.CALENDAR in ui.dashboardFaceNeeds()

    /** Event occurrence keys dismissed in this session: prevents an in-flight refresh from restoring one. Main thread. */
    private val dismissedEventKeys = HashSet<String>()

    /** The user dismissed [event]: gone from the screen now, and from the next refreshes. */
    fun dismissEvent(event: NextEvent) {
        if (event.key.isNotEmpty()) dismissedEventKeys += event.key
        ui.nextEvents = ui.nextEvents.filterNot { (it.key.isNotEmpty() && it.key == event.key) || it == event }
        ui.laterEvents = ui.laterEvents.filterNot { (it.key.isNotEmpty() && it.key == event.key) || it == event }
        scope.launch {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DashboardInfo.dismiss(context, event) }
            if (!stopped) refreshCalendar()
        }
    }

    /** The next calendar events, without the dismissed ones. While no layout shows them, the last ones stay. Main thread. */
    private suspend fun refreshCalendar() {
        suspend fun load(limit: Int, weekAhead: Boolean = false) =
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DashboardInfo.nextEvents(context, limit, weekAhead) }
                .filterNot { it.key.isNotEmpty() && it.key in dismissedEventKeys }
        if (calendarWanted()) ui.nextEvents = load(settings.dashboard.calendarAgendaCount)
        // Nothing in the next 12 hours: a week ahead, for a card kept on screen when empty. An
        // agenda (more than one event) already looks a week ahead.
        if (ui.dashboardUses(DashCard.CALENDAR))
            ui.laterEvents = if (ui.nextEvents.isNotEmpty() || settings.dashboard.calendarAgendaCount > 1) emptyList() else load(1, weekAhead = true)
    }

    /** The weather (every 30 minutes) and the next calendar event (every 5), for the rail and the dashboard. */
    private suspend fun watchDashboardInfo() {
        var lastWeather = 0L
        while (true) {
            val now = System.currentTimeMillis()
            // For the bar's clock or the dashboard's weather card. While nothing shows it, it isn't
            // fetched, but the last one is kept: switching to a layout without the card and back
            // showed "nothing to show" until the next fetch, up to 30 minutes later.
            if (weatherWanted() && now - lastWeather > 30 * 60_000) {
                val where = car.carLocation ?: DashboardInfo.phoneLocation(context)
                if (where != null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { DashboardInfo.weather(where) }?.let { ui.weather = it; lastWeather = now }
                }
            }
            refreshCalendar()
            // Every 5 minutes, or sooner when a layout starts (or stops) showing the weather or the calendar.
            val uses = { weatherWanted() to calendarWanted() }
            val before = uses()
            kotlinx.coroutines.withTimeoutOrNull(5 * 60_000L) {
                androidx.compose.runtime.snapshotFlow(uses).first { it != before }
            }
        }
    }

    /** The smart-home buttons and values: the hub's state on the car's UI, the Home app shown while there are any. */
    private fun startHome() {
        HomeHub.start(context, this, primary, { car.carLocation ?: DashboardInfo.phoneLocation(context) }, ::homeArrival)
        scope.launch {
            var hadContent = HomeHub.config.value.hasContent
            combine(HomeHub.config, HomeHub.values, HomeHub.running) { c, v, r -> Triple(c, v, r) }.collect { (c, values, busy) ->
                ui.home = if (!c.enabled) HomeUi() else HomeUi(
                    buttons = c.actions.map { HomeButton(it.id, it.name.ifBlank { "?" }, it.confirm, it.onCard, it.id in busy) },
                    tiles = c.tiles.map { t -> values[t.id].let { HomeTileUi(t.id, t.name, it?.text, t.unit, it?.failed == true) } },
                )
                if (c.hasContent != hadContent) { hadContent = c.hasContent; apps.refresh() }
            }
        }
    }

    fun runHome(action: HomeAction) {
        scope.launch {
            val error = HomeHub.run(action)
            if (error == null) notices.notice(action.name, context.getString(R.string.home_action_done), durationMs = 2_500)
            else notices.notice(action.name, context.getString(R.string.home_action_failed, HomeHub.reason(context, error)))
        }
    }

    /**
     * The car arrived at an action's place: always ask, whatever the action's own "Ask first". A
     * position can be wrong (a fix near home on the way past, a neighbour's street), and nobody is
     * looking at the screen when it fires, so a door or a gate never opens without one tap.
     */
    private fun homeArrival(action: HomeAction) {
        notices.notice(context.getString(R.string.home_arrival_title), context.getString(R.string.home_confirm_question, action.name), durationMs = 30_000,
            actions = listOf(context.getString(R.string.home_confirm_run) to { runHome(action) }))
    }

    /** Phone calls for the car's call card: polled, as no telephony listener needs fewer permissions. */
    private suspend fun watchCalls() {
        var since = 0L
        var last = TelephonyManager.CALL_STATE_IDLE
        while (true) {
            val state = Calls.state(context)
            if (state != last) { since = System.currentTimeMillis(); last = state }
            val name = CarNotificationListener.caller.value
            val call = when (state) {
                TelephonyManager.CALL_STATE_RINGING -> CarCall(ringing = true, name = name ?: context.getString(R.string.phone_incoming_call), sinceMs = since)
                TelephonyManager.CALL_STATE_OFFHOOK -> CarCall(ringing = false, name = name ?: context.getString(R.string.phone_call_fallback_name), sinceMs = since)
                else -> null
            }
            if (call != ui.call) ui.call = call
            kotlinx.coroutines.delay(if (state == TelephonyManager.CALL_STATE_IDLE) 1_500 else 500)
        }
    }

    /** Starts the last media app playing again (the "resume music" setting). */
    fun resumeMedia() {
        scope.launch {
            // The app list and the media apps come in asynchronously: give them a moment.
            kotlinx.coroutines.delay(1_500)
            val app = media.apps.value.firstOrNull { it.packageName == settings.apps.lastMediaApp } ?: return@launch
            media.select(app)
            // Played during a call, the music talks over it, or Android refuses it and nothing tries again.
            if (Calls.hasSound(context)) {
                DiagLog.add("resume music: a call is on, playing after it")
                if (!awaitCallEnd(RESUME_AFTER_CALL_MS) { Calls.hasSound(context) }) {
                    DiagLog.add("resume music: still in a call after ${RESUME_AFTER_CALL_MS / 60_000} min, not playing")
                    return@launch
                }
            }
            // A play before the app is connected is dropped (playPause then only connects).
            val waitMs = 10_000L
            if (!media.awaitConnection(waitMs)) {
                val line = "resume music: ${app.label} wasn't ready, not playing (waited up to ${waitMs / 1_000} s)"
                Log.w(TAG, line)
                DiagLog.add(line)
                return@launch
            }
            if (media.playback.value?.playWanted != true) media.playPause()
        }
    }

    private companion object {
        /** How long "resume music" waits for a call to end: a drive can well start on one. */
        const val RESUME_AFTER_CALL_MS = 30 * 60_000L
    }
}
