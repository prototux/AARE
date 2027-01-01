package net.prototux.aare.car

import aap_protobuf.service.inputsource.InputSourceServiceOuterClass.InputSourceService.TouchPad
import aap_protobuf.service.inputsource.message.FeedbackEventOuterClass.FeedbackEvent
import aap_protobuf.service.inputsource.message.InputReportOuterClass.InputReport
import aap_protobuf.service.inputsource.message.TouchEventOuterClass.TouchEvent
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.ViewConfiguration
import kotlinx.coroutines.cancel
import net.prototux.aare.DiagLog
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.aap.channels.InputChannel
import net.prototux.aare.car.CarKeyCodes.KEYCODE_MEDIA
import net.prototux.aare.car.CarKeyCodes.KEYCODE_NAVIGATION
import net.prototux.aare.car.CarKeyCodes.KEYCODE_RADIO
import net.prototux.aare.car.CarKeyCodes.KEYCODE_TEL
import net.prototux.aare.car.CarKeyCodes.KEYCODE_TURN_CARD
import net.prototux.aare.host.CarRuntime
import net.prototux.aare.knob.BleKnob
import net.prototux.aare.knob.KnobEvent
import net.prototux.aare.player.VideoFloatingPlace
import net.prototux.aare.player.VideoSession
import net.prototux.aare.ui.car.CarKnobCapture
import net.prototux.aare.ui.car.CarScreen
import net.prototux.aare.ui.car.canPickDashLayout
import net.prototux.aare.ui.car.homeOrApps
import net.prototux.aare.ui.car.homePressed
import net.prototux.aare.ui.car.layoutSwitchPressed
import net.prototux.aare.ui.car.switchToNextDashLayout
import net.prototux.aare.ui.car.toggleLayoutPicker

/**
 * What the driver does in a [CarSession]: the car's touchscreen, touchpad, knob and buttons, and the
 * Bluetooth knob. Touches and keys for the screen go to [video]'s display, the others to what they stand for.
 */
internal class SessionInput(shared: SessionShared, private val video: SessionVideo, private val pauses: MusicPauses) : SessionPart(shared) {

    private val display get() = video.display
    private val touch get() = video.touch
    private val calibration get() = video.calibration

    /** The car's input channel, for input feedback. */
    @Volatile private var input: InputChannel? = null
    /** Focus navigation by the car's touchpad, when the car says its touchpad is for that. */
    @Volatile private var touchpad: TouchpadNavigator? = null

    /** Keeps the car's input channel and sets up its touchpad, if it has one. */
    fun setUpInput(ch: InputChannel) {
        input = ch
        val pad = ch.touchPad ?: return
        // A touchpad is used only to move the focus, and only one the car marks for
        // UI navigation; another pad's events go to apps that read touchpads, which AARE has none of.
        val line = if (pad.uiNavigation) {
            val thresholds = TouchpadThresholds.of(pad)
            touchpad = TouchpadNavigator(thresholds) { code -> display?.moveFocus(code) == true }
            "focus navigation, step ${thresholds.move}/${thresholds.multiMove}"
        } else "not for UI navigation: ignored"
        val physical = if (pad.physicalWidth != 0 && pad.physicalHeight != 0) " (${pad.physicalWidth}x${pad.physicalHeight} mm)" else ""
        Log.i(TAG, "input: touchpad ${pad.width}x${pad.height}$physical sensitivity ${pad.sensitivity}: $line")
        DiagLog.add("car touchpad ${pad.width}x${pad.height}$physical: $line")
    }

    /**
     * The car changed its touchpad's sensitivity during the session (reader thread). The navigator
     * is kept, so a swipe under way goes on; its steps change on the main thread, where it runs.
     */
    private fun onTouchpadUpdate(pad: TouchPad) {
        if (!pad.uiNavigation || touchpad == null) return
        val thresholds = TouchpadThresholds.of(pad)
        main.post { touchpad?.thresholds = thresholds }
        DiagLog.add("car touchpad sensitivity ${pad.sensitivity}: step ${thresholds.move}/${thresholds.multiMove}")
    }

    /** A touchpad report (reader thread). */
    private fun onTouchpad(ev: TouchEvent) {
        val nav = touchpad ?: return
        // Drop a report without pointers or naming a pointer it doesn't carry.
        if (ev.pointerDataCount == 0 || ev.actionIndex >= ev.pointerDataCount) return
        val p = ev.getPointerData(0)
        val action = ev.action.number
        main.post {
            if (closed || display == null) return@post
            // The car can click or buzz on each step.
            if (nav.onEvent(action, p.x.toFloat(), p.y.toFloat())) input?.sendFeedback(FeedbackEvent.FEEDBACK_FOCUS_CHANGE)
        }
    }

    /** The car's keys, with metastate and long presses injected on the main thread. */
    private val keys = KeyInjector(ViewConfiguration.getLongPressTimeout().toLong(), object : KeyInjector.Scheduler {
        override fun postDelayed(task: Runnable, delayMs: Long) { main.postDelayed(task, delayMs) }
        override fun cancel(task: Runnable) = main.removeCallbacks(task)
        override fun uptimeMillis() = SystemClock.uptimeMillis()
    }, carLongPressOnly = setOf(KeyEvent.KEYCODE_HOME), timed = { resolveCarKeyAction(carKeyHoldMap, it) != null }, emit = ::onKey)

    val inputListener = object : InputChannel.Listener {
        override fun onTouchPadUpdate(pad: TouchPad) = onTouchpadUpdate(pad)

        override fun onInput(report: InputReport) {
            if (report.hasTouchEvent() && calibration.capturing) {
                // The calibration tool takes the raw touches; the car UI gets none meanwhile.
                calibration.onTouchFromReader(report.touchEvent)
            } else if (report.hasTouchEvent()) {
                if (video.touches++ == 0) net.prototux.aare.SessionAapLog.i("first touch from the car")
                val ev = touch?.map(report.touchEvent) ?: return
                display?.dispatchTouch(ev)
            }
            if (report.hasKeyEvent()) {
                for (k in report.keyEvent.keysList) if (k.down) main.post { if (!closed) noteTilt(k.keycode, fromBleKnob = false) }
                for (k in report.keyEvent.keysList) {
                    Log.d(TAG, "input key: code=${k.keycode} down=${k.down} meta=${k.metastate} long=${k.longpress}")
                    main.post { if (!closed) keys.onKey(k.keycode, k.down, k.metastate, k.longpress) }
                }
            }
            if (report.hasRelativeEvent()) {
                // A knob: from now on a tilt jumps between the screen's areas (CarFocus.rotaryArea).
                if (report.relativeEvent.dataCount > 0) main.post { if (!closed) net.prototux.aare.ui.car.CarFocusVisibility.rotary = true }
                for (r in report.relativeEvent.dataList) {
                    Log.d(TAG, "input rotary: keycode=${r.keycode} delta=${r.delta}")
                }
                for (r in report.relativeEvent.dataList) rotate(r.delta)
            }
            if (report.hasTouchpadEvent()) onTouchpad(report.touchpadEvent)
        }
    }

    /**
     * A key that is a tilt, from the car or the Bluetooth knob: with a knob turn too, a turn stays inside
     * its area (CarFocus.rotaryWrap). Kept for that head unit or knob, so its next sessions know it without
     * waiting for a tilt. Not a button the user gave another action: it doesn't move the focus. Main thread.
     */
    private fun noteTilt(code: Int, fromBleKnob: Boolean) {
        if (!net.prototux.aare.ui.car.CarFocusVisibility.isTilt(code) || resolveCarKeyAction(carKeyMap, code) != null) return
        net.prototux.aare.ui.car.CarFocusVisibility.tilt = true
        if (fromBleKnob) {
            if (!bleKnobTilts) { bleKnobTilts = true; settings.bleKnobTilts = true }
        } else if (!carTilts) {
            carTilts = true
            runCatching { KnownHeadUnits(context).markTilts(carKey, carName) }
                .onFailure { Log.w(TAG, "can't remember that the knob tilts", it) }
        }
    }

    /** The car's own controls, and the Bluetooth knob, are known to tilt, now or from an earlier session (main thread). */
    var carTilts = false
    private var bleKnobTilts = false

    /**
     * Rotary controller, the car's knob or a Bluetooth one: each detent moves focus to the
     * next/previous element in layout order. Compose maps Tab to "focus next" and Shift+Tab to
     * "focus previous" (not D-pad up/down, which is 2D spatial and wrong for a knob). A screen
     * intercepting the knob (the video player waking hidden controls) gets it first. Only then does
     * a turn hop through the main thread first: otherwise it goes straight to the display, so a
     * quick turn then press keep their order. Any thread.
     */
    private fun rotate(delta: Int) {
        if (runtime.screenInput == null) rotaryAsTabs(delta)
        else main.post {
            if (closed) return@post
            if (runtime.screenInput?.onRotary(delta) != true) rotaryAsTabs(delta)
        }
    }

    /** A knob turn of [delta] detents as Tab (next) or Shift+Tab (previous) presses on the car screen. Any thread. */
    private fun rotaryAsTabs(delta: Int) {
        val meta = if (delta < 0) KeyEvent.META_SHIFT_ON else 0
        repeat(kotlin.math.abs(delta)) {
            val t = SystemClock.uptimeMillis()
            display?.dispatchKey(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_TAB, 0, meta))
            display?.dispatchKey(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_TAB, 0, meta))
        }
    }

    /**
     * The Bluetooth knob paired in the settings (Settings.bleKnobAddress), for head units without
     * a knob of their own: its turns and keys go where the car's would.
     */
    private var bleKnob: BleKnob? = null
    /** The session is running: a knob picked in the settings now connects at once (main thread). */
    private var bleKnobWanted = false

    fun startBleKnob() {
        bleKnobWanted = true
        val address = settings.bleKnobAddress ?: return
        bleKnobTilts = settings.bleKnobTilts
        bleKnob = BleKnob(context, address) { e ->
            main.post {
                if (closed) return@post
                // Like the car's own knob: a turn makes tilts jump between areas, a tilt keeps turns in one.
                // One known to tilt counts as such from its first event: not before, it may not be there at all.
                if (bleKnobTilts) net.prototux.aare.ui.car.CarFocusVisibility.tilt = true
                when (e) {
                    is KnobEvent.Rotate -> { net.prototux.aare.ui.car.CarFocusVisibility.rotary = true; rotate(e.steps) }
                    is KnobEvent.Key -> {
                        if (e.down) noteTilt(e.code, fromBleKnob = true)
                        keys.onKey(e.code, e.down, 0, false)
                    }
                }
            }
        }.also { it.start() }
    }

    /** HOME goes to the dashboard; held, it hands the screen back to the car. */
    // On the dashboard, Home opens its layout picker (see homePressed).
    private val homeKey = LongPressKey(onPress = { runtime.ui.homePressed(runtime.actions) }, onLongPress = video::exitToCar)

    /**
     * `Settings.carKeyMap`, `carKeyHoldMap` and the codes of `Settings.carKeysSeen`, kept here: [onKey] runs on
     * every press and every release, and decoding both string sets each time is waste. Refreshed
     * when the "Car buttons" chooser changes them (main thread only).
     */
    private var carKeyMap: Map<Int, String> = settings.carKeyMap
    private var carKeyHoldMap: Map<Int, String> = settings.carKeyHoldMap
    private var carKeysSeen: Set<Int> = settings.carKeysSeen.keys
    private val carKeyPrefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "car_key_map" -> main.post { carKeyMap = settings.carKeyMap }
            "car_key_hold_map" -> main.post { carKeyHoldMap = settings.carKeyHoldMap }
            "car_keys_seen" -> main.post { carKeysSeen = settings.carKeysSeen.keys }
            "record_car_screen" -> {
                val on = settings.recordCarScreen
                video.recordCarScreen = on
                video.captureSink?.onRecordingSettingChanged(on)
            }
            // A knob picked or forgotten while projecting: connect to the new one now, not next session.
            "ble_knob_address" -> main.post {
                if (closed || !bleKnobWanted) return@post
                bleKnob?.stop(); bleKnob = null
                startBleKnob()
            }
        }
    }

    /** The buttons with an action for holding them: their press waits until it's known which it is. */
    private val keyHolds = KeyHolds(
        place = { runtime.ui.screen to (runtime.ui.call?.ringing == true) },
        pass = ::actOnKey,
        onHold = ::performCarKeyAction,
    )

    private fun onKey(key: CarKey) {
        val code = key.code
        val down = key.down
        val longPress = key.longPress
        // For the "Car buttons" chooser: every key the car has ever sent, by a readable name.
        if (code !in carKeysSeen) {
            carKeysSeen = carKeysSeen + code
            settings.rememberCarKey(code, KeyEvent.keyCodeToString(code))
        }
        // Some head units send a media key while they set up, before AARE has a car screen (a
        // play as the session starts): acting on it would start the music the driver didn't ask
        // for, and over whatever the car was playing. The driver's own presses come once the
        // screen is up.
        if (display == null && code in MEDIA_KEYS) {
            if (!down) DiagLog.add("ignoring ${KeyEvent.keyCodeToString(code)} from the car: no car screen yet")
            return
        }
        // The car's buttons, in the connection log: which ones reach the phone at all (the voice
        // button on some cars only on a long press, or not during projection). Not the rotary
        // knob's steps or the touchpad's moves, which come by the dozen.
        if (!down && logsCarKey(code)) DiagLog.add("car key ${KeyEvent.keyCodeToString(code)}${if (longPress) ", held" else ""}")
        if (keyHolds.onKey(key, resolveCarKeyAction(carKeyHoldMap, code))) return
        actOnKey(key)
    }

    /** What a key does when pressed: the user's remap, the screen's own use of it, or AARE's default. */
    private fun actOnKey(key: CarKey) {
        val code = key.code
        val down = key.down
        val longPress = key.longPress
        // A user remap wins over the key's normal behaviour below (never over the guard in onKey:
        // that's about not acting before there's a screen at all, remapped or not).
        resolveCarKeyAction(carKeyMap, code)?.let { action ->
            if (!down) performCarKeyAction(action)
            return
        }
        // A screen taking car keys itself (the video player) gets them before the default actions; Home and Back always stay with the shell.
        if (code != KeyEvent.KEYCODE_HOME && code != KeyEvent.KEYCODE_BACK && runtime.screenInput?.onKey(code, down, longPress) == true) return
        // A video playing on in its window or the dashboard's card, with no player screen to take them.
        if (videoTakes(code, down)) return
        if (code == KeyEvent.KEYCODE_DPAD_CENTER && dashboardKnobPress.onKey(key)) return
        when (code) {
            KeyEvent.KEYCODE_HOME -> homeKey.onKey(down, key.longPress)
            KeyEvent.KEYCODE_BACK -> if (!down) back()
            // Cars that send no Call keys (Mazda) send Search from the wheel's pick-up
            // button: while a call rings it answers. During a call it does nothing: an assistant
            // would take the microphone from the call. No call: the assistant, as before.
            KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST -> if (!down && !callKey()) runtime.assistant()
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> if (!down) media.playPausePressed()
            KeyEvent.KEYCODE_MEDIA_PLAY -> if (!down) when (media.playback.value?.playWanted) {
                // Some cars send this one by themselves: it starts no app that isn't loaded.
                null -> media.playPause()
                false -> media.playPausePressed()
                true -> Unit
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP -> if (!down) { pauses.pausedForRecording = false; media.pause() }
            KeyEvent.KEYCODE_MEDIA_NEXT -> if (!down) media.next()
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (!down) media.previous()
            KEYCODE_MEDIA -> if (!down) {
                // vehicles.json focusOnMediaKey: a car whose menu entry for the phone sends only this
                // key while it keeps its own screen up (#477). Ask it for its screen as well.
                if (vehicleOverride?.focusOnMediaKey == true) video.channel?.let { ch ->
                    DiagLog.add("video focus: media key, asking the car for its screen")
                    ch.requestProjectedFocus()
                }
                runtime.ui.app(runtime.ui.activeMediaAppId)?.let(runtime.actions::openApp)
            }
            KEYCODE_NAVIGATION, KEYCODE_TURN_CARD -> if (!down) runtime.ui.app(runtime.ui.activeNavAppId)?.let(runtime.actions::openApp)
            // The car's dedicated Phone button opens the phone app; the Call/Endcall keys answer and hang up.
            KEYCODE_TEL -> if (!down) runtime.ui.app(CarRuntime.PHONE_ID)?.let(runtime.actions::openApp)
            KeyEvent.KEYCODE_CALL -> if (!down) { if (runtime.ui.call?.ringing == true) runtime.actions.answerCall() else runtime.ui.app(CarRuntime.PHONE_ID)?.let(runtime.actions::openApp) }
            KeyEvent.KEYCODE_ENDCALL -> if (!down) runtime.actions.endCall()
            // The Radio button hands the screen back to the car's own source (radio, media…), like "exit".
            KEYCODE_RADIO -> if (!down) video.exitToCar()
            else -> dispatchCarKey(key)
        }
    }

    /**
     * The car lists a rotary controller among its keys (main thread). The knob's first turn sets
     * CarFocusVisibility.rotary; this lets a hold work before it, e.g. a press on the map card first thing.
     */
    var carListsKnob = false

    /**
     * The knob's press on the dashboard, with Settings.dashboardLayoutHold: a long one is the layout
     * switch (knob cars only, so D-pad cars keep theirs). Not while a call rings: a press answers it.
     * A key with an action of its own for holding it ([keyHolds]) never gets here held.
     */
    private val dashboardKnobPress = DashboardKnobPress(
        active = {
            val ui = runtime.ui
            settings.dashboardLayoutHold && (net.prototux.aare.ui.car.CarFocusVisibility.rotary || carListsKnob) && ui.screen == CarScreen.Dashboard &&
                ui.canPickDashLayout() && ui.call?.ringing != true && CarKnobCapture.handler == null && !VideoFloatingPlace.holdMoves
        },
        onLongPress = { runtime.ui.layoutSwitchPressed(runtime.actions) },
        pass = { dispatchCarKey(it) },
    )

    /** A key for the car screen itself: the D-pad, Enter, letters... */
    private fun dispatchCarKey(key: CarKey) {
        val d = display ?: return
        val flags = if (key.down && key.longPress) KeyEvent.FLAG_LONG_PRESS else 0
        d.dispatchKey(KeyEvent(key.downTime, SystemClock.uptimeMillis(),
            if (key.down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, key.code,
            key.repeat, key.metaState, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags))
        // With a touchpad for navigation, the car is asked for its select feedback.
        if (key.code == KeyEvent.KEYCODE_DPAD_CENTER && !key.down && touchpad != null) input?.sendFeedback(FeedbackEvent.FEEDBACK_SELECT)
    }

    /** Whether AARE's own video took this media key (see [VideoSession.onMediaKey]). */
    private fun videoTakes(code: Int, down: Boolean): Boolean =
        VideoSession.onMediaKey(context, settings, code, down, musicPlays = media.playback.value?.playWanted == true)

    /** A remapped key's action (see [resolveCarKeyAction]), the same ones the keys above reach by default. */
    private fun performCarKeyAction(action: CarKeyAction) {
        val videoKey = when (action) {
            CarKeyAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            CarKeyAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            CarKeyAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> null
        }
        if (videoKey != null && videoTakes(videoKey, down = false)) return
        when (action) {
            CarKeyAction.HOME -> runtime.actions.goHome()
            CarKeyAction.HOME_APPS -> runtime.ui.homeOrApps(runtime.actions)
            CarKeyAction.BACK -> back()
            CarKeyAction.ASSISTANT -> runtime.assistant()
            CarKeyAction.PLAY_PAUSE -> media.playPausePressed()
            CarKeyAction.NEXT -> media.next()
            CarKeyAction.PREVIOUS -> media.previous()
            CarKeyAction.OPEN_NAVIGATION -> runtime.ui.app(runtime.ui.activeNavAppId)?.let(runtime.actions::openApp)
            CarKeyAction.OPEN_MEDIA -> runtime.ui.app(runtime.ui.activeMediaAppId)?.let(runtime.actions::openApp)
            CarKeyAction.OPEN_PHONE -> runtime.ui.app(CarRuntime.PHONE_ID)?.let(runtime.actions::openApp)
            CarKeyAction.NEXT_LAYOUT -> runtime.ui.switchToNextDashLayout(runtime.actions)
            CarKeyAction.LAYOUT_PICKER -> runtime.ui.toggleLayoutPicker(runtime.actions)
            CarKeyAction.EXIT_TO_CAR -> video.exitToCar()
            CarKeyAction.NOTHING -> Unit
        }
    }

    /** For the voice key: answers a ringing call; true (handled) while there is any call. */
    private fun callKey(): Boolean {
        val state = Calls.state(context)
        val call = runtime.ui.call
        return when {
            state == android.telephony.TelephonyManager.CALL_STATE_RINGING || call?.ringing == true -> {
                Log.i(TAG, "voice key: answering the ringing call"); runtime.actions.answerCall(); true
            }
            state == android.telephony.TelephonyManager.CALL_STATE_OFFHOOK || call != null -> {
                Log.i(TAG, "voice key: ignored during a call"); true
            }
            else -> false
        }
    }

    /**
     * The car's Back key. A Compose BackHandler on the car screen (the media browser going up a
     * folder) comes first, as it would for the phone's own Back; then the runtime's back stack.
     * The assistant overlay closes before anything under it handles Back.
     */
    private fun back() {
        if (runtime.ui.assistantAppId == null && runtime.ui.phoneAssistant == null && display?.back() == true) return
        runtime.back()
    }

    fun start() = settings.registerListener(carKeyPrefsListener)

    fun stop() {
        net.prototux.aare.ui.car.CarFocusVisibility.rotary = false // the next car may have no knob
        net.prototux.aare.ui.car.CarFocusVisibility.tilt = false
        net.prototux.aare.ui.car.CarFocusVisibility.touchscreen = true
        bleKnob?.stop(); bleKnob = null
        settings.unregisterListener(carKeyPrefsListener)
        keys.clear()
    }

    companion object {
        /** The keys that start, stop or skip media, which [onKey] ignores until there is a car screen. */
        private val MEDIA_KEYS = setOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        )
    }
}

/** The rotary knob and touchpad keys, left out of the connection log. */
private val NAV_KEYS = setOf(
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_NAVIGATE_NEXT,
    KeyEvent.KEYCODE_NAVIGATE_PREVIOUS, KeyEvent.KEYCODE_NAVIGATE_IN, KeyEvent.KEYCODE_NAVIGATE_OUT,
)

/** Whether a key from the car goes into the connection log: every button, not the knob's or touchpad's moves. */
internal fun logsCarKey(code: Int) = code !in NAV_KEYS
