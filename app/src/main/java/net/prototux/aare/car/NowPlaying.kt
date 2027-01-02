package net.prototux.aare.car

import net.prototux.aare.link.Track
import net.prototux.aare.media.PlaybackInfo

/** What the car is told about the track. Live streams and radio apps routinely leave these empty: that is not known, not blank. */
internal fun PlaybackInfo.toTrack(cover: ByteArray?) = Track(
    title = title.ifBlank { null },
    artist = artist.ifBlank { null },
    album = album.ifBlank { null },
    durationMillis = durationMs.takeIf { it > 0 },
    cover = cover,
)

/**
 * Whether the car is told that this plays. A player that loads the next song makes no sound for a moment: that is
 * "paused" for the car, unless it takes it badly ([VehicleOverride.playingBetweenSongs]).
 */
internal fun PlaybackInfo.playsForCar(betweenSongs: Boolean): Boolean = playing || (betweenSongs && playWanted)
