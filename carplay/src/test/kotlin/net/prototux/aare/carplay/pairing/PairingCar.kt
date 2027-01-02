package net.prototux.aare.carplay.pairing

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import net.prototux.aare.carplay.crypto.Agreement
import net.prototux.aare.carplay.crypto.SealedBox
import net.prototux.aare.carplay.crypto.Signatures
import net.prototux.aare.carplay.crypto.derive
import org.bouncycastle.crypto.agreement.srp.SRP6StandardGroups

/** The car's side of both pairings, written from the description and not from the phone's code. */
internal class PairingCar(val id: String = "AA:BB:CC:%06X".format(SecureRandom().nextInt(0xFFFFFF)), private val pin: String = "3939", private val liesAboutProof: Boolean = false) {
    private val random = SecureRandom()
    private val secret = Signatures.newSecret(random)
    val publicKey = Signatures.publicKey(secret)
    /** The phones it knows, by their name. */
    val phones = HashMap<String, ByteArray>()
    lateinit var shared: ByteArray

    private val n = SRP6StandardGroups.rfc5054_3072.n
    private val g = BigInteger.valueOf(5)
    private val salt = ByteArray(16).also(random::nextBytes)
    private val v = g.modPow(BigInteger(1, sha(salt, sha("Pair-Setup:$pin".toByteArray()))), n)
    private val b = BigInteger(256, random)
    private val bigB = BigInteger(1, sha(pad(n), pad(g))).multiply(v).add(g.modPow(b, n)).mod(n)
    private lateinit var k: ByteArray

    fun setup(ask: ByteArray): ByteArray {
        val items = Items.decode(ask)!!
        return when (items.number(Items.STEP)) {
            1 -> Items(step(2), Items.SALT to salt, Items.PUBLIC_KEY to pad(bigB))
            3 -> {
                val a = BigInteger(1, items[Items.PUBLIC_KEY]!!)
                val u = BigInteger(1, sha(pad(a), pad(bigB)))
                k = sha(pad(a.multiply(v.modPow(u, n)).modPow(b, n)))
                val mixed = BigInteger(1, sha(pad(n))).xor(BigInteger(1, sha(byteArrayOf(5)))).let { pad(it, 64) }
                val expected = sha(mixed, sha("Pair-Setup".toByteArray()), salt, pad(a), pad(bigB), k)
                if (!items[Items.PROOF]!!.contentEquals(expected)) Items(step(4), Items.ERROR to byteArrayOf(2))
                else Items(step(4), Items.PROOF to if (liesAboutProof) ByteArray(64) else sha(pad(a), expected, k))
            }
            else -> {
                val box = SealedBox.of(derive(k, "Pair-Setup-Encrypt-Salt", "Pair-Setup-Encrypt-Info"))
                val inner = Items.decode(box.open(SealedBox.nonce("PS-Msg05"), items[Items.ENCRYPTED]!!)!!)!!
                val phone = inner[Items.IDENTIFIER]!!
                val key = inner[Items.PUBLIC_KEY]!!
                check(Signatures.valid(inner[Items.SIGNATURE]!!, key, derive(k, "Pair-Setup-Controller-Sign-Salt", "Pair-Setup-Controller-Sign-Info") + phone + key))
                phones[String(phone)] = key
                val me = id.toByteArray()
                val signature = Signatures.sign(secret, derive(k, "Pair-Setup-Accessory-Sign-Salt", "Pair-Setup-Accessory-Sign-Info") + me + publicKey)
                val answer = Items(Items.IDENTIFIER to me, Items.PUBLIC_KEY to publicKey, Items.SIGNATURE to signature)
                Items(step(6), Items.ENCRYPTED to box.seal(SealedBox.nonce("PS-Msg06"), answer.encode()))
            }
        }.encode()
    }

    private lateinit var mine: Agreement
    private lateinit var theirs: ByteArray

    fun verify(ask: ByteArray): ByteArray {
        val items = Items.decode(ask)!!
        if (items.number(Items.STEP) == 1) {
            mine = Agreement(random)
            theirs = items[Items.PUBLIC_KEY]!!
            shared = mine.sharedWith(theirs)!!
            val me = id.toByteArray()
            val answer = Items(Items.IDENTIFIER to me, Items.SIGNATURE to Signatures.sign(secret, mine.publicKey + me + theirs))
            return Items(step(2), Items.PUBLIC_KEY to mine.publicKey, Items.ENCRYPTED to box().seal(SealedBox.nonce("PV-Msg02"), answer.encode())).encode()
        }
        val inner = Items.decode(box().open(SealedBox.nonce("PV-Msg03"), items[Items.ENCRYPTED]!!)!!)!!
        val phone = inner[Items.IDENTIFIER]!!
        val known = phones[String(phone)]
        val good = known != null && Signatures.valid(inner[Items.SIGNATURE]!!, known, theirs + phone + mine.publicKey)
        return (if (good) Items(step(4)) else Items(step(4), Items.ERROR to byteArrayOf(2))).encode()
    }

    private fun box() = SealedBox.of(derive(shared, "Pair-Verify-Encrypt-Salt", "Pair-Verify-Encrypt-Info"))
    private fun step(n: Int) = Items.STEP to byteArrayOf(n.toByte())
    private fun sha(vararg parts: ByteArray) = MessageDigest.getInstance("SHA-512").apply { parts.forEach(::update) }.digest()
    private fun pad(x: BigInteger, size: Int = 384) = x.toByteArray().let { if (it.size > size) it.copyOfRange(it.size - size, it.size) else ByteArray(size - it.size) + it }
}

/** One direction of the encrypted connection as the car sees it. */
internal class CarFrames(secret: ByteArray, salt: String, info: String) {
    private val box = SealedBox.of(derive(secret, salt, info))
    private var count = 0L
    private var held = ByteArray(0)

    fun write(text: ByteArray): ByteArray {
        val length = byteArrayOf(text.size.toByte(), (text.size ushr 8).toByte())
        return length + box.seal(SealedBox.nonce(count++), text, length)
    }

    fun read(bytes: ByteArray): ByteArray {
        held += bytes
        var out = ByteArray(0)
        while (held.size >= 2) {
            val end = 2 + (held[0].toInt() and 0xFF) + ((held[1].toInt() and 0xFF) shl 8) + 16
            if (held.size < end) break
            out += box.open(SealedBox.nonce(count++), held.copyOfRange(2, end), held.copyOf(2))!!
            held = held.copyOfRange(end, held.size)
        }
        return out
    }
}
