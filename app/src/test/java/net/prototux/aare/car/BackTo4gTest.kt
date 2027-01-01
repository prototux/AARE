package net.prototux.aare.car

import android.telephony.TelephonyManager
import net.prototux.aare.launch.Allow2g
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a phone stuck on 2G looks for a better network, and that its 2G always comes back. */
class BackTo4gTest {
    private val times = SearchTimes()

    /** The seconds, of [from] to [to] and looking every 5, at which a search was due; each takes no time. */
    private fun searches(from: Int, to: Int, stuck: Boolean = true, moving: Boolean = true): List<Int> = (from..to step 5).filter { s ->
        times.due(stuck, moving, s * 1000L).also { if (it) times.searched(s * 1000L) }
    }

    @Test fun soonAtFirstThenEverMoreRarely() = assertEquals(listOf(20, 80, 200, 500, 800), searches(0, 1000))

    @Test fun aMomentWithoutANetworkIsNoReason() {
        assertEquals(emptyList<Int>(), searches(0, 15))
        searches(20, 20, stuck = false)
        assertEquals(listOf(45), searches(25, 60))
    }

    @Test fun goodForAWhileAndItIsSoonAgain() {
        assertEquals(listOf(20), searches(0, 30))
        searches(35, 95, stuck = false)
        assertEquals(listOf(120), searches(100, 130))
    }

    @Test fun goodForAMomentAndItIsNot() {
        assertEquals(listOf(20), searches(0, 30))
        searches(35, 60, stuck = false)
        assertEquals(listOf(125), searches(65, 130))
    }

    @Test fun oneSearchWhereTheCarStands() {
        assertEquals(listOf(20), searches(0, 600, moving = false))
        // It drives off: at once, the wait is long over.
        assertEquals(605, searches(605, 620).first())
    }

    @Test fun stuckIs2GOrNoServiceButNotNoSim() {
        assertTrue(MobileSignal(3, MobileNetwork.EDGE).stuck)
        assertTrue(MobileSignal(0, null).stuck)
        assertFalse(MobileSignal(1, MobileNetwork.UMTS).stuck)
        assertFalse(MobileSignal(1, MobileNetwork.LTE_PLUS).stuck)
        assertFalse(MobileSignal(null, null).stuck)
    }

    // ---- one search

    private var now = 0L
    private val lines = ArrayList<String>()

    /** A phone whose 2G is [on], and that finds 4G [findsAfter] ms after it went off (null: never). */
    private inner class Fake(var on: Boolean = true, val findsAfter: Long? = 1_500, var gone: (Boolean) -> Boolean = { false }, val fails: Boolean = false) : NetworkSearch.Phone {
        var noted = false
        var offFor: Long? = null
        private var offAt: Long? = null

        override fun allow2g(allow: Boolean): Int? {
            if (gone(allow)) return null
            if (fails) return Allow2g.FAILED
            if (on == allow) return Allow2g.ALREADY
            // Never off without a note of it.
            assertTrue(noted)
            on = allow
            if (allow) { offFor = offAt?.let { now - it }; offAt = null } else offAt = now
            return Allow2g.SWITCHED
        }

        override fun note(without2g: Boolean) { noted = without2g }

        fun signal(): MobileSignal {
            val off = offAt
            return if (off == null) MobileSignal(2, MobileNetwork.EDGE)
            else if (findsAfter != null && now - off >= findsAfter) MobileSignal(3, MobileNetwork.LTE) else MobileSignal(0, null)
        }
    }

    private fun search(phone: Fake, inCall: () -> Boolean = { false }) =
        NetworkSearch(phone, phone::signal, inCall, clock = { now }, sleep = { now += it }, log = { lines += it })

    @Test fun offUntil4GIsThere() {
        val phone = Fake()
        search(phone).run()
        assertTrue(phone.on)
        assertFalse(phone.noted)
        assertEquals(1_500 + NetworkSearch.SETTLE_MS, phone.offFor)
        assertEquals(listOf("mobile network: looked for a better one than E, 4G after 1.5 s"), lines)
    }

    @Test fun onAgainWhereThereIsNothingBetter() {
        val phone = Fake(findsAfter = null)
        search(phone).run()
        assertTrue(phone.on)
        assertFalse(phone.noted)
        assertEquals(NetworkSearch.LONGEST_MS, phone.offFor)
        assertEquals(listOf("mobile network: looked for a better one than E, none in 15.0 s"), lines)
    }

    @Test fun aCallEndsItAtOnce() {
        val phone = Fake(findsAfter = null)
        search(phone, inCall = { now >= 2_000 }).run()
        assertTrue(phone.on)
        assertEquals(2_000L, phone.offFor)
    }

    @Test fun theUsersOwnChoiceOfNo2GStays() {
        val phone = Fake(on = false)
        search(phone).run()
        assertFalse(phone.on)
        assertFalse(phone.noted)
    }

    @Test fun aPhoneThatRefusesIsLeftAlone() {
        val phone = Fake(fails = true)
        search(phone).run()
        assertTrue(phone.on)
        assertFalse(phone.noted)
    }

    @Test fun itComesBackAlsoWhenTheHelperIsGoneForAMoment() {
        var refusals = 2
        val phone = Fake(gone = { allow -> allow && refusals-- > 0 })
        search(phone).run()
        assertTrue(phone.on)
        assertFalse(phone.noted)
    }

    @Test fun andIsNotedWhenItCannot() {
        val phone = Fake(gone = { it })
        search(phone).run()
        assertFalse(phone.on)
        assertTrue(phone.noted)
        assertEquals(NetworkSearch.STILL_OFF, lines.last())
        // At the next start.
        phone.gone = { false }
        search(phone).allowAgain()
        assertTrue(phone.on)
        assertFalse(phone.noted)
    }

    @Test fun itComesBackWhateverGoesWrong() {
        val phone = Fake()
        val search = NetworkSearch(phone, { if (phone.on) phone.signal() else error("the radio is gone") }, { false }, clock = { now }, sleep = { now += it }, log = { lines += it })
        assertTrue(runCatching { search.run() }.isFailure)
        assertTrue(phone.on)
        assertFalse(phone.noted)
    }

    // ---- the phone's switch

    @Test
    @Suppress("DEPRECATION")
    fun onlyTheBitsOf2GAreSwitched() {
        // As the Pixel gives it: 2G, 3G and 4G.
        val all = 0b1111101111111111L
        val off = Allow2g.types(all, allow = false)
        for (type in listOf(TelephonyManager.NETWORK_TYPE_GSM, TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_EDGE)) assertEquals(0L, off and (1L shl (type - 1)))
        for (type in listOf(TelephonyManager.NETWORK_TYPE_LTE, TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_HSPAP)) assertTrue(off and (1L shl (type - 1)) != 0L)
        assertEquals(all, Allow2g.types(off, allow = true))
        assertEquals(off, Allow2g.types(off, allow = false))
    }
}
