package net.prototux.aare.carplay.session

import net.prototux.aare.carplay.input.InputDevice
import net.prototux.aare.carplay.input.InputEvent
import net.prototux.aare.carplay.pairing.PairedCar
import net.prototux.aare.carplay.sound.CarFormat
import net.prototux.aare.carplay.sound.MicPackets
import net.prototux.aare.carplay.sound.SoundPackets
import net.prototux.aare.carplay.sound.SoundUse
import net.prototux.aare.carplay.video.VideoMessages
import net.prototux.aare.link.LinkStage

/** What one kind of car turned out to want. The defaults fit most. */
data class SessionHabits(
    /** It ends the session when it's told twice to begin: the sound is opened first, then it's told once. */
    val beginsOnce: Boolean = false,
    /** Its controls work without being asked to, and it leaves when it is. */
    val controlsAreOn: Boolean = false,
    /** False when it dropped the whole session over its microphone before: it isn't asked again. */
    val microphone: Boolean = true,
    /** The same for its instrument cluster's screen. */
    val cluster: Boolean = true,
    val accessory: AccessoryStart = AccessoryStart.CAR,
)

/** A sound stream the car opened. */
internal class SoundStream(val use: SoundUse, val number: Long, val format: CarFormat, val ports: SessionSetup.SoundPorts, val packets: SoundPackets)

internal class SessionEnd(
    val why: String,
    /** How far it had come. */
    val during: LinkStage = LinkStage.ANSWERING,
    val carSaidGoodbye: Boolean = false,
    /** The phone ended it. */
    val wanted: Boolean = false,
    /** Trying again sooner would only make it worse. */
    val waitSeconds: Int = 0,
    /** Just after the car was asked for its cluster's screen: the likely reason. */
    val overCluster: Boolean = false,
)

/** What a [CarPlaySession] needs opened. It mustn't be held up, so connect on another thread. */
internal interface SessionOpener {
    /** Connect to the car's [eventPort], then call [CarPlaySession.eventsOpen]. To [keepAlivePort] a few bytes must go every 5 s (UDP). */
    fun openEvents(eventPort: Int, keepAlivePort: Int?)
    /** Connect to [port] for the picture, then call [CarPlaySession.screenOpen]. Nothing is drawn before [SessionListener.onRunning]. */
    fun openScreen(display: CarDisplay, port: Int, messages: VideoMessages)
    /** [CarPlaySession.openSound] worked: the car takes packets from now on. */
    fun openSound(stream: SoundStream)
    fun closeSound(use: SoundUse)
    /** A port where the phone can hear the car's microphone, null when there's no way to have one. */
    fun microphonePort(): Int?
    /** The car sends its microphone's sound to that port from now on. The phone's own in that stream must come from there too. */
    fun openMicrophone(packets: MicPackets)
    fun closeMicrophone()
}

/** What happens in a [CarPlaySession]. It mustn't be held up. */
internal interface SessionListener {
    /** The car is a new one, or had forgotten the phone: keep it in place of what was known. */
    fun onPaired(car: PairedCar)
    fun onCar(car: CarInfo, controls: List<InputDevice>, cluster: CarDisplay?)
    fun onRunning()

    /** The phone's picture is shown, or the car's own screen. Keep the connection for it alive either way. */
    fun onScreenOwner(phone: Boolean)
    /** Main sound: when it's the car's, music has to pause. [forNow]: the car gives it back by itself. */
    fun onSoundOwner(phone: Boolean, forNow: Boolean)
    /** The next picture must be a whole one, with its configuration ahead. */
    fun onKeyFrameNeeded(cluster: Boolean)
    /** The car shows the cluster's picture, or stopped. Said at any time, also before there is one. */
    fun onClusterShown(on: Boolean)
    /** [CarPlaySession.openSound] didn't work: the car has no format for it, or refused. */
    fun onNoSound(use: SoundUse, why: String)
    /** The stream for [use] is closed for now, as the car needs it for something else. Asked for again, it opens once that is over. */
    fun onSoundPaused(use: SoundUse)
    /** [CarPlaySession.openMicrophone] didn't work. */
    fun onNoMicrophone(why: String)

    fun onInput(event: InputEvent)
    fun onVoiceButton()
    /** The driver chose the phone on the car's own screen, perhaps an app: "maps:". */
    fun onShowPhone(address: String?)
    fun onNight(on: Boolean)
    fun onLimited(on: Boolean)

    /** Once, and nothing after it. */
    fun onEnded(end: SessionEnd)
    fun onNote(line: String)
}
