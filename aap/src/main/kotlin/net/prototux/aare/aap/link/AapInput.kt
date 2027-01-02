package net.prototux.aare.aap.link

import aap_protobuf.service.inputsource.InputSourceServiceOuterClass.InputSourceService.TouchPad
import aap_protobuf.service.inputsource.message.FeedbackEventOuterClass.FeedbackEvent
import aap_protobuf.service.inputsource.message.InputReportOuterClass.InputReport
import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction
import aap_protobuf.service.inputsource.message.TouchEventOuterClass.TouchEvent
import net.prototux.aare.aap.channels.InputChannel
import net.prototux.aare.link.CarControls
import net.prototux.aare.link.CarFeedback
import net.prototux.aare.link.CarInputListener
import net.prototux.aare.link.CarKeyCodes
import net.prototux.aare.link.CarKeyReport
import net.prototux.aare.link.CarTouch
import net.prototux.aare.link.CarTouchpad
import net.prototux.aare.link.CarTouchscreen
import net.prototux.aare.link.TouchAction
import net.prototux.aare.link.TouchPoint

/** The head unit's input reports as [listener] takes them. */
class AapInputReports(private val listener: CarInputListener) : InputChannel.Listener {
    override fun onInput(report: InputReport) {
        if (report.hasTouchEvent()) listener.onTouch(report.touchEvent.toCarTouch())
        if (report.hasKeyEvent()) listener.onKeys(report.keyEvent.keysList.map { CarKeyReport(it.keycode, it.down, it.metastate, it.longpress) })
        if (report.hasRelativeEvent()) listener.onTurns(report.relativeEvent.dataList.map { it.delta })
        if (report.hasTouchpadEvent()) listener.onTouchpad(report.touchpadEvent.toCarTouch())
    }

    override fun onTouchPadUpdate(pad: TouchPad) = listener.onTouchpadChanged(pad.toCarTouchpad())
}

/** The controls behind an input [channel]. */
class AapControls(private val channel: InputChannel) : CarControls {
    override val touchscreen: CarTouchscreen? = channel.touchScreen?.let { CarTouchscreen(it.width, it.height) }
    override val touchpad: CarTouchpad? get() = channel.touchPad?.toCarTouchpad()
    override val hasKnob: Boolean get() = CarKeyCodes.KEYCODE_ROTARY_CONTROLLER in channel.keycodes

    override fun give(feedback: CarFeedback) = channel.sendFeedback(when (feedback) {
        CarFeedback.SELECT -> FeedbackEvent.FEEDBACK_SELECT
        CarFeedback.FOCUS_CHANGE -> FeedbackEvent.FEEDBACK_FOCUS_CHANGE
    })
}

internal fun TouchEvent.toCarTouch() = CarTouch(
    when (action) {
        PointerAction.ACTION_UP -> TouchAction.UP
        PointerAction.ACTION_MOVED -> TouchAction.MOVE
        PointerAction.ACTION_POINTER_DOWN -> TouchAction.POINTER_DOWN
        PointerAction.ACTION_POINTER_UP -> TouchAction.POINTER_UP
        else -> TouchAction.DOWN
    },
    actionIndex,
    pointerDataList.map { TouchPoint(it.pointerId, it.x, it.y) },
)

internal fun TouchPad.toCarTouchpad() = CarTouchpad(width, height, physicalWidth, physicalHeight, uiNavigation, if (hasSensitivity()) sensitivity else null)
