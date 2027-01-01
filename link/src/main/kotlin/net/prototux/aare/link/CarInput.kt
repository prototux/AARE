package net.prototux.aare.link

/** What a finger did in a [CarTouch]. The first finger comes [DOWN] and the last goes [UP]; those between are the other two. */
enum class TouchAction { DOWN, UP, MOVE, POINTER_DOWN, POINTER_UP }

/** A finger on the car's screen or touchpad. [x] and [y] are as the car sent them, in units only it knows (a 32-bit number, read as signed). */
data class TouchPoint(val id: Int, val x: Int, val y: Int)

/** All the fingers down at one moment, and what the one at [actionIndex] did. The index can be wrong: cars do send such. */
data class CarTouch(val action: TouchAction, val actionIndex: Int, val points: List<TouchPoint>)

/** One of the car's buttons. [code] and [metaState] are Android's (`KeyEvent`), [held] is the car saying it is a long press. */
data class CarKeyReport(val code: Int, val down: Boolean, val metaState: Int = 0, val held: Boolean = false)

/** The size a touchscreen counts its touches in, as the car declares it: 0 when it doesn't say, and not always true. */
data class CarTouchscreen(val width: Int, val height: Int)

/**
 * A touchpad, in the units it counts in. The physical size is in millimetres, 0 when the car doesn't
 * say; [sensitivity] is 1 to 10, null when it doesn't say.
 */
data class CarTouchpad(
    val width: Int,
    val height: Int,
    val physicalWidth: Int = 0,
    val physicalHeight: Int = 0,
    /** The car means it for moving the focus on the phone's screen. */
    val movesFocus: Boolean = false,
    val sensitivity: Int? = null,
)

/** A click or a buzz the car can answer the driver with. */
enum class CarFeedback { SELECT, FOCUS_CHANGE }

/** The controls a car has for the phone's screen. */
interface CarControls {
    /** The panel over the main screen, null without one. */
    val touchscreen: CarTouchscreen?
    /** As the car last described it ([CarInputListener.onTouchpadChanged]), null without one. */
    val touchpad: CarTouchpad?
    /** The car says it has a knob. One that doesn't may still send turns. */
    val hasKnob: Boolean
    /** Asks the car for [feedback]; nothing happens in a car that can't. Any thread. */
    fun give(feedback: CarFeedback)
}

/** What the driver does with the car's controls, in the order it happened. Called on the connection's own thread. */
interface CarInputListener {
    fun onTouch(touch: CarTouch)
    /** The buttons of one report: what they have in common can be told before the first one acts. */
    fun onKeys(keys: List<CarKeyReport>)
    /** The knob turned, each entry so many steps: clockwise is positive. */
    fun onTurns(steps: List<Int>)
    fun onTouchpad(touch: CarTouch)
    fun onTouchpadChanged(pad: CarTouchpad) {}
}
