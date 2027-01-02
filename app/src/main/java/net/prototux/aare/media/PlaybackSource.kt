package net.prototux.aare.media

import android.app.PendingIntent
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.flow.StateFlow

/**
 * Something that plays and can be controlled: our media3 connection ([MediaConnection]) or another
 * app's session seen through MediaSessionManager ([SessionTracker]). Main thread only.
 */
internal interface PlaybackSource {
    /** Stable identity, for [pickSource]. */
    val key: String
    val packageName: String
    val isConnection: Boolean
    val state: StateFlow<SourceState>

    /** Whether it was asked to play, rather than to pause. */
    fun playPause(): Boolean
    /** Asks it to play, and never pauses it: nothing for one that plays already. */
    fun play()
    /** Pauses, or stops a player that can't pause (see [stopsToPause]). */
    fun pause()
    fun next()
    fun previous()
    fun seekTo(positionMs: Long)
    fun skipTo(entry: QueueEntry)
}

/**
 * Whether pausing a player means stopping it: it offers Stop but no Pause, as some live radio does,
 * and would ignore a pause. Only while it's [playing]: a player that is paused already offers no
 * Pause either, and a stop could close it. One that offers neither gets the pause, as some apps
 * don't say what they can do.
 */
internal fun stopsToPause(playing: Boolean, canPause: Boolean, canStop: Boolean): Boolean = playing && !canPause && canStop

/** Everything the now-playing view shows for one source. */
internal data class SourceState(
    /** Null when nothing is loaded. */
    val info: PlaybackInfo? = null,
    /** Show "pause" rather than "play": also true while buffering with play requested. */
    val showPause: Boolean = false,
    val canPrevious: Boolean = false,
    val canNext: Boolean = false,
    /** The app keeps the skip buttons' slots even while they can't be used (see [transportRow]). */
    val reservePrevious: Boolean = false,
    val reserveNext: Boolean = false,
    val canSeek: Boolean = false,
    val actions: List<CustomAction> = emptyList(),
    val queue: List<QueueEntry> = emptyList(),
    val error: MediaError? = null,
)

/**
 * [ours] with the buttons of the same app's phone session ([sessions]) where it gave our connection none: some players
 * (Tempus) hand like, shuffle and repeat only to the session that the phone's notification shows.
 */
internal fun withSessionActions(
    ours: List<Pair<PlaybackSource, SourceState>>,
    sessions: List<Pair<PlaybackSource, SourceState>>,
): List<Pair<PlaybackSource, SourceState>> = ours.map { (source, state) ->
    if (state.actions.isNotEmpty()) return@map source to state
    val theirs = sessions.firstOrNull { (s, st) -> s.packageName == source.packageName && st.actions.isNotEmpty() } ?: return@map source to state
    source to state.copy(actions = theirs.second.actions)
}

/** An app-defined transport button (media3 media button preferences, legacy custom actions). */
internal class CustomAction(val id: String, val label: String, val icon: IconRef?, val run: () -> Unit) {
    override fun equals(other: Any?) = other is CustomAction && other.id == id && other.label == label && other.icon == icon
    override fun hashCode() = id.hashCode()
}

/** Where an icon comes from: a drawable of [packageName] (ours when null), or a URI that [packageName] supplied. */
internal data class IconRef(val packageName: String?, val resId: Int, val uri: Uri? = null)

internal data class QueueEntry(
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
        if (other !is QueueEntry) return false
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

/** An error to show in a card, with the app's optional fix-it action (e.g. "Sign in"). */
internal data class MediaError(val message: String, val actionLabel: String? = null, val action: PendingIntent? = null)

internal fun SourceState.candidate(source: PlaybackSource) = SourceCandidate(
    key = source.key,
    packageName = source.packageName,
    connected = source.isConnection,
    playing = info?.playing == true,
    hasMedia = info != null,
)
