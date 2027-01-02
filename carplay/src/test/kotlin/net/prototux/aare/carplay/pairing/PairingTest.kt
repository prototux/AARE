package net.prototux.aare.carplay.pairing

import java.security.SecureRandom
import net.prototux.aare.carplay.crypto.Signatures
import net.prototux.aare.carplay.session.SecureFrames
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingTest {
    private val random = SecureRandom()
    private val phone = PhoneIdentity("5B4A7E6C-0000-4000-8000-000000000001", Signatures.newSecret(random))

    /** Runs [exchange] against [car] to its end. */
    private fun <T> run(exchange: Exchange<T>, car: (ByteArray) -> ByteArray): Step<T> {
        var step = exchange.answer(car(exchange.start()))
        while (step is Step.Send) step = exchange.answer(car(step.body))
        return step
    }

    @Test
    fun aNewCarThenTheSameCarAgain() {
        val car = PairingCar()
        val paired = (run(PairSetup(phone), car::setup) as Step.Done).result
        assertEquals(car.id, paired.id); assertArrayEquals(car.publicKey, paired.publicKey)
        assertArrayEquals(phone.publicKey, car.phones[phone.id])
        repeat(2) {
            val secret = (run(PairVerify(phone, paired), car::verify) as Step.Done).result
            assertArrayEquals(car.shared, secret)
        }
    }

    @Test
    fun aCarThatForgotUsIsPairedAgain() {
        val car = PairingCar()
        val paired = (run(PairSetup(phone), car::setup) as Step.Done).result
        car.phones.clear()
        assertTrue((run(PairVerify(phone, paired), car::verify) as Step.Failed).forget)
        run(PairSetup(phone), car::setup)
        assertTrue(run(PairVerify(phone, paired), car::verify) is Step.Done)
    }

    @Test
    fun anotherCarIsNotTakenForOurs() {
        val ours = (run(PairSetup(phone), PairingCar()::setup) as Step.Done).result
        val other = PairingCar().also { run(PairSetup(phone), it::setup) }
        assertTrue((run(PairVerify(phone, ours), other::verify) as Step.Failed).forget)
        // One that only claims the name.
        val liar = PairingCar(ours.id).also { run(PairSetup(phone), it::setup) }
        assertTrue((run(PairVerify(phone, ours), liar::verify) as Step.Failed).forget)
    }

    @Test
    fun aCarWithAnotherCode() {
        val failed = run(PairSetup(phone), PairingCar(pin = "0000")::setup) as Step.Failed
        assertTrue(failed.forget); assertTrue(failed.why, "accept" in failed.why)
    }

    @Test
    fun aCarThatCantProveIt() {
        val car = PairingCar(liesAboutProof = true)
        assertTrue("code" in (run(PairSetup(phone), car::setup) as Step.Failed).why)
        assertTrue(car.phones.isEmpty())
    }

    @Test
    fun anythingChangedOnTheWayIsNoticed() {
        for (from in listOf(2, 4, 6)) {
            val car = PairingCar()
            val step = run(PairSetup(phone)) { ask -> car.setup(ask).let { a -> if (Items.decode(a)!!.number(Items.STEP) == from) changed(a) else a } }
            assertTrue("step $from", step is Step.Failed)
        }
        val car = PairingCar()
        val paired = (run(PairSetup(phone), car::setup) as Step.Done).result
        assertTrue(run(PairVerify(phone, paired)) { ask -> car.verify(ask).let { a -> if (Items.decode(a)!!.number(Items.STEP) == 2) changed(a) else a } } is Step.Failed)
    }

    /** The last byte of the longest value. */
    private fun changed(answer: ByteArray): ByteArray {
        val items = Items.decode(answer)!!
        val all = (0..255).mapNotNull { i -> items[i]?.let { i to it.copyOf() } }
        all.maxBy { it.second.size }.second.let { it[it.size - 1]++ }
        return Items(*all.toTypedArray()).encode()
    }

    @Test
    fun aCarThatWantsUsToWait() {
        val busy = PairSetup(phone).also { it.start() }.answer(Items(Items.STEP to byteArrayOf(2), Items.ERROR to byteArrayOf(3), Items.WAIT to byteArrayOf(0x2C, 1)).encode()) as Step.Failed
        assertEquals(300, busy.waitSeconds); assertFalse(busy.forget)
        val silly = PairSetup(phone).also { it.start() }.answer(Items(Items.ERROR to byteArrayOf(3), Items.WAIT to ByteArray(8) { -1 }).encode()) as Step.Failed
        assertEquals(3600, silly.waitSeconds)
    }

    @Test
    fun answersOutOfOrder() {
        for (body in listOf(byteArrayOf(), byteArrayOf(6), byteArrayOf(6, 5, 1), Items(Items.STEP to byteArrayOf(4)).encode(), Items(Items.STEP to byteArrayOf(2)).encode()))
            assertTrue(PairSetup(phone).also { it.start() }.answer(body) is Step.Failed)
    }

    @Test
    fun longValuesInPieces() {
        for (size in listOf(0, 1, 254, 255, 256, 384, 510, 511)) {
            val value = ByteArray(size) { it.toByte() }
            val again = Items.decode(Items(Items.STEP to byteArrayOf(3), Items.PUBLIC_KEY to value, Items.PROOF to byteArrayOf(7)).encode())!!
            assertArrayEquals("$size", value, again[Items.PUBLIC_KEY]); assertEquals(7, again.number(Items.PROOF)); assertNull(again[Items.SALT])
        }
    }

    @Test
    fun theConnectionAfterwards() {
        val secret = ByteArray(32) { 5 }
        val phoneSide = SecureFrames.control(secret)
        // The car's view of the same connection: what one writes the other reads. Events has the two keys the other way round.
        val text = ByteArray(5000) { (it * 7).toByte() }
        val sent = phoneSide.encrypt(text) + phoneSide.encrypt("end".toByteArray())
        for (size in listOf(1, 17, 1000, sent.size)) {
            val car = CarFrames(secret, "Control-Salt", "Control-Write-Encryption-Key")
            assertArrayEquals(text + "end".toByteArray(), sent.toList().chunked(size).fold(ByteArray(0)) { all, piece -> all + car.read(piece.toByteArray()) })
        }
        val events = SecureFrames.events(secret)
        val asked = CarFrames(secret, "Events-Salt", "Events-Write-Encryption-Key").write("POST /command".toByteArray())
        assertEquals("POST /command", String(asked.toList().chunked(5).fold(ByteArray(0)) { all, p -> all + events.decrypt(p.toByteArray()) }))
        assertThrows(java.io.IOException::class.java) { SecureFrames.events(secret).decrypt(asked.also { it[4]++ }) }
    }
}
