package net.prototux.aare.carplay.session

import net.prototux.aare.carplay.sound.CarSoundOffer
import net.prototux.aare.link.Sides

/** One of the car's screens. */
internal class CarDisplay(
    /** As the car wrote it, a text in some cars and a number in others: it wants the same back. */
    val id: Any?,
    val width: Int,
    val height: Int,
    /** In mm; null when the car doesn't say. */
    val widthMm: Int?,
    val heightMm: Int?,
    val fps: Int,
    /** The instrument cluster's, not the main one. */
    val cluster: Boolean,
    /** What the car covers of the picture with something of its own, such as a motorcycle's instruments. */
    val covered: Sides? = null,
)

/** One of the car's input devices: [descriptor] says what its reports mean. */
internal class CarInputDevice(val id: Any?, val displayId: Any?, val name: String, val descriptor: ByteArray)

/** What the car says about itself once the phone asks ("/info"). Cars leave out a lot, and some have more to say after the session is set up. */
internal class CarInfo(
    val displays: List<CarDisplay>,
    val inputs: List<CarInputDevice>,
    val sound: CarSoundOffer,
    val name: String,
    val manufacturer: String,
    val model: String,
    val firmware: String,
    /** The version of the car's receiver, by which its habits are known. */
    val receiver: String,
    /** Null when the car doesn't say. */
    val night: Boolean?,
    val limited: Boolean?,
    val rightHandDrive: Boolean,
    /** It decodes H.265. */
    val hevc: Boolean,
    /** It wants to be told how the picture is doing, see [net.prototux.aare.carplay.video.VideoMessages.keepAlive]. */
    val wantsVideoStats: Boolean,
) {
    val screen: CarDisplay? get() = displays.firstOrNull { !it.cluster }
    val cluster: CarDisplay? get() = displays.firstOrNull { it.cluster }

    companion object {
        private const val CLUSTER = 111

        fun of(answer: Dict) = CarInfo(
            displays = answer.dicts("displays").mapNotNull { display(it, answer.dicts("displayPanels")) },
            inputs = answer.dicts("hidDevices").mapNotNull { d ->
                d.bytes("hidDescriptor")?.let { CarInputDevice(d.raw("uuid"), d.raw("displayUUID"), d.string("name").orEmpty(), it) }
            },
            sound = CarSoundOffer.of(answer),
            name = answer.string("name").orEmpty(),
            manufacturer = answer.string("manufacturer").orEmpty(),
            model = answer.string("model").orEmpty(),
            firmware = answer.string("firmwareRevision").orEmpty(),
            receiver = answer.string("sourceVersion").orEmpty(),
            night = answer.bool("nightMode"),
            limited = answer.bool("limitedUI"),
            rightHandDrive = answer.bool("rightHandDrive") ?: false,
            // There, even empty, means yes.
            hevc = "hevcInfo" in answer,
            wantsVideoStats = answer.bool("keepAliveSendStatsAsBody") ?: false,
        )

        /** Null for one without a size: nothing can be drawn for it. */
        private fun display(d: Dict, panels: List<Dict>): CarDisplay? {
            val width = d.int("widthPixels")?.takeIf { it in SIZES } ?: return null
            val height = d.int("heightPixels")?.takeIf { it in SIZES } ?: return null
            return CarDisplay(
                id = d.raw("uuid"), width = width, height = height,
                widthMm = d.int("widthPhysical")?.takeIf { it > 0 }, heightMm = d.int("heightPhysical")?.takeIf { it > 0 },
                fps = d.int("maxFPS")?.takeIf { it > 0 } ?: 30,
                cluster = d.int("type") == CLUSTER || d.string("name").orEmpty().contains("cluster", ignoreCase = true),
                covered = panels.firstNotNullOfOrNull { covered(it, d.raw("uuid"), width, height) },
            )
        }

        /**
         * A panel says where on it a picture starts. Only when the picture is as large as the whole panel does
         * starting further in mean that the car covers that much of it: a smaller one simply stands there.
         */
        private fun covered(panel: Dict, id: Any?, width: Int, height: Int): Sides? {
            val stream = panel.dicts("initialVideoStreams").firstOrNull { it.raw("uuid") == id } ?: return null
            if (panel.int("widthPixels") != width || panel.int("heightPixels") != height) return null
            val left = stream.int("originXPixels") ?: 0
            val top = stream.int("originYPixels") ?: 0
            return Sides(left, top, 0, 0).takeIf { left in 0..width / 2 && top in 0..height / 2 && left + top > 0 }
        }

        private val SIZES = 1..8192
    }
}
