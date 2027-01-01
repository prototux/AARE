package net.prototux.aare.carplay.crypto

import java.security.GeneralSecurityException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter

/**
 * Encrypts so that a change is noticed (ChaCha20-Poly1305), with one key. Not for two threads at once.
 *
 * Pictures and sound go through here for the whole drive, so it is the system's own where there is
 * one (from Android 9 on, about ten times faster) and Bouncy Castle's elsewhere.
 */
internal interface SealedBox {
    /** [plain] encrypted, with [TAG] bytes more. A [nonce] must never come twice with the same key. */
    fun seal(nonce: ByteArray, plain: ByteArray, extra: ByteArray = NOTHING): ByteArray

    /** What was sealed, or null if it isn't what the owner of the key sealed. */
    fun open(nonce: ByteArray, sealed: ByteArray, extra: ByteArray = NOTHING): ByteArray?

    companion object {
        const val TAG = 16
        private val NOTHING = ByteArray(0)

        fun of(key: ByteArray): SealedBox = system(key) ?: BouncyBox(key)

        /** The system's, or null where there is none. Android and desktop Java name it differently. */
        fun system(key: ByteArray): SealedBox? = listOf("ChaCha20/Poly1305/NoPadding", "ChaCha20-Poly1305").firstNotNullOfOrNull { name ->
            try { SystemBox(Cipher.getInstance(name), key) } catch (_: GeneralSecurityException) { null }
        }

        /** The nonce most of CarPlay uses: a counter, in the last 8 of 12 bytes. */
        fun nonce(counter: Long) = ByteArray(12).also { for (i in 0 until 8) it[4 + i] = (counter ushr (8 * i)).toByte() }

        /** The pairing's: 8 letters in the same place. */
        fun nonce(name: String) = ByteArray(4) + name.toByteArray().also { require(it.size == 8) }
    }
}

private class SystemBox(private val cipher: Cipher, key: ByteArray) : SealedBox {
    private val key = SecretKeySpec(key, "ChaCha20")

    override fun seal(nonce: ByteArray, plain: ByteArray, extra: ByteArray): ByteArray = run(Cipher.ENCRYPT_MODE, nonce, plain, extra)

    override fun open(nonce: ByteArray, sealed: ByteArray, extra: ByteArray): ByteArray? =
        if (sealed.size < SealedBox.TAG) null
        else try { run(Cipher.DECRYPT_MODE, nonce, sealed, extra) } catch (_: GeneralSecurityException) { null }

    private fun run(mode: Int, nonce: ByteArray, data: ByteArray, extra: ByteArray): ByteArray {
        cipher.init(mode, key, IvParameterSpec(nonce))
        cipher.updateAAD(extra)
        return cipher.doFinal(data)
    }
}

internal class BouncyBox(key: ByteArray) : SealedBox {
    private val key = KeyParameter(key)

    override fun seal(nonce: ByteArray, plain: ByteArray, extra: ByteArray): ByteArray = run(true, nonce, plain, extra)

    override fun open(nonce: ByteArray, sealed: ByteArray, extra: ByteArray): ByteArray? =
        if (sealed.size < SealedBox.TAG) null
        else try { run(false, nonce, sealed, extra) } catch (_: InvalidCipherTextException) { null }

    private fun run(seal: Boolean, nonce: ByteArray, data: ByteArray, extra: ByteArray): ByteArray {
        // A new one each time: this class refuses the same nonce twice in a row, which a repeated try would be.
        val cipher = ChaCha20Poly1305()
        cipher.init(seal, AEADParameters(key, SealedBox.TAG * 8, nonce, extra))
        val out = ByteArray(cipher.getOutputSize(data.size))
        val n = cipher.processBytes(data, 0, data.size, out, 0)
        cipher.doFinal(out, n)
        return out
    }
}
