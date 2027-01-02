package net.prototux.aare.ui.car

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay

/** The position extrapolated from the last sample while playing, as the full-screen player does. */
internal fun mediaProgress(positionMs: Long, durationMs: Long, playing: Boolean, updatedAtMs: Long, nowMs: Long): Float {
    if (durationMs <= 0) return 0f
    return (mediaPosition(positionMs, playing, updatedAtMs, nowMs).toFloat() / durationMs).coerceIn(0f, 1f)
}

/** Where a track is at [nowMs], from where it was at [updatedAtMs]. */
internal fun mediaPosition(positionMs: Long, playing: Boolean, updatedAtMs: Long, nowMs: Long): Long =
    if (playing) positionMs + (nowMs - updatedAtMs).coerceAtLeast(0) else positionMs

/** Where the track is, moving on its own while it plays. Changes twice a second: read it where it's drawn. */
@Stable
internal class TrackClock(
    private val positionMs: Long,
    val durationMs: Long,
    val playing: Boolean,
    private val updatedAtMs: Long,
    private val now: LongState,
) {
    fun fraction(): Float = mediaProgress(positionMs, durationMs, playing, updatedAtMs, now.longValue)
    fun position(): Long = mediaPosition(positionMs, playing, updatedAtMs, now.longValue).coerceIn(0L, durationMs.coerceAtLeast(0L))
}

@Composable
internal fun rememberTrackClock(positionMs: Long, durationMs: Long, playing: Boolean, updatedAtMs: Long): TrackClock {
    val now = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(playing, updatedAtMs) {
        now.longValue = SystemClock.elapsedRealtime()
        while (playing) {
            delay(500)
            now.longValue = SystemClock.elapsedRealtime()
        }
    }
    return remember(positionMs, durationMs, playing, updatedAtMs) { TrackClock(positionMs, durationMs, playing, updatedAtMs, now) }
}
