package net.prototux.aare.carplay.accessory

import kotlin.random.Random

/**
 * What is said on an [AccessoryLink] until the car's Wi-Fi is known: the car introduces itself and
 * proves what it is, the phone introduces itself and says that it's ready.
 *
 * Cars send their half in different orders, twice, or minutes late. So each message is taken for
 * itself whenever it comes, and only what the phone asks has an order.
 *
 * Like the link it has no thread or clock: [receive] and [tick] are told the time in ms.
 */
internal class AccessorySession(
    private val phone: PhoneAbout,
    private val time: () -> PhoneTime,
    private val habitsOf: (AccessoryIdentity) -> AccessoryHabits,
    private val listener: Listener,
    write: (ByteArray) -> Unit,
    private val random: Random = Random.Default,
    private val place: AccessoryPlace = AccessoryPlace.BLUETOOTH,
    news: PhoneNews = PhoneNews(),
) {
    interface Listener {
        fun onIdentity(car: AccessoryIdentity)
        /** [car]'s chip answered a challenge of another length than its certificate tells. */
        fun onHabits(car: AccessoryIdentity, habits: AccessoryHabits)
        /** The car has proved what it is, and the phone has introduced itself. */
        fun onReady() {}
        /** The network to join. Can come again, and with [onStart] too. */
        fun onWifi(wifi: CarWifi)
        /** The car wants to start. Some never say so and go by the network alone. */
        fun onStart(start: CarStart)
        fun onEnded(why: String)
        fun onNote(line: String)
    }

    private var now = 0L
    private var car: AccessoryIdentity? = null
    private var authenticated = false
    private var hasWifi = false

    /** The lengths still to try, the one tried last, and when to give up on it. */
    private var lengths: List<Int> = emptyList()
    private var tried = 0
    private var nextLengthAt = NEVER
    /** The length it should take, by what worked before or by its certificate. */
    private var expected: Int? = null

    private var greetAgainAt = NEVER
    private var askWifiAgainAt = NEVER
    private var wifiAsks = 0

    private val link = AccessoryLink(write, object : AccessoryLink.Listener {
        override fun onUp() = identify()
        override fun onMessage(message: ControlMessage) = take(message)
        override fun onDown(why: String) = listener.onEnded(why)
    }, random, place)

    /** See [AccessoryLink.open]. */
    fun open(now: Long, patienceMs: Long?) { this.now = now; link.open(now, patienceMs) }

    /** See [AccessoryLink.mark]. */
    fun mark(now: Long) { this.now = now; link.mark(now) }

    fun receive(bytes: ByteArray, offset: Int, length: Int, now: Long) { this.now = now; link.receive(bytes, offset, length, now) }

    /** Does what is due; returns when to come back at the latest. */
    fun tick(now: Long): Long {
        this.now = now
        val linkAt = link.tick(now)
        if (link.isUp) {
            if (now >= nextLengthAt) challenge()
            if (now >= greetAgainAt) { greetAgainAt = NEVER; greet() }
            if (now >= askWifiAgainAt) askWifi()
        }
        return minOf(linkAt, nextLengthAt, minOf(greetAgainAt, askWifiAgainAt))
    }

    fun close() = link.close()

    private val reports = CarReports(news) { id, fill -> say(id, fill = fill) }

    /** There's something new in the phone's news. */
    fun tellNews(now: Long) { this.now = now; if (link.isUp) reports.tell() }

    private fun say(id: Int, mayStayUnconfirmed: Boolean = false, fill: ControlMessage.Builder.() -> Unit = {}) =
        link.send(ControlMessage.of(id, fill), now, mayStayUnconfirmed)

    /** From the start, also when the car started the link over. */
    private fun identify() {
        authenticated = false; hasWifi = false
        reports.forget()
        nextLengthAt = NEVER; greetAgainAt = NEVER; askWifiAgainAt = NEVER
        if (place != AccessoryPlace.SESSION_QUIET) say(Messages.START_IDENTIFICATION)
    }

    private fun take(m: ControlMessage) {
        when (m.id) {
            Messages.IDENTITY -> {
                val identity = AccessoryIdentity(m)
                car = identity
                listener.onNote("the car is $identity")
                listener.onIdentity(identity)
                say(Messages.IDENTITY_ACCEPTED)
                say(Messages.ASK_CERTIFICATE)
            }
            Messages.CERTIFICATE -> onCertificate(m.bytes(0) ?: ByteArray(0))
            Messages.CHALLENGE_ANSWER -> onAnswer(m.bytes(0)?.size ?: 0)
            Messages.WIFI -> CarWifi.of(m)?.let { wifi ->
                hasWifi = true
                greetAgainAt = NEVER; askWifiAgainAt = NEVER
                listener.onNote("the car's Wi-Fi: $wifi")
                listener.onWifi(wifi)
            } ?: listener.onNote("the car named no Wi-Fi")
            Messages.START_SESSION -> {
                val start = CarStart(m)
                greetAgainAt = NEVER; askWifiAgainAt = NEVER
                listener.onNote("the car wants to start: $start")
                start.wifi?.let { if (!hasWifi) { hasWifi = true; listener.onWifi(it) } }
                listener.onStart(start)
            }
            else -> if (place != AccessoryPlace.SESSION_QUIET) reports.take(m)
        }
    }

    // ------------------------------------------------------------------ the car proves what it is

    /**
     * The chip signs a challenge of one length only, and a wrong one is met with silence or the end
     * of the link. The key in the certificate tells which.
     *
     * Its signature isn't checked: this tells the car's maker that it may be used with a phone, and
     * nothing to the phone about who it talks to. The pairing on its network does that.
     */
    private fun onCertificate(certificate: ByteArray) {
        if (authenticated) return
        val byKey = when {
            certificate.contains(EC_KEY) -> EC_LENGTH
            certificate.contains(RSA_KEY) -> RSA_LENGTH
            else -> null
        }
        // What worked before counts for more: one unit takes another length than its key tells, and only inside the session.
        expected = car?.let(habitsOf)?.challengeLength(place) ?: byKey
        val first = expected ?: EC_LENGTH
        lengths = (listOf(first) + listOf(EC_LENGTH, RSA_LENGTH, OLD_LENGTH)).distinct()
        listener.onNote("the car's certificate: ${certificate.size} bytes, ${when (byKey) { EC_LENGTH -> "curve key"; RSA_LENGTH -> "RSA key"; else -> "unknown key" }}")
        challenge()
    }

    private fun challenge() {
        tried = lengths.firstOrNull() ?: run {
            nextLengthAt = NEVER
            return listener.onNote("the car answered no challenge")
        }
        lengths = lengths.drop(1)
        nextLengthAt = now + if (tried == RSA_LENGTH) SLOW_CHIP_MS else CHIP_MS
        say(Messages.CHALLENGE) { bytes(0, random.nextBytes(tried)) }
    }

    private fun onAnswer(size: Int) {
        if (authenticated) return
        authenticated = true
        nextLengthAt = NEVER
        listener.onNote("the car answered a challenge of $tried bytes with $size")
        if (tried != expected) car?.let { listener.onHabits(it, habitsOf(it).with(place, tried)) }
        say(Messages.AUTHENTICATED)
        greet()
        listener.onReady()
        // The session runs: a car that is told again that one is possible gets lost.
        if (place != AccessoryPlace.BLUETOOTH) return
        wifiAsks = 0
        if (car?.keepsWifiToItself == true) listener.onNote("not asking for the car's Wi-Fi: it lists nothing about it") else askWifi()
        // Cars count on this one only once: saying it again made one stop answering.
        say(Messages.AVAILABILITY, mayStayUnconfirmed = true) {
            group(0) { bool(0, false) }
            group(1) { bool(0, true); string(1, phone.bluetoothAddress) }
        }
    }

    // ------------------------------------------------------------------ the phone introduces itself

    private fun greet() {
        fun tell(id: Int, mayStayUnconfirmed: Boolean = false, fill: ControlMessage.Builder.() -> Unit) { if (car?.minds(id) != true) say(id, mayStayUnconfirmed, fill) }
        tell(Messages.WIRELESS_STATUS) { u8(0, 1) }
        tell(Messages.LANGUAGE) { string(0, language()) }
        tell(Messages.DEVICE_NAME) { string(0, phone.name) }
        tell(Messages.TIME) { val t = time(); u64(0, t.seconds); u16(1, t.zoneMinutes); u8(2, t.summerMinutes) }
        tell(Messages.DEVICE_ID) { string(0, phone.id) }
        tell(Messages.TRANSPORTS, mayStayUnconfirmed = true) { string(0, phone.bluetoothAddress) }
    }

    /** The phone's, in the form the car lists it. */
    private fun language(): String {
        val known = car?.languages.orEmpty()
        val plain = phone.language.substringBefore('-')
        return known.firstOrNull { it.equals(phone.language, ignoreCase = true) } ?: known.firstOrNull { it.equals(plain, ignoreCase = true) } ?: phone.language
    }

    /** Some cars answer only after they were greeted twice. */
    private fun askWifi() {
        say(Messages.ASK_WIFI)
        wifiAsks++
        if (wifiAsks > WIFI_ASKS) { greetAgainAt = NEVER; askWifiAgainAt = NEVER; return }
        greetAgainAt = now + GREET_AGAIN_MS
        askWifiAgainAt = greetAgainAt + ASK_AFTER_GREETING_MS
    }

    private companion object {
        const val NEVER = Long.MAX_VALUE
        const val EC_LENGTH = 32
        const val RSA_LENGTH = 20
        const val OLD_LENGTH = 16
        const val CHIP_MS = 3000L
        const val SLOW_CHIP_MS = 6000L
        const val GREET_AGAIN_MS = 1500L
        const val ASK_AFTER_GREETING_MS = 1300L
        const val WIFI_ASKS = 4

        /** The object identifiers of the two kinds of key. */
        val EC_KEY = byteArrayOf(0x06, 0x07, 0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x02, 0x01)
        val RSA_KEY = byteArrayOf(0x06, 0x09, 0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x01)

        fun ByteArray.contains(part: ByteArray): Boolean = (0..size - part.size).any { at -> part.indices.all { this[at + it] == part[it] } }
    }
}
