package net.prototux.aare.ui

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.R
import net.prototux.aare.Settings
import net.prototux.aare.UpdateChecker
import net.prototux.aare.car.PhoneBluetoothAddress
import net.prototux.aare.cert.CertificateStore
import net.prototux.aare.cert.CertificateUpdates
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.service.ServiceNotifications
import net.prototux.aare.ui.home.ConnectionNotes
import net.prototux.aare.ui.home.HomeColumn
import net.prototux.aare.ui.home.HomeScreen
import net.prototux.aare.ui.home.HomeTiles
import net.prototux.aare.ui.home.HomeTop
import net.prototux.aare.ui.theme.PhoneTheme


/** The phone side: what's connected, what's set up, and the settings. */
class MainActivity : ComponentActivity() {
    /** The setting a notification leads to ([openSetting]), until the screens went there. */
    private var asked by mutableStateOf<Place?>(null)

    // Each time the app comes to the front, not only when it starts: a release published while
    // AARE stayed in memory shows the next time it's opened (UpdateChecker limits how often it asks).
    override fun onResume() {
        super.onResume()
        UpdateChecker.refresh(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        applyDebugExtras(intent)
        // Not when the activity is made anew, or opened from the recent apps: the same intent comes again then.
        if (savedInstanceState == null && (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) asked = placeIn(intent)
        setContent { PhoneTheme(dark = isSystemInDarkTheme()) { Surface(Modifier.fillMaxSize()) { PhoneScreens(asked) { asked = null } } } }
        if (savedInstanceState == null)
            net.prototux.aare.audio.CaptureConsentActivity.takeBackIfSilent(this, ProjectionService.state.value.audioCapture, "AARE opened")
    }

    // singleTask: when AARE is already open, ./headunit.sh's intent arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        placeIn(intent)?.let { asked = it }
        if (applyDebugExtras(intent)) {
            ProjectionService.startIdleIfEnabled(this)
            recreate() // the settings screen shows the new state
        }
    }

    /** Debug builds only: lets ./headunit.sh switch the head unit server on over adb. Returns true if applied. */
    private fun applyDebugExtras(intent: Intent?): Boolean {
        if (!net.prototux.aare.BuildConfig.DEBUG || intent?.hasExtra("hu_server") != true) return false
        Settings(this).server.headUnitServer = intent.getBooleanExtra("hu_server", false)
        return true
    }

    /** Where [openSetting]'s [intent] leads. Any app can start this activity: only to settings the search finds too. */
    private fun placeIn(intent: Intent): Place? {
        val name = intent.getStringExtra(EXTRA_PAGE) ?: return null
        val page = Page.entries.firstOrNull { it.name == name } ?: return null
        val setting = intent.getIntExtra(EXTRA_SETTING, 0).takeIf { it in SettingsIndex.titles[page].orEmpty() } ?: return null
        return Place(page, setting = getString(setting))
    }

    companion object {
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_SETTING = "setting"

        /** Opens AARE at the setting with the title [setting] on [page], as the search does ([SettingsIndex]). */
        internal fun openSetting(context: Context, page: Page, setting: Int): Intent =
            Intent(context, MainActivity::class.java).putExtra(EXTRA_PAGE, page.name).putExtra(EXTRA_SETTING, setting)
    }
}

/** The phone's screens: home, All settings, and the settings pages. Back goes one step up. Goes to [asked], then says so. */
@Composable
private fun PhoneScreens(asked: Place?, onThere: () -> Unit) {
    val ctx = LocalContext.current
    val settings = remember { Settings(ctx) }
    val state by ProjectionService.state.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var at by rememberSaveable(stateSaver = Place.Saver) { mutableStateOf(Place()) }
    LaunchedEffect(asked) { if (asked != null) { at = asked; onThere() } }
    var query by rememberSaveable { mutableStateOf("") }
    // Bumped after a settings import: every card below is rebuilt and re-reads Settings, instead of
    // showing (and, on the next tap, writing back) the values it remembered from before.
    var settingsGeneration by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { ProjectionService.startIdleIfEnabled(ctx); ProjectionService.probeUsb(ctx); ProjectionService.probeWireless(ctx); CertificateUpdates.refresh(ctx) }
    // Re-check permissions, capture methods, Shizuku and root whenever the user comes back to the app.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) { Privileged.refresh(ctx); refresh++ }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    // What was open and how far it was scrolled on the pages Back returns to; a page that is left forgets it.
    val pages = rememberSaveableStateHolder()
    val back = { if (at.page == null) query = ""; pages.removeState(at.toString()); at = at.up() }
    BackHandler(enabled = at != Place()) { back() }
    OldAndroidNotice(settings)

    key(settingsGeneration) { AnimatedContent(at, label = "page", transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) }) { here -> pages.SaveableStateProvider(here.toString()) {
        val page = here.page
        when {
            page == Page.CAR -> {
                val known = remember { KnownHeadUnits(ctx) }
                val car = here.car?.let { carOpened(it, settings.cars.knownCars, known::carName) } ?: remember { lastCar(settings, known) }
                val open = { p: Page, setting: String? -> at = at.to(p, setting) }
                // Listed by its Bluetooth address until it has connected.
                val newCar = car?.takeIf { it !in settings.cars.knownCars && BluetoothAdapter.checkBluetoothAddress(it) }
                // Counts up when its choices went back to the start: the cards read them again.
                var version by remember { mutableIntStateOf(0) }
                val startOver: () -> Unit = { version++; refresh++ }
                val cards = if (newCar != null) newCarCards(settings, newCar, startOver, open) else carCards(settings, car, refresh, startOver, open, back)
                PageFrame(newCar?.let { headUnitLabel(ctx, it) } ?: car ?: stringResource(page.titleRes), back, here.setting?.let { rememberSpotlight(page, it) },
                    cards.map { card -> @Composable { key(version) { card() } } })
            }
            page != null -> PageFrame(stringResource(page.titleRes), back, here.setting?.let { rememberSpotlight(page, it) },
                cards(page, settings, state, refresh, { refresh++ }, { pages.removeState(here.toString()); settingsGeneration++ },
                    // Not read again while the page is open: a part that is switched off there doesn't vanish under the finger.
                    expert = remember(here, settings.app.expertSettings) { ExpertPart.shown(settings, here.setting, ctx::getString) },
                    openCar = { car, setting -> at = at.to(Page.CAR, setting).copy(car = car) }) { p, setting -> at = at.to(p, setting) },
                above = when (page) {
                    Page.CAR_SCREEN -> ({ DisplayPicture(settings) })
                    Page.THEME_DETAILS, Page.THEME_SKIN, Page.THEME_LAYOUT, Page.THEME_OPTIONS -> ({ ThemePicture(settings) })
                    else -> null
                })
            here.list -> PageFrame(stringResource(R.string.settings_all_title), back, null,
                listOf { AllSettings(settings, query, { query = it }) { p, setting -> at = at.to(p, setting) } })
            else -> HomeColumn { tight ->
                HomeTop { at = Place(list = true) }
                UpdateBanner()
                CertificateExpiryBanner()
                HomeScreen(settings, state, refresh, Modifier.weight(1f, fill = false), { refresh++ }) { at = Place(it) }
                val askedForAddress by ServiceNotifications.phoneAddressWanted.collectAsState()
                val addressKnown = remember(refresh) { PhoneBluetoothAddress.find(ctx, settings) != null }
                ConnectionNotes(state, askedForAddress && !addressKnown) { at = Place(Page.CONNECTION, setting = ctx.getString(R.string.setup_bt_address_label)) }
                ThemeTakenBack(settings, refresh) { at = Place(Page.THEME) }
                HomeTiles(tight) { at = if (it == null) Place(list = true) else Place(it) }
            }
        }
    }} }
}

/**
 * Where the phone's screen is: home, All settings ([list]), or a [page], with the [setting] the search led to. [list]
 * stays set on a page opened from there, and [from] is the page that led to this one, so that Back returns to them.
 * [car] is the one [Page.CAR] is about, kept for the way back from a page opened there.
 */
private data class Place(val page: Page? = null, val list: Boolean = false, val setting: String? = null, val from: Page? = null, val car: String? = null) {
    fun to(next: Page, setting: String?) = Place(next, list, setting, page, car)

    fun up(): Place = when {
        page == null -> Place()
        from != null -> Place(from, list, car = car.takeIf { from == Page.CAR })
        page.parent != null -> Place(page.parent, list)
        else -> Place(list = list)
    }

    companion object {
        val Saver = listSaver<Place, Any?>({ listOf(it.page?.name, it.list, it.setting, it.from?.name, it.car) }) { (page, list, setting, from, car) ->
            Place(page?.let { Page.valueOf(it as String) }, list as Boolean, setting as String?, from?.let { Page.valueOf(it as String) }, car as String?)
        }
    }
}

/** The [Spotlight] for the setting called [setting] on [page]. */
@Composable
private fun rememberSpotlight(page: Page, setting: String): Spotlight {
    val ctx = LocalContext.current
    return remember(page, setting) {
        val id = SettingsIndex.titles[page].orEmpty().firstOrNull { ctx.getString(it) == setting }
        Spotlight(setting, SettingsIndex.shownBy[id]?.let(ctx::getString))
    }
}

/**
 * A page: its title with the way back, then its [cards]. What is [above] them stays there while they scroll, or comes
 * first among them on a screen too low for that. With a [light] it scrolls to that setting, so all of it is laid out at once.
 */
@Composable
private fun PageFrame(title: String, onBack: () -> Unit, light: Spotlight?, cards: List<@Composable () -> Unit>, above: (@Composable () -> Unit)? = null) {
    val pinned = above != null && LocalConfiguration.current.screenHeightDp >= 600
    val messages = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val undoLabel = stringResource(R.string.notif_undo)
    Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        CompositionLocalProvider(LocalUndoOffer provides remember(undoLabel) { UndoOffer(messages, scope, undoLabel) }) {
            PageContent(title, onBack, light, if (above == null || pinned) cards else listOf(above) + cards, above.takeIf { pinned })
        }
        SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).padding(horizontal = 6.dp)) {
            val scheme = MaterialTheme.colorScheme
            Snackbar(it, shape = RoundedCornerShape(16.dp), containerColor = scheme.surfaceContainerHighest, contentColor = scheme.onSurface, actionColor = scheme.primary)
        }
    }
}

@Composable
private fun PageContent(title: String, onBack: () -> Unit, light: Spotlight?, cards: List<@Composable () -> Unit>, above: (@Composable () -> Unit)?) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.common_back)) }
            Spacer(Modifier.width(8.dp))
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        }
        above?.invoke()
        val padding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 24.dp)
        if (light == null) LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            for (card in cards) item { card() }
        } else CompositionLocalProvider(LocalSpotlight provides light) {
            // A long page takes a moment to lay out whole: its title is there first, so that the tap is seen to work.
            var ready by remember(light) { mutableStateOf(false) }
            var lost by remember(light) { mutableStateOf(false) }
            LaunchedEffect(light) {
                repeat(2) { withFrameNanos { } }
                ready = true
                delay(PAGE_FADES_IN)
                lost = light.lost
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (lost) Text(stringResource(R.string.settings_not_shown), Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (ready) for (card in cards) card()
            }
        }
    }
}

/** What is on each page, top to bottom. */
private fun cards(
    page: Page, settings: Settings, state: ProjectionService.State, refresh: Int, recheck: () -> Unit, onImported: () -> Unit,
    expert: Set<ExpertPart>,
    openCar: (String, String?) -> Unit,
    open: (Page, String?) -> Unit,
): List<@Composable () -> Unit> = when (page) {
    Page.CARS -> listOf { MyCars(settings, refresh) { openCar(it, null) } }
    Page.CONNECTION -> listOf(
        { ConnectionSettings(settings, refresh, ExpertPart.VIDEO_FORMAT in expert) },
        { Rows { SettingsRow(Page.CAR_DATA.icon, stringResource(Page.CAR_DATA.titleRes), stringResource(R.string.setup_page_car_data_subtitle)) { open(Page.CAR_DATA, null) } } },
    )
    Page.CONNECT_AS -> listOf { ConnectAsSettings(settings, refresh) }
    Page.CAR_SCREEN -> listOf { CarScreenSettings(settings, refresh) { open(it, null) } }
    Page.THEME -> listOf { ThemePage(settings) { open(Page.THEME_DETAILS, null) } }
    Page.THEME_DETAILS -> listOf { ThemeDetails(settings) { open(it, null) } }
    Page.THEME_SKIN -> listOf { ThemeSkin(settings) }
    Page.THEME_LAYOUT -> listOf { ThemeLayoutPage(settings) }
    Page.THEME_OPTIONS -> listOf { ThemeOptions(settings) }
    Page.KNOB -> listOf({ BleKnobCard(settings) }, { CarButtonsCard(settings) })
    Page.APPS -> listOf { AppsCard(settings) }
    Page.SOUND -> listOf { AudioSettings(settings, state, refresh, recheck) { open(Page.VISUALS, null) } }
    Page.ASSISTANT -> listOf { AssistantCard(settings) }
    Page.MESSAGES -> listOf({ MessageSettings(settings, refresh) }, { CallsSection(settings) })
    Page.SMART_HOME -> listOf { HomeActionsSettings() }
    Page.FIX -> listOf { FixProblem(settings, refresh, openCar, open) }
    Page.ADVANCED -> listOfNotNull(
        if (state.connected) ({ ConnectionNowCard(state) }) else null,
        { ExpertCard(settings, recheck) },
        { RootCard(settings) },
        if (ExpertPart.SERVER in expert) ({ HeadUnitServerSettings(settings) }) else null,
        { val ctx = LocalContext.current; CertificatesCard(remember { CertificateStore(ctx) }, state) },
        if (ExpertPart.VEHICLES in expert) ({ VehicleOverridesCard() }) else null,
        if (ExpertPart.RECORDING in expert) ({ CarCaptureCard(settings) }) else null,
        { LogCard() },
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ExpertPart.DEVELOPER_LOG in expert) ({ DeveloperLogCard() }) else null,
        { SettingsBackupCard(settings, onImported) },
    )
    Page.ABOUT -> listOf({ UpdatesSection(settings) }, { SetupAgainCard(settings, state, refresh, recheck) { open(Page.SOUND, null) } }, { AboutScreen() })
    Page.DASHBOARD -> listOf { DashboardPage(settings) { open(Page.FACES, null) } }
    Page.FACES -> listOf { FacesSettings(settings) }
    Page.VISUALS -> listOf { VisualizerSection(settings) }
    Page.CAR -> emptyList() // carCards: it needs to know which car
    Page.CAR_DATA -> listOf { CarDataCard() }
}
