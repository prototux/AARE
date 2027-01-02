package net.prototux.aare.carplay.session

import net.prototux.aare.carplay.accessory.AccessoryHabits
import net.prototux.aare.carplay.accessory.AccessoryIdentity
import net.prototux.aare.carplay.accessory.AccessoryPlace
import net.prototux.aare.carplay.accessory.AccessorySession
import net.prototux.aare.carplay.accessory.CarStart
import net.prototux.aare.carplay.accessory.CarWifi
import net.prototux.aare.carplay.accessory.PhoneAbout
import net.prototux.aare.carplay.accessory.PhoneNews
import net.prototux.aare.carplay.accessory.PhoneTime

/** What the phone says on the accessory link, of itself and of what it does, and what it remembers of the cars it met there. */
class AccessoryMemory(
    internal val phone: PhoneAbout,
    internal val time: () -> PhoneTime,
    internal val habitsOf: (AccessoryIdentity) -> AccessoryHabits,
    internal val remember: (AccessoryIdentity, AccessoryHabits) -> Unit,
    internal val news: PhoneNews = PhoneNews(),
)

/**
 * The accessory link once more, inside the session. Many cars close Bluetooth once the session runs
 * and go on with the link in here, from the very start; some leave when that doesn't happen.
 * Its end isn't the session's: then it waits for the car to begin again.
 */
internal class AccessoryInside(
    private val memory: AccessoryMemory,
    private val start: AccessoryStart,
    private val onReady: () -> Unit,
    private val onNote: (String) -> Unit,
    private val write: (ByteArray) -> Unit,
) {
    private var link = new()
    private var markAt = NEVER
    private var isOver = false

    fun open(now: Long) = link.open(now, null)

    /** The screen is set up: from now on the phone may begin. */
    fun screenIsSetUp(now: Long) {
        when (start) {
            AccessoryStart.PHONE -> link.mark(now)
            AccessoryStart.PHONE_LATER -> markAt = now + CAR_FIRST_MS
            AccessoryStart.CAR, AccessoryStart.CAR_ONLY -> Unit
        }
    }

    fun receive(bytes: ByteArray, now: Long) { link.receive(bytes, 0, bytes.size, now); reopen(now) }

    fun tellNews(now: Long) = link.tellNews(now)

    fun tick(now: Long): Long {
        if (now >= markAt) { markAt = NEVER; link.mark(now) }
        val next = link.tick(now)
        return if (reopen(now)) NEVER else minOf(markAt, next)
    }

    private fun reopen(now: Long): Boolean {
        if (!isOver) return false
        isOver = false
        link = new().also { it.open(now, null) }
        return true
    }

    private fun new() = AccessorySession(memory.phone, memory.time, memory.habitsOf, object : AccessorySession.Listener {
        override fun onIdentity(car: AccessoryIdentity) {}
        override fun onHabits(car: AccessoryIdentity, habits: AccessoryHabits) = memory.remember(car, habits)
        override fun onReady() = this@AccessoryInside.onReady()
        /** Known already: the session runs over it. */
        override fun onWifi(wifi: CarWifi) {}
        override fun onStart(start: CarStart) {}
        override fun onEnded(why: String) { isOver = true; onNote("the accessory link in the session ended: $why") }
        override fun onNote(line: String) = this@AccessoryInside.onNote("in the session, $line")
    }, write, place = if (start == AccessoryStart.CAR_ONLY) AccessoryPlace.SESSION_QUIET else AccessoryPlace.SESSION, news = memory.news)

    private companion object {
        const val NEVER = Long.MAX_VALUE
        const val CAR_FIRST_MS = 2000L
    }
}
