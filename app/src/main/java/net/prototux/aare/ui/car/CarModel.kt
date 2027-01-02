package net.prototux.aare.ui.car

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import net.prototux.aare.Settings
import net.prototux.aare.car.NextEvent
import net.prototux.aare.car.Weather
import net.prototux.aare.faces.FaceNeed
import net.prototux.aare.faces.FaceSpec
import net.prototux.aare.host.PhoneAssistantShown
import net.prototux.aare.link.CarChrome
import net.prototux.aare.notify.PhoneGuidance
import net.prototux.aare.settings.AssistantPrefs
import net.prototux.aare.settings.BarPrefs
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
    /** Its map works on the dashboard; some old versions of an app start only when opened. */
    val onDashboard: Boolean = true,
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
)

/** A track of the playing app's queue, for the dashboard's queue card. */
@Immutable
data class QueueTrack(
    val id: Long,
    val title: String,
    val subtitle: String,
    val current: Boolean,
    val art: Bitmap? = null,
    val artUri: Uri? = null,
    val artData: ByteArray? = null,
    val owner: String? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QueueTrack) return false
        return id == other.id && title == other.title && subtitle == other.subtitle && current == other.current &&
            art == other.art && artUri == other.artUri && artData.contentEquals(other.artData) && owner == other.owner
    }

    override fun hashCode(): Int {
        var r = id.hashCode()
        r = 31 * r + title.hashCode()
        r = 31 * r + subtitle.hashCode()
        r = 31 * r + current.hashCode()
        r = 31 * r + (art?.hashCode() ?: 0)
        r = 31 * r + (artUri?.hashCode() ?: 0)
        r = 31 * r + (artData?.contentHashCode() ?: 0)
        r = 31 * r + (owner?.hashCode() ?: 0)
        return r
    }
}

/** The car UI's navigation: the dashboard, the app grid, or one app full screen. */
sealed interface CarScreen {
    data object Dashboard : CarScreen
    data object Launcher : CarScreen
    data class App(val appId: String) : CarScreen
}

/** A transient card, e.g. an incoming message or a toast from a car app. */
@Stable
class CarNotice(
    val key: String,
    val title: String,
    val text: String,
    val icon: Bitmap?,
    val actions: List<Pair<String, () -> Unit>> = emptyList(),
    val timeMs: Long = System.currentTimeMillis(),
    /** A message from a contact: its text is hidden while driving, like in the messaging screens. */
    val message: Boolean = false,
    /** A tap on it: its app on the car screen, if there is one. */
    val open: (() -> Unit)? = null,
    /** The phone notification it came from, so it goes away once read. */
    val source: String? = null,
    /** The icons of [actions], by position, for those without a title (a car app's alert). */
    val actionIcons: List<ImageBitmap?> = emptyList(),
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
    /** The playing app's queue around the current track; empty when it shares none. */
    var mediaQueue by mutableStateOf<List<QueueTrack>>(emptyList())
    /** The navigation app whose map is shown on the dashboard. */
    var activeNavAppId by mutableStateOf<String?>(null)
    /** The media app the dashboard's media card controls. */
    var activeMediaAppId by mutableStateOf<String?>(null)
    val notices = mutableStateListOf<CarNotice>()
    var drivingRestricted by mutableStateOf(false)
    /** The open part of the car's settings. Here, because a theme on another layout draws the whole screen anew. */
    internal var settingsSection by mutableStateOf(CarSettingsSection.DRIVING)
    var headUnitName by mutableStateOf("")
    /** The phone's car-screen preview, not a car: it doesn't record the car's dashboard size. */
    var preview by mutableStateOf(false)
    var listening by mutableStateOf(false)
    /** Recent notifications (messages), newest first, for the notification centre. */
    val history = mutableStateListOf<CarNotice>()
    private var cleared: List<CarNotice> = emptyList()
    /** Empties [history] but keeps what it held for [restoreHistory], so "Clear all" can be undone. */
    fun clearHistory() { if (history.isNotEmpty()) cleared = history.toList(); history.clear() }
    /** Puts back what [clearHistory] removed, under anything that arrived since; false when there is nothing to restore. */
    fun restoreHistory(): Boolean {
        if (cleared.isEmpty()) return false
        val back = cleared
        cleared = emptyList()
        history.addAll(back.filter { old -> history.none { it.key == old.key } })
        while (history.size > HISTORY_MAX) history.removeAt(history.lastIndex)
        return true
    }
    /** Lets go of what [clearHistory] kept, once the undo is no longer offered. */
    fun discardCleared() { cleared = emptyList() }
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
    var assistantStopStyle by mutableStateOf(AssistantPrefs.ASSISTANT_STOP_VOICE_BUTTON)
    /** The voice button is a stop button now: the assistant is on, and that's the chosen way to stop it. */
    val voiceButtonIsStop: Boolean
        get() = assistantStopStyle == AssistantPrefs.ASSISTANT_STOP_VOICE_BUTTON &&
            (listening || assistantAppId != null || assistantStandalonePkg != null || phoneAssistant != null)
    /** Turn-by-turn from a navigation app running on the phone (Google Maps, Waze…). */
    var phoneGuidance by mutableStateOf<PhoneGuidance?>(null)
    /** Right-hand drive: the rail goes to the right, next to the driver. */
    var railOnRight by mutableStateOf(false)
    /** The driver sits on the right (right-hand drive): the voice button goes on that side. */
    var driverOnRight by mutableStateOf(false)
    /** The rail stays dark even with day colors (a setting). */
    var darkBar by mutableStateOf(false)
    /** The bar hides behind a button that brings it back for a few seconds (a setting, off by default), see [barTucked]. */
    var hideBar by mutableStateOf(false)
    /** Where the user dragged that button, as fractions of the room it moves in (a setting); null: next to the bar. */
    var barButtonPosition by mutableStateOf<Pair<Float, Float>?>(null)
    /** The hidden bar was brought back by its button, for a few seconds (see HiddenBar). */
    var barRevealed by mutableStateOf(false)
    /** The rail's status widgets, in order (a setting). */
    var railWidgets by mutableStateOf(RailWidget.DEFAULT)
    /** The buttons at the driver's end of the rail, the one in the corner first (a setting). */
    var railButtons by mutableStateOf(RailEndButton.DEFAULT)
    /** The rail's chosen apps, in order (a setting; empty = the rail's built-in set). */
    var railApps by mutableStateOf<List<String>>(emptyList())
    /** A narrower rail: smaller icons, tighter spacing (a setting). */
    var compactRail by mutableStateOf(false)
    /** The space between the rail's apps in dp (a setting; null = the standard one, [railGapDp]). */
    var railSpacing by mutableStateOf<Int?>(null)
    /** How the app list shows the apps (a setting). */
    var appListStyle by mutableStateOf(AppListStyle.GRID)
    /** Its look as a list (a setting). */
    var appListLook by mutableStateOf(AppListLook.PLAIN)
    /** The dashboard's cards, in order (a setting). */
    var dashboardCards by mutableStateOf<List<DashItem>>(DashCard.DEFAULT)
    /** The map keeps the big space wherever it is in [dashboardCards] (a setting). */
    var dashboardMapBig by mutableStateOf(false)
    /** The layouts made in the layout editor: the shared ones, and each head unit's own (a setting). */
    internal var dashLayouts by mutableStateOf(DashLayoutStore())
    /** The dashboard every car shares uses its chosen layout ([dashLayouts]); false: the automatic one. Nothing to a car with its own. */
    var dashboardCustom by mutableStateOf(false)
    /** The layout switch shows a shelf and tries each layout (Settings.dashboard.dashboardLayoutPreview); false: straight to the next. */
    var dashboardLayoutPreview by mutableStateOf(true)

    /**
     * Whether the dashboard can show [card]: in the automatic card list, or in this car's chosen layout.
     * What the car fetches (weather, calendar) follows it, so a card placed only in a layout gets its data.
     */
    fun dashboardUses(card: DashItem): Boolean = card.id in dashboardCardIds()

    /** The ids of the cards the dashboard can show: the automatic card list's, and this car's chosen layout's. */
    fun dashboardCardIds(): Set<String> = dashboardCards.mapTo(HashSet()) { it.id }.apply {
        dashLayoutInUse()?.root?.leaves()?.forEach { addAll(it.cards) }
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
    /** The media card's buttons hide after a few seconds while music plays (a setting, off by default). */
    var mediaCardButtonsSink by mutableStateOf(false)
    /** The id of the card showing among those taking turns; null: the first of them. */
    var dashTurnCard by mutableStateOf<String?>(null)
    /** The id of the card showing in each shared slot of a saved layout, by slot id; none: its first. */
    val dashSlotCards = mutableStateMapOf<String, String>()
    /** The car's own screen density (dpi; 0 before the video is set up), which [screenWidthDp] is at. */
    var carDensityDpi by mutableIntStateOf(0)
    /** The density the car screen is drawn at now: [carDensityDpi], or the shown layout's own (see resolveCarDensity). */
    var densityDpi by mutableIntStateOf(0)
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

    /** The dashboard's layout shelf is open (preview on), see DashLayoutSwitch. */
    var layoutPickerOpen by mutableStateOf(false)
    /** While the shelf is open: the layout tried on the dashboard (null: Automatic). */
    var layoutPreviewId by mutableStateOf<String?>(null)
    /** The automatic layout as last worked out for this screen, for the outline on the layouts button ([DashLayoutIcon]); null before the first dashboard. */
    internal var automaticDashLayout by mutableStateOf<DashNode?>(null)
    /** Preview off: the name of the layout just switched to shows (and the knob switches layouts) until this time (uptime ms). */
    var layoutNameUntil by mutableLongStateOf(0L)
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
    var railPosition by mutableStateOf(BarPrefs.RAIL_AUTO)
    val railBottom: Boolean get() = barAlongBottom(railPosition, if (night) theme.skin else theme.daySkin, screenWidthDp, screenHeightDp)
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
    fun assistant()
    fun mediaPlayPause()
    fun mediaNext()
    fun mediaPrevious()
    fun dismissNotice(notice: CarNotice)
    fun answerCall()
    fun endCall()
    /** Navigate to a place (an address or a name) in the car's navigation app. */
    fun navigateTo(place: String)
    /** Hide this calendar occurrence from the dashboard; the next event takes its place. */
    fun dismissEvent(event: NextEvent) {}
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
    /** The hidden bar's button was dragged here (fractions of the room it moves in, see Settings.bar.barButtonPosition). */
    fun moveBarButton(x: Float, y: Float) {}
    /** Shows saved layout [layoutId] on the dashboard, or the automatic one for null. */
    fun switchDashLayout(layoutId: String?) {}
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
    get() = layout == CarLayout.TASKBAR && !editingLayout && screen == CarScreen.Dashboard && shownDashLayout?.hideRail == true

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

/** The shown layout's own screen density, null for Auto (the Automatic layout, or one without). */
internal val CarUiState.layoutDensityDpi: Int?
    // In the editor, the layout edited shows whatever the Automatic/Custom setting.
    get() = (if (editingLayout) layoutKey?.let { dashLayouts.forHeadUnit(it).activeLayout } else shownDashLayout)?.densityDpi

/** The saved-layout key of the car connected now, or null before the car's name and screen size are known. */
internal val CarUiState.headUnitKey: HeadUnitKey?
    get() = if (headUnitName.isNotBlank() && screenWidthDp > 0 && screenHeightDp > 0) HeadUnitKey(headUnitName, screenWidthDp, screenHeightDp) else null

/** Whose layouts the connected car shows and its editor changes ([DashLayoutStore.layoutKey]), or null before the car is known. */
internal val CarUiState.layoutKey: HeadUnitKey?
    get() = headUnitKey?.let(dashLayouts::layoutKey)

/** The saved layout the dashboard shows, its own or the shared one; null for the automatic one. */
internal val CarUiState.shownDashLayout: NamedDashLayout?
    get() = layoutKey?.takeIf { it != HeadUnitKey.SHARED || dashboardCustom }?.let { dashLayouts.forHeadUnit(it).activeLayout }
