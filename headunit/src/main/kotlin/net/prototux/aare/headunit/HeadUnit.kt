package net.prototux.aare.headunit

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.bluetooth.BluetoothServiceOuterClass.BluetoothService
import aap_protobuf.service.bluetooth.message.BluetoothPairingResponseOuterClass.BluetoothPairingResponse
import aap_protobuf.service.control.message.AudioFocusNotificationOuterClass.AudioFocusNotification
import aap_protobuf.service.control.message.AudioFocusRequestOuterClass.AudioFocusRequest
import aap_protobuf.service.control.message.AudioFocusRequestTypeOuterClass.AudioFocusRequestType
import aap_protobuf.service.control.message.AudioFocusStateTypeOuterClass.AudioFocusStateType
import aap_protobuf.service.control.message.AuthResponseOuterClass.AuthResponse
import aap_protobuf.service.control.message.ByeByeReasonOuterClass.ByeByeReason
import aap_protobuf.service.control.message.ByeByeRequestOuterClass.ByeByeRequest
import aap_protobuf.service.control.message.ByeByeResponseOuterClass.ByeByeResponse
import aap_protobuf.service.control.message.ChannelOpenResponseOuterClass.ChannelOpenResponse
import aap_protobuf.service.control.message.ConnectionConfigurationOuterClass.ConnectionConfiguration
import aap_protobuf.service.control.message.DriverPositionOuterClass.DriverPosition
import aap_protobuf.service.control.message.HeadUnitInfoOuterClass.HeadUnitInfo
import aap_protobuf.service.control.message.NavFocusNotificationOuterClass.NavFocusNotification
import aap_protobuf.service.control.message.NavFocusTypeOuterClass.NavFocusType
import aap_protobuf.service.control.message.PingConfigurationOuterClass.PingConfiguration
import aap_protobuf.service.control.message.PingRequestOuterClass.PingRequest
import aap_protobuf.service.control.message.PingResponseOuterClass.PingResponse
import aap_protobuf.service.control.message.ServiceDiscoveryRequestOuterClass.ServiceDiscoveryRequest
import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.control.message.UpdateUiConfigRequestOuterClass.UpdateUiConfigRequest
import aap_protobuf.service.genericnotification.GenericNotificationServiceOuterClass.GenericNotificationService
import aap_protobuf.service.inputsource.InputSourceServiceOuterClass.InputSourceService
import aap_protobuf.service.inputsource.message.InputReportOuterClass.InputReport
import aap_protobuf.service.inputsource.message.KeyEventOuterClass.KeyEvent
import aap_protobuf.service.inputsource.message.PointerActionOuterClass.PointerAction
import aap_protobuf.service.inputsource.message.RelativeEventOuterClass.RelativeEvent
import aap_protobuf.service.inputsource.message.TouchEventOuterClass.TouchEvent
import aap_protobuf.service.media.shared.message.AudioConfigurationOuterClass.AudioConfiguration
import aap_protobuf.service.media.shared.message.ConfigOuterClass.Config
import aap_protobuf.service.media.shared.message.InsetsOuterClass.Insets
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.shared.message.StartOuterClass.Start
import aap_protobuf.service.media.shared.message.UiConfigOuterClass.UiConfig
import aap_protobuf.service.media.sink.MediaSinkServiceOuterClass.MediaSinkService
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import aap_protobuf.service.media.sink.message.DisplayTypeOuterClass.DisplayType
import aap_protobuf.service.media.sink.message.KeyBindingResponseOuterClass.KeyBindingResponse
import aap_protobuf.service.media.sink.message.VideoCodecResolutionTypeOuterClass.VideoCodecResolutionType
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import aap_protobuf.service.media.sink.message.VideoFrameRateTypeOuterClass.VideoFrameRateType
import aap_protobuf.service.media.source.MediaSourceServiceOuterClass.MediaSourceService
import aap_protobuf.service.media.source.message.AckOuterClass.Ack
import aap_protobuf.service.media.source.message.MicrophoneRequestOuterClass.MicrophoneRequest
import aap_protobuf.service.media.source.message.MicrophoneResponseOuterClass.MicrophoneResponse
import aap_protobuf.service.media.video.message.VideoFocusModeOuterClass.VideoFocusMode
import aap_protobuf.service.media.video.message.VideoFocusNotificationOuterClass.VideoFocusNotification
import aap_protobuf.service.media.video.message.VideoFocusRequestNotificationOuterClass.VideoFocusRequestNotification
import aap_protobuf.service.mediaplayback.MediaPlaybackStatusServiceOuterClass.MediaPlaybackStatusService
import aap_protobuf.service.mediaplayback.message.MediaPlaybackMetadataOuterClass.MediaPlaybackMetadata
import aap_protobuf.service.mediaplayback.message.MediaPlaybackStatusOuterClass.MediaPlaybackStatus
import aap_protobuf.service.navigationstatus.NavigationStatusServiceOuterClass.NavigationStatusService
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnDistanceEventOuterClass.NavigationNextTurnDistanceEvent
import aap_protobuf.service.navigationstatus.message.NavigationNextTurnEventOuterClass.NavigationNextTurnEvent
import aap_protobuf.service.navigationstatus.message.NavigationDestinationOuterClass.NavigationDestination
import aap_protobuf.service.navigationstatus.message.NavigationStateOuterClass.NavigationState
import aap_protobuf.service.navigationstatus.message.NavigationStatusOuterClass.NavigationStatus
import aap_protobuf.service.phonestatus.message.PhoneStatusInputOuterClass.PhoneStatusInput
import aap_protobuf.service.sensorsource.SensorSourceServiceOuterClass.SensorSourceService
import aap_protobuf.service.sensorsource.message.DrivingStatusDataOuterClass.DrivingStatusData
import aap_protobuf.service.sensorsource.message.GearDataOuterClass.GearData
import aap_protobuf.service.sensorsource.message.GearOuterClass.Gear
import aap_protobuf.service.sensorsource.message.LocationDataOuterClass.LocationData
import aap_protobuf.service.sensorsource.message.NightModeDataOuterClass.NightModeData
import aap_protobuf.service.sensorsource.message.ParkingBrakeDataOuterClass.ParkingBrakeData
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.SensorOuterClass.Sensor
import aap_protobuf.service.sensorsource.message.SensorRequestOuterClass.SensorRequest
import aap_protobuf.service.sensorsource.message.SensorResponseOuterClass.SensorResponse
import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData
import aap_protobuf.service.sensorsource.message.SpeedDataOuterClass.SpeedData
import aap_protobuf.service.wifiprojection.WifiProjectionServiceOuterClass.WifiProjectionService
import aap_protobuf.service.wifiprojection.message.AccessPointTypeOuterClass.AccessPointType
import aap_protobuf.service.wifiprojection.message.WifiCredentialsResponseOuterClass.WifiCredentialsResponse
import aap_protobuf.service.wifiprojection.message.WifiSecurityModeOuterClass.WifiSecurityMode
import aap_protobuf.shared.InstrumentClusterInputOuterClass.InstrumentClusterInput
import aap_protobuf.shared.MessageStatusOuterClass.MessageStatus
import com.google.protobuf.MessageLite
import net.prototux.aare.aap.AapMessage
import net.prototux.aare.aap.BluetoothMsg
import net.prototux.aare.aap.ControlMsg
import net.prototux.aare.aap.Cryptor
import net.prototux.aare.aap.FrameReader
import net.prototux.aare.aap.FrameWriter
import net.prototux.aare.aap.InputMsg
import net.prototux.aare.aap.MediaMsg
import net.prototux.aare.aap.MediaPlaybackMsg
import net.prototux.aare.aap.NavStatusMsg
import net.prototux.aare.aap.PhoneIdentity
import net.prototux.aare.aap.ProtocolTrace
import net.prototux.aare.aap.PhoneStatusMsg
import net.prototux.aare.aap.SensorMsg
import net.prototux.aare.aap.Transport
import net.prototux.aare.aap.WifiProjectionMsg
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * The head-unit side of AAP: what a car does. Speaks first (version request), is the TLS client,
 * describes its screen, speakers, microphone, controls and sensors, then plays what the phone
 * sends and feeds back input and sensor data.
 */
class HeadUnit(
    private val transport: Transport,
    private val identity: PhoneIdentity,
    val config: Options,
    private val ui: Listener,
) {
    data class Options(
        val width: Int = 1280,
        val height: Int = 720,
        val dpi: Int = 160,
        /** Pixels of the video frame ([width] x [height]) the car doesn't show, split between both sides. */
        val widthMargin: Int = 0,
        val heightMargin: Int = 0,
        /** The touch panel's declared size, when it isn't the frame's (Ford SYNC 4A declares a bigger one). */
        val touchPanel: Pair<Int, Int>? = null,
        val fps60: Boolean = false,
        val name: String = "AARE desktop head unit",
        val rightHandDrive: Boolean = false,
        /** Also offer an 800x480 instrument-cluster display (a second video sink, display_type CLUSTER). */
        val cluster: Boolean = false,
        /**
         * Present as a head unit with no touchscreen (rotary knob / D-pad only, like the Mazda
         * commander in #42). The input service still advertises its keycodes, but no touch panel,
         * so the phone drives the UI entirely from keys and rotary detents.
         */
        val noTouch: Boolean = false,
        /** An electric car: a battery instead of a fuel tank, and an F-150 Lightning's sensors. */
        val electric: Boolean = false,
        /** Test-harness identity, faults and discovery variants (all off by default). */
        val sim: Sim = Sim(),
    )

    interface Listener {
        fun status(text: String)
        fun videoStarted(width: Int, height: Int)
        fun video(data: ByteArray, offset: Int, length: Int)
        /** The stream's SPS/PPS; a decoder started later needs them again. */
        fun videoCodecConfig(data: ByteArray, offset: Int, length: Int)
        /** The instrument cluster's video (only with [Options.cluster]). */
        fun clusterStarted(width: Int, height: Int) {}
        fun clusterVideo(data: ByteArray, offset: Int, length: Int, config: Boolean) {}
        fun audioStart(stream: AudioStreamType, config: AudioConfiguration)
        fun audio(stream: AudioStreamType, data: ByteArray, offset: Int, length: Int)
        fun audioStop(stream: AudioStreamType)
        /** The phone wants the microphone; call [HeadUnit.micData] until [micClosed]. */
        fun micOpened()
        fun micClosed()
        fun navigation(text: String)
        fun nowPlaying(text: String)
        /** Calls, signal, battery and call availability from the phone. */
        fun phone(text: String) = println("phone: $text")
        fun closed(reason: String)
    }

    // Channel numbers, like a typical head unit lays them out.
    private val chVideo = 1
    private val chMedia = 2
    private val chGuidance = 3
    private val chSystem = 4
    private val chMic = 5
    private val chInput = 6
    private val chSensors = 7
    private val chNav = 8
    private val chPlayback = 9
    private val chBluetooth = 10
    private val chCluster = 11
    // Only listed with the matching test option (--aac-sink, --unknown-service, --wifi-projection).
    private val chAac = 12
    private val chUnknown = 13
    private val chWifi = 14
    private val chPhone = 15
    private val phoneText = PhoneStatusText()

    private val cryptor = Cryptor(identity.certificate, identity.privateKey, identity.chain, client = true)
    @Volatile private var tlsUp = false
    /** The TLS handshake began (a failure from here on is usually a refused certificate). */
    @Volatile private var tlsStarted = false
    private val reader = FrameReader(transport.input) { if (tlsUp) cryptor else null }
    private val writer = FrameWriter(transport.output) { if (tlsUp) cryptor else null }
    private val writeLock = Any()
    private val closed = AtomicBoolean(false)
    private val timer = Executors.newSingleThreadScheduledExecutor { Thread(it, "hu-timer").apply { isDaemon = true } }

    private val sessions = ConcurrentHashMap<Int, Int>()
    private val sensorsWanted = ConcurrentHashMap.newKeySet<SensorType>()
    /** Fake RPM, odometer, fuel, doors, tyres... for the phone's car data (FakeCar.sensors). */
    private val fakeCar = FakeCar(config.electric, config.sim.energyModel?.let { VehicleEnergyModelData.parseFrom(it.readBytes()) }, config.sim.batteryAfterS)
    /** Added to, as the phone may connect again. */
    private val record = config.sim.record?.let { java.io.FileOutputStream(it, true).bufferedWriter() }
    private val micSession = AtomicInteger(0)
    @Volatile private var micOpen = false
    @Volatile var night = false
        private set
    @Volatile var driving = true
        private set
    @Volatile private var lastFix: Fix? = null
    /** Leave audio DATA unacked (--no-audio-ack; the script's ackoff/ackon switch it). */
    @Volatile var noAudioAck = config.sim.noAudioAck
    /** How each audio channel's sound is taken. */
    private val intake = ConcurrentHashMap<Int, SoundIntake>()

    var phoneName: String = ""
        private set

    fun start() {
        Thread({
            try {
                sendPlain(ControlMsg.VERSION_REQUEST, byteArrayOf(0, 1, 0, 7))
                ui.status("Connected, negotiating…")
                while (!closed.get()) handle(reader.read())
            } catch (e: Exception) {
                close(when {
                    closed.get() -> "closed"
                    // The phone hung up in the middle of the TLS handshake: it didn't trust our certificate.
                    tlsStarted && !tlsUp -> "the phone refused the head unit's certificate. Google's Android Auto only accepts " +
                        "head units with a certificate issued by Google (give one with --hu-cert/--hu-key); AARE asks first: tap Trust on its \"New head unit\" notification or home screen, then connect again"
                    else -> "connection lost: ${e.message}"
                })
            }
        }, "hu-reader").apply { isDaemon = true }.start()
    }

    fun close(reason: String) {
        if (!closed.compareAndSet(false, true)) return
        timer.shutdownNow()
        transport.close()
        ui.closed(reason)
    }

    /** Polite disconnect, like turning the car off; nothing to do once the session is closed. */
    fun byeBye() {
        if (closed.get()) return
        if (!tlsUp) return close("disconnected")
        // The fallback goes on the timer before the request goes out: the phone's answer can close
        // the session (and shut the timer down) on the reader thread before send() returns.
        later(1000) { close("disconnected") }
        send(0, ControlMsg.BYEBYE_REQUEST, ByeByeRequest.newBuilder().setReason(ByeByeReason.USER_SELECTION).build())
    }

    // ------------------------------------------------------------------ input

    /** A touch in video coordinates; [action] is a PointerAction. */
    fun touch(action: PointerAction, x: Int, y: Int) = touch(action, 0, listOf(x to y))

    /** All the [fingers] on the screen now; [action] is about the one at [index]. */
    fun touch(action: PointerAction, index: Int, fingers: List<Pair<Int, Int>>) {
        if (!tlsUp) return
        send(chInput, InputMsg.INPUT_REPORT, InputReport.newBuilder().setTimestamp(System.nanoTime() / 1000)
            .setTouchEvent(TouchEvent.newBuilder().setAction(action).setActionIndex(index).addAllPointerData(fingers.mapIndexed { id, (x, y) ->
                TouchEvent.Pointer.newBuilder().setX(x.coerceAtLeast(0)).setY(y.coerceAtLeast(0)).setPointerId(id).build()
            }))
            .build())
    }

    /** One as a real car sent it. */
    fun touch(event: TouchEvent) {
        if (tlsUp) send(chInput, InputMsg.INPUT_REPORT, InputReport.newBuilder().setTimestamp(System.nanoTime() / 1000).setTouchEvent(event).build())
    }

    fun key(code: Int, down: Boolean, longPress: Boolean = false) {
        if (!tlsUp) return
        send(chInput, InputMsg.INPUT_REPORT, InputReport.newBuilder().setTimestamp(System.nanoTime() / 1000)
            .setKeyEvent(KeyEvent.newBuilder().addKeys(KeyEvent.Key.newBuilder().setKeycode(code).setDown(down).setMetastate(0).setLongpress(longPress)))
            .build())
    }

    fun pressKey(code: Int) { key(code, true); key(code, false) }

    /** Rotary controller detents (positive = clockwise). */
    fun rotate(detents: Int) {
        if (!tlsUp) return
        send(chInput, InputMsg.INPUT_REPORT, InputReport.newBuilder().setTimestamp(System.nanoTime() / 1000)
            .setRelativeEvent(RelativeEvent.newBuilder().addData(RelativeEvent.Rel.newBuilder().setKeycode(KEYCODE_ROTARY).setDelta(detents)))
            .build())
    }

    /**
     * Fakes putting the car in reverse: show the car's own screen (unsolicited native video focus),
     * then hand projection back after [seconds]. Reproduces the LG GEN5 reverse case (#109).
     */
    fun reverse(seconds: Double) {
        if (!tlsUp) return
        fun focus(mode: VideoFocusMode) = send(chVideo, MediaMsg.VIDEO_FOCUS_NOTIFICATION,
            VideoFocusNotification.newBuilder().setFocus(mode).setUnsolicited(true).build())
        focus(VideoFocusMode.VIDEO_FOCUS_NATIVE)
        timer.schedule({ focus(VideoFocusMode.VIDEO_FOCUS_PROJECTED) }, (seconds * 1000).toLong(), TimeUnit.MILLISECONDS)
    }

    // ------------------------------------------------------------------ test events (--script)

    /** A channel given to a script event: a number, or "sensors". */
    fun channelId(arg: String): Int? = if (arg == "sensors") chSensors else arg.toIntOrNull()?.takeIf { it in 0..255 }

    /** A ping request in the clear on the control channel, after TLS is up. */
    fun plaintextFrame() {
        if (tlsUp) write(0, control = false, encrypted = false, AapMessage.plaintext(ControlMsg.PING_REQUEST, ping().toByteArray()))
    }

    /** A well-formed encrypted message on a channel nobody opened. */
    fun unknownChannelFrame() {
        if (tlsUp) write(UNKNOWN_CHANNEL, control = false, encrypted = true, AapMessage.plaintext(ControlMsg.PING_REQUEST, ping().toByteArray()))
    }

    /** A control message id no version of the protocol defines. */
    fun unknownControl() {
        if (tlsUp) write(0, control = false, encrypted = true, AapMessage.plaintext(UNKNOWN_CONTROL_ID, ByteArray(0)))
    }

    /** NAV_FOCUS_NOTIFICATION (projected) the phone didn't ask for. */
    fun navFocus() {
        if (tlsUp) send(0, ControlMsg.NAV_FOCUS_NOTIFICATION, NavFocusNotification.newBuilder().setFocusType(NavFocusType.NAV_FOCUS_PROJECTED).build())
    }

    /** A CHANNEL_OPEN_RESPONSE on the control channel, which is never opened. */
    fun openResponseOnControl() {
        if (tlsUp) send(0, ControlMsg.CHANNEL_OPEN_RESPONSE, ChannelOpenResponse.newBuilder().setStatus(MessageStatus.STATUS_SUCCESS).build())
    }

    /** Bytes that are no protobuf, under an id the phone parses on [channel]. */
    fun garbage(channel: Int) {
        if (!tlsUp) return
        val id = when (channel) {
            chSensors -> SensorMsg.BATCH
            chInput -> InputMsg.INPUT_REPORT
            chVideo, chMedia, chGuidance, chSystem, chCluster, chAac -> MediaMsg.ACK
            chMic -> MediaMsg.MICROPHONE_RESPONSE
            chBluetooth -> BluetoothMsg.PAIRING_RESPONSE
            chPhone -> PhoneStatusMsg.INPUT
            else -> SensorMsg.REQUEST
        }
        // A field tag with wire type 7, which doesn't exist: every parser rejects it.
        write(channel, control = false, encrypted = true, AapMessage.plaintext(id, byteArrayOf(0xff.toByte(), 0xff.toByte(), 0xff.toByte(), 0x7f)))
    }

    /** A channel-control frame on a service channel with an id other than open/close (a ping request). */
    fun badControl(channel: Int) {
        if (tlsUp) write(channel, control = true, encrypted = true, AapMessage.plaintext(ControlMsg.PING_REQUEST, ping().toByteArray()))
    }

    /** The car's call button (PhoneStatusInput CALL). */
    fun phoneInput() {
        if (tlsUp) send(chPhone, PhoneStatusMsg.INPUT, PhoneStatusInput.newBuilder()
            .setInput(InstrumentClusterInput.newBuilder().setAction(InstrumentClusterInput.InstrumentClusterAction.CALL)).build())
    }

    /** New content insets for the running projection (UPDATE_UI_CONFIG_REQUEST on the video channel). */
    fun uiConfig() {
        if (!tlsUp) return
        val insets = Insets.newBuilder().setTop(32).setBottom(32).setLeft(96).setRight(96)
        send(chVideo, MediaMsg.UPDATE_UI_CONFIG_REQUEST, UpdateUiConfigRequest.newBuilder()
            .setUiConfig(UiConfig.newBuilder().setContentInsets(insets).setStableContentInsets(insets)).build())
    }

    fun audioFocus(state: AudioFocusStateType) {
        if (tlsUp) send(0, ControlMsg.AUDIO_FOCUS_NOTIFICATION, AudioFocusNotification.newBuilder().setFocusState(state).setUnsolicited(true).build())
    }

    fun videoFocus(mode: VideoFocusMode) {
        if (tlsUp) send(chVideo, MediaMsg.VIDEO_FOCUS_NOTIFICATION, VideoFocusNotification.newBuilder().setFocus(mode).setUnsolicited(true).build())
    }

    private fun ping() = PingRequest.newBuilder().setTimestamp(System.nanoTime() / 1000).build()

    // ------------------------------------------------------------------ sensors

    fun setNight(on: Boolean) {
        night = on
        if (SensorType.SENSOR_NIGHT_MODE in sensorsWanted) sendBatch(SensorBatch.newBuilder().addNightModeData(NightModeData.newBuilder().setNightMode(on)))
    }

    fun setDriving(on: Boolean) {
        driving = on
        sendDrivingStatus()
    }

    fun location(fix: Fix) {
        lastFix = fix
        if (!tlsUp) return
        val b = SensorBatch.newBuilder()
        if (SensorType.SENSOR_LOCATION in sensorsWanted) {
            b.addLocationData(LocationData.newBuilder()
                .setLatitudeE7((fix.lat * 1e7).toInt()).setLongitudeE7((fix.lon * 1e7).toInt())
                .setAccuracyE3(4_000).setAltitudeE2(10_000)
                .setSpeedE3((fix.speed * 1e3).toInt()).setBearingE6((fix.bearing * 1e6).toInt()))
        }
        if (SensorType.SENSOR_SPEED in sensorsWanted) b.addSpeedData(SpeedData.newBuilder().setSpeedE3((fix.speed * 1e3).toInt()))
        if (b.locationDataCount + b.speedDataCount > 0) sendBatch(b)
    }

    private fun sendDrivingStatus() {
        if (SensorType.SENSOR_DRIVING_STATUS_DATA !in sensorsWanted) return
        // 31 = no video, keyboard, voice-free text, config, long messages: what a moving car reports.
        sendBatch(SensorBatch.newBuilder().addDrivingStatusData(DrivingStatusData.newBuilder().setStatus(if (driving && !config.sim.unrestricted) 31 else 0)))
        if (SensorType.SENSOR_PARKING_BRAKE in sensorsWanted) sendBatch(SensorBatch.newBuilder().addParkingBrakeData(ParkingBrakeData.newBuilder().setParkingBrake(!driving)))
        if (SensorType.SENSOR_GEAR in sensorsWanted) sendBatch(SensorBatch.newBuilder().addGearData(GearData.newBuilder().setGear(if (driving) Gear.GEAR_DRIVE else Gear.GEAR_PARK)))
    }

    private fun sendBatch(b: SensorBatch.Builder) {
        if (tlsUp) send(chSensors, SensorMsg.BATCH, b.build())
    }

    // ------------------------------------------------------------------ microphone

    /** Desktop microphone PCM (16 kHz mono s16le) while the phone listens. */
    fun micData(pcm: ByteArray, length: Int) {
        if (!micOpen) return
        val plain = ByteArray(2 + 8 + length)
        val ts = System.nanoTime() / 1000
        for (i in 0 until 8) plain[2 + i] = (ts ushr (56 - 8 * i)).toByte()
        System.arraycopy(pcm, 0, plain, 10, length)
        sendRaw(chMic, plain)
    }

    // ------------------------------------------------------------------ incoming

    /** The channel's name as [ProtocolTrace] knows it; null for the control channel. */
    private fun nameOf(channel: Int): String? = when (channel) {
        0 -> null
        chVideo, chCluster -> "video"
        chMedia, chGuidance, chSystem, chAac -> "audio"
        chMic -> "mic"
        chInput -> "input"
        chSensors -> "sensors"
        chNav -> "navstatus"
        chPlayback -> "playback"
        else -> "channel"
    }

    private fun record(m: AapMessage) {
        val out = record ?: return
        val name = nameOf(m.channel)
        if (!ProtocolTrace.recorded(name, m.id)) return
        val body = m.bodyBytes()
        out.write("${java.time.LocalTime.now()} ${name ?: "control"}#${m.channel} ${ProtocolTrace.name(name, m.id)} 0x${m.id.toString(16)} ${body.size} bytes: ")
        out.write(body.joinToString("") { "%02x".format(it) } + "\n")
        out.flush()
    }

    private fun handle(m: AapMessage) {
        record(m)
        if (m.channel == 0 && !m.control) return control(m)
        if (m.control && m.id == ControlMsg.CHANNEL_OPEN_REQUEST) {
            if (m.channel in config.sim.ignoreChannels) return
            val refused = m.channel in config.sim.refuseChannels
            send(m.channel, ControlMsg.CHANNEL_OPEN_RESPONSE, ChannelOpenResponse.newBuilder()
                .setStatus(if (refused) MessageStatus.STATUS_INVALID_SERVICE else MessageStatus.STATUS_SUCCESS).build(), control = true)
            if (m.channel == chNav && !refused) send(chNav, NavStatusMsg.START, aap_protobuf.service.navigationstatus.message.NavigationStatusStartOuterClass.NavigationStatusStart.getDefaultInstance())
            return
        }
        when (m.channel) {
            chVideo, chMedia, chGuidance, chSystem, chCluster -> mediaSink(m)
            chMic -> micSource(m)
            chInput -> if (m.id == InputMsg.KEY_BINDING_REQUEST) send(chInput, InputMsg.KEY_BINDING_RESPONSE, KeyBindingResponse.newBuilder().setStatus(0).build())
            chSensors -> if (m.id == SensorMsg.REQUEST) sensorRequest(SensorRequest.parseFrom(m.bodyBytes()))
            chNav -> navigation(m)
            chPlayback -> playback(m)
            chPhone -> if (m.id == net.prototux.aare.aap.PhoneStatusMsg.STATUS) ui.phone(phoneText.status(m.bodyBytes()))
            // Only with a real car address: the plain head unit never answered pairing requests.
            chBluetooth -> if (m.id == BluetoothMsg.PAIRING_REQUEST && config.sim.carBtAddress != null) send(chBluetooth, BluetoothMsg.PAIRING_RESPONSE,
                BluetoothPairingResponse.newBuilder().setStatus(MessageStatus.STATUS_SUCCESS).setAlreadyPaired(true).build())
            chWifi -> config.sim.wifiProjection?.let { w ->
                if (m.id == WifiProjectionMsg.CREDENTIALS_REQUEST) send(chWifi, WifiProjectionMsg.CREDENTIALS_RESPONSE, WifiCredentialsResponse.newBuilder()
                    .setCarWifiSsid(w.ssid).setCarWifiPassword(FAKE_WIFI_PASSWORD).setCarWifiSecurityMode(WifiSecurityMode.WPA2_PERSONAL)
                    .setAccessPointType(AccessPointType.STATIC).build())
            }
        }
    }

    private fun control(m: AapMessage) {
        when (m.id) {
            ControlMsg.VERSION_RESPONSE -> {
                val b = m.bodyBytes()
                val ver = if (b.size >= 4) "${(b[0].toInt() shl 8) or (b[1].toInt() and 0xff)}.${(b[2].toInt() shl 8) or (b[3].toInt() and 0xff)}" else "?"
                ui.status("Phone speaks protocol $ver; TLS…")
                if (Sim.Fault.CLOSE_AFTER_VERSION in config.sim.faults) return close("test fault: hung up after the version response")
                tlsStarted = true
                cryptor.beginHandshake()
                sendPlain(ControlMsg.ENCAPSULATED_SSL, cryptor.handshake(ByteArray(0)))
            }
            ControlMsg.ENCAPSULATED_SSL -> {
                if (Sim.Fault.CLOSE_MID_TLS in config.sim.faults) return close("test fault: hung up in the middle of the TLS handshake")
                val out = cryptor.handshake(m.bodyBytes())
                if (out.isNotEmpty()) sendPlain(ControlMsg.ENCAPSULATED_SSL, out)
                if (cryptor.handshakeDone && !tlsUp) {
                    // Like openauto, we accept any phone certificate.
                    val status = if (Sim.Fault.AUTH_FAIL in config.sim.faults) config.sim.authFailStatus else 0
                    sendPlain(ControlMsg.AUTH_COMPLETE, AuthResponse.newBuilder().setStatus(status).build().toByteArray())
                    tlsUp = true
                    ui.status(if (status != 0) "Test fault: sent AUTH_COMPLETE with status $status" else "Authenticated (${cryptor.cipherSuite}); waiting for the phone…")
                }
            }
            ControlMsg.SERVICE_DISCOVERY_REQUEST -> {
                val req = ServiceDiscoveryRequest.parseFrom(m.bodyBytes())
                phoneName = req.deviceName.ifEmpty { req.labelText }
                send(0, ControlMsg.SERVICE_DISCOVERY_RESPONSE, discovery())
                // Like a car with its hands-free link up: calls can go through it.
                send(0, ControlMsg.CALL_AVAILABILITY_STATUS, aap_protobuf.service.control.message.CallAvailabilityStatusOuterClass
                    .CallAvailabilityStatus.newBuilder().setCallAvailable(true).build())
                ui.status("Connected to $phoneName")
                timer.scheduleWithFixedDelay({
                    if (tlsUp && !closed.get()) send(0, ControlMsg.PING_REQUEST, PingRequest.newBuilder().setTimestamp(System.nanoTime() / 1000).build())
                }, config.sim.pingMs, config.sim.pingMs, TimeUnit.MILLISECONDS)
            }
            ControlMsg.PING_REQUEST -> send(0, ControlMsg.PING_RESPONSE,
                PingResponse.newBuilder().setTimestamp(PingRequest.parseFrom(m.bodyBytes()).timestamp).build())
            ControlMsg.AUDIO_FOCUS_REQUEST -> if (!config.sim.noAudioFocus) {
                val state = when (AudioFocusRequest.parseFrom(m.bodyBytes()).audioFocusType) {
                    AudioFocusRequestType.AUDIO_FOCUS_RELEASE -> AudioFocusStateType.AUDIO_FOCUS_STATE_LOSS
                    AudioFocusRequestType.AUDIO_FOCUS_GAIN_TRANSIENT, AudioFocusRequestType.AUDIO_FOCUS_GAIN_TRANSIENT_MAY_DUCK ->
                        AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN_TRANSIENT
                    else -> AudioFocusStateType.AUDIO_FOCUS_STATE_GAIN
                }
                send(0, ControlMsg.AUDIO_FOCUS_NOTIFICATION, AudioFocusNotification.newBuilder().setFocusState(state).setUnsolicited(false).build())
            }
            ControlMsg.NAV_FOCUS_REQUEST -> send(0, ControlMsg.NAV_FOCUS_NOTIFICATION,
                NavFocusNotification.newBuilder().setFocusType(NavFocusType.NAV_FOCUS_PROJECTED).build())
            ControlMsg.BYEBYE_REQUEST -> {
                send(0, ControlMsg.BYEBYE_RESPONSE, ByeByeResponse.getDefaultInstance())
                close("the phone ended the session")
            }
            ControlMsg.BYEBYE_RESPONSE -> close("disconnected")
            ControlMsg.BATTERY_STATUS_NOTIFICATION -> ui.phone(phoneText.battery(m.bodyBytes()))
        }
    }

    private fun mediaSink(m: AapMessage) {
        val stream = streamOf(m.channel)
        val video = m.channel == chVideo || m.channel == chCluster
        when (m.id) {
            MediaMsg.SETUP -> {
                send(m.channel, MediaMsg.CONFIG, Config.newBuilder().setStatus(Config.Status.STATUS_READY)
                    .setMaxUnacked(if (video) 4 else if (config.sim.slowRestartMs > 0) FORD_AUDIO_WINDOW else 8).addConfigurationIndices(0).build())
                if (video && !config.sim.noVideoFocus) {
                    // Show the projection as soon as the phone is ready, like openauto.
                    send(m.channel, MediaMsg.VIDEO_FOCUS_NOTIFICATION, VideoFocusNotification.newBuilder()
                        .setFocus(VideoFocusMode.VIDEO_FOCUS_PROJECTED).setUnsolicited(false).build())
                }
            }
            MediaMsg.START -> {
                sessions[m.channel] = Start.parseFrom(m.bodyBytes()).sessionId
                when (m.channel) {
                    chVideo -> ui.videoStarted(codecSize.second, codecSize.third)
                    chCluster -> ui.clusterStarted(800, 480)
                    else -> audioConfig(m.channel)?.let {
                        println(intakeOf(m.channel, stream!!).start(now()))
                        ui.audioStart(stream, it)
                    }
                }
            }
            MediaMsg.STOP -> if (!video) {
                intake[m.channel]?.stop(now())
                ui.audioStop(stream!!)
            }
            MediaMsg.VIDEO_FOCUS_REQUEST -> if (!config.sim.noVideoFocus) {
                val r = VideoFocusRequestNotification.parseFrom(m.bodyBytes())
                val mode = if (r.mode == VideoFocusMode.VIDEO_FOCUS_NATIVE) VideoFocusMode.VIDEO_FOCUS_NATIVE else VideoFocusMode.VIDEO_FOCUS_PROJECTED
                send(m.channel, MediaMsg.VIDEO_FOCUS_NOTIFICATION, VideoFocusNotification.newBuilder().setFocus(mode).setUnsolicited(false).build())
                if (mode == VideoFocusMode.VIDEO_FOCUS_NATIVE && m.channel == chVideo) ui.status("Phone asked to show the car's own screen")
            }
            MediaMsg.CODEC_CONFIG -> when (m.channel) {
                chVideo -> ui.videoCodecConfig(m.body, m.bodyOffset, m.bodyLength)
                chCluster -> ui.clusterVideo(m.body, m.bodyOffset, m.bodyLength, config = true)
            }
            MediaMsg.DATA -> {
                when (m.channel) {
                    chVideo -> ui.video(m.body, m.bodyOffset + 8, m.bodyLength - 8)
                    chCluster -> ui.clusterVideo(m.body, m.bodyOffset + 8, m.bodyLength - 8, config = false)
                    else -> ui.audio(stream!!, m.body, m.bodyOffset + 8, m.bodyLength - 8)
                }
                val ch = m.channel
                val taking = if (video) null else intake[ch]
                val taken = taking?.stream
                val wait = taking?.take(now(), soundMs(ch, m.bodyLength - 8), SoundIntake.isLoud(m.body, m.bodyOffset + 8, m.bodyLength - 8)) ?: 0L
                val ack = Ack.newBuilder().setSessionId(sessions[ch] ?: 0).setAck(1).build()
                when {
                    !video && noAudioAck -> Unit
                    wait > 0 -> later(wait) { if (taking?.stream == taken) send(ch, MediaMsg.ACK, ack) }
                    video && config.sim.videoAckDelayMs > 0 -> later(config.sim.videoAckDelayMs) { send(ch, MediaMsg.ACK, ack) }
                    else -> send(ch, MediaMsg.ACK, ack)
                }
            }
        }
    }

    private fun micSource(m: AapMessage) {
        when (m.id) {
            MediaMsg.SETUP -> send(chMic, MediaMsg.CONFIG, Config.newBuilder().setStatus(Config.Status.STATUS_READY).setMaxUnacked(2).build())
            MediaMsg.MICROPHONE_REQUEST -> {
                val open = MicrophoneRequest.parseFrom(m.bodyBytes()).open
                val session = micSession.incrementAndGet()
                send(chMic, MediaMsg.MICROPHONE_RESPONSE, MicrophoneResponse.newBuilder().setStatus(config.sim.micStatus).setSessionId(session).build())
                // A refused microphone (--mic-status) sends nothing.
                micOpen = open && config.sim.micStatus == 0
                if (micOpen) ui.micOpened() else ui.micClosed()
            }
            MediaMsg.ACK -> Unit
        }
    }

    private fun sensorRequest(r: SensorRequest) {
        if (r.type !in SENSORS && r.type !in fakeCar.sensors) {
            send(chSensors, SensorMsg.RESPONSE, SensorResponse.newBuilder().setStatus(MessageStatus.STATUS_INVALID_SENSOR).build())
            return
        }
        sensorsWanted += r.type
        send(chSensors, SensorMsg.RESPONSE, SensorResponse.newBuilder().setStatus(MessageStatus.STATUS_SUCCESS).build())
        when (r.type) {
            SensorType.SENSOR_NIGHT_MODE -> setNight(night)
            SensorType.SENSOR_DRIVING_STATUS_DATA, SensorType.SENSOR_GEAR, SensorType.SENSOR_PARKING_BRAKE -> sendDrivingStatus()
            SensorType.SENSOR_LOCATION -> lastFix?.let { location(it) }
            in fakeCar.sensors -> fakeCar.start(timer) { if (tlsUp) fakeCar.batch(sensorsWanted, lastFix, driving, night)?.let(::sendBatch) }
            else -> Unit
        }
    }

    private fun navigation(m: AapMessage) {
        when (m.id) {
            NavStatusMsg.STATUS -> {
                val status = NavigationStatus.parseFrom(m.bodyBytes()).status
                if (status == NavigationStatus.NavigationStatusEnum.INACTIVE) chargerAhead(null)
                ui.navigation("Navigation: ${status.name.lowercase()}")
            }
            NavStatusMsg.STATE -> chargerAhead(NavigationState.parseFrom(m.bodyBytes()).destinationsList.firstOrNull()?.takeIf { it.hasChargingStationDetails() })
            NavStatusMsg.TURN_EVENT -> {
                val t = NavigationNextTurnEvent.parseFrom(m.bodyBytes())
                lastTurn = "${t.event.name.lowercase().replace('_', ' ')} ${if (t.turnSide != NavigationNextTurnEvent.TurnSide.UNSPECIFIED) t.turnSide.name.lowercase() else ""} onto ${t.road}".trim()
                ui.navigation(listOf(lastDistance, lastTurn).filter { it.isNotEmpty() }.joinToString(": "))
            }
            NavStatusMsg.DISTANCE_EVENT -> {
                val d = NavigationNextTurnDistanceEvent.parseFrom(m.bodyBytes())
                lastDistance = if (d.distanceMeters >= 1000) "%.1f km".format(d.distanceMeters / 1000.0) else "${d.distanceMeters} m"
                ui.navigation(listOf(lastDistance, lastTurn).filter { it.isNotEmpty() }.joinToString(": "))
            }
        }
    }

    /** The next stop is a charger (or not any more, null): like a real car, only a fast one warms the battery. */
    private fun chargerAhead(stop: NavigationDestination?) {
        val fast = stop != null && stop.chargingStationDetails.maxRatedPowerWatts >= 50_000
        if (fast == fakeCar.chargerAhead) return
        fakeCar.chargerAhead = fast
        println(if (stop != null && fast) "charger ahead: ${stop.address}, ${stop.chargingStationDetails.maxRatedPowerWatts / 1000} kW: warming the battery" else "no charger ahead")
    }

    private var lastTurn = ""
    private var lastDistance = ""
    private var nowTitle = ""

    private fun playback(m: AapMessage) {
        when (m.id) {
            MediaPlaybackMsg.METADATA -> {
                val md = MediaPlaybackMetadata.parseFrom(m.bodyBytes())
                nowTitle = listOf(md.song, md.artist).filter { it.isNotEmpty() }.joinToString(" — ")
                ui.nowPlaying(nowTitle)
            }
            MediaPlaybackMsg.STATUS -> {
                val s = MediaPlaybackStatus.parseFrom(m.bodyBytes())
                ui.nowPlaying("${if (s.state == MediaPlaybackStatus.State.PLAYING) "▶" else "⏸"} $nowTitle  (${s.mediaSource})")
            }
        }
    }

    private fun streamOf(ch: Int) = when (ch) {
        chMedia -> AudioStreamType.AUDIO_STREAM_MEDIA
        chGuidance -> AudioStreamType.AUDIO_STREAM_GUIDANCE
        chSystem -> AudioStreamType.AUDIO_STREAM_SYSTEM_AUDIO
        else -> null
    }

    private fun now() = System.nanoTime() / 1_000_000

    /** The length of [bytes] of channel [ch]'s sound, in ms. */
    private fun soundMs(ch: Int, bytes: Int): Double =
        audioConfig(ch)?.let { bytes * 1000.0 / (it.samplingRate * it.numberOfChannels * it.numberOfBits / 8) } ?: 0.0

    private fun intakeOf(ch: Int, stream: AudioStreamType): SoundIntake = intake.getOrPut(ch) {
        val new = SoundIntake(stream.name.removePrefix("AUDIO_STREAM_").lowercase(), if (ch == chMedia) config.sim.slowRestartMs else 0)
        runCatching {
            timer.scheduleWithFixedDelay({ new.report(now())?.let(::println) }, SoundIntake.REPORT_MS, SoundIntake.REPORT_MS, TimeUnit.MILLISECONDS)
        }
        new
    }

    private fun audioConfig(ch: Int): AudioConfiguration? = when (ch) {
        chMedia -> pcm(48_000, 2)
        chGuidance, chSystem -> pcm(16_000, 1)
        else -> null
    }

    private fun pcm(rate: Int, channels: Int) = AudioConfiguration.newBuilder().setSamplingRate(rate).setNumberOfBits(16).setNumberOfChannels(channels).build()

    /**
     * The standard video size the phone encodes at: the largest that fits the screen's height, or
     * on a portrait screen (taller than wide, --portrait) the largest portrait one that fits its width.
     */
    private val codecSize: Triple<VideoCodecResolutionType, Int, Int> = when {
        config.height > config.width -> when {
            config.width >= 1440 -> Triple(VideoCodecResolutionType.VIDEO_1440x2560, 1440, 2560)
            config.width >= 1080 -> Triple(VideoCodecResolutionType.VIDEO_1080x1920, 1080, 1920)
            else -> Triple(VideoCodecResolutionType.VIDEO_720x1280, 720, 1280)
        }
        config.height >= 1440 -> Triple(VideoCodecResolutionType.VIDEO_2560x1440, 2560, 1440)
        config.height >= 1080 -> Triple(VideoCodecResolutionType.VIDEO_1920x1080, 1920, 1080)
        config.height >= 720 -> Triple(VideoCodecResolutionType.VIDEO_1280x720, 1280, 720)
        else -> Triple(VideoCodecResolutionType.VIDEO_800x480, 800, 480)
    }

    internal fun discovery(): ServiceDiscoveryResponse {
        val res = codecSize.first
        val sim = config.sim
        fun audio(id: Int, type: AudioStreamType, rate: Int, ch: Int) = Service.newBuilder().setId(id).setMediaSinkService(
            MediaSinkService.newBuilder().setAvailableType(MediaCodecType.MEDIA_CODEC_AUDIO_PCM).setAudioType(type).addAudioConfigs(pcm(rate, ch)))
        return ServiceDiscoveryResponse.newBuilder()
            .setHeadunitInfo(HeadUnitInfo.newBuilder().setMake(sim.make).setModel(sim.model).setYear(sim.year)
                .setHeadUnitMake(sim.huMake).setHeadUnitModel(sim.huModel).setHeadUnitSoftwareVersion(sim.huSoftwareVersion)
                .apply { sim.vehicleId?.let { setVehicleId(it) } })
            .setDisplayName(config.name)
            .setDriverPosition(if (config.rightHandDrive) DriverPosition.DRIVER_POSITION_RIGHT else DriverPosition.DRIVER_POSITION_LEFT)
            .setConnectionConfiguration(ConnectionConfiguration.newBuilder().setPingConfiguration(
                PingConfiguration.newBuilder().setIntervalMs(1000).setTimeoutMs(3000).setTrackedPingCount(5).setHighLatencyThresholdMs(200)))
            .addChannels(Service.newBuilder().setId(chVideo).setMediaSinkService(MediaSinkService.newBuilder()
                .setAvailableType(sim.videoCodec)
                .addVideoConfigs(VideoConfiguration.newBuilder().setCodecResolution(res)
                    .setFrameRate(if (config.fps60) VideoFrameRateType.VIDEO_FPS_60 else VideoFrameRateType.VIDEO_FPS_30)
                    .setDensity(config.dpi).setWidthMargin(config.widthMargin).setHeightMargin(config.heightMargin)
                    .apply {
                        if (config.widthMargin > 0 || config.heightMargin > 0) setUiConfig(UiConfig.newBuilder().setMargins(Insets.newBuilder()
                            .setLeft(config.widthMargin / 2).setRight(config.widthMargin - config.widthMargin / 2)
                            .setTop(config.heightMargin / 2).setBottom(config.heightMargin - config.heightMargin / 2)))
                    }
                    // A config with no codec reads as H.264: only another codec is spelled out.
                    .apply { if (sim.videoCodec != MediaCodecType.MEDIA_CODEC_VIDEO_H264_BP) setVideoCodecType(sim.videoCodec) })))
            .apply {
                if (config.cluster) addChannels(Service.newBuilder().setId(chCluster).setMediaSinkService(MediaSinkService.newBuilder()
                    .setAvailableType(MediaCodecType.MEDIA_CODEC_VIDEO_H264_BP)
                    .setDisplayType(DisplayType.DISPLAY_TYPE_CLUSTER).setDisplayId(1)
                    .addVideoConfigs(VideoConfiguration.newBuilder().setCodecResolution(VideoCodecResolutionType.VIDEO_800x480)
                        .setFrameRate(VideoFrameRateType.VIDEO_FPS_30).setDensity(160).setWidthMargin(0).setHeightMargin(0))))
            }
            .addChannels(audio(chMedia, AudioStreamType.AUDIO_STREAM_MEDIA, 48_000, 2))
            .addChannels(audio(chGuidance, AudioStreamType.AUDIO_STREAM_GUIDANCE, 16_000, 1))
            .addChannels(audio(chSystem, AudioStreamType.AUDIO_STREAM_SYSTEM_AUDIO, 16_000, 1))
            .addChannels(Service.newBuilder().setId(chMic).setMediaSourceService(MediaSourceService.newBuilder()
                .setAvailableType(MediaCodecType.MEDIA_CODEC_AUDIO_PCM).setAudioConfig(pcm(16_000, 1))))
            .addChannels(Service.newBuilder().setId(chInput).setInputSourceService(InputSourceService.newBuilder()
                .addAllKeycodesSupported(SUPPORTED_KEYS)
                .apply {
                    // A real rotary/D-pad-only unit declares no touch panel (--no-touch).
                    if (!config.noTouch) addTouchscreen(
                        InputSourceService.TouchScreen.newBuilder()
                            .setWidth(config.touchPanel?.first ?: config.width).setHeight(config.touchPanel?.second ?: config.height))
                }))
            .addChannels(Service.newBuilder().setId(chSensors).setSensorSourceService(SensorSourceService.newBuilder().apply {
                for (t in SENSORS + fakeCar.sensors) addSensors(Sensor.newBuilder().setSensorType(t))
                addAllSupportedFuelTypes(fakeCar.fuelTypes)
                addAllSupportedEvConnectorTypes(fakeCar.connectors)
            }))
            .addChannels(Service.newBuilder().setId(chNav).setNavigationStatusService(NavigationStatusService.newBuilder()
                .setMinimumIntervalMs(500).setType(NavigationStatusService.InstrumentClusterType.ENUM)))
            .addChannels(Service.newBuilder().setId(chPlayback).setMediaPlaybackService(MediaPlaybackStatusService.getDefaultInstance()))
            .addChannels(Service.newBuilder().setId(chPhone).setPhoneStatusService(
                aap_protobuf.service.phonestatus.PhoneStatusServiceOuterClass.PhoneStatusService.getDefaultInstance()))
            .addChannels(Service.newBuilder().setId(chBluetooth).setBluetoothService(BluetoothService.newBuilder().setCarAddress(sim.carBtAddress ?: "SKIP_THIS_BLUETOOTH")))
            .apply {
                if (sim.aacSink) addChannels(Service.newBuilder().setId(chAac).setMediaSinkService(MediaSinkService.newBuilder()
                    .setAvailableType(MediaCodecType.MEDIA_CODEC_AUDIO_AAC_LC).setAudioType(AudioStreamType.AUDIO_STREAM_MEDIA).addAudioConfigs(pcm(48_000, 2))))
                if (sim.unknownService) addChannels(Service.newBuilder().setId(chUnknown).setGenericNotificationService(GenericNotificationService.getDefaultInstance()))
                sim.wifiProjection?.let { addChannels(Service.newBuilder().setId(chWifi).setWifiProjectionService(WifiProjectionService.newBuilder().setCarWifiBssid(it.bssid))) }
            }
            .build()
    }

    // ------------------------------------------------------------------ sending

    private fun sendPlain(id: Int, body: ByteArray) = synchronized(writeLock) {
        writer.write(0, false, false, AapMessage.plaintext(id, body))
    }

    private fun send(channel: Int, id: Int, body: MessageLite, control: Boolean = false) {
        if (closed.get()) return
        try {
            synchronized(writeLock) { writer.write(channel, control, tlsUp, AapMessage.plaintext(id, body.toByteArray())) }
        } catch (e: Exception) {
            close("send failed: ${e.message}")
        }
    }

    private fun sendRaw(channel: Int, plain: ByteArray) = write(channel, control = false, encrypted = tlsUp, plain)

    private fun write(channel: Int, control: Boolean, encrypted: Boolean, plain: ByteArray) {
        if (closed.get()) return
        try {
            synchronized(writeLock) { writer.write(channel, control, encrypted, plain) }
        } catch (e: Exception) {
            close("send failed: ${e.message}")
        }
    }

    /** Runs [task] on the timer after [ms]; dropped once the session is closed. */
    private fun later(ms: Long, task: () -> Unit) {
        try {
            timer.schedule(task, ms, TimeUnit.MILLISECONDS)
        } catch (_: RejectedExecutionException) {
        }
    }

    companion object {
        /** What every simulated car has; [FakeCar.sensors] come on top. */
        private val SENSORS = listOf(SensorType.SENSOR_DRIVING_STATUS_DATA, SensorType.SENSOR_NIGHT_MODE, SensorType.SENSOR_LOCATION,
            SensorType.SENSOR_SPEED, SensorType.SENSOR_GEAR, SensorType.SENSOR_PARKING_BRAKE)

        const val KEYCODE_ROTARY = 65536
        /** The audio window a Ford SYNC 4 asks for. */
        const val FORD_AUDIO_WINDOW = 40
        val SUPPORTED_KEYS = listOf(3, 4, 5, 6, 19, 20, 21, 22, 23, 84, 85, 87, 88, 126, 127, 65536, 65537, 65538)

        /** Channel and control id the script's unknown-channel / unknown-control events use. */
        const val UNKNOWN_CHANNEL = 99
        const val UNKNOWN_CONTROL_ID = 0x7fff
        /** A fake: what --wifi-projection answers a phone asking for the car's Wi-Fi credentials. */
        const val FAKE_WIFI_PASSWORD = "aare-test-password"
    }
}
