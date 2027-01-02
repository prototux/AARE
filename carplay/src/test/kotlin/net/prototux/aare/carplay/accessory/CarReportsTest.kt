package net.prototux.aare.carplay.accessory

import net.prototux.aare.link.DistanceUnit
import net.prototux.aare.link.Guidance
import net.prototux.aare.link.RouteDistance
import net.prototux.aare.link.RouteEstimate
import net.prototux.aare.link.RouteState
import net.prototux.aare.link.RouteStep
import net.prototux.aare.link.Track
import net.prototux.aare.link.Turn
import net.prototux.aare.link.TurnKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarReportsTest {
    private val news = PhoneNews()
    private val said = ArrayList<ControlMessage>()
    private val reports = CarReports(news) { id, fill -> said += ControlMessage(id, Fields.read(ControlMessage.of(id, fill).encode(), ControlMessage.HEADER)) }

    init { news.listen(reports::tell) }

    private fun heard(what: () -> Unit): List<ControlMessage> { said.clear(); what(); return said.toList() }
    private fun ask(id: Int, fill: ControlMessage.Builder.() -> Unit = {}) = reports.take(ControlMessage.of(id, fill))
    private fun askSong(track: List<Int>, player: List<Int>) = ask(Messages.ASK_SONG) { group(0) { track.forEach(::flag) }; group(1) { player.forEach(::flag) } }
    private fun song(title: String, artist: String? = null) = news.media.track(Track(title, artist, null, 200_000, null))

    @Test
    fun theSong() {
        assertEquals("nobody asked", 0, heard { song("One", "Who"); news.media.playback(true, 5000, "Player") }.size)
        val first = heard { askSong(listOf(0, 1, 4, 6, 12, 26), listOf(0, 1, 7)) }.single()
        assertEquals(Messages.SONG, first.id)
        first.group(0)!!.run { assertEquals("One", string(1)); assertEquals("Who", string(12)); assertEquals(200_000L, u32(4)); assertFalse("not known", has(6)); assertFalse("can't be told", has(26)) }
        first.group(1)!!.run { assertEquals(1, u8(0)); assertEquals(5000L, u32(1)); assertEquals("Player", string(7)); assertFalse("not asked for", has(12)) }

        heard { news.media.playback(false, 9000, "Player") }.single().run { assertNull("the same one", group(0)); assertEquals(2, group(1)!!.u8(0)); assertEquals(9000L, group(1)!!.u32(1)) }
        val next = heard { song("Two"); news.media.playback(true, 0, "Player") }
        assertEquals("Two", next[0].group(0)!!.string(1)); assertNull(next[1].group(0))

        assertEquals(0, heard { ask(Messages.NO_MORE_SONG); song("Three") }.size)
        // Only the track: nothing to say when it only pauses.
        assertEquals("Three", heard { ask(Messages.ASK_SONG) { group(0) { flag(1) } } }.single().group(0)!!.string(1))
        assertEquals(0, heard { news.media.playback(false, 1, "Player") }.size)
        assertEquals(0, heard { reports.forget(); song("Four") }.size)
    }

    @Test
    fun longTexts() {
        askSong(listOf(1), emptyList())
        for (long in listOf("é".repeat(400), "😀".repeat(200), "a" + "😀".repeat(200))) {
            song(long); news.media.playback(true, 0, "")
            val title = said.last { it.group(0) != null }.group(0)!!.string(1)!!
            assertTrue(title.toByteArray().size in 250..255); assertTrue(long.startsWith(title)); assertFalse(title.last().isHighSurrogate())
        }
    }

    private fun m(meters: Int) = RouteDistance(meters, meters.toDouble(), "$meters", DistanceUnit.METERS)
    private val left = RouteStep(Turn(TurnKind.TURN_NORMAL_LEFT), "Main Street")
    private val round = RouteStep(Turn(TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE, 2, 180), "Ring", "Take the second exit")
    private val end = RouteStep(Turn(TurnKind.DESTINATION))
    private fun guide(toTurn: Int, vararg steps: RouteStep) = news.guidance.show(Guidance("", steps.toList(), RouteEstimate(m(toTurn), 60), listOf("Home"),
        listOf(RouteEstimate(RouteDistance(12_300, 12.3, "12.3", DistanceUnit.KILOMETERS, tenths = true), 900, 1_700_000_000_000)), "High Street"))

    @Test
    fun theRoute() {
        assertEquals("no route, nothing to say", 0, heard { ask(Messages.ASK_ROUTE) { u16(0, 3); u16(0, 4) }; news.guidance.state(RouteState.ENDED) }.size)
        val begin = heard { guide(700, left, round) }
        assertEquals(listOf(Messages.TURN, Messages.TURN, Messages.ROUTE), begin.map { it.id })
        begin[0].run { assertEquals(listOf(3, 4), u16s(0)); assertEquals(0, u16(1)); assertEquals(1, u8(3)); assertEquals("Main Street", string(4)); assertEquals(700L, u32(5)); assertEquals(2, u8(7)); assertFalse(has(8)) }
        begin[1].run { assertEquals(1, u16(1)); assertEquals("Take the second exit", string(2)); assertEquals(29, u8(3)); assertEquals(0, u8(8)); assertEquals(1, u8(9)); assertEquals("straight on", 0, u16(11)); assertFalse("only the next one's", has(5)) }
        begin[2].run {
            assertEquals(listOf(3, 4), u16s(0)); assertEquals(1, u8(1)); assertEquals("soon", 1, u8(2)); assertEquals("High Street", string(3)); assertEquals("Home", string(4))
            assertEquals(12_300L, u32(7)); assertEquals("12.3", string(8)); assertEquals(0, u8(9)); assertEquals("700", string(11)); assertEquals(listOf(0, 1), u16s(13)); assertEquals(2, u16(14))
        }
        heard { guide(40, left, round) }.single().run { assertEquals("only how far it is", Messages.ROUTE, id); assertEquals("now", 3, u8(2)) }
        val after = heard { guide(900, round, end) }
        assertEquals("the turn ahead keeps its number", listOf(2), after.filter { it.id == Messages.TURN }.map { it.u16(1) }); assertEquals(listOf(1, 2), after.last().u16s(13))
        assertEquals(5, heard { news.guidance.state(RouteState.REROUTING) }.single().u8(1))
        heard { news.guidance.state(RouteState.ENDED) }.single().run { assertEquals(0, u8(1)); assertFalse(has(4)) }
        assertEquals(0, heard { ask(Messages.NO_MORE_ROUTE); guide(10, left) }.size)
    }

    @Test
    fun anglesAndTypes() {
        ask(Messages.ASK_ROUTE) { u16(0, 1) }
        fun angle(kind: TurnKind, around: Int) = heard { guide(5, RouteStep(Turn(kind, 1, around), "$around")) }.first().u16(11)!!.toShort().toInt()
        assertEquals("first exit, driving on the right", 90, angle(TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE, 90))
        assertEquals("and on the left", -90, angle(TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE, 90))
        for (kind in TurnKind.entries) assertTrue("$kind", CarReports.typeOf(Turn(kind)) in 1..50)
        assertEquals(5, CarReports.typeOf(null)); assertEquals(6, CarReports.typeOf(Turn(TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CW))); assertEquals(28, CarReports.typeOf(Turn(TurnKind.ROUNDABOUT_ENTER_AND_EXIT_CW, 1)))
    }
}
