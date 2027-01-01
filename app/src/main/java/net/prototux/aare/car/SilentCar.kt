package net.prototux.aare.car

import net.prototux.aare.link.SoundStream

internal object SilentCar {
    /**
     * For the connection log: what stays silent in a car that takes sound only on [streams], or null
     * when it takes music. AARE plays music on MEDIA and navigation voice on GUIDANCE, nothing on the others.
     */
    fun says(streams: Collection<SoundStream>): String? {
        if (SoundStream.MEDIA in streams) return null
        val what = if (SoundStream.GUIDANCE in streams) "no music" else "no sound at all"
        val offers = streams.joinToString { it.name }.ifEmpty { "none" }
        return "car audio: $what from AARE in this car, as it has no MEDIA channel (its audio channels: $offers). The car's Bluetooth audio may play it instead"
    }
}
