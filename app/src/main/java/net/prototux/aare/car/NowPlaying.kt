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
