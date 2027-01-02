package net.prototux.aare.carplay.crypto

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import org.bouncycastle.crypto.agreement.srp.SRP6StandardGroups
import org.bouncycastle.crypto.params.SRP6GroupParameters

/**
 * Our side of SRP-6a (RFC 5054): both sides show that they know the same password without sending
 * it, and get a shared [key] from it. CarPlay's password is the same for every car, so this keeps
 * nobody out; it is the first step to the keys that are kept.
 *
 * Bouncy Castle's own version makes its proofs in another way than cars do, so only its numbers are used.
 */
internal class PasswordProof(
    private val user: String,
    private val password: String,
    private val hash: String = "SHA-512",
    private val group: SRP6GroupParameters = SRP6StandardGroups.rfc5054_3072,
    secret: BigInteger = BigInteger(256, SecureRandom()),
) {
    private val size = (group.n.bitLength() + 7) / 8
    private val a = secret
    /** A, to be sent. */
    val publicKey: ByteArray = group.g.modPow(a, group.n).padded()

    /** After [answer]: the key both sides have. */
    lateinit var key: ByteArray private set
    /** After [answer]: shows the car that we know the password. */
    lateinit var proof: ByteArray private set
    private lateinit var carProof: ByteArray

    /** S, before it is hashed to [key]. For the test with the RFC's numbers. */
    internal lateinit var premaster: BigInteger private set

    /** The car's [salt] and its key B. False for one that would give a secret anybody could know. */
    fun answer(salt: ByteArray, carKey: ByteArray): Boolean {
        val b = BigInteger(1, carKey)
        if (b.mod(group.n).signum() == 0) return false
        val u = number(publicKey, b.padded())
        if (u.signum() == 0) return false
        val k = number(group.n.padded(), group.g.padded())
        val x = number(salt, digest("$user:$password".toByteArray()))
        premaster = b.subtract(k.multiply(group.g.modPow(x, group.n))).mod(group.n).modPow(a.add(u.multiply(x)), group.n)
        key = digest(premaster.padded())
        // The group's two numbers hashed and mixed; here g is not padded.
        val numbers = digest(group.n.padded()).zip(digest(group.g.plain())) { p, q -> (p.toInt() xor q.toInt()).toByte() }.toByteArray()
        proof = digest(numbers, digest(user.toByteArray()), salt, publicKey, b.padded(), key)
        carProof = digest(publicKey, proof, key)
        return true
    }

    /** The car showed that it knows the password too. */
    fun carKnows(proof: ByteArray): Boolean = MessageDigest.isEqual(proof, carProof)

    private fun digest(vararg parts: ByteArray): ByteArray = MessageDigest.getInstance(hash).apply { parts.forEach(::update) }.digest()
    private fun number(vararg parts: ByteArray) = BigInteger(1, digest(*parts))

    private fun BigInteger.plain(): ByteArray = toByteArray().let { if (it.size > 1 && it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
    private fun BigInteger.padded(): ByteArray = plain().let { ByteArray(maxOf(0, size - it.size)) + it }
}
