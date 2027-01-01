package net.prototux.aare.carplay.sound

import net.prototux.aare.carplay.session.Dict
import net.prototux.aare.link.SoundFormat

/** What a sound is for. Cars mix, lower or refuse it by that: one played nothing that wasn't called music. */
internal enum class SoundUse(val stream: Int, val title: String) {
    MUSIC(MAIN, "media"),
    /** Spoken directions, over whatever plays. Only some cars have a stream for them. */
    PROMPT(SECOND, "default"),
    CALL(MAIN, "telephony"),
    ASSISTANT(MAIN, "speechRecognition"),
    RINGING(MAIN, "alert"),
}

private const val MAIN = 100
private const val SECOND = 101

/**
 * What the car takes, in one list per use. Only plain PCM is known here: a car with nothing but
 * compressed sound gets none.
 */
internal class CarSoundOffer private constructor(private val formats: List<Dict>, private val latencies: List<Dict>) {
    /** The best format for [use], null when the car has none for it that the phone makes. */
    fun output(use: SoundUse): SoundFormat? = pick(entry(formats, use)?.long("audioOutputFormats"), if (use == SoundUse.MUSIC) MUSIC_FIRST else VOICE_FIRST)

    /** The same for the car's microphone. */
    fun input(use: SoundUse): SoundFormat? = pick(entry(formats, use)?.long("audioInputFormats"), MICROPHONE_FIRST)

    /** What the car calls [use]. */
    fun title(use: SoundUse): String =
        if (use == SoundUse.PROMPT) entry(formats, use)?.string("audioType") ?: use.title else use.title

    /** From a sample sent to it being heard. Music needs more than the car says, as Wi-Fi stalls now and then. */
    fun latencyMs(use: SoundUse): Int {
        val said = ((entry(latencies, use)?.long("outputLatencyMicros") ?: 0) / 1000).coerceIn(0, 2000).toInt()
        return if (use == SoundUse.MUSIC) maxOf(said, LEAST_FOR_MUSIC) else said
    }

    /** The entry for just this use, or the car's general one for the stream. */
    private fun entry(all: List<Dict>, use: SoundUse): Dict? {
        val stream = all.filter { it.int("type") == use.stream }
        return stream.firstOrNull { it.string("audioType") == use.title }
            ?: stream.firstOrNull { it.string("audioType").let { t -> t == null || t in GENERAL } }
            ?: stream.firstOrNull().takeIf { use == SoundUse.PROMPT }
    }

    private fun pick(mask: Long?, order: List<SoundFormat>): SoundFormat? =
        order.firstOrNull { ((mask ?: 0) ushr bit(it)) and 1 == 1L }

    companion object {
        fun of(info: Dict) = CarSoundOffer(info.dicts("audioFormats"), info.dicts("audioLatencies"))

        /** The number the car knows [format] by. */
        fun bit(format: SoundFormat): Int = MONO.getValue(format.sampleRate) + format.channels - 1

        private val MONO = mapOf(8_000 to 2, 16_000 to 4, 24_000 to 6, 32_000 to 8, 44_100 to 10, 48_000 to 14)
        private val GENERAL = setOf("default", "compatibility")
        private const val LEAST_FOR_MUSIC = 250

        private fun formats(vararg of: Pair<Int, Int>) = of.map { (rate, channels) -> SoundFormat(rate, channels) }
        private val MUSIC_FIRST = formats(48_000 to 2, 44_100 to 2, 48_000 to 1, 44_100 to 1, 32_000 to 2)
        private val VOICE_FIRST = formats(48_000 to 1, 24_000 to 1, 16_000 to 1, 48_000 to 2, 44_100 to 1, 44_100 to 2, 8_000 to 1)
        private val MICROPHONE_FIRST = formats(24_000 to 1, 16_000 to 1, 48_000 to 1, 8_000 to 1)
    }
}
