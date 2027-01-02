package net.prototux.aare.service

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import kotlinx.coroutines.runBlocking
import net.prototux.aare.KnownHeadUnits
import net.prototux.aare.MemoryPrefs
import net.prototux.aare.transport.wireless.DialTiming
import org.junit.Assert.assertEquals
import org.junit.Test

/** Which cars' first dial waits for hands-free or music, and for how many drives. */
class FirstDialTest {
    private val prefs = MemoryPrefs()
    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = prefs
    }
    private val known = KnownHeadUnits(context)
    private val handsFree = setOf(CarProfile.HANDS_FREE)

    /** One drive: hands-free is up [before] AARE comes to dial or not, and the first dial [worked] or not. Returns how long it waited at most. */
    private fun drive(worked: Boolean?, before: Set<CarProfile>? = emptySet()): Long {
        var waitedMs = 0L
        val dial = FirstDial(known, CAR, up = { before }, arrives = { waitedMs = it; true }, note = {})
        runBlocking { dial.whenReady() }
        dial.dialledWith(if (waitedMs > 0) handsFree else before)
        dial.went(worked)
        return waitedMs
    }

    @Test fun mostCarsAreDialledAtOnce() = assertEquals(List(5) { 0L }, List(5) { drive(worked = true) })

    @Test fun afterAFailedFirstDialTheNextThreeWait() {
        assertEquals(0L, drive(worked = false))
        assertEquals(listOf(DialTiming.WAIT_MS, DialTiming.WAIT_MS, DialTiming.WAIT_MS, 0L, 0L), List(5) { drive(worked = true) })
    }

    @Test fun anotherFailureStartsOver() {
        drive(worked = false)
        drive(worked = true)
        drive(worked = false)
        assertEquals(DialTiming.DRIVES, known.drivesToWait(CAR))
    }

    /** Waiting for what is there already helps nobody, so such a dial neither starts the waiting nor ends it. */
    @Test fun aCarWhoseHandsFreeIsUpIsDialledAtOnceAndNotCounted() {
        assertEquals(0L, drive(worked = false, before = handsFree))
        assertEquals(0, known.drivesToWait(CAR))
        drive(worked = false)
        assertEquals(0L, drive(worked = true, before = handsFree))
        assertEquals(DialTiming.DRIVES, known.drivesToWait(CAR))
    }

    @Test fun aCancelledDialSaysNothing() {
        drive(worked = null)
        assertEquals(0, known.drivesToWait(CAR))
        drive(worked = false)
        drive(worked = null)
        assertEquals(DialTiming.DRIVES, known.drivesToWait(CAR))
    }

    @Test fun whenAndroidDoesNotSayItCountsAsEarly() {
        drive(worked = false, before = null)
        assertEquals(DialTiming.WAIT_MS, drive(worked = true, before = null))
    }

    @Test fun eachCarHasItsOwnAndForgettingItForgetsThat() {
        drive(worked = false)
        assertEquals(0, known.drivesToWait("AA:BB:CC:DD:EE:02"))
        known.forget(CAR)
        assertEquals(0, known.drivesToWait(CAR))
    }

    private companion object { const val CAR = "AA:BB:CC:DD:EE:01" }
}
