package net.prototux.aare.service

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import net.prototux.aare.MemoryPrefs
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hands-free or music coming up starts AARE only while the car arrives. */
class CarArrivalTest {
    private val prefs = MemoryPrefs()
    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    }
    private val arrival = CarArrival(context)

    @Test fun itLastsUntilASessionOrAStop() {
        assertFalse("its Bluetooth link came up unseen", arrival.isOf(CAR))
        arrival.begins(CAR)
        assertTrue(arrival.isOf(CAR))
        assertTrue("the same after AARE's process ended", CarArrival(context).isOf(CAR.lowercase()))
        arrival.over()
        assertFalse("a car that drops hands-free and renews it after the session", arrival.isOf(CAR))
        arrival.begins(CAR)
        assertTrue("the next drive", arrival.isOf(CAR))
    }

    @Test fun anotherCarsDoesNotCount() {
        arrival.begins(CAR)
        assertFalse(arrival.isOf("AA:BB:CC:DD:EE:02"))
    }

    private companion object { const val CAR = "AA:BB:CC:DD:EE:01" }
}
