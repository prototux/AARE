package net.prototux.aare.carplay.crypto

import java.math.BigInteger
import java.security.SecureRandom
import org.bouncycastle.crypto.agreement.srp.SRP6StandardGroups
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CryptoTest {
    /** RFC 5054, appendix B. */
    @Test
    fun thePasswordProofWithTheStandardsOwnNumbers() {
        val a = BigInteger("60975527035CF2AD1989806F0407210BC81EDC04E2762A56AFD529DDDA2D4393", 16)
        val proof = PasswordProof("alice", "password123", "SHA-1", SRP6StandardGroups.rfc5054_1024, a)
        assertEquals(
            "61D5E490F6F1B79547B0704C436F523DD0E560F0C64115BB72557EC44352E8903211C04692272D8B2D1A5358A2CF1B6E0BFCF99F921530EC8E39356179EAE45E" +
                "42BA92AEACED825171E1E8B9AF6D9C03E1327F44BE087EF06530E69F66615261EEF54073CA11CF5858F0EDFDFE15EFEAB349EF5D76988A3672FAC47B0769447B",
            proof.publicKey.hex(),
        )
        assertTrue(proof.answer(
            bytes("BEB25379D1A8581EB5A727673A2441EE"),
            bytes("BD0C61512C692C0CB6D041FA01BB152D4916A1E77AF46AE105393011BAF38964DC46A0670DD125B95A981652236F99D9B681CBF87837EC996C6DA04453728610" +
                "D0C6DDB58B318885D7D82C7F8DEB75CE7BD4FBAA37089E6F9C6059F388838E7A00030B331EB76840910440B1B27AAEAEEB4012B7D7665238A8E3FB004B117B58"),
        ))
        assertEquals(
            BigInteger("B0DC82BABCF30674AE450C0287745E7990A3381F63B387AAF271A10D233861E359B48220F7C4693C9AE12B0A6F67809F0876E2D013800D6C41BB59B6D5979B5C" +
                "00A172B4A2A5903A0BDCAF8A709585EB2AFAFA8F3499B200210DCC1F10EB33943CD67FC88A2F39A4BE5BEC4EC0A3212DC346D7E474B29EDE8A469FFECA686E5A", 16),
            proof.premaster,
        )
    }

    @Test
    fun aKeyThatWouldGiveAwayTheSecretIsRefused() {
        val n = SRP6StandardGroups.rfc5054_3072.n
        for (bad in listOf(BigInteger.ZERO, n, n.multiply(BigInteger.TWO))) assertFalse(PasswordProof("a", "b").answer(ByteArray(16), bad.toByteArray()))
        assertNull(Agreement(SecureRandom()).sharedWith(ByteArray(32)))
        assertNull(Agreement(SecureRandom()).sharedWith(ByteArray(31) { 9 }))
    }

    /** RFC 8439, 2.8.2: the same from the system's and from Bouncy Castle's. */
    @Test
    fun encryptionWithTheStandardsOwnNumbers() {
        val key = ByteArray(32) { (0x80 + it).toByte() }
        val nonce = bytes("070000004041424344454647")
        val extra = bytes("50515253C0C1C2C3C4C5C6C7")
        val plain = "Ladies and Gentlemen of the class of '99: If I could offer you only one tip for the future, sunscreen would be it.".toByteArray()
        val system = SealedBox.system(key)
        assertNotNull(system)
        for (box in listOf(system!!, BouncyBox(key))) {
            val sealed = box.seal(nonce, plain, extra)
            assertEquals("D31A8D34648E60DB7B86AFBC53EF7EC2", sealed.copyOf(16).hex())
            assertEquals("1AE10B594F09E26A7E902ECBD0600691", sealed.copyOfRange(plain.size, sealed.size).hex())
            assertArrayEquals(plain, box.open(nonce, sealed, extra))
            assertNull(box.open(nonce, sealed.also { it[3]++ }, extra))
            assertNull(box.open(nonce, ByteArray(SealedBox.TAG - 1), extra))
        }
    }

    /** RFC 8032, 7.1, the second test; RFC 7748, 6.1 is Bouncy Castle's own to test. */
    @Test
    fun signatures() {
        val secret = bytes("4CCD089B28FF96DA9DB6C346EC114E0F5B8A319F35ABA624DA8CF6ED4FB8A6FB")
        val key = Signatures.publicKey(secret)
        assertEquals("3D4017C3E843895A92B70AA74D1B7EBC9C982CCF2EC4968CC0CD55F12AF4660C", key.hex())
        val signature = Signatures.sign(secret, bytes("72"))
        assertEquals("92A009A9F0D4CAB8720E820B5F642540A2B27B5416503F8FB3762223EBDB69DA085AC1E43E15996E458F3613D0F11D8C387B2EAEB4302AEEB00D291612BB0C00", signature.hex())
        assertTrue(Signatures.valid(signature, key, bytes("72")))
        assertFalse(Signatures.valid(signature, key, bytes("73")))
        assertFalse(Signatures.valid(ByteArray(3), key, bytes("72")))
    }

    @Test
    fun bothSidesAgree() {
        val a = Agreement(SecureRandom())
        val b = Agreement(SecureRandom())
        assertArrayEquals(a.sharedWith(b.publicKey), b.sharedWith(a.publicKey))
    }

    @Test
    fun derivedKeysDifferByPurposeAndLength() {
        val secret = ByteArray(32) { it.toByte() }
        val one = derive(secret, "salt", "one")
        assertEquals(32, one.size)
        assertFalse(one.contentEquals(derive(secret, "salt", "two")))
        assertFalse(one.contentEquals(derive(secret, "other", "one")))
        // Longer than one hash, and the same start.
        assertArrayEquals(one, derive(secret, "salt", "one", 100).copyOf(32))
    }

    @Test
    fun nonces() {
        assertEquals("000000000102000000000000", SealedBox.nonce(0x0201).hex())
        assertEquals("0000000050532D4D73673035", SealedBox.nonce("PS-Msg05").hex())
    }

    private fun bytes(hex: String) = ByteArray(hex.length / 2) { hex.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
    private fun ByteArray.hex() = joinToString("") { "%02X".format(it) }
}
