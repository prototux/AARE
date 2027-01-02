package net.prototux.aare.aap.link

import aap_protobuf.service.ServiceOuterClass.Service
import aap_protobuf.service.media.shared.message.MediaCodecTypeOuterClass.MediaCodecType
import aap_protobuf.service.media.sink.message.AudioStreamTypeOuterClass.AudioStreamType
import aap_protobuf.service.media.sink.message.DisplayTypeOuterClass.DisplayType
import aap_protobuf.service.media.sink.message.VideoConfigurationOuterClass.VideoConfiguration
import aap_protobuf.service.media.shared.message.AudioConfigurationOuterClass.AudioConfiguration
import aap_protobuf.service.inputsource.InputSourceServiceOuterClass.InputSourceService
import aap_protobuf.service.navigationstatus.NavigationStatusServiceOuterClass.NavigationStatusService
import aap_protobuf.service.wifiprojection.WifiProjectionServiceOuterClass.WifiProjectionService
import aap_protobuf.service.radio.RadioServiceOuterClass.RadioService
import aap_protobuf.service.media.sink.MediaSinkServiceOuterClass.MediaSinkService
import aap_protobuf.service.media.source.MediaSourceServiceOuterClass.MediaSourceService
import aap_protobuf.service.sensorsource.SensorSourceServiceOuterClass.SensorSourceService
import aap_protobuf.service.mediaplayback.MediaPlaybackStatusServiceOuterClass.MediaPlaybackStatusService
import aap_protobuf.service.phonestatus.PhoneStatusServiceOuterClass.PhoneStatusService
import aap_protobuf.service.bluetooth.BluetoothServiceOuterClass.BluetoothService
import aap_protobuf.service.vendorextension.VendorExtensionServiceOuterClass.VendorExtensionService
import java.io.InputStream
import java.io.OutputStream
import net.prototux.aare.aap.AapLog
import net.prototux.aare.aap.PhoneDescription
import net.prototux.aare.aap.PhoneIdentity
import net.prototux.aare.aap.SessionOptions
import net.prototux.aare.aap.Transport
import net.prototux.aare.aap.cert.SelfSignedCertificate
import net.prototux.aare.link.*

/** Takes whatever a car offers and keeps it. */
internal class FakePhone : CarLinkListener, CarParts {
    val notes = ArrayList<String>()
    var car: CarIntroduction? = null
    var offer: CarOffer? = null
    var clustersAsked = 0
    val pressed = ArrayList<CarPhoneButton>()

    fun link(rules: AapRules = AapRules()): AapLink {
        notes.clear(); offer = null; clustersAsked = 0
        return AapLink(Silence, identity, PhoneDescription("phone", "Android"), Quiet, SessionOptions(), this) { rules }
    }

    override fun onNote(line: String) { notes += line }
    override fun onCar(car: CarIntroduction): CarParts { this.car = car; return this }
    override fun onRunning() = Unit
    override fun onSoundFocus(focus: CarFocus) = Unit
    override fun onEnded(end: LinkEnd) = Unit

    private class Screen : CarScreenListener {
        override fun chooseOffer(offers: List<VideoOffer>, preferred: List<Int>) = 0
        override fun onVideoStart(offer: VideoOffer) = Unit
        override fun onVideoFocus(projected: Boolean) = Unit
        override fun onKeyFrameNeeded() = Unit
    }

    override val screen: CarScreenListener = Screen()
    override fun pickVideoCodec(offers: List<VideoOffer>) = offers.mapNotNull { it.codec }.maxOrNull() ?: VideoCodecKind.H264
    override fun cluster(): CarScreenListener { clustersAsked++; return Screen() }
    override val speakers = object : CarSpeakerListener { override fun onReady(speaker: CarSpeaker) = Unit }
    override val microphone = object : CarMicListener {
        override fun onMicOpened(ok: Boolean) = Unit
        override fun onMicData(data: ByteArray, offset: Int, length: Int, timestampUs: Long) = Unit
    }
    override val controls = object : CarInputListener {
        override fun onTouch(touch: CarTouch) = Unit
        override fun onKeys(keys: List<CarKeyReport>) = Unit
        override fun onTurns(steps: List<Int>) = Unit
        override fun onTouchpad(touch: CarTouch) = Unit
    }
    override val readings = CarReadingsListener { }
    override fun onPhoneButton(button: CarPhoneButton) { pressed += button }
    override val bluetooth = object : CarBluetoothListener {
        override fun onPairingAnswer(alreadyPaired: Boolean, ok: Boolean) = Unit
        override fun onPairingDelayed() = Unit
        override fun onDigits(digits: String) = Unit
    }
    override fun phoneBluetoothAddress(): String? = null
    override fun onOffered(offer: CarOffer) { this.offer = offer }

    private object Quiet : AapLog {
        override fun i(msg: String) = Unit
        override fun w(msg: String, t: Throwable?) = Unit
        override fun e(msg: String, t: Throwable?) = Unit
    }

    private object Silence : Transport {
        override val name = "nothing"
        override val input: InputStream = InputStream.nullInputStream()
        override val output: OutputStream = OutputStream.nullOutputStream()
        override fun close() = Unit
    }

    private companion object {
        val identity = SelfSignedCertificate.generate("phone").let { PhoneIdentity(it.certificate, it.keyPair.private) }
    }
}

private fun service(id: Int) = Service.newBuilder().setId(id)

internal fun screen(id: Int, type: DisplayType = DisplayType.DISPLAY_TYPE_MAIN, display: Int = 0): Service = service(id).setMediaSinkService(
    MediaSinkService.newBuilder().setDisplayType(type).setDisplayId(display).addVideoConfigs(VideoConfiguration.newBuilder().setDensity(160))).build()
internal fun speaker(
    id: Int, stream: AudioStreamType = AudioStreamType.AUDIO_STREAM_MEDIA, codec: MediaCodecType = MediaCodecType.MEDIA_CODEC_AUDIO_PCM,
): Service = service(id).setMediaSinkService(MediaSinkService.newBuilder().setAudioType(stream).setAvailableType(codec)
    .addAudioConfigs(AudioConfiguration.newBuilder().setSamplingRate(48_000).setNumberOfBits(16).setNumberOfChannels(2))).build()
internal fun panel(width: Int, height: Int, secondary: Boolean = false): InputSourceService.TouchScreen =
    InputSourceService.TouchScreen.newBuilder().setWidth(width).setHeight(height).setIsSecondary(secondary).build()
internal fun input(id: Int, display: Int = 0, touch: Boolean = false, panels: List<InputSourceService.TouchScreen> = emptyList(), keys: List<Int> = emptyList()): Service =
    service(id).setInputSourceService(InputSourceService.newBuilder().setDisplayId(display).addAllKeycodesSupported(keys)
        .addAllTouchscreen((if (touch) listOf(panel(800, 480)) else emptyList()) + panels)).build()
internal fun mic(id: Int): Service = service(id).setMediaSourceService(MediaSourceService.getDefaultInstance()).build()
internal fun sensors(id: Int): Service = service(id).setSensorSourceService(SensorSourceService.getDefaultInstance()).build()
internal fun route(id: Int): Service = service(id).setNavigationStatusService(NavigationStatusService.getDefaultInstance()).build()
internal fun playback(id: Int): Service = service(id).setMediaPlaybackService(MediaPlaybackStatusService.getDefaultInstance()).build()
internal fun phoneStatus(id: Int): Service = service(id).setPhoneStatusService(PhoneStatusService.getDefaultInstance()).build()
internal fun bluetooth(id: Int): Service = service(id).setBluetoothService(BluetoothService.newBuilder().setCarAddress("aa:bb:cc:dd:ee:ff")).build()
internal fun wifi(id: Int): Service = service(id).setWifiProjectionService(WifiProjectionService.getDefaultInstance()).build()
internal fun vendor(id: Int): Service = service(id).setVendorExtensionService(VendorExtensionService.getDefaultInstance()).build()
internal fun radio(id: Int): Service = service(id).setRadioService(RadioService.getDefaultInstance()).build()
