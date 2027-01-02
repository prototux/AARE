package net.prototux.aare.carplay.crypto

import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.math.ec.rfc7748.X25519
import org.bouncycastle.math.ec.rfc8032.Ed25519

/** Keys for one purpose each, made from a secret both sides know (HKDF with SHA-512). */
internal fun derive(secret: ByteArray, salt: String, info: String, size: Int = 32): ByteArray {
    val first = hmac(salt.toByteArray(), secret)
    val out = ByteArray(size)
    var block = ByteArray(0)
    var at = 0
    var n = 1
    while (at < size) {
        block = hmac(first, block + info.toByteArray() + n++.toByte())
        val take = minOf(block.size, size - at)
        block.copyInto(out, at, 0, take)
        at += take
    }
    return out
}

private fun hmac(key: ByteArray, data: ByteArray): ByteArray =
    Mac.getInstance("HmacSHA512").apply { init(SecretKeySpec(key, "HmacSHA512")) }.doFinal(data)

/** One side of a key agreement (X25519), for one connection. Android has it only from version 13 on, so it isn't Android's. */
internal class Agreement(random: SecureRandom) {
    private val secret = ByteArray(SIZE).also { X25519.generatePrivateKey(random, it) }
    val publicKey = ByteArray(SIZE).also { X25519.generatePublicKey(secret, 0, it, 0) }

    /** The secret shared with the owner of [other], or null for a key that gives one anybody could know. */
    fun sharedWith(other: ByteArray): ByteArray? {
        if (other.size != SIZE) return null
        val shared = ByteArray(SIZE)
        return shared.takeIf { X25519.calculateAgreement(secret, 0, other, 0, it, 0) }
    }

    companion object { const val SIZE = X25519.POINT_SIZE }
}

/** Signatures (Ed25519), which no Android version has for keys from elsewhere. */
internal object Signatures {
    const val KEY = Ed25519.PUBLIC_KEY_SIZE
    private const val SIGNATURE = Ed25519.SIGNATURE_SIZE

    fun newSecret(random: SecureRandom) = ByteArray(Ed25519.SECRET_KEY_SIZE).also { Ed25519.generatePrivateKey(random, it) }

    fun publicKey(secret: ByteArray) = ByteArray(KEY).also { Ed25519.generatePublicKey(secret, 0, it, 0) }

    fun sign(secret: ByteArray, message: ByteArray) = ByteArray(SIGNATURE).also { Ed25519.sign(secret, 0, message, 0, message.size, it, 0) }

    fun valid(signature: ByteArray, publicKey: ByteArray, message: ByteArray): Boolean =
        signature.size == SIGNATURE && publicKey.size == KEY && Ed25519.verify(signature, 0, publicKey, 0, message, 0, message.size)
}
