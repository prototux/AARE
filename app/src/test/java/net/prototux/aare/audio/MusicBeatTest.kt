package net.prototux.aare.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** [MusicBeat]: what it takes for a beat in music sent to the car as AARE sends it, asked as often as the colors move. */
class MusicBeatTest {
    private class Heard(val at: Float, val push: Float, val playing: Float)

    /** A low drum [perMinute] times a minute, over a bass that hums all the time; the drum is as loud as [drum], from 0 to 1. */
    private fun song(perMinute: Int, drum: Float, hum: Float = 0.1f): (Float) -> Float = { t ->
        val since = t % (60f / perMinute)
        hum * sin(2 * PI.toFloat() * 82 * t) + drum * sin(2 * PI.toFloat() * 55 * since) * exp(-since * 9)
    }

    /** Plays [song] for [seconds] and listens [steps] times a second. */
    private fun listen(seconds: Int, rate: Int = 48_000, steps: Int = 30, beat: MusicBeat = MusicBeat(), song: ((Float) -> Float)?): List<Heard> {
        val ring = TapRing(rate, 2)
        val chunk = 2048
        val buf = ByteArray(chunk * 4)
        val heard = mutableListOf<Heard>()
        var sent = 0L
        for (step in 1..seconds * steps) {
            val now = 1_000L + step * 1000L / steps
            // The car gets it a little ahead of what it plays.
            while (song != null && 1_000L + sent * 1000 / rate <= now) {
                for (i in 0 until chunk) {
                    val v = (song((sent + i).toFloat() / rate) * 32_767).toInt().coerceIn(-32_768, 32_767)
                    for (side in 0..1) { buf[i * 4 + side * 2] = v.toByte(); buf[i * 4 + side * 2 + 1] = (v shr 8).toByte() }
                }
                ring.write(buf, 0, buf.size, 1_000L + sent * 1000 / rate)
                sent += chunk
            }
            beat.hear(ring.takeIf { song != null }, now, 0, 1f / steps)
            heard += Heard(step.toFloat() / steps, beat.push, beat.playing)
        }
        return heard
    }

    /** How many times it went up through the middle between its least and its most, once it knows the song. */
    private fun List<Heard>.beats(): Int {
        val known = filter { it.at > 4 }
        val middle = (known.maxOf { it.push } + known.minOf { it.push }) / 2
        return known.zipWithNext().count { (a, b) -> a.push < middle && b.push >= middle }
    }

    @Test fun eachDrumBeatIsAPush() {
        for (rate in listOf(44_100, 48_000)) for (perMinute in listOf(70, 100, 128)) {
            val heard = listen(16, rate, song = song(perMinute, 0.6f))
            assertEquals("$perMinute a minute at $rate Hz", perMinute * 12 / 60f, heard.beats().toFloat(), 1.5f)
            val known = heard.filter { it.at > 4 }
            assertTrue("it shows: ${known.maxOf { it.push }}", known.maxOf { it.push } > 0.5f)
            assertTrue("and passes: ${known.minOf { it.push }}", known.minOf { it.push } < 0.4f)
        }
    }

    @Test fun aQuietSongHasTheSameBeat() {
        val loud = listen(10, song = song(100, 0.6f, 0.1f)).filter { it.at > 4 }
        val quiet = listen(10, song = song(100, 0.06f, 0.01f)).filter { it.at > 4 }
        assertEquals(loud.maxOf { it.push }, quiet.maxOf { it.push }, 0.05f)
    }

    @Test fun aHumHasNone() {
        val heard = listen(8, song = song(100, 0f, 0.4f))
        assertTrue("${heard.maxOf { it.push }}", heard.maxOf { it.push } < 0.05f)
        assertEquals("but it is music", 1f, heard.last().playing, 0f)
    }

    @Test fun askedLessOftenItMissesNoBeat() {
        // As with Google Maps on a car that stands: 10 pictures a second.
        assertEquals(20f, listen(16, steps = 10, song = song(100, 0.6f)).beats().toFloat(), 1.5f)
    }

    @Test fun silenceAndNoSoundAreNoMusic() {
        val beat = MusicBeat()
        listen(6, beat = beat, song = song(120, 0.6f))
        assertEquals(1f, beat.playing, 0f)
        // Paused: the car's stream goes on silent for a while, or ends.
        for (off in listOf<((Float) -> Float)?>({ 0f }, null)) {
            val heard = listen(3, beat = beat, song = off)
            assertEquals(0f, heard.last().playing, 0f)
            assertEquals(0f, heard.last().push, 0.01f)
        }
    }
}
