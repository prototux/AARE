package net.prototux.aare

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which certificates a head unit is trusted with, and for how long. */
class PinnedHeadUnitsTest {
    private val files = mutableMapOf<String?, MemoryPrefs>()
    private val context = object : ContextWrapper(null) {
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences = files.getOrPut(name) { MemoryPrefs() }
    }
    private val pinned = PinnedHeadUnits(context)

    private val car = "a1".repeat(32)
    private val other = "b2".repeat(32)
    private val monday = "usb:Denso|CCU|0001"
    private val tuesday = "usb:Denso|CCU|0002"
    private val address = "AA:BB:CC:DD:EE:FF"

    @Test fun aDifferentCertificateIsNotTrustedOverAnyUsbKey() {
        pinned.add(monday, car)
        assertFalse(pinned.trusts(monday, other))
        assertFalse(pinned.trusts(tuesday, other))
        // Nor one that only starts like it.
        assertFalse(pinned.trusts(tuesday, car.dropLast(1) + "0"))
        assertFalse(pinned.trusts(tuesday, car.take(16)))
    }

    /** #695: the car reports another key at each connection, with the same certificate. */
    @Test fun theSameCertificateIsTrustedOverAnotherUsbKey() {
        assertFalse(pinned.trusts(tuesday, car))
        pinned.add(monday, car)
        assertTrue(pinned.trusts(monday, car))
        assertTrue(pinned.trusts(tuesday, car))
        // Looked up, not copied: the list of trusted head units would grow at each connection.
        assertEquals(mapOf(monday to setOf(car)), pinned.all)
    }

    @Test fun trustTakenBackIsGoneForEveryUsbKey() {
        pinned.add(monday, car)
        pinned.add(tuesday, car)
        pinned.forget(monday)
        assertFalse(pinned.trusts(monday, car))
        assertFalse(pinned.trusts(tuesday, car))
        assertTrue(pinned.all.isEmpty())
    }

    @Test fun takingTrustBackLeavesTheOtherCertificates() {
        pinned.add(monday, car)
        pinned.add(tuesday, car)
        pinned.add(tuesday, other)
        pinned.add(address, car)
        pinned.forget(monday)
        assertEquals(mapOf(tuesday to setOf(other), address to setOf(car)), pinned.all)
    }

    /** A paired wireless car is trusted on its first connection, without a tap. */
    @Test fun onlyTrustOverUsbCountsForUsb() {
        for (key in listOf(address, "wpp:$address", "tcp")) pinned.add(key, car)
        assertFalse(pinned.trusts(monday, car))
    }

    @Test fun trustOverUsbCountsForNothingElse() {
        pinned.add(monday, car)
        for (key in listOf(address, "wpp:$address", "tcp")) assertFalse(key, pinned.trusts(key, car))
    }

    @Test fun forgettingAWirelessCarLeavesUsbAlone() {
        pinned.add(monday, car)
        pinned.add(address, car)
        pinned.add("wpp:$address", other)
        pinned.forget(address)
        assertEquals(mapOf(monday to setOf(car)), pinned.all)
    }
}
