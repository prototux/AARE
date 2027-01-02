package net.prototux.aare.carplay.pairing

import java.security.SecureRandom
import java.util.UUID
import net.prototux.aare.carplay.crypto.Agreement
import net.prototux.aare.carplay.crypto.PasswordProof
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.Signatures
import net.prototux.aare.carplay.crypto.derive

/** Who this phone is to every car: made once, and kept. [secret] must not leave the app. */
class PhoneIdentity(val id: String, val secret: ByteArray) {
    internal val publicKey: ByteArray by lazy { Signatures.publicKey(secret) }

    companion object {
        fun new(random: SecureRandom = SecureRandom()) = PhoneIdentity(UUID.randomUUID().toString().uppercase(), Signatures.newSecret(random))
    }
}

/** A car this phone was paired with: what it is called, and the key it signs with. */
class PairedCar(val id: String, val publicKey: ByteArray)

/** What to do after an answer of the car. */
internal sealed interface Step<out T> {
    /** Send this next. */
    class Send(val body: ByteArray) : Step<Nothing>
    class Done<T>(val result: T) : Step<T>
    /** It can't go on. [forget]: the car doesn't know this phone (any more), so it has to be paired again. [waitSeconds]: not before that. */
    class Failed(val why: String, val forget: Boolean = false, val waitSeconds: Int = 0) : Step<Nothing>
}

/** What both pairings have in common: numbered steps, and the car's way to say no. */
internal abstract class Exchange<T> {
    private var step = 1

    /** The first message. */
    abstract fun start(): ByteArray

    /** The car's answer to the last one, and what comes next. */
    fun answer(body: ByteArray): Step<T> {
        val items = Items.decode(body) ?: return Step.Failed("the car's answer is cut off")
        items.number(Items.ERROR)?.let { error ->
            return Step.Failed("the car said no: ${ERRORS[error] ?: "error $error"}", forget = error == AUTHENTICATION, waitSeconds = waitOf(items[Items.WAIT]))
        }
        val got = items.number(Items.STEP)
        if (got != step + 1) return Step.Failed("the car answered step ${step + 1} with $got")
        step += 2
        return next(got, items)
    }

    protected abstract fun next(step: Int, items: Items): Step<T>

    protected fun numbered(step: Int) = Items.STEP to byteArrayOf(step.toByte())

    /** Seconds, little endian, in as many bytes as the car likes. */
    private fun waitOf(b: ByteArray?): Int = b.orEmpty().take(4).foldIndexed(0L) { i, sum, x -> sum or ((x.toLong() and 0xFF) shl (8 * i)) }.coerceIn(0, 3600).toInt()
    private fun ByteArray?.orEmpty() = this ?: ByteArray(0)

    private companion object {
        const val AUTHENTICATION = 2
        val ERRORS = mapOf(1 to "unknown", AUTHENTICATION to "it doesn't accept who we are", 3 to "too soon, it wants us to wait", 4 to "it has no room for another phone",
            5 to "too many tries", 6 to "it can't pair now", 7 to "it is busy")
    }
}

/** The first time with a car: each gets the other's lasting key. */
internal class PairSetup(private val phone: PhoneIdentity, private val password: PasswordProof = PasswordProof(USER, PIN)) : Exchange<PairedCar>() {
    override fun start() = Items(Items.METHOD to byteArrayOf(0), numbered(1)).encode()

    override fun next(step: Int, items: Items): Step<PairedCar> = when (step) {
        2 -> prove(items)
        4 -> introduce(items)
        else -> meet(items)
    }

    private fun prove(items: Items): Step<PairedCar> {
        val salt = items[Items.SALT]
        val key = items[Items.PUBLIC_KEY]
        if (salt == null || key == null || !password.answer(salt, key)) return Step.Failed("the car's key can't be used")
        return Step.Send(Items(numbered(3), Items.PUBLIC_KEY to password.publicKey, Items.PROOF to password.proof).encode())
    }

    private fun introduce(items: Items): Step<PairedCar> {
        if (items[Items.PROOF]?.let(password::carKnows) != true) return Step.Failed("the car doesn't know the pairing code")
        val id = phone.id.toByteArray()
        val signature = Signatures.sign(phone.secret, derive(password.key, "Pair-Setup-Controller-Sign-Salt", "Pair-Setup-Controller-Sign-Info") + id + phone.publicKey)
        val inner = Items(Items.IDENTIFIER to id, Items.PUBLIC_KEY to phone.publicKey, Items.SIGNATURE to signature).encode()
        return Step.Send(Items(numbered(5), Items.ENCRYPTED to box().seal(SealedBox.nonce("PS-Msg05"), inner)).encode())
    }

    private fun meet(items: Items): Step<PairedCar> {
        val inner = items[Items.ENCRYPTED]?.let { box().open(SealedBox.nonce("PS-Msg06"), it) }?.let(Items::decode)
        val id = inner?.get(Items.IDENTIFIER)
        val key = inner?.get(Items.PUBLIC_KEY)
        val signature = inner?.get(Items.SIGNATURE)
        if (id == null || key == null || signature == null) return Step.Failed("the car didn't say who it is")
        val signed = derive(password.key, "Pair-Setup-Accessory-Sign-Salt", "Pair-Setup-Accessory-Sign-Info") + id + key
        if (!Signatures.valid(signature, key, signed)) return Step.Failed("the car's signature is wrong")
        return Step.Done(PairedCar(String(id), key))
    }

    private fun box() = SealedBox.of(derive(password.key, "Pair-Setup-Encrypt-Salt", "Pair-Setup-Encrypt-Info"))

    private companion object {
        const val USER = "Pair-Setup"
        /** The same for every car: nothing is shown or typed. */
        const val PIN = "3939"
    }
}

/** Every other time: both show that they are who they were. The result is the secret that all of the connection's keys come from. */
internal class PairVerify(private val phone: PhoneIdentity, private val car: PairedCar, private val ours: Agreement = Agreement(SecureRandom())) : Exchange<ByteArray>() {
    private lateinit var shared: ByteArray

    override fun start() = Items(numbered(1), Items.PUBLIC_KEY to ours.publicKey).encode()

    override fun next(step: Int, items: Items): Step<ByteArray> = if (step == 2) recognize(items) else Step.Done(shared)

    private fun recognize(items: Items): Step<ByteArray> {
        val theirs = items[Items.PUBLIC_KEY]
        shared = theirs?.let(ours::sharedWith) ?: return Step.Failed("the car's key can't be used")
        val box = SealedBox.of(derive(shared, "Pair-Verify-Encrypt-Salt", "Pair-Verify-Encrypt-Info"))
        val inner = items[Items.ENCRYPTED]?.let { box.open(SealedBox.nonce("PV-Msg02"), it) }?.let(Items::decode)
        val id = inner?.get(Items.IDENTIFIER)
        val signature = inner?.get(Items.SIGNATURE)
        if (id == null || signature == null) return Step.Failed("the car didn't say who it is")
        // Another car with the same address, or this one after a reset: what we know of it is of no use.
        if (String(id) != car.id || !Signatures.valid(signature, car.publicKey, theirs + id + ours.publicKey))
            return Step.Failed("it isn't the car we were paired with", forget = true)
        val me = phone.id.toByteArray()
        val answer = Items(Items.IDENTIFIER to me, Items.SIGNATURE to Signatures.sign(phone.secret, ours.publicKey + me + theirs)).encode()
        return Step.Send(Items(numbered(3), Items.ENCRYPTED to box.seal(SealedBox.nonce("PV-Msg03"), answer)).encode())
    }
}
