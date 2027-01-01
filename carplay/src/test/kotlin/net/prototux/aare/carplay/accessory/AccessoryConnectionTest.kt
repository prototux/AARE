package net.prototux.aare.carplay.accessory

import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** With its real threads, over pipes. */
class AccessoryConnectionTest {
    private val carWrites = PipedOutputStream()
    private val phoneReads = PipedInputStream(carWrites, 1 shl 16)
    private val phoneWrites = PipedOutputStream()
    private val carReads = PipedInputStream(phoneWrites, 1 shl 16)
    private val gotWifi = CountDownLatch(1)
    private val hasEnded = CountDownLatch(1)
    @Volatile private var ends = 0

    private val connection = AccessoryConnection(phoneReads, phoneWrites, PhoneAbout("p", "en", "id", "AA:BB:CC:00:11:22"), { PhoneTime(0, 0, 0) }, { AccessoryHabits() },
        object : AccessoryListener {
            override fun onIdentity(car: AccessoryIdentity) = Unit
            override fun onHabits(car: AccessoryIdentity, habits: AccessoryHabits) = Unit
            override fun onWifi(wifi: CarWifi) = gotWifi.countDown()
            override fun onStart(start: CarStart) = Unit
            override fun onEnded(why: String) { ends++; hasEnded.countDown() }
            override fun onNote(line: String) = Unit
        }, { System.nanoTime() / 1_000_000 })

    private fun startCar(call: Boolean) = thread(isDaemon = true) {
        val car = FakeCar({ carWrites.write(it); carWrites.flush() })
        if (call) car.call()
        val buffer = ByteArray(1024)
        while (true) { val n = runCatching { carReads.read(buffer) }.getOrDefault(-1); if (n < 0) break; car.fromPhone(buffer.copyOf(n)) }
    }

    @Test
    fun reachesTheWifiAndEndsOnce() {
        startCar(call = true); connection.start(patienceMs = 2500)
        assertTrue(gotWifi.await(10, TimeUnit.SECONDS))
        carWrites.close()
        assertTrue(hasEnded.await(10, TimeUnit.SECONDS)); Thread.sleep(50); assertEquals(1, ends)
    }

    @Test
    fun closingItIsNotAnEnd() {
        startCar(call = true); connection.start(patienceMs = 2500)
        assertTrue(gotWifi.await(10, TimeUnit.SECONDS))
        connection.close(); carWrites.close(); Thread.sleep(100)
        assertEquals(0, ends)
    }
}
