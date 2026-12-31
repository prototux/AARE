package net.prototux.aare.media

import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import sun.misc.Unsafe

class WholeSongTest {
    private var now = 10_000L
    private val scope = CoroutineScope(Job() + Dispatchers.Default)
    private val song = WholeSong(scope, { now }) {}

    /** Only there or not, never looked into: the class has no constructor to call in a unit test. */
    private val cover: Bitmap = Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        .let { it.get(null) as Unsafe }.allocateInstance(Bitmap::class.java) as Bitmap

    private fun told(title: String, artist: String = "", album: String = "", art: Bitmap? = null, playing: Boolean = true, atMs: Long = 0) =
        PlaybackInfo("org.example", title, artist, album, art, playing, atMs, durationMs = 200_000, sampledAtMs = now)

    private val first = told("One", "Artist", "Album", cover, atMs = 90_000)

    @After
    fun stop() = scope.cancel()

    /** What YouTube Music says after "next": the name, 0.25 s later who it is by, and the cover 0.1 s after that. */
    @Test
    fun aSongToldInPartsIsShownOnceItIsWhole() {
        assertSame(first, song.of(first))
        now += 100
        assertEquals("One", song.of(told("Two"))!!.title)
        now += 250
        val half = song.of(told("Two", "Another"))!!
        assertEquals("One", half.title)
        assertSame(cover, half.art)
        assertEquals(90_000L, half.positionMs)
        now += 100
        val whole = told("Two", "Another", "Its album", cover)
        assertSame(whole, song.of(whole))
    }

    /** The cover may come before the name of the artist. */
    @Test
    fun theOrderOfThePartsDoesNotMatter() {
        song.of(first)
        assertEquals("One", song.of(told("Two", art = cover))!!.title)
        val whole = told("Two", "Another", "Its album", cover)
        assertSame(whole, song.of(whole))
    }

    @Test
    fun aSongWithoutACoverIsShownASecondAfterThePress() {
        song.of(first)
        song.skipped()
        val bare = told("Two", "Another", "Its album")
        assertEquals("One", song.of(bare)!!.title)
        now += WholeSong.ASKED_MS - 1
        assertEquals("One", song.of(bare)!!.title)
        now += 1
        assertSame(bare, song.of(bare))
        // The next one without isn't waited for: the one before had none either.
        val next = told("Three", "Another", "Its album")
        assertSame(next, song.of(next))
    }

    @Test
    fun theAlbumIsNotWaitedFor() {
        song.of(first)
        val single = told("Two", "Another", art = cover)
        assertSame(single, song.of(single))
    }

    /** Its length comes a moment after its name too: the progress bar would go and come back. */
    @Test
    fun theLengthIsWaitedFor() {
        song.of(first)
        assertEquals("One", song.of(told("Two", "Another", "Its album", cover).copy(durationMs = 0))!!.title)
    }

    /** 28 December, 14:45: the next song came by itself, and its cover 2.9 s later. */
    @Test
    fun aSongThatComesByItselfMayTakeLonger() {
        song.of(first)
        assertEquals("One", song.of(told("Two", "Another"))!!.title)
        now += 2_900
        assertEquals("One", song.of(told("Two", "Another"))!!.title)
        val whole = told("Two", "Another", "Its album", cover)
        assertSame(whole, song.of(whole))
    }

    @Test
    fun aPressWhileThatOneIsOnItsWayIsAnsweredInASecond() {
        song.of(first)
        assertEquals("One", song.of(told("Two"))!!.title)
        now += 500
        song.skipped()
        now += WholeSong.ASKED_MS - 1
        assertEquals("One", song.of(told("Three"))!!.title)
        now += 1
        assertEquals("Three", song.of(told("Three"))!!.title)
    }

    /** Next, next, next: the time counts from the first press. */
    @Test
    fun skippingThroughSongsDoesNotAddUp() {
        song.of(first)
        song.skipped()
        assertEquals("One", song.of(told("Two"))!!.title)
        now += 600
        song.skipped()
        assertEquals("One", song.of(told("Three"))!!.title)
        now += 400
        assertEquals("Three", song.of(told("Three"))!!.title)
    }

    /** The button follows the player at once, whatever song is shown. */
    @Test
    fun aPauseMeanwhileIsShown() {
        song.of(first)
        song.asked()
        val shown = song.of(told("Two", playing = false))!!
        assertEquals("One", shown.title)
        assertFalse(shown.playing || shown.playWanted)
    }

    @Test
    fun changesOfTheSameSongAndItsEndAreShownAtOnce() {
        song.of(first)
        val sought = told("One", "Artist", "Album", cover, atMs = 5_000)
        assertSame(sought, song.of(sought))
        assertNull(song.of(null))
        val bare = told("Two")
        assertSame(bare, song.of(bare))
    }

    /** 28 December, 13:03: with the name of its album the song was without its cover for 57 ms. */
    @Test
    fun theCoverStaysWhileTheSameSongIsWithoutOne() {
        song.of(first)
        val bare = told("One", "Artist", "Another album", atMs = 5_000)
        val shown = song.of(bare)!!
        assertSame(cover, shown.art)
        assertEquals("Another album", shown.album)
        assertEquals(5_000L, shown.positionMs)
        now += WholeSong.MAX_MS
        assertSame(bare, song.of(bare))
    }

    /** Where one song ended and the next began it said paused for 2 to 13 ms. */
    @Test
    fun aPauseOfMillisecondsIsNotShown() {
        song.of(first)
        assertTrue(song.of(first.paused())!!.playWanted)
        now += 13
        assertSame(first, song.of(first))
        now += 5_000
        assertTrue(song.of(first.paused())!!.playWanted)
        now += WholeSong.BLINK_MS
        assertFalse(song.of(first.paused())!!.playWanted)
        now += 5_000
        assertFalse(song.of(first.paused())!!.playWanted)
    }

    @Test
    fun aPauseThatWasAskedForHereIsShownAtOnce() {
        song.of(first)
        song.asked()
        now += 60
        assertFalse(song.of(first.paused())!!.playWanted)
    }

    private fun PlaybackInfo.paused() = copy(playing = false, playWanted = false)

    /** YouTube Music after "next": paused 0.3 s later, and playing again a second after that. */
    @Test
    fun thePauseBetweenTwoSongsIsNoPause() {
        song.of(first)
        song.skipped()
        now += 300
        assertTrue(song.of(first.paused())!!.playWanted)
        now += 300
        val next = told("Two", "Another", art = cover)
        assertTrue(song.of(next.paused())!!.playWanted)
        now += 700
        assertSame(next, song.of(next))
        // The next pause is one.
        now += 200
        song.of(next.paused())
        now += WholeSong.BLINK_MS
        assertFalse(song.of(next.paused())!!.playWanted)
    }

    /** It still says that it plays when it was only just asked. */
    @Test
    fun theSkipIsNotOverBeforeThePause() {
        song.of(first)
        song.skipped()
        assertTrue(song.of(first)!!.playWanted)
        now += 300
        assertTrue(song.of(first.paused())!!.playWanted)
    }

    @Test
    fun aSkipThatEndsInAPauseIsShownAsOne() {
        song.of(first)
        song.skipped()
        now += 300
        assertTrue(song.of(first.paused())!!.playWanted)
        now += WholeSong.SKIP_MS
        assertFalse(song.of(first.paused())!!.playWanted)
    }

    @Test
    fun pausingBetweenTwoSongsShowsAtOnce() {
        song.of(first)
        song.skipped()
        now += 300
        assertTrue(song.of(first.paused())!!.playWanted)
        song.asked()
        assertFalse(song.of(first.paused())!!.playWanted)
    }

    @Test
    fun aSkipWhilePausedStaysPaused() {
        song.of(first.paused())
        song.skipped()
        now += 300
        assertFalse(song.of(told("Two", "Another", art = cover).paused())!!.playWanted)
    }

    /**
     * 31 December: the player's session ended while its last pause wasn't shown yet. The time for that pause ran out, and
     * was asked about again and again without a break: the main thread did nothing else until Android ended AARE.
     */
    @Test
    fun aPlayerThatIsGoneIsNotAskedAboutForever() {
        val asked = java.util.concurrent.atomic.AtomicInteger()
        lateinit var gone: WholeSong
        gone = WholeSong(scope, { now }) { if (asked.incrementAndGet() < 1_000) gone.of(null) }
        gone.of(first)
        now += 100
        assertTrue("a pause nobody asked for", gone.of(told("One", "Artist", "Album", cover, playing = false))!!.playWanted)
        now += WholeSong.BLINK_MS
        assertNull(gone.of(null))
        Thread.sleep(200)
        assertEquals(0, asked.get())
        // The next player starts as it is.
        assertFalse(gone.of(told("One", "Artist", "Album", cover, playing = false))!!.playWanted)
    }
}
