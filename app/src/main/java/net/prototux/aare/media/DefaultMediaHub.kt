package net.prototux.aare.media

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import net.prototux.aare.DiagLog

/**
 * Creates the media hub for a car session. Call on the main thread; [scope] bounds its lifetime
 * (cancelling it stops background work), but call [MediaHub.release] to disconnect cleanly.
 */
fun MediaHub(context: Context, scope: CoroutineScope): MediaHub = DefaultMediaHub(context, scope)

/**
 * The [MediaHub]: [MediaDiscovery] for the app list, one [MediaConnection] to the selected app,
 * a [SessionTracker] for every other session, and [pickSource] to decide what "now playing" and
 * the transport buttons follow.
 */
class DefaultMediaHub(context: Context, scope: CoroutineScope) : MediaHub {
    private val context = context.applicationContext
    private val scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]) + Dispatchers.Main.immediate)

    internal val art = ArtLoader(this.context)
    private val discovery = MediaDiscovery(this.context, this.scope)
    private val tracker = SessionTracker(this.context, this.scope, art)

    private val _connection = MutableStateFlow<MediaConnection?>(null)
    internal val connection: StateFlow<MediaConnection?> = _connection.asStateFlow()

    /** Browse/now-playing UI state of the current connection, kept while the screen is away. */
    private var ui: MediaUi? = null

    private val _current = MutableStateFlow<PlaybackSource?>(null)
    private val _playback = MutableStateFlow<PlaybackInfo?>(null)
    private val _queue = MutableStateFlow<List<QueueEntry>>(emptyList())
    private val _publicQueue = MutableStateFlow<List<MediaQueueItem>>(emptyList())
    override val queue: StateFlow<List<MediaQueueItem>> = _publicQueue.asStateFlow()

    override val apps: StateFlow<List<MediaApp>> = discovery.apps

    /** Apps declaring `<uses name="media"/>` for Android Auto; [apps] also has the others. */
    val carMediaApps: StateFlow<List<MediaApp>> = discovery.carMediaApps

    /** False while we lack notification access, i.e. only our own connection is tracked. */
    val sessionAccess: StateFlow<Boolean> = tracker.available

    override val playback: StateFlow<PlaybackInfo?> = _playback.asStateFlow()

    init {
        discovery.start()
        tracker.start()
        scope.launch { followSources() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun followSources() {
        val ours = _connection.flatMapLatest { c -> c?.state?.map { listOf<Pair<PlaybackSource, SourceState>>(c to it) } ?: flowOf(emptyList()) }
        val others = tracker.sources.flatMapLatest { list ->
            if (list.isEmpty()) flowOf(emptyList())
            else combine(list.map { s -> s.state.map { s as PlaybackSource to it } }) { it.toList() }
        }
        combine(ours, others) { a, b -> a + b }.collect { all ->
            val key = pickSource(all.map { (s, st) -> st.candidate(s) }, _current.value?.key)
            val pick = all.firstOrNull { it.first.key == key }
            _current.value = pick?.first
            _playback.value = pick?.second?.info
            val q = pick?.second?.queue.orEmpty()
            if (q != _queue.value) {
                _queue.value = q
                _publicQueue.value = q.map { MediaQueueItem(it.id, it.title, it.subtitle, it.current) }
            }
        }
    }

    override fun select(app: MediaApp) {
        val c = _connection.value
        if (c != null && c.app.service == app.service) {
            c.connect()
            return
        }
        // one connection at a time; the old app keeps playing and shows up through the tracker
        c?.release()
        ui = null
        _connection.value = MediaConnection(context, scope, app, art, tracker).also { it.connect() }
    }

    override suspend fun awaitConnection(timeoutMs: Long): Boolean {
        val c = _connection.value ?: return false
        return awaitSettled(c.status, timeoutMs) || c.connected
    }

    internal fun uiFor(c: MediaConnection): MediaUi = ui?.takeIf { it.connection === c } ?: MediaUi(c, scope).also { ui = it }

    /** Transport goes to what is shown as playing, else to our connection. */
    private fun target(): PlaybackSource? = _current.value ?: _connection.value

    override fun playPause() {
        _current.value?.playPause() ?: start()
    }

    override var startWith: () -> MediaApp? = { null }
    private val _starting = MutableStateFlow(false)
    override val starting: StateFlow<Boolean> = _starting.asStateFlow()
    private var startJob: Job? = null

    /**
     * Play, with nothing loaded: a player whose process Android ended has no session to press it on, and there is no
     * connection either before its page was opened on this drive. The press did nothing then.
     */
    private fun start() {
        // Pressed again while it is on its way.
        if (startJob?.isActive == true) return
        val app = startWith() ?: _connection.value?.app
        if (app == null) {
            DiagLog.add("music: play was pressed, but nothing is loaded and no media app is chosen")
            return
        }
        startJob = scope.launch {
            _starting.value = true
            try {
                select(app)
                if (!awaitConnection(CONNECT_MS)) {
                    DiagLog.add("music: ${app.packageName} can't be reached, so it doesn't play")
                    return@launch
                }
                // Another app was opened meanwhile.
                if (_connection.value?.app?.service != app.service) return@launch
                playSelected()
                withTimeoutOrNull(START_MS) { playback.first { it?.playWanted == true } }
            } finally {
                _starting.value = false
            }
        }
    }

    override fun playSelected() {
        val c = _connection.value ?: return playPause()
        if (c.state.value.info?.playWanted != true) c.playPause()
    }

    override fun next() {
        target()?.next()
    }

    override fun previous() {
        target()?.previous()
    }

    override fun pause() {
        target()?.pause()
    }

    override fun rate(rating: SongRating) {
        _current.value?.rate(rating)
    }

    override fun skipTo(id: Long) {
        val entry = _queue.value.firstOrNull { it.id == id } ?: return
        _current.value?.skipTo(entry)
    }

    private companion object {
        /** For an app that isn't running to start and answer. */
        const val CONNECT_MS = 10_000L
        /** From the press to the first song: 1 to 2 s in YouTube Music on a Pixel. */
        const val START_MS = 8_000L
    }

    @Composable
    override fun Screen(app: MediaApp, driving: Boolean, modifier: Modifier, onShowVideo: (() -> Unit)?, onOpenApp: (() -> Unit)?) =
        MediaAppScreen(this, app, driving, modifier, onShowVideo, onOpenApp)

    internal val settings = net.prototux.aare.Settings(this.context)

    /** Bumped when a visualizer setting changes (from the phone too): read it to redraw with the new ones. */
    internal var visualSettings by mutableIntStateOf(0)
        private set
    private val prefs = this.context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val prefsListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "now_playing_visual" || key?.startsWith("visualizer_") == true) visualSettings++
    }
    init { prefs.registerOnSharedPreferenceChangeListener(prefsListener) }

    /** The visualizer is open on the whole car screen (see [FullScreen]). */
    internal var visualFullScreen by mutableStateOf(false)
    override val fullScreen: Boolean get() = visualFullScreen
    override fun exitFullScreen() { visualFullScreen = false }
    override fun enterFullScreen(driving: Boolean): Boolean {
        if (!settings.visualizerFullScreen || driving) return false
        visualFullScreen = true
        return true
    }

    @Composable
    override fun CardVisual(modifier: Modifier, ownCard: Boolean, channel: net.prototux.aare.audio.Mix, bars: String?) =
        MediaCardVisual(this, modifier, ownCard, channel = channel, bars = bars)

    @Composable
    override fun FullScreen(driving: Boolean, modifier: Modifier) = VisualizerFullScreen(this, driving, modifier)

    override fun release() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        discovery.release()
        tracker.release()
        _connection.value?.release()
        _connection.value = null
        ui = null
        _current.value = null
        _playback.value = null
        scope.cancel()
    }
}

/**
 * True once [status] is [MediaConnection.Status.Ready], or [MediaConnection.Status.ControlsOnly], which plays too;
 * false if it fails first or stays connecting for [timeoutMs].
 */
internal suspend fun awaitSettled(status: Flow<MediaConnection.Status>, timeoutMs: Long): Boolean =
    when (withTimeoutOrNull(timeoutMs) { status.firstOrNull { it !is MediaConnection.Status.Connecting } }) {
        is MediaConnection.Status.Ready, MediaConnection.Status.ControlsOnly -> true
        else -> false
    }
