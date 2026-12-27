package net.prototux.aare.media

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import net.prototux.aare.DiagLog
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
import kotlinx.coroutines.delay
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

    // Before init: followSources reads it, and its first emission may come before init ends.
    internal val settings = net.prototux.aare.Settings(this.context)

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
        var wasPlaying = emptySet<String>()
        var talkHeld = emptySet<String>()
        var resumeAfterTalk: Job? = null
        var talkSince = 0L
        var latest = emptyList<Pair<PlaybackSource, SourceState>>()
        combine(ours, others) { a, b -> a + b }.collect { all ->
            latest = all
            val playingNow = all.filter { (_, st) -> st.info?.playing == true }.map { it.first }
            val playing = playingNow.map { it.key to it.packageName }
            val mediaApps = apps.value.mapTo(HashSet()) { it.packageName }
            for (pauseKey in othersToPause(playing, wasPlaying, mediaApps)) {
                val target = playingNow.first { it.key == pauseKey }
                DiagLog.add("media: ${target.packageName} was still playing under the new app, pausing it")
                target.pause()
            }
            // Opt-in (Settings.pauseWhileAppTalks): turned off, nothing is held and nothing plays again.
            val talk = if (settings.pauseWhileAppTalks) talkOver(playing, wasPlaying, mediaApps, talkHeld) else TalkStep(emptyList(), emptySet())
            for (pauseKey in talk.pause) {
                val target = playingNow.first { it.key == pauseKey }
                DiagLog.add("media: an app started talking, pausing ${target.packageName} until it stops")
                target.pause()
            }
            if (talkHeld.isEmpty() && talk.held.isNotEmpty()) talkSince = android.os.SystemClock.elapsedRealtime()
            talkHeld = talk.held
            if (talkHeld.isEmpty() || playing.any { it.second !in mediaApps }) {
                resumeAfterTalk?.cancel()
                resumeAfterTalk = null
            } else if (resumeAfterTalk == null) {
                // Not at once: a voice reading aloud can drop its player between sentences.
                resumeAfterTalk = scope.launch {
                    delay(TALK_RESUME_MS)
                    resumeAfterTalk = null
                    val held = talkHeld
                    talkHeld = emptySet()
                    // Turned off meanwhile, or a long "talk" (a video or the like, not a voice): the music stays paused.
                    if (!settings.pauseWhileAppTalks || android.os.SystemClock.elapsedRealtime() - talkSince > TALK_LONGEST_MS) return@launch
                    for (pkg in held) {
                        val mine = latest.map { it.first }.filter { it.packageName == pkg }
                        if (mine.any { it.state.value.info?.playing == true }) continue
                        val target = mine.firstOrNull { it.isConnection } ?: mine.firstOrNull() ?: continue
                        DiagLog.add("media: the app stopped talking, playing ${target.packageName} again")
                        target.playPause()
                    }
                }
            }
            wasPlaying = playingNow.mapTo(HashSet()) { it.key }
            val key = pickSource(all.map { (s, st) -> st.candidate(s) }, _current.value?.key)
            val pick = all.firstOrNull { it.first.key == key }
            _current.value = pick?.first
            _playback.value = pick?.second?.info
            val q = pick?.second?.queue.orEmpty()
            if (q != _queue.value) {
                _queue.value = q
                _publicQueue.value = q.map { MediaQueueItem(it.id, it.title, it.subtitle, it.current, it.art, it.artUri, it.artData, it.owner) }
            }
        }
    }

    override fun select(app: MediaApp) {
        val c = _connection.value
        if (c != null && c.app.service == app.service) {
            c.connect()
            return
        }
        // one connection at a time; the old app shows up through the tracker, and pauses once the new one plays
        c?.release()
        ui = null
        _connection.value = MediaConnection(context, scope, app, art).also { it.connect() }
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
            select(app)
            if (!awaitConnection(CONNECT_MS)) {
                DiagLog.add("music: ${app.packageName} can't be reached, so it doesn't play")
                return@launch
            }
            // Another app was opened meanwhile.
            if (_connection.value?.app?.service != app.service) return@launch
            if (playback.value?.playWanted != true) _connection.value?.playPause()
            withTimeoutOrNull(START_MS) { playback.first { it?.playWanted == true } }
        }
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

    override fun skipTo(id: Long) {
        val entry = _queue.value.firstOrNull { it.id == id } ?: return
        _current.value?.skipTo(entry)
    }

    override fun cachedArt(uri: Uri?, data: ByteArray?, owner: String?, maxPx: Int): Bitmap? =
        art.cached(ArtLoader.artKey(uri, data, owner, maxPx))

    override suspend fun loadArt(uri: Uri?, data: ByteArray?, owner: String?, maxPx: Int): Bitmap? =
        art.art(uri, data, owner, maxPx)

    @Composable
    override fun Screen(app: MediaApp, driving: Boolean, modifier: Modifier, onShowVideo: (() -> Unit)?) =
        MediaAppScreen(this, app, driving, modifier, onShowVideo)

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

    // Reads visualSettings so Compose subscribes to visualizer preference changes.
    override val cardVisualOn: Boolean
        get() = visualSettings.let { settings.visualizerOnCard }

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

    private companion object {
        /** For an app that isn't running to start and answer. */
        const val CONNECT_MS = 10_000L
        /** From the press to the first song: 1 to 2 s in YouTube Music on a Pixel. */
        const val START_MS = 8_000L
    }
}

/** True once [status] is [MediaConnection.Status.Ready]; false if it fails first or stays connecting for [timeoutMs]. */
internal suspend fun awaitSettled(status: Flow<MediaConnection.Status>, timeoutMs: Long): Boolean =
    withTimeoutOrNull(timeoutMs) { status.firstOrNull { it !is MediaConnection.Status.Connecting } } is MediaConnection.Status.Ready

/**
 * One app plays at a time: when an app starts playing, the others still playing are paused
 * (Android's own audio focus doesn't always do it: some OEMs separate apps' focus and some apps
 * ignore transient losses). [playing] is every source playing now as (key, package), [wasPlaying]
 * the keys playing before. Returns the keys to pause. Sessions of the app that just started are
 * left alone (our connection and its session are the same player).
 *
 * Only a media app starting ([mediaApps]: the packages with a media browser, the ones that can be
 * picked) counts: an app reading aloud or an assistant answering also shows as a playing session,
 * but it talks over the music for a moment and nothing would start the music again after it.
 */
internal fun othersToPause(playing: List<Pair<String, String>>, wasPlaying: Set<String>, mediaApps: Set<String>): List<String> {
    val started = playing.filter { it.first !in wasPlaying && it.second in mediaApps }.map { it.second }.toSet()
    if (started.isEmpty()) return emptyList()
    return playing.filter { it.second !in started }.map { it.first }
}

/** What [talkOver] decides: the keys to pause now, and the apps to play again once the talking stops. */
internal data class TalkStep(val pause: List<String>, val held: Set<String>)

/**
 * An app that isn't a media app ([mediaApps]) starting to play is talking: the Claude app reading
 * aloud, an assistant answering. Its voice can't always reach the car (the Claude app refuses
 * capture, so it plays from the phone with the phone's volume back on, music included), so the
 * media apps playing ([playing], (key, package)) pause and are played again once it stops.
 * [held]: the apps paused for talking so far. A media app starting meanwhile drops them: the user
 * chose what plays now.
 */
internal fun talkOver(playing: List<Pair<String, String>>, wasPlaying: Set<String>, mediaApps: Set<String>, held: Set<String>): TalkStep {
    val started = playing.filter { it.first !in wasPlaying }
    // A media app starting: the user chose what plays now ([othersToPause] handles the rest).
    if (started.any { it.second in mediaApps }) return TalkStep(emptyList(), emptySet())
    var keep = held
    if (started.isEmpty()) return TalkStep(emptyList(), keep)
    val music = playing.filter { it.second in mediaApps }
    keep = keep + music.map { it.second }
    return TalkStep(music.map { it.first }, keep)
}

/** How long the talking must have stopped before the music plays again. */
private const val TALK_RESUME_MS = 2_000L

/** Talking longer than this was a video or the like: the music isn't played again after it. */
private const val TALK_LONGEST_MS = 5 * 60_000L
