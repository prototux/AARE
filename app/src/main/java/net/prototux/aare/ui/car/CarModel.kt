package net.prototux.aare.ui.car

import net.prototux.aare.Settings
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import net.prototux.aare.car.CarChrome
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.Weather
import net.prototux.aare.host.PhoneAssistantShown
import net.prototux.aare.media.SongRating
import net.prototux.aare.faces.FaceNeed
import net.prototux.aare.faces.FaceSpec
import net.prototux.aare.notify.PhoneGuidance
import net.prototux.aare.ui.theme.AareTheme

/**
 * What kind of app an entry in the launcher is, which decides where its UI goes. [EXIT] has no UI:
 * it hands the screen back to the car's own.
 */
enum class CarAppKind { NAVIGATION, MEDIA, TEMPLATED, ASSISTANT, MESSAGING, PHONE_SCREEN, BROWSER, CAR_DATA, VIDEOS, HOME, OBD, STANDALONE, PHONE, SETTINGS, NOTIFICATIONS, EXIT }

/** One launchable app on the car screen. */
@Stable
class CarAppEntry(
    val id: String,
    val packageName: String,
    val label: String,
    val icon: Bitmap?,
    val kind: CarAppKind,
    /**
     * Takes the navigation app's place (rail, dashboard, "navigate to"): a hosted navigation app, or
     * a phone navigation app launched on the car screen ([CarAppKind.STANDALONE]).
     */
    val isNavigation: Boolean = kind == CarAppKind.NAVIGATION,
    /** Launched ([CarAppKind.STANDALONE]) as its own Android Auto screen, made for driving: not a phone app's ([net.prototux.aare.host.projected.ProjectedApps]). */
    val projected: Boolean = false,
)

@Stable
class NowPlaying(
    val appId: String,
    val title: String,
    val subtitle: String,
    val art: Bitmap?,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long,
    /** Null when the player takes no likes and dislikes. */
    val rating: SongRating? = null,
    /** Playing, or loading what it is to play: a press of the button pauses it. */
    val playWanted: Boolean = playing,
)

/** A track of the playing app's queue, for the dashboard's queue card. */
@Immutable
data class QueueTrack(val id: Long, val title: String, val subtitle: String, val current: Boolean)

/** The car UI's navigation: the dashboard, the app grid, or one app full screen. */
sealed interface CarScreen {
    data object Dashboard : CarScreen
    data object Launcher : CarScreen
    data class App(val appId: String) : CarScreen
}

/** A button of a [CarNotice]. */
@Immutable
class NoticeAction(
    val label: String,
    /** Shown instead of [label], which is then only read out: the message needs the room. */
    val icon: ImageVector? = null,
    /** In place of all that: the picture a car app gives a button without a title. */
    val picture: ImageBitmap? = null,
    val run: () -> Unit,
)

/** A transient card, e.g. an incoming message or a toast from a car app. */
@Stable
class CarNotice(
    val key: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val actions: List<NoticeAction> = emptyList(),
    val timeMs: Long = System.currentTimeMillis(),
    /** A message from a contact: its text is hidden while driving, like in the messaging screens. */
    val message: Boolean = false,
    /** A tap on it: its app on the car screen, if there is one. */
    val open: (() -> Unit)? = null,
    /** The phone notification it came from, so it goes away once read. */
    val source: String? = null,
)

/** Head-unit geometry: the drawable area inside the video margins, and the rail side. */
data class CarGeometry(
    val widthPx: Int,
    val heightPx: Int,
    val dpi: Int,
    /** Rail on the left (left-hand drive) or right. */
    val railStart: Boolean = true,
)

/** How many notifications the notification centre keeps. */
internal const val HISTORY_MAX = 30

/**
 * All state the car UI reads. The session and hosts write it from the main thread.
 */
@Stable
class CarUiState {
    var night by mutableStateOf(true)
    var screen by mutableStateOf<CarScreen>(CarScreen.Dashboard)
    /**
     * Every app the car can open, in the user's order: also the built-ins hidden from the app grid,
     * since the bell, the call card, the rail's phone button and the steering-wheel keys open them
     * from here. The grids show [launcherApps].
     */
    val apps = mutableStateListOf<CarAppEntry>()
    /** Ids of built-in apps (CarRuntime.HIDEABLE_BUILTIN_IDS) the user hid from the app grid only. */
    var launcherHidden by mutableStateOf<Set<String>>(emptySet())
    /** What the app grid and launcher list show: [apps] without the ones in [launcherHidden]. */
    val launcherApps: List<CarAppEntry> get() = apps.withoutLauncherHidden(launcherHidden)
    var nowPlaying by mutableStateOf<NowPlaying?>(null)
    /** Nothing is loaded yet, but play was pressed: the player starts. */
    var mediaStarting by mutableStateOf(false)
    /** The playing app's queue around the current track; empty when it shares none. */
    var mediaQueue by mutableStateOf<List<QueueTrack>>(emptyList())
    /** The navigation app whose map is shown on the dashboard. */
    var activeNavAppId by mutableStateOf<String?>(null)
    /** The dashboard may show a launched phone app's own map (the car's screen, not the phone's preview of it). */
    var launchedMapOnDashboard by mutableStateOf(false)
    /**
     * A launched phone app that isn't for navigation shares the screen with the map and the cards: one of
     * the app and the map is big, the other on a card. In the layouts with cards over the map (a setting).
     */
    var sharesScreen by mutableStateOf(false)
    /** The app that shares it, the one opened last: while it isn't big it goes on, on a card over the map. */
    var sharingAppId by mutableStateOf<String?>(null)
    val sharingApp: CarAppEntry? get() = if (sharesScreen) app(sharingAppId)?.takeIf(::canShare) else null

    /** [app] can share the screen with the map: any phone app but the map's own, in a layout with cards over it. */
    fun canShare(app: CarAppEntry): Boolean = layout.floats && app.kind == CarAppKind.STANDALONE && !app.isNavigation

    /**
     * The launched phone apps to keep running, by package: the car's navigation app and one that
     * shares the screen with it, whatever is on screen, and those on screen.
     */
    val launchedToKeep: Set<String>
        get() = setOf(activeNavAppId, (screen as? CarScreen.App)?.appId, secondaryAppId, sharingApp?.id)
            .mapNotNull { app(it) }.filter(::keeps).mapTo(HashSet()) { it.packageName }

    /** The runtime keeps [app], rather than its one screen: it is shown big and on a card in turns. */
    fun keeps(app: CarAppEntry): Boolean = app.kind == CarAppKind.STANDALONE && (app.isNavigation || canShare(app))
    /** The media app the dashboard's media card controls. */
    var activeMediaAppId by mutableStateOf<String?>(null)
    val notices = mutableStateListOf<CarNotice>()
    var drivingRestricted by mutableStateOf(false)
    /** The car shows AARE now, not its own screen (its radio, the reversing camera). */
    var onCarScreen by mutableStateOf(true)
    var headUnitName by mutableStateOf("")
    var listening by mutableStateOf(false)
    /** Recent notifications (messages), newest first, for the notification centre. */
    val history = mutableStateListOf<CarNotice>()
    private var cleared: List<CarNotice> = emptyList()
    /** The keys of [history] as they stood before [cleared] was taken from it. */
    private var order: List<String> = emptyList()
    /** Empties [history] but keeps what it held for [restoreHistory], so "Clear all" can be undone. */
    fun clearHistory() = clear(history.toList())
    /** Takes [notice] off [history] and no more: its message stays unread and on the phone. Can be undone too. */
    fun hide(notice: CarNotice) = clear(listOf(notice))
    private fun clear(gone: List<CarNotice>) {
        order = history.map { it.key }.filter { it !in order } + order
        cleared = cleared + gone
        history.removeAll(gone)
    }
    /** Puts back what [clearHistory] and [hide] took, where it was, under anything that arrived since; false when there is nothing to restore. */
    fun restoreHistory(): Boolean {
        if (cleared.isEmpty()) return false
        val all = (history + cleared).distinctBy { it.key }.sortedBy { order.indexOf(it.key) }
        discardCleared()
        history.clear()
        history.addAll(all.take(HISTORY_MAX))
        return true
    }
    /** Lets go of what [clearHistory] and [hide] kept, once the undo is no longer offered. */
    fun discardCleared() { cleared = emptyList(); order = emptyList() }
    /** The control panel is up over the screen ([ControlPanel]): the user's buttons, or the notifications. */
    var panelOpen by mutableStateOf(false)
    /** Which of the two it shows. */
    var panelTab by mutableStateOf(PanelTab.CONTROLS)
    /** The panel comes up: with the notifications if there are new ones, which the bell counts, else with the buttons. */
    fun openPanel() { panelTab = if (unseen > 0) PanelTab.NOTIFICATIONS else PanelTab.CONTROLS; panelOpen = true }
    /** Notifications not seen in the notification centre yet. */
    var unseen by mutableStateOf(0)
    /** The dashboard's wallpaper: a built-in name, or "custom" with [wallpaperImage]. */
    var wallpaper by mutableStateOf("none")
    var wallpaperImage by mutableStateOf<Bitmap?>(null)
    /** The hosted navigation app's trip (next step, distances), for the cluster's turn card. */
    var trip by mutableStateOf<androidx.car.app.navigation.model.Trip?>(null)
    /** The package that sent [trip]: its maneuver icons are opened on that app's behalf. */
    var tripPackage by mutableStateOf<String?>(null)
    /** The weather next to the clock, if known and wanted. */
    var weather by mutableStateOf<Weather?>(null)
    /** The next calendar events, earliest first (a setting decides how many), for the dashboard. */
    var nextEvents by mutableStateOf<List<NextEvent>>(emptyList())
    /**
     * With no [nextEvents], the first event of the coming week, for a calendar card a saved layout
     * keeps on screen when empty (no "hide when empty"): it shows that instead of nothing.
     */
    var laterEvents by mutableStateOf<List<NextEvent>>(emptyList())
    /** The phone call ringing or on, if any. */
    var call by mutableStateOf<CarCall?>(null)
    /** The apps opened last, newest first (ids): the rail shows the recent ones. */
    val recentAppIds = mutableStateListOf<String>()
    /** The voice assistant showing as a bar over the screen (an app entry id), or null. */
    var assistantAppId by mutableStateOf<String?>(null)
    /** A phone assistant without a car app, opened on the car screen through the launcher (see [assistantAppId]). */
    var assistantStandalonePkg by mutableStateOf<String?>(null)
    /** A phone assistant without a car app, opened on the phone, running as a session (its bar), or null. */
    var phoneAssistant by mutableStateOf<PhoneAssistantShown?>(null)
    /** How the assistant is stopped (Settings.ASSISTANT_STOP_*). */
    var assistantStopStyle by mutableStateOf(Settings.ASSISTANT_STOP_VOICE_BUTTON)
    /** The voice button is a stop button now: the assistant is on, and that's the chosen way to stop it. */
    val voiceButtonIsStop: Boolean
        get() = assistantStopStyle == Settings.ASSISTANT_STOP_VOICE_BUTTON &&
            (listening || assistantAppId != null || assistantStandalonePkg != null || phoneAssistant != null)
    /** A car app listens without the assistant's bar over it: only the voice button can show it. */
    val listensInApp: Boolean get() = listening && assistantAppId == null && phoneAssistant == null
    /** Turn-by-turn from a navigation app running on the phone (Google Maps, Waze…). */
    var phoneGuidance by mutableStateOf<PhoneGuidance?>(null)
    /** Right-hand drive: the rail goes to the right, next to the driver. */
    var railOnRight by mutableStateOf(false)
    /** The driver sits on the right (right-hand drive): the voice button goes on that side. */
    var driverOnRight by mutableStateOf(false)
    /** The rail stays dark even with day colors (a setting). */
    var darkBar by mutableStateOf(false)
    /** How late a theme's moving colors follow the music, in ms, as the visualizer does; null: they don't (a setting). */
    var colorsMusicDelayMs by mutableStateOf<Int?>(null)
    /** The bar hides behind a button that brings it back for a few seconds (a setting, off by default), see [barTucked]. */
    var hideBar by mutableStateOf(false)
    /** Where the user dragged that button, as fractions of the room it moves in (a setting); null: next to the bar. */
    var barButtonPosition by mutableStateOf<Pair<Float, Float>?>(null)
    /** The hidden bar was brought back by its button, for a few seconds (see HiddenBar). */
    var barRevealed by mutableStateOf(false)
    /** The rail's status widgets, in order (a setting). */
    var railWidgets by mutableStateOf(RailWidget.DEFAULT)
    /** What the car info card shows, in order (a setting). */
    var carInfo by mutableStateOf(CarInfo.DEFAULT)
    /** The settings open at the choice of it, from the card. */
    var choosingCarInfo by mutableStateOf(false)
    /** The rail's chosen apps, in order (a setting; empty = the rail's built-in set). */
    var railApps by mutableStateOf<List<String>>(emptyList())
    /** A narrower rail: smaller icons, tighter spacing (a setting). */
    var compactRail by mutableStateOf(false)
    /** The space between the rail's apps in dp (a setting; null = the standard one, [railGapDp]). */
    var railSpacing by mutableStateOf<Int?>(null)
    /** The dashboard's cards, in order (a setting). */
    var dashboardCards by mutableStateOf<List<DashItem>>(DashCard.DEFAULT)
    /** The cards over the map that are minimized, by id, and the button they have for it. */
    var minimizedCards by mutableStateOf<Set<String>>(emptySet())
    /** Those that were before that last changed: with all of them minimized, what to go back to. */
    var minimizedBefore by mutableStateOf<Set<String>>(emptySet())
    var minimizeButton by mutableStateOf(MinimizeButton.DEFAULT)
    /** It fades away until a card is minimized or opened (a setting). */
    var hideMinimizeButton by mutableStateOf(false)
    /** The map keeps the big space wherever it is in [dashboardCards] (a setting). */
    var dashboardMapBig by mutableStateOf(false)
    /** The layouts made in the layout editor, per head unit (a setting). */
    internal var dashLayouts by mutableStateOf(DashLayoutStore())
    /** The dashboard uses this car's chosen layout ([dashLayouts]); false: always the automatic one. */
    var dashboardCustom by mutableStateOf(false)

    /**
     * Whether the dashboard can show [card]: in the automatic card list, or in this car's chosen layout.
     * What the car fetches (weather, calendar) follows it, so a card placed only in a layout gets its data.
     */
    fun dashboardUses(card: DashItem): Boolean = card.id in dashboardCardIds()

    /** The ids of the cards the dashboard can show: the automatic card list's, and this car's chosen layout's. */
    fun dashboardCardIds(): Set<String> = (if (layout.floats) floatingCards(dashboardCards) else dashboardCards).mapTo(HashSet()) { it.id }.apply {
        if (dashboardCustom && !layout.floats) headUnitKey?.let { key -> dashLayouts.forHeadUnit(key).activeLayout?.root?.leaves()?.forEach { add(it.cardId) } }
    }

    /** What the clock's style and the user's cards on the dashboard read (the weather, the calendar…). */
    fun dashboardFaceNeeds(): Set<FaceNeed> = dashboardCardIds().flatMapTo(HashSet()) { id ->
        when {
            id == DashCard.CLOCK.id -> clockFace?.needs.orEmpty()
            else -> FaceCard.of(id)?.let { faces[it.faceId]?.needs }.orEmpty()
        }
    }

    /** The clock card's style (a setting): one of the bundled designs, or null for the plain clock. */
    var clockFace by mutableStateOf<FaceSpec?>(null)
    /** The user's own cards, by id; one whose file can't be read isn't here. */
    var faces by mutableStateOf<Map<String, FaceSpec>>(emptyMap())
    /** The automatic dashboard's cards without room take turns in its last place (a setting, off by default). */
    var dashTakeTurns by mutableStateOf(false)
    /** Seconds before the cards taking turns change by themselves; 0: only with a swipe (a setting). */
    var dashRotateSeconds by mutableStateOf(0)
    /** The id of the card showing among those taking turns; null: the first of them. */
    var dashTurnCard by mutableStateOf<String?>(null)
    /** The car screen's size in dp, once the video is set up (0 before): with [headUnitName], it picks the saved layouts. */
    var screenWidthDp by mutableStateOf(0)
    var screenHeightDp by mutableStateOf(0)
    /** Phone cards on screen now: while there is one, it shows the call instead of the floating strip. */
    var phoneCardsShown by mutableIntStateOf(0)
    /** The call ([CarCall.sinceMs]) whose Hang up already had the knob's focus. */
    private var hangUpFocusedFor = 0L

    /**
     * Whether Hang up takes the knob's focus, asked by whatever shows [call] when it appears: once
     * for each call, when it is picked up or placed. The strip and the phone card take over from
     * each other as the dashboard comes and goes, and must not pull the focus out of the app the
     * driver just opened: the next press would end the call.
     */
    fun takeHangUpFocus(call: CarCall): Boolean {
        if (call.ringing || call.sinceMs == hangUpFocusedFor) return false
        hangUpFocusedFor = call.sinceMs
        return true
    }
    /** The dashboard shows the layout editor. */
    var editingLayout by mutableStateOf(false)

    /** The dashboard's layout picker is open (Home on the dashboard), see DashLayoutSwitch. */
    var layoutPickerOpen by mutableStateOf(false)
    /** Set by the layout editor while it's open: Back first closes what's open in it (true if it did). */
    var layoutEditorBack: (() -> Boolean)? = null
    /** The weather next to the clock (a setting; the weather card is one of [dashboardCards]). */
    var weatherInBar by mutableStateOf(true)
    /** The clock, phone signal and battery the bar shows: not those the car draws itself (and a setting). */
    var chrome by mutableStateOf(CarChrome.ALL)
    /** The theme (a setting, with the phone's accent colours if asked). */
    var theme by mutableStateOf(AareTheme)
    /** Where things go: a taskbar and dashboard, or a dock and app pages (a setting). */
    var layout by mutableStateOf(CarLayout.TASKBAR)
    /** The rail runs along the bottom instead of a side. */
    var railBottom by mutableStateOf(false)
    /** Split screen is on (a setting): an app can be opened beside the current one. */
    var splitScreenSetting by mutableStateOf(false)
    /** The app sharing the screen with the current one, when split; null for one pane. */
    var secondaryAppId by mutableStateOf<String?>(null)
    /** The primary pane's share of the content width while split; one of [snapSplitRatio]'s rest points. */
    var splitRatio by mutableStateOf(0.5f)
    /** Which pane the rotary/D-pad knob is in, while split: where a physical back key applies. */
    var focusedPane by mutableStateOf(CarPane.PRIMARY)
    /** Smart-home buttons and values (the phone's "Home actions"), for the Home card and app. */
    var home by mutableStateOf(HomeUi())
    /** Font-scale multiplier for the car screen's text (a setting). Independent of [controlScale]. */
    var textScale by mutableStateOf(1f)
    /** Multiplier for [net.prototux.aare.ui.theme.CarDimens] (touch targets, icons…) (a setting). */
    var controlScale by mutableStateOf(1f)

    fun app(id: String?): CarAppEntry? = apps.firstOrNull { it.id == id }
}

/** The smart-home buttons and values the car shows. */
@Immutable
data class HomeUi(val buttons: List<HomeButton> = emptyList(), val tiles: List<HomeTileUi> = emptyList()) {
    val isEmpty: Boolean get() = buttons.isEmpty() && tiles.isEmpty()
}

/** One action's button: [confirm] asks first; [running] while it is being sent. */
@Immutable
data class HomeButton(val id: String, val label: String, val confirm: Boolean, val onCard: Boolean, val running: Boolean)

/** The buttons of the home's actions, those of [busy] being sent now. */
internal fun net.prototux.aare.home.HomeConfig.buttons(busy: Set<String> = emptySet()): List<HomeButton> =
    actions.map { HomeButton(it.id, it.name.ifBlank { "?" }, it.confirm, it.onCard, it.id in busy) }

/** One value: [value] null while unknown; [failed] when the last update didn't work. */
@Immutable
data class HomeTileUi(val id: String, val label: String, val value: String?, val unit: String, val failed: Boolean)

/** These apps without the [hidden] ones, for the app grid: everything else still reaches them. */
internal fun List<CarAppEntry>.withoutLauncherHidden(hidden: Set<String>): List<CarAppEntry> =
    if (hidden.isEmpty()) this else filter { it.id !in hidden }

/** A phone call, ringing or on, for the car's call card. */
@Stable
data class CarCall(val ringing: Boolean, val name: String, val sinceMs: Long)

/** Actions the car UI asks for; implemented by the session. */
interface CarActions {
    fun openApp(app: CarAppEntry)
    fun goHome()
    fun openLauncher()
    /** The bell: the control panel with the notifications comes up, or goes away again. */
    fun togglePanel() {}
    fun assistant()
    fun mediaPlayPause()
    fun mediaNext()
    fun mediaPrevious()
    /** Likes or dislikes what plays, or takes that back. */
    fun mediaRate(rating: SongRating) {}
    fun dismissNotice(notice: CarNotice)
    fun answerCall()
    fun endCall()
    /** Navigate to a place (an address or a name) in the car's navigation app. */
    fun navigateTo(place: String)
    /** Opens [app] beside the current one (a long-press in the rail): only for [canOpenBeside] kinds. */
    fun openBeside(app: CarAppEntry)
    /** Closes the second pane; the current app stays, full screen. */
    fun closeSplit()
    /** The divider was released at this raw ratio (0..1 of the primary pane's share): snaps it, or
     * closes whichever pane the drag reached the edge of. */
    fun commitSplitRatio(raw: Float)
    /** The rotary/D-pad knob (or a tap) moved into this pane. */
    fun focusPane(pane: CarPane)
    /** Send a home action (its confirmation, if it has one, was already asked). */
    fun runHomeAction(id: String)
    /** Save the dashboard layouts (the layout editor, and the dashboard's size for the phone's editor). */
    fun saveDashLayouts(json: String) {}
    /** The hidden bar's button was dragged here (fractions of the room it moves in, see Settings.barButtonPosition). */
    fun moveBarButton(x: Float, y: Float) {}
    /** Shows saved layout [layoutId] on the dashboard, or the automatic one for null. */
    fun switchDashLayout(layoutId: String?) {}
    /** Folds card [id] over the map to its small form, or back. */
    fun setCardMinimized(id: String, minimized: Boolean) {}
    /** The cards over the map that are minimized from now on. */
    fun setMinimizedCards(ids: Set<String>) {}
    /** Phone apps share the screen with the map and the cards ([CarUiState.sharesScreen]), or have it to themselves. */
    fun setSharesScreen(on: Boolean) {}
    /** The settings, at what the car info card shows ([CarUiState.carInfo]). */
    fun chooseCarInfo() {}
    /** Ends the app on the card over the map. */
    fun closeSharingApp() {}
    /** Play this track of [CarUiState.mediaQueue]. */
    fun mediaSkipTo(track: QueueTrack) {}
    /** Opens [app] (the music player) with the full-screen visualizer over it, where that's allowed; else just the player. */
    fun openVisualizer(app: CarAppEntry) = openApp(app)
}

/** The app a message from [packageName] opens: its conversations where the car screen has them, else any app of it. */
fun messageApp(apps: List<CarAppEntry>, packageName: String): CarAppEntry? =
    apps.filter { it.packageName == packageName }.let { own -> own.firstOrNull { it.kind == CarAppKind.MESSAGING } ?: own.firstOrNull() }

/** The standard space between the rail's apps, in dp: tighter on a [compact] rail, wider on a [bottom] bar. */
fun railGapDp(compact: Boolean, bottom: Boolean): Int = (if (compact) 6 else 8) + (if (bottom) 4 else 0)

/** The dashboard shows a layout that hides the app rail ([NamedDashLayout.hideRail]); only the Taskbar shell has a rail, and it also needs a knob or non-touch screen. */
internal val CarUiState.layoutHidesRail: Boolean
    get() = layout == CarLayout.TASKBAR && dashboardCustom && !editingLayout && screen == CarScreen.Dashboard &&
        headUnitKey?.let { dashLayouts.forHeadUnit(it).activeLayout?.hideRail } == true

/**
 * Whether the bar may hide behind its button now: the setting is on and no driving restrictions
 * apply (parked, or Passenger mode). While driving the bar stays where it is: home, the voice
 * button and the apps one tap away, as the driving rules expect of the rest of the screen.
 */
internal fun barHideable(hideBar: Boolean, drivingRestricted: Boolean): Boolean = hideBar && !drivingRestricted

internal val CarUiState.barHideable: Boolean get() = barHideable(hideBar, drivingRestricted)

/** The bar is hidden now, only its button shows: what the assistant's bar no longer has to keep clear of. */
internal val CarUiState.barTucked: Boolean get() = barHideable && !barRevealed

/** Where the hidden bar's button sits across the screen by default (0 left, 1 right): next to where the bar was. */
internal fun barButtonDefaultX(bottom: Boolean, onRight: Boolean): Float = when {
    bottom -> 0.5f
    onRight -> 1f
    else -> 0f
}

/**
 * Whether the revealed bar hides again after its few seconds: not while the knob's focus is in it
 * (the driver is using it; a touch restarts the wait instead, see HiddenBar).
 */
internal fun barHidesAgain(revealed: Boolean, focusInBar: Boolean): Boolean = revealed && !focusInBar

/** Whether the app rail is hidden: only when the layout asks for it AND keys stand in for it (no touchscreen, or a knob seen turning). */
internal fun railHiddenForLayout(layoutHidesRail: Boolean, touchscreen: Boolean, rotary: Boolean): Boolean =
    layoutHidesRail && (!touchscreen || rotary)

/** The saved-layout key of the car connected now, or null before the car's name and screen size are known. */
internal val CarUiState.headUnitKey: HeadUnitKey?
    get() = if (headUnitName.isNotBlank() && screenWidthDp > 0 && screenHeightDp > 0) HeadUnitKey(headUnitName, screenWidthDp, screenHeightDp) else null
