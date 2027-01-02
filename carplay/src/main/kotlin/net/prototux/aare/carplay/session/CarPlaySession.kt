package net.prototux.aare.carplay.session

import java.io.IOException
import java.security.SecureRandom
import net.prototux.aare.carplay.input.InputDevice
import net.prototux.aare.carplay.input.InputEvent
import net.prototux.aare.carplay.input.ReportDescriptor
import net.prototux.aare.carplay.pairing.Exchange
import net.prototux.aare.carplay.pairing.PairSetup
import net.prototux.aare.carplay.pairing.PairVerify
import net.prototux.aare.carplay.pairing.PairedCar
import net.prototux.aare.carplay.pairing.PhoneIdentity
import net.prototux.aare.carplay.pairing.Step
import net.prototux.aare.carplay.sound.CarFormat
import net.prototux.aare.carplay.sound.MicPackets
import net.prototux.aare.carplay.sound.SoundPackets
import net.prototux.aare.carplay.sound.SoundUse
import net.prototux.aare.carplay.video.VideoMessages
import net.prototux.aare.link.LinkStage

/**
 * One session with a car on its Wi-Fi, from the first byte to the last: pairing, what the car has, its
 * screen, then whatever either side asks for. For cars that encrypt; older ones aren't known here.
 *
 * It opens no connection and has no thread or clock. What it needs opened it says to the [opener],
 * and it's told what arrives and what time it is, in ms. One thread at a time.
 */
internal class CarPlaySession(
    private val phone: PhoneDescription,
    private val identity: PhoneIdentity,
    /** The car at this address as it was last time, if it was. */
    known: PairedCar?,
    /** The key the car named over Bluetooth: the one that answers here must have it, or it's another. */
    private val expectedKey: ByteArray?,
    private val features: List<String>,
    private val clockPort: Int,
    private var habits: SessionHabits,
    /** Null for a phone that can't go on with the accessory link in here. */
    private val accessoryMemory: AccessoryMemory?,
    private val opener: SessionOpener,
    private val listener: SessionListener,
    writeControl: (ByteArray) -> Unit,
    writeEvents: (ByteArray) -> Unit,
    private val random: SecureRandom = SecureRandom(),
    /** The car is from before cars paired, as far as it said. One that is known, or named its key, is never spoken to without. */
    isOld: Boolean = false,
) {
    private val control = Conversation(phone.senderVersion, writeControl)
    private val events = Conversation(phone.senderVersion, writeEvents)
    private var paired = known?.takeIf { expectedKey == null || it.publicKey.contentEquals(expectedKey) }
    /** What the pairing gave; null for an old car. */
    private var secret: ByteArray? = null
    private var pairs = !isOld || paired != null || expectedKey != null
    private lateinit var car: CarInfo
    private var controls: Map<String, InputDevice> = emptyMap()
    private val ownership = Ownership()
    private class OpenSound(val number: Long, val type: Int)
    private val sounds = HashMap<SoundUse, OpenSound>()
    /** Wanted, but the microphone has the car's main stream. */
    private var musicWaits = false

    private var now = 0L
    private var infoAsks = 0
    private var askInfoAt = NEVER
    private var statusAt = NEVER
    private var keyFrameAgainAt = NEVER
    private var screenTakenAt = 0L
    private var endsAt = NEVER
    private var accessory: AccessoryInside? = null
    private var enabled: List<String> = emptyList()
    /** The instrument cluster's screen, when the car has one and lets the phone draw on it. */
    private var cluster: CarDisplay? = null
    private var openClusterAt = NEVER
    private var clusterAskedAt: Long? = null
    /** When to tell once more whose screen and sound it is. */
    private val tellAgainAt = ArrayDeque<Long>()

    var stage = LinkStage.ANSWERING
        private set

    // ------------------------------------------------------------------ what happens outside

    fun open(now: Long) {
        this.now = now
        if (!pairs) { listener.onNote("an old car: nothing is encrypted"); return setUp() }
        paired?.let(::verify) ?: pair()
    }

    fun control(bytes: ByteArray, offset: Int, length: Int, now: Long) = receive(control, bytes, offset, length, now)
    fun events(bytes: ByteArray, offset: Int, length: Int, now: Long) = receive(events, bytes, offset, length, now)

    private fun receive(from: Conversation, bytes: ByteArray, offset: Int, length: Int, now: Long) {
        this.now = now
        if (stage == LinkStage.ENDED) return
        try { from.receive(bytes, offset, length) { if (stage != LinkStage.ENDED) asked(from, it) } } catch (e: IOException) { end(e.message.orEmpty()) }
    }

    /** One of the connections is gone. */
    fun lost(why: String) = end(why)

    /** Does what is due; returns when to come back at the latest. */
    fun tick(now: Long): Long {
        this.now = now
        if (stage == LinkStage.ENDED) return NEVER
        if (now >= endsAt) end("closed", wanted = true)
        control.overdue(now)?.let { end("the car didn't answer $it") }
        // There it's the car that asks. Not every one answers what the phone says in between.
        events.overdue(now)?.let { listener.onNote("the car didn't answer $it among its own requests") }
        if (stage == LinkStage.ENDED) return NEVER
        // Nothing comes after the goodbye, however long the car takes to answer it.
        if (endsAt != NEVER) return minOf(endsAt, control.nextDue, events.nextDue)
        if (now >= askInfoAt) { askInfoAt = NEVER; askInfo() }
        if (now >= keyFrameAgainAt) { keyFrameAgainAt = NEVER; listener.onKeyFrameNeeded(cluster = false) }
        // Cars take a silent phone for one that left. The next one only after the answer to this.
        if (now >= statusAt) { statusAt = NEVER; control.ask("POST /feedback", now) { statusAt = this.now + STATUS_EVERY_MS } }
        if (now >= openClusterAt) { openClusterAt = NEVER; cluster?.let(::openCluster) }
        if (tellAgainAt.firstOrNull()?.let { now >= it } == true) { tellAgainAt.removeFirst(); tellOwners("again") }
        val accessoryAt = accessory?.tick(now) ?: NEVER
        return minOf(minOf(askInfoAt, keyFrameAgainAt, statusAt), minOf(endsAt, control.nextDue, events.nextDue), minOf(accessoryAt, tellAgainAt.firstOrNull() ?: NEVER, openClusterAt))
    }

    // ------------------------------------------------------------------ pairing

    private fun pair() = exchange(PairSetup(identity), "/pair-setup", 30_000) { new ->
        if (expectedKey != null && !new.publicKey.contentEquals(expectedKey)) return@exchange end("another car answered than the one on Bluetooth")
        paired = new
        listener.onPaired(new)
        verify(new)
    }

    private fun verify(car: PairedCar) = exchange(PairVerify(identity, car), "/pair-verify", 10_000, listOf("X-Apple-PD" to "1")) {
        secret = it
        control.encrypt(SecureFrames.control(it))
        events.encrypt(SecureFrames.events(it))
        setUp()
    }

    private fun <T> exchange(exchange: Exchange<T>, path: String, patienceMs: Long, headers: List<Pair<String, String>> = emptyList(), done: (T) -> Unit) {
        val until = now + patienceMs
        fun send(body: ByteArray) {
            control.ask("POST $path", now, body, "application/pairing+tlv8", listOf("X-Apple-HKP" to "2") + headers, until - now) { answer ->
                if (stage == LinkStage.ANSWERING) stage = LinkStage.SECURING
                if (answer.status != 200) return@ask end("the car answered $path with ${answer.status}", waitSeconds = WAIT_AFTER_REFUSAL)
                when (val step = exchange.answer(answer.body)) {
                    is Step.Send -> send(step.body)
                    is Step.Done -> done(step.result)
                    is Step.Failed -> if (step.forget && exchange is PairVerify) { listener.onNote("${step.why}: pairing again"); paired = null; pair() }
                        else end(step.why, waitSeconds = step.waitSeconds)
                }
            }
        }
        send(exchange.start())
    }

    // ------------------------------------------------------------------ the way to the first picture

    private fun setUp() {
        if (pairs) stage = LinkStage.INTRODUCING
        control.ask("SETUP /setup", now, SessionSetup.session(phone, clockPort, features, pairs)) { answer ->
            if (!pairs && answer.status == MUST_PAIR) { listener.onNote("it wants to be paired after all"); pairs = true; return@ask pair() }
            stage = LinkStage.INTRODUCING
            val session = answer.content("the session")?.let(SessionSetup::session) ?: return@ask end("the car opened no session: ${answer.line}")
            listener.onNote("session open, both can: ${session.features.ifEmpty { listOf("nothing special") }.joinToString()}")
            enabled = session.features
            opener.openEvents(session.eventPort, session.keepAlivePort)
        }
    }

    fun eventsOpen(now: Long) { this.now = now; if (stage == LinkStage.INTRODUCING) askInfo() }

    private fun askInfo() {
        infoAsks++
        control.ask("GET /info", now) { answer ->
            val info = answer.content("what it has")?.let(CarInfo::of)
            val screen = info?.screen
            when {
                screen != null -> introduced(info, screen)
                // Some know their screens only a moment after the session is open.
                infoAsks < MOST_INFO_ASKS -> askInfoAt = now + INFO_AGAIN_MS
                else -> end("the car named no screen")
            }
        }
    }

    private fun introduced(info: CarInfo, screen: CarDisplay) {
        car = info
        habits = habits.of(info)
        stage = LinkStage.OPENING
        openAccessory()
        controls = info.inputs.mapNotNull { input ->
            val descriptor = ReportDescriptor.parse(input.descriptor)
            if (descriptor == null) listener.onNote("the car's control \"${input.name}\" can't be understood")
            descriptor?.let { input.id.toString() to InputDevice(it, screen.width, screen.height) }
        }.toMap()
        cluster = info.cluster?.takeIf { CLUSTER_SCREEN in enabled && habits.cluster && !habits.beginsOnce }
        listener.onCar(info, controls.values.toList(), cluster)
        tellOwners("start") { openScreen(screen) }
    }

    private fun openScreen(screen: CarDisplay) {
        val stream = SessionSetup.newStream(random)
        control.ask("SETUP /", now, SessionSetup.screen(screen, stream)) { answer ->
            val port = answer.content("its screen")?.let { SessionSetup.screenPort(screen, it) } ?: return@ask end("the car refused its screen: ${answer.line}")
            accessory?.screenIsSetUp(now)
            opener.openScreen(screen, port, pictures(stream))
        }
    }

    private fun pictures(stream: Long) = secret?.let { VideoMessages.encrypted(it, stream) } ?: VideoMessages.old(stream)

    /** A while after the main screen, so that a car that can't take it is found out. The session goes on without. */
    private fun openCluster(screen: CarDisplay) {
        val stream = SessionSetup.newStream(random)
        clusterAskedAt = now
        control.ask("SETUP /", now, SessionSetup.screen(screen, stream)) { answer ->
            val port = answer.content("its cluster")?.let { SessionSetup.screenPort(screen, it) } ?: return@ask listener.onNote("the car refused its cluster: ${answer.line}")
            control.ask("RECORD /", now) { opener.openScreen(screen, port, pictures(stream)) }
        }
    }

    fun screenOpen(now: Long) {
        this.now = now
        if (stage != LinkStage.OPENING) return
        if (habits.beginsOnce) openSound(SoundUse.MUSIC, ::begin) else begin(null)
    }

    private fun begin(music: SoundStream?) = control.ask("RECORD /", now) { answer ->
        if (answer.status != 200) return@ask end("the car didn't begin: ${answer.line}")
        stage = LinkStage.RUNNING
        statusAt = now + STATUS_EVERY_MS
        if (!habits.controlsAreOn) for (input in car.inputs) events.ask("POST /command", now, PhoneCommand.listenTo(input))
        if (cluster != null) openClusterAt = now + CLUSTER_AFTER_MS
        listener.onRunning()
        music?.let(opener::openSound)
    }

    // ------------------------------------------------------------------ sound

    /** Opens a stream for [use]; the listener hears how it went. */
    fun openSound(use: SoundUse, now: Long) {
        this.now = now
        if (stage != LinkStage.RUNNING || use in sounds) return
        if (use == SoundUse.MUSIC && SoundUse.ASSISTANT in sounds) { musicWaits = true; return }
        openSound(use) { stream -> if (stream != null) beginSound(stream) { opener.openSound(stream) } }
    }

    /** [then] only if it wasn't closed again meanwhile. */
    private fun beginSound(stream: SoundStream, then: () -> Unit) {
        fun goOn() { if (sounds[stream.use]?.number == stream.number) then() }
        if (habits.beginsOnce) return goOn()
        control.ask("RECORD /", now) {
            if (it.status != 200) listener.onNote("the car didn't begin the sound: ${it.line}")
            goOn()
        }
    }

    private fun openSound(use: SoundUse, then: (SoundStream?) -> Unit) {
        val format = car.sound.output(use)
        if (format == null) { listener.onNoSound(use, "the car takes none for it that the phone can make"); return then(null) }
        setUpSound(use, format, null) { stream, answer ->
            if (stream == null) listener.onNoSound(use, "the car refused: ${answer.line}")
            then(stream)
        }
    }

    private fun setUpSound(use: SoundUse, format: CarFormat, microphonePort: Int?, then: (SoundStream?, TextMessage) -> Unit) {
        val number = SessionSetup.newStream(random)
        sounds[use] = OpenSound(number, format.stream)
        control.ask("SETUP /", now, SessionSetup.sound(car.sound, use, format, number, microphonePort)) { answer ->
            val ports = answer.content("its sound")?.let { SessionSetup.soundPorts(format.stream, it) }
            if (ports == null && sounds[use]?.number == number) sounds -= use
            then(ports?.let { SoundStream(use, number, format, it, SoundPackets(format, secret?.let { s -> SoundPackets.key(s, number) })) }, answer)
        }
    }

    fun closeSound(use: SoundUse, now: Long) {
        this.now = now
        if (stage != LinkStage.RUNNING) return
        if (use == SoundUse.MUSIC) musicWaits = false
        val stream = sounds.remove(use) ?: return
        opener.closeSound(use)
        control.ask("TEARDOWN /", now, SessionSetup.end(use, stream.type, car.sound, stream.number))
    }

    /**
     * The car has one main stream, and its microphone belongs to that: music makes way until
     * [closeMicrophone]. The phone has to play something in it too, or the car doesn't listen.
     */
    fun openMicrophone(now: Long) {
        this.now = now
        if (stage != LinkStage.RUNNING || SoundUse.ASSISTANT in sounds) return
        val format = car.sound.input(SoundUse.ASSISTANT) ?: return listener.onNoMicrophone("it has none the phone understands")
        val port = opener.microphonePort() ?: return listener.onNoMicrophone("the phone has no way to hear it")
        phoneDoes(Activity.SPEECH, true, now)
        // Refused by some while music is open.
        if (SoundUse.MUSIC in sounds) { closeSound(SoundUse.MUSIC, now); musicWaits = true; listener.onSoundPaused(SoundUse.MUSIC) }
        setUpSound(SoundUse.ASSISTANT, format, port) { stream, answer ->
            if (stream == null) { listener.onNoMicrophone("the car refused: ${answer.line}"); return@setUpSound closeMicrophone(this.now) }
            beginSound(stream) {
                opener.openMicrophone(MicPackets(secret?.let { MicPackets.key(it, stream.number) }))
                opener.openSound(stream)
            }
        }
    }

    fun closeMicrophone(now: Long) {
        closeSound(SoundUse.ASSISTANT, now)
        opener.closeMicrophone()
        phoneDoes(Activity.SPEECH, false, now)
        if (musicWaits) { musicWaits = false; openSound(SoundUse.MUSIC, now) }
    }

    // ------------------------------------------------------------------ whose screen and sound it is

    fun takeScreen(now: Long) = takeBack(Resource.SCREEN, now)

    /** Music was started on the phone while the car had the sound. */
    fun takeSound(now: Long) = takeBack(Resource.SOUND, now)

    /** The user wants the car's own screen. The car takes it then, in its own time. */
    fun showCar(now: Long) { this.now = now; if (stage == LinkStage.RUNNING) control.ask("POST /command", now, PhoneCommand.showCar()) }

    /** One of the phone's apps started or stopped speaking, calling or guiding. */
    fun phoneDoes(activity: Activity, active: Boolean, now: Long) {
        this.now = now
        if (ownership.phoneDoes(activity, active) && stage == LinkStage.RUNNING) tellOwners(activity.name.lowercase())
    }

    /** The car's music makes way for a prompt, or comes back. */
    fun lowerMusic(lower: Boolean, now: Long) {
        this.now = now
        if (stage == LinkStage.RUNNING) control.ask("POST /command", now, if (lower) PhoneCommand.lowerMusic() else PhoneCommand.restoreMusic())
    }

    private fun takeBack(what: Resource, now: Long) {
        this.now = now
        if (stage != LinkStage.RUNNING || ownership.owner(what) == Owner.PHONE) return
        following { ownership.backToPhone(what); tellOwners("the user's wish") }
    }

    private fun tellOwners(reason: String, then: () -> Unit = {}) = control.ask("POST /command", now, PhoneCommand.modes(ownership, reason)) { then() }

    /** Runs [change], then tells the listener what is someone else's now. */
    private fun following(change: () -> Unit) {
        val (screen, sound) = ownership.owner(Resource.SCREEN) to ownership.owner(Resource.SOUND)
        change()
        ownership.owner(Resource.SCREEN).let { owner ->
            if (owner == screen) return@let
            if (owner == Owner.CAR) { screenTakenAt = now; keyFrameAgainAt = NEVER }
            listener.onScreenOwner(owner == Owner.PHONE)
            if (owner == Owner.PHONE) wholePicture()
        }
        ownership.owner(Resource.SOUND).let { if (it != sound) listener.onSoundOwner(it == Owner.PHONE, ownership.borrowed(Resource.SOUND)) }
    }

    /** And once more a moment later: a car that just changed its screen may miss the first. */
    private fun wholePicture() {
        listener.onKeyFrameNeeded(cluster = false)
        keyFrameAgainAt = now + KEY_FRAME_AGAIN_MS
    }

    // ------------------------------------------------------------------ the accessory link, once more

    private fun openAccessory() {
        val memory = accessoryMemory ?: return
        accessory = AccessoryInside(memory, habits.accessory, onReady = ::accessoryIsReady, listener::onNote,
            write = { control.ask("POST /command", now, PhoneCommand.accessory(it)) }).also { it.open(now) }
    }

    /** What plays or where the phone guides has changed. */
    fun tellNews(now: Long) { this.now = now; if (stage != LinkStage.ENDED) accessory?.tellNews(now) }

    /** The cars that leave without the link count the phone as there only when it also says again what it has. */
    private fun accessoryIsReady() {
        if (habits.accessory != AccessoryStart.PHONE) return
        tellAgainAt.clear()
        TELL_AGAIN_MS.forEach { tellAgainAt += now + it }
    }

    // ------------------------------------------------------------------ what the car asks

    private fun asked(on: Conversation, request: TextMessage) {
        if (request.method == "TEARDOWN") { on.send(request.answer()); return end("the car ended the session", carSaidGoodbye = true) }
        val command = CarCommand.of(request)
        if (command is CarCommand.ChangeModes) return following {
            ownership.carAsks(command.params)
            // An empty answer isn't enough here.
            on.send(request.answer(mapOf("status" to 0, "params" to ownership.state())))
        }
        // Answered first: some cars close the connection after three that weren't.
        on.send(request.answer())
        when (command) {
            is CarCommand.KeyFrame -> listener.onKeyFrameNeeded(cluster = command.display != null && command.display == car.cluster?.id?.toString())
            is CarCommand.Input -> input(command)
            is CarCommand.ShowPhone -> { takeBack(Resource.SCREEN, now); listener.onShowPhone(command.address) }
            // Before and after the press itself there's another one each.
            is CarCommand.ShowSecond -> if (command.display == null || command.display == cluster?.id?.toString()) listener.onClusterShown(command.on)
            is CarCommand.Voice -> if (command.action == PRESSED) listener.onVoiceButton()
            is CarCommand.Night -> listener.onNight(command.on)
            is CarCommand.Limited -> listener.onLimited(command.on)
            is CarCommand.Accessory -> accessory?.receive(command.bytes, now)
            is CarCommand.Other -> listener.onNote("the car asked for \"${command.name}\", which does nothing here")
            is CarCommand.ChangeModes -> {}
        }
    }

    private fun input(command: CarCommand.Input) {
        val happened = controls[command.device]?.take(command.report) ?: return
        // Some give the screen back without a word. A touch on it tells, but not one that was on its way.
        if (happened.any { it is InputEvent.Touch } && now - screenTakenAt > TOUCH_TELLS_AFTER_MS) takeBack(Resource.SCREEN, now)
        happened.forEach(listener::onInput)
    }

    // ------------------------------------------------------------------ the end

    /** Ends it in order, which takes a moment: one car crashed when the phone only left. */
    fun close(now: Long) {
        this.now = now
        if (stage != LinkStage.RUNNING) return end("closed", wanted = true)
        if (endsAt != NEVER) return
        endsAt = now + GOODBYE_MS
        ownership.allToCar()
        tellOwners("end") { control.ask("TEARDOWN /", this.now) { end("closed", wanted = true) } }
    }

    private fun end(why: String, carSaidGoodbye: Boolean = false, wanted: Boolean = false, waitSeconds: Int = 0) {
        if (stage == LinkStage.ENDED) return
        val during = stage
        stage = LinkStage.ENDED
        listener.onEnded(SessionEnd(why, during, carSaidGoodbye, wanted, waitSeconds, overCluster = !wanted && clusterAskedAt?.let { now - it < SOON_MS } == true))
    }

    /** What the car answered about [what], null when it said no or nothing readable. */
    private fun TextMessage.content(what: String): Dict? {
        val content = if (status == 200) PropertyList.decode(body) else null
        // The shape without the values, which can name the car's owner.
        listener.onNote("the car on $what: ${content?.shape() ?: line}")
        return content
    }

    private companion object {
        const val NEVER = Long.MAX_VALUE
        const val CLUSTER_AFTER_MS = 2_000L
        /** As long as a car gets to answer, and a bit. */
        const val SOON_MS = 12_000L
        const val MOST_INFO_ASKS = 4
        const val INFO_AGAIN_MS = 500L
        const val STATUS_EVERY_MS = 1000L
        const val KEY_FRAME_AGAIN_MS = 1000L
        const val TOUCH_TELLS_AFTER_MS = 1000L
        const val GOODBYE_MS = 800L
        /** One car always refuses its first connection, and hurrying doesn't help. */
        const val WAIT_AFTER_REFUSAL = 5
        const val PRESSED = 2
        const val MUST_PAIR = 403
        val TELL_AGAIN_MS = longArrayOf(1_500, 4_000, 12_000, 30_000)
    }
}
