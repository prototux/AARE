package net.prototux.aare.carplay.accessory

import net.prototux.aare.link.DistanceUnit
import net.prototux.aare.link.RouteDistance
import net.prototux.aare.link.RouteState
import net.prototux.aare.link.RouteStep
import net.prototux.aare.link.Track
import net.prototux.aare.link.Turn
import net.prototux.aare.link.TurnKind
import net.prototux.aare.link.TurnKind.*

/**
 * Tells one car what it asked to be told of the [news], on one accessory link: at once, and whenever
 * it changes. Only the fields it named: another one made a car's phone service crash.
 */
internal class CarReports(private val news: PhoneNews, private val say: (id: Int, fill: ControlMessage.Builder.() -> Unit) -> Unit) {
    /** The fields the car wants of the track and of the player. */
    private var ofTrack: Fields? = null
    private var ofPlayer: Fields? = null
    private var toldSong: PhoneNews.Song? = null

    /** The car's displays that want the route, by its own numbers; empty for none. */
    private var routeTo: List<Int> = emptyList()
    private var toldRoute: PhoneNews.Route? = null
    private val toldSteps = HashMap<Int, RouteStep>()

    fun take(m: ControlMessage) {
        when (m.id) {
            Messages.ASK_SONG -> { ofTrack = m.group(0); ofPlayer = m.group(1); toldSong = null; tellSong() }
            Messages.NO_MORE_SONG -> { ofTrack = null; ofPlayer = null }
            Messages.ASK_ROUTE -> { routeTo = m.u16s(0); forgetRoute(); tellRoute() }
            Messages.NO_MORE_ROUTE -> routeTo = emptyList()
        }
    }

    /** There's news, perhaps of this kind. */
    fun tell() { tellSong(); tellRoute() }

    /** The link starts over, and the car asks again. */
    fun forget() { ofTrack = null; ofPlayer = null; routeTo = emptyList(); toldSong = null; forgetRoute() }

    private fun forgetRoute() { toldRoute = null; toldSteps.clear() }

    // ------------------------------------------------------------------ the song

    private fun tellSong() {
        val song = news.song ?: return
        val before = toldSong
        if (song === before) return
        val track = ofTrack.takeIf { song.number != before?.number }
        if (track == null && ofPlayer == null) return
        toldSong = song
        say(Messages.SONG) {
            track?.let { wanted -> group(0) { track(song.number, song.track, wanted) } }
            ofPlayer?.let { wanted -> group(1) { player(song, wanted) } }
        }
    }

    private fun ControlMessage.Builder.track(number: Long, track: Track, wanted: Fields) {
        fun text(id: Int, text: String?) { if (wanted.has(id)) text?.let { string(id, it.fitting()) } }
        if (wanted.has(0)) u64(0, number)
        text(1, track.title)
        if (wanted.has(4)) track.durationMillis?.takeIf { it in 1..MOST }?.let { u32(4, it) }
        text(6, track.album)
        text(12, track.artist)
    }

    private fun ControlMessage.Builder.player(song: PhoneNews.Song, wanted: Fields) {
        if (wanted.has(0)) u8(0, if (song.playing) 1 else 2)
        if (wanted.has(1)) u32(1, song.positionMs.coerceAtMost(MOST))
        if (wanted.has(7) && song.app.isNotEmpty()) string(7, song.app.fitting())
        if (wanted.has(12)) u16(12, if (song.playing) NORMAL_SPEED else 0)
        if (wanted.has(13)) bool(13, false)
    }

    // ------------------------------------------------------------------ the route

    private fun tellRoute() {
        val route = news.route ?: return
        if (route === toldRoute || routeTo.isEmpty()) return
        // That there's none is only worth a word to a car that knew one.
        if (route.state == RouteState.ENDED && toldRoute == null) return
        toldRoute = route
        // The turns first, as the route refers to them.
        for ((number, step) in route.steps) if (toldSteps.put(number, step) != step) say(Messages.TURN) { turn(number, step, route.takeIf { number == it.steps.keys.first() }?.guidance?.toTurn?.distance) }
        toldSteps.keys.retainAll(route.steps.keys)
        say(Messages.ROUTE) { route(route) }
    }

    private fun ControlMessage.Builder.route(route: PhoneNews.Route) {
        u16s(0, routeTo)
        u8(1, when (route.state) { RouteState.GUIDING -> 1; RouteState.REROUTING -> 5; RouteState.ENDED -> 0 })
        val guidance = route.guidance ?: return
        val toTurn = guidance.toTurn?.distance
        val left = guidance.toDestinations.lastOrNull()
        u8(2, when (toTurn?.meters ?: Int.MAX_VALUE) { in 0..NOW_M -> 3; in 0..PREPARE_M -> 2; in 0..SOON_M -> 1; else -> 0 })
        guidance.currentRoad?.let { string(3, it.fitting()) }
        guidance.destinations.lastOrNull()?.let { string(4, it.fitting()) }
        route.arrivalAtMs?.let { u64(5, it / 1000) }
        left?.seconds?.let { u64(6, it.coerceAtLeast(0)) }
        left?.distance?.let { distance(7, it) }
        toTurn?.let { distance(10, it) }
        u16s(13, route.steps.keys.toList())
        u16(14, route.steps.size)
        bool(15, true)
    }

    private fun ControlMessage.Builder.turn(number: Int, step: RouteStep, distance: RouteDistance?) {
        u16s(0, routeTo)
        u16(1, number)
        (step.cue ?: step.road)?.let { string(2, it.fitting()) }
        u8(3, typeOf(step.turn))
        step.road?.let { string(4, it.fitting()) }
        distance?.let { distance(5, it) }
        val turn = step.turn ?: return
        val clockwise = turn.kind in CLOCKWISE
        if (!clockwise && turn.kind !in COUNTER_CLOCKWISE) return u8(9, 0)
        u8(8, if (clockwise) 1 else 0)
        u8(9, 1)
        // From how far one goes round to how far it's off straight on, to the right.
        if (turn.exitAngle in 1..360) s16(11, if (clockwise) turn.exitAngle - 180 else 180 - turn.exitAngle)
    }

    /** In metres, as the driver reads it, and the unit of that. */
    private fun ControlMessage.Builder.distance(first: Int, d: RouteDistance) {
        u32(first, d.meters.coerceAtLeast(0).toLong())
        val unit = when (d.unit) { DistanceUnit.KILOMETERS -> 0; DistanceUnit.MILES -> 1; DistanceUnit.METERS -> 2; DistanceUnit.YARDS -> 3; DistanceUnit.FEET -> 4; DistanceUnit.UNKNOWN -> null }
        string(first + 1, if (unit == null) d.meters.toString() else d.text)
        u8(first + 2, unit ?: 2)
    }

    internal companion object {
        private const val MOST = 0xFFFFFFFFL
        private const val NORMAL_SPEED = 100
        /** When the car's display should get more urgent. */
        private const val NOW_M = 50
        private const val PREPARE_M = 300
        private const val SOON_M = 1000
        private const val LONGEST = 255

        /** Cars take texts of so many bytes; never half a letter. */
        private fun String.fitting(): String {
            var text = this
            while (text.toByteArray().size > LONGEST) text = text.dropLast(if (text.length > LONGEST) text.length - LONGEST else 1)
            return if (text.lastOrNull()?.isHighSurrogate() == true) text.dropLast(1) else text
        }

        private val CLOCKWISE = setOf(ROUNDABOUT_ENTER_AND_EXIT_CW, ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE, ROUNDABOUT_ENTER_CW, ROUNDABOUT_EXIT_CW)
        private val COUNTER_CLOCKWISE = setOf(ROUNDABOUT_ENTER_AND_EXIT_CCW, ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE, ROUNDABOUT_ENTER_CCW, ROUNDABOUT_EXIT_CCW)

        /** The car's number for a turn. */
        fun typeOf(turn: Turn?): Int = when (turn?.kind) {
            null, UNKNOWN, NAME_CHANGE -> 5
            TURN_NORMAL_LEFT -> 1
            TURN_NORMAL_RIGHT -> 2
            STRAIGHT, MERGE_SIDE_UNSPECIFIED -> 3
            U_TURN_LEFT, U_TURN_RIGHT -> 4
            ROUNDABOUT_ENTER_AND_EXIT_CW, ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE, ROUNDABOUT_ENTER_AND_EXIT_CCW, ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE ->
                if (turn.exitNumber in 1..19) 27 + turn.exitNumber else 6
            ROUNDABOUT_ENTER_CW, ROUNDABOUT_ENTER_CCW -> 6
            ROUNDABOUT_EXIT_CW, ROUNDABOUT_EXIT_CCW -> 7
            ON_RAMP_SLIGHT_LEFT, ON_RAMP_SLIGHT_RIGHT, ON_RAMP_NORMAL_LEFT, ON_RAMP_NORMAL_RIGHT, ON_RAMP_SHARP_LEFT, ON_RAMP_SHARP_RIGHT,
            ON_RAMP_U_TURN_LEFT, ON_RAMP_U_TURN_RIGHT -> 9
            DEPART -> 11
            DESTINATION, DESTINATION_STRAIGHT, DESTINATION_LEFT, DESTINATION_RIGHT -> 12
            KEEP_LEFT, FORK_LEFT, MERGE_LEFT -> 13
            KEEP_RIGHT, FORK_RIGHT, MERGE_RIGHT -> 14
            FERRY_BOAT, FERRY_TRAIN, FERRY_BOAT_LEFT, FERRY_BOAT_RIGHT, FERRY_TRAIN_LEFT, FERRY_TRAIN_RIGHT -> 15
            OFF_RAMP_SLIGHT_LEFT, OFF_RAMP_NORMAL_LEFT -> 22
            OFF_RAMP_SLIGHT_RIGHT, OFF_RAMP_NORMAL_RIGHT -> 23
            TURN_SHARP_LEFT -> 47
            TURN_SHARP_RIGHT -> 48
            TURN_SLIGHT_LEFT -> 49
            TURN_SLIGHT_RIGHT -> 50
        }
    }
}
