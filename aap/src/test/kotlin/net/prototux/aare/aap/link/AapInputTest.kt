package net.prototux.aare.aap.link

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.inputsource.InputSourceServiceOuterClass.InputSourceService
import aap_protobuf.service.inputsource.InputSourceServiceOuterClass.InputSourceService.TouchPad
import aap_protobuf.service.inputsource.message.InputReportOuterClass.InputReport
import aap_protobuf.service.inputsource.message.KeyEventOuterClass.KeyEvent
import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction
import aap_protobuf.service.inputsource.message.RelativeEventOuterClass.RelativeEvent
import aap_protobuf.service.inputsource.message.TouchEventOuterClass.TouchEvent
import net.prototux.aare.aap.channels.InputChannel
import net.prototux.aare.link.CarInputListener
import net.prototux.aare.link.CarKeyCodes
import net.prototux.aare.link.CarKeyReport
import net.prototux.aare.link.CarTouch
import net.prototux.aare.link.CarTouchpad
import net.prototux.aare.link.CarTouchscreen
import net.prototux.aare.link.TouchAction
import net.prototux.aare.link.TouchPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AapInputTest {
    private val seen = ArrayList<Any>()
    private val reports = AapInputReports(object : CarInputListener {
        override fun onTouch(touch: CarTouch) { seen += touch }
        override fun onKeys(keys: List<CarKeyReport>) { seen.add(keys) }
        override fun onTurns(steps: List<Int>) { seen += "turns $steps" }
        override fun onTouchpad(touch: CarTouch) { seen += "pad" to touch }
        override fun onTouchpadChanged(pad: CarTouchpad) { seen += pad }
    })

    private fun touch(action: PointerAction?, index: Int, vararg fingers: TouchPoint) = TouchEvent.newBuilder().setActionIndex(index)
        .apply { action?.let { setAction(it) } }
        .apply { fingers.forEach { addPointerData(TouchEvent.Pointer.newBuilder().setPointerId(it.id).setX(it.x).setY(it.y)) } }.build()

    @Test
    fun everyTouchActionHasItsOwn() {
        val finger = TouchPoint(0, 10, 20)
        val expected = mapOf(
            PointerAction.ACTION_DOWN to TouchAction.DOWN, PointerAction.ACTION_UP to TouchAction.UP,
            PointerAction.ACTION_MOVED to TouchAction.MOVE, PointerAction.ACTION_POINTER_DOWN to TouchAction.POINTER_DOWN,
            PointerAction.ACTION_POINTER_UP to TouchAction.POINTER_UP,
        )
        assertEquals(PointerAction.entries.toSet(), expected.keys)
        for ((theirs, ours) in expected) assertEquals(CarTouch(ours, 0, listOf(finger)), touch(theirs, 0, finger).toCarTouch())
        // One that leaves the action out means the first.
        assertEquals(TouchAction.DOWN, touch(null, 0, finger).toCarTouch().action)
    }

    @Test
    fun aReportIsToldPartByPart() {
        val fingers = arrayOf(TouchPoint(3, 1, 2), TouchPoint(7, -3, 400))
        reports.onInput(InputReport.newBuilder()
            .setTouchEvent(touch(PointerAction.ACTION_POINTER_DOWN, 1, *fingers))
            .setKeyEvent(KeyEvent.newBuilder()
                .addKeys(KeyEvent.Key.newBuilder().setKeycode(23).setDown(true).setMetastate(1).setLongpress(true))
                .addKeys(KeyEvent.Key.newBuilder().setKeycode(4).setDown(false)))
            .setRelativeEvent(RelativeEvent.newBuilder()
                .addData(RelativeEvent.Rel.newBuilder().setKeycode(CarKeyCodes.KEYCODE_ROTARY_CONTROLLER).setDelta(2))
                .addData(RelativeEvent.Rel.newBuilder().setKeycode(CarKeyCodes.KEYCODE_ROTARY_CONTROLLER).setDelta(-1)))
            .setTouchpadEvent(touch(PointerAction.ACTION_MOVED, 0, TouchPoint(0, 5, 6)))
            .build())
        assertEquals(listOf(
            CarTouch(TouchAction.POINTER_DOWN, 1, fingers.toList()),
            listOf(CarKeyReport(23, down = true, metaState = 1, held = true), CarKeyReport(4, down = false)),
            "turns [2, -1]",
            "pad" to CarTouch(TouchAction.MOVE, 0, listOf(TouchPoint(0, 5, 6))),
        ), seen)
    }

    @Test
    fun anEmptyReportSaysNothing() {
        reports.onInput(InputReport.getDefaultInstance())
        assertTrue(seen.isEmpty())
    }

    private fun controls(build: InputSourceService.Builder.() -> Unit) =
        AapControls(InputChannel(Service.newBuilder().setId(3).setInputSourceService(InputSourceService.newBuilder().apply(build)).build(), reports))

    @Test
    fun theControlsAreTheOnesTheCarLists() {
        val car = controls {
            addKeycodesSupported(CarKeyCodes.KEYCODE_ROTARY_CONTROLLER)
            addTouchscreen(InputSourceService.TouchScreen.newBuilder().setWidth(1280).setHeight(720))
            addTouchpad(TouchPad.newBuilder().setWidth(300).setHeight(200).setUiNavigation(true).setPhysicalWidth(30).setPhysicalHeight(20).setSensitivity(7))
        }
        assertEquals(CarTouchscreen(1280, 720), car.touchscreen)
        assertEquals(CarTouchpad(300, 200, 30, 20, movesFocus = true, sensitivity = 7), car.touchpad)
        assertTrue(car.hasKnob)
    }

    @Test
    fun whatTheCarDoesntListIsntThere() {
        val car = controls { addKeycodesSupported(4) }
        assertNull(car.touchscreen)
        assertNull(car.touchpad)
        assertFalse(car.hasKnob)
        assertNull(TouchPad.newBuilder().setWidth(3).setHeight(2).build().toCarTouchpad().sensitivity)
    }
}
