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
private const val MUSIC_ONLY = 102

/**
 * What the car takes, in one list per use. Many have a stream of its own for music, which takes only AAC.
 * It goes first: one of them took plain music in the main stream, never played it and left after 6 s.
 * For the rest plain PCM is best, as it's ready at once.
 */
internal class CarSoundOffer private constructor(private val formats: List<Dict>, private val latencies: List<Dict>) {
    /** The best format for [use], null when the car has none for it that the phone makes. */
    fun output(use: SoundUse): CarFormat? {
        fun of(stream: Int, order: List<SoundFormat>, compressed: Boolean) =
            pick(entry(formats, use, stream)?.long("audioOutputFormats"), order.map { CarFormat(it, stream, compressed) })
        return of(MUSIC_ONLY, AAC_FIRST, true).takeIf { use == SoundUse.MUSIC }
            ?: of(use.stream, if (use == SoundUse.MUSIC) MUSIC_FIRST else VOICE_FIRST, false) ?: of(use.stream, AAC_FIRST, true)
    }

    /** The same for the car's microphone. */
    fun input(use: SoundUse): CarFormat? = pick(entry(formats, use)?.long("audioInputFormats"), MICROPHONE_FIRST.map { CarFormat(it, use.stream) })

    /** What the car calls [use]. */
    fun title(use: SoundUse): String =
        if (use == SoundUse.PROMPT) entry(formats, use)?.string("audioType") ?: use.title else use.title

    /** From a sample sent to it being heard. Music needs more than the car says, as Wi-Fi stalls now and then. */
    fun latencyMs(use: SoundUse, stream: Int = use.stream): Int {
        val said = ((entry(latencies, use, stream)?.long("outputLatencyMicros") ?: 0) / 1000).coerceIn(0, 2000).toInt()
        return if (use == SoundUse.MUSIC) maxOf(said, LEAST_FOR_MUSIC) else said
    }

    /** The entry for just this use, or the car's general one for the stream. */
    private fun entry(all: List<Dict>, use: SoundUse, of: Int = use.stream): Dict? {
        val stream = all.filter { it.int("type") == of }
        return stream.firstOrNull { it.string("audioType") == use.title }
            ?: stream.firstOrNull { it.string("audioType").let { t -> t == null || t in GENERAL } }
            ?: stream.firstOrNull().takeIf { use == SoundUse.PROMPT }
    }

    private fun pick(mask: Long?, order: List<CarFormat>): CarFormat? =
        order.firstOrNull { ((mask ?: 0) ushr it.bit) and 1 == 1L }

    companion object {
        fun of(info: Dict) = CarSoundOffer(info.dicts("audioFormats"), info.dicts("audioLatencies"))

        private val GENERAL = setOf("default", "compatibility")
        private const val LEAST_FOR_MUSIC = 250

        private fun formats(vararg of: Pair<Int, Int>) = of.map { (rate, channels) -> SoundFormat(rate, channels) }
        private val AAC_FIRST = CarFormat.AAC.keys.toList()
        private val MUSIC_FIRST = formats(48_000 to 2, 44_100 to 2, 48_000 to 1, 44_100 to 1, 32_000 to 2)
        private val VOICE_FIRST = formats(48_000 to 1, 24_000 to 1, 16_000 to 1, 48_000 to 2, 44_100 to 1, 44_100 to 2, 8_000 to 1)
        private val MICROPHONE_FIRST = formats(24_000 to 1, 16_000 to 1, 48_000 to 1, 8_000 to 1)
    }
}
