package net.prototux.aare.link

// What the car shows by itself, outside the phone's picture: the route, what plays, the phone's calls.
// The displays can be called from any thread. A car that can't show something has no such display.

enum class RouteState { GUIDING, REROUTING, ENDED }

/** UNKNOWN for a unit this app doesn't know yet. */
enum class DistanceUnit { UNKNOWN, METERS, KILOMETERS, MILES, FEET, YARDS }

/** A distance as the driver reads it: [text] in [unit], with a decimal if [tenths]. [value] is the same number, not rounded. */
data class RouteDistance(val meters: Int, val value: Double, val text: String, val unit: DistanceUnit, val tenths: Boolean = false)

enum class TurnSide { LEFT, RIGHT }

/**
 * What to do at a turn. [number] is the one Android's car app library gives it (30 and 31 don't exist),
 * [side] null when it has none. Clockwise roundabouts are driven on the left.
 */
enum class TurnKind(val number: Int, val side: TurnSide? = null) {
    UNKNOWN(0), DEPART(1), NAME_CHANGE(2),
    KEEP_LEFT(3, TurnSide.LEFT), KEEP_RIGHT(4, TurnSide.RIGHT),
    TURN_SLIGHT_LEFT(5, TurnSide.LEFT), TURN_SLIGHT_RIGHT(6, TurnSide.RIGHT),
    TURN_NORMAL_LEFT(7, TurnSide.LEFT), TURN_NORMAL_RIGHT(8, TurnSide.RIGHT),
    TURN_SHARP_LEFT(9, TurnSide.LEFT), TURN_SHARP_RIGHT(10, TurnSide.RIGHT),
    U_TURN_LEFT(11, TurnSide.LEFT), U_TURN_RIGHT(12, TurnSide.RIGHT),
    ON_RAMP_SLIGHT_LEFT(13, TurnSide.LEFT), ON_RAMP_SLIGHT_RIGHT(14, TurnSide.RIGHT),
    ON_RAMP_NORMAL_LEFT(15, TurnSide.LEFT), ON_RAMP_NORMAL_RIGHT(16, TurnSide.RIGHT),
    ON_RAMP_SHARP_LEFT(17, TurnSide.LEFT), ON_RAMP_SHARP_RIGHT(18, TurnSide.RIGHT),
    ON_RAMP_U_TURN_LEFT(19, TurnSide.LEFT), ON_RAMP_U_TURN_RIGHT(20, TurnSide.RIGHT),
    OFF_RAMP_SLIGHT_LEFT(21, TurnSide.LEFT), OFF_RAMP_SLIGHT_RIGHT(22, TurnSide.RIGHT),
    OFF_RAMP_NORMAL_LEFT(23, TurnSide.LEFT), OFF_RAMP_NORMAL_RIGHT(24, TurnSide.RIGHT),
    FORK_LEFT(25, TurnSide.LEFT), FORK_RIGHT(26, TurnSide.RIGHT),
    MERGE_LEFT(27, TurnSide.LEFT), MERGE_RIGHT(28, TurnSide.RIGHT), MERGE_SIDE_UNSPECIFIED(29),
    ROUNDABOUT_ENTER_AND_EXIT_CW(32, TurnSide.LEFT), ROUNDABOUT_ENTER_AND_EXIT_CW_WITH_ANGLE(33, TurnSide.LEFT),
    ROUNDABOUT_ENTER_AND_EXIT_CCW(34, TurnSide.RIGHT), ROUNDABOUT_ENTER_AND_EXIT_CCW_WITH_ANGLE(35, TurnSide.RIGHT),
    STRAIGHT(36), FERRY_BOAT(37), FERRY_TRAIN(38),
    DESTINATION(39), DESTINATION_STRAIGHT(40), DESTINATION_LEFT(41, TurnSide.LEFT), DESTINATION_RIGHT(42, TurnSide.RIGHT),
    ROUNDABOUT_ENTER_CW(43, TurnSide.LEFT), ROUNDABOUT_EXIT_CW(44, TurnSide.LEFT),
    ROUNDABOUT_ENTER_CCW(45, TurnSide.RIGHT), ROUNDABOUT_EXIT_CCW(46, TurnSide.RIGHT),
    FERRY_BOAT_LEFT(47, TurnSide.LEFT), FERRY_BOAT_RIGHT(48, TurnSide.RIGHT),
    FERRY_TRAIN_LEFT(49, TurnSide.LEFT), FERRY_TRAIN_RIGHT(50, TurnSide.RIGHT);

    companion object {
        private val byNumber = entries.associateBy { it.number }
        fun of(number: Int): TurnKind? = byNumber[number]
    }
}

/** A turn. [kind] is null for one this app doesn't know yet; the roundabout's exit is 0 when not given. */
data class Turn(val kind: TurnKind?, val exitNumber: Int = 0, val exitAngle: Int = 0)

enum class LaneShape {
    UNKNOWN, STRAIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, NORMAL_LEFT, NORMAL_RIGHT, SHARP_LEFT, SHARP_RIGHT, U_TURN_LEFT, U_TURN_RIGHT
}

/** One of the ways a lane goes; [recommended] when the route takes it. */
data class LaneArrow(val shape: LaneShape, val recommended: Boolean)

/** A turn with its road, the navigation app's own words for it ([cue]) and the road's lanes, left to right. */
data class RouteStep(
    val turn: Turn? = null,
    val road: String? = null,
    val cue: String? = null,
    val lanes: List<List<LaneArrow>> = emptyList(),
)

/** How far and how long it still is. Null is not known. */
data class RouteEstimate(val distance: RouteDistance?, val seconds: Long?, val arrivalAtMillis: Long? = null)

/** Where the route is now. */
class Guidance(
    /** The next turn for a display with one line: its road, or what the navigation app says. Empty when neither is known. */
    val title: String,
    /** The next turn first. */
    val steps: List<RouteStep>,
    val toTurn: RouteEstimate? = null,
    val destinations: List<String> = emptyList(),
    val toDestinations: List<RouteEstimate> = emptyList(),
    val currentRoad: String? = null,
    /** The next turn as a PNG, in the size the car asked for ([CarRouteDisplay.picture]). */
    val picture: ByteArray? = null,
)

/** The picture of a turn that a car wants. */
data class TurnPicture(val width: Int, val height: Int, val colourDepthBits: Int)

/** The instrument cluster, the head-up display and the car's own widgets, as far as they show a route. */
interface CarRouteDisplay {
    /** Null when the car draws the turns itself. */
    val picture: TurnPicture?
    fun state(state: RouteState)
    fun show(guidance: Guidance)
}

/** What plays. Null is not known: a car has its own words for that, which an empty text would hide. */
class Track(val title: String?, val artist: String?, val album: String?, val durationMillis: Long?, /** A PNG. */ val cover: ByteArray?)

interface CarMediaDisplay {
    fun track(track: Track)
    fun playback(playing: Boolean, positionMillis: Long, app: String)
}

enum class CallState { RINGING, TALKING, MUTED }

/** A call. [photo] is the caller's, a PNG; two calls are only equal with the very same one. */
data class PhoneCall(
    val state: CallState,
    val seconds: Int,
    val number: String? = null,
    val name: String? = null,
    /** "Mobile", "Work"… in the phone's language. */
    val numberType: String? = null,
    val photo: ByteArray? = null,
)

/** The phone as its own status bar shows it: 0 to 4 [signalBars], and the [call] there is. */
data class PhoneState(val signalBars: Int, val call: PhoneCall? = null)

/** The car's own phone screen, or the calls in its cluster. */
fun interface CarPhoneDisplay {
    fun show(state: PhoneState)
}

/** A button of the car's own phone screen or cluster. */
enum class CarPhoneButton { UNKNOWN, UP, DOWN, LEFT, RIGHT, ENTER, BACK, CALL }

/** What the phone tells any car, whatever it can show. */
interface CarNotices {
    /** Who guides the driver: the phone, or the car's own navigation. */
    fun guiding(byPhone: Boolean)
    /** [secondsLeft] is null when not known. */
    fun battery(percent: Int, critical: Boolean, secondsLeft: Int?)
    /** The phone listens to the driver, or stopped. */
    fun listening(on: Boolean)
}
