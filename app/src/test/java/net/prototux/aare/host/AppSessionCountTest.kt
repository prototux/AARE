package net.prototux.aare.host

import android.os.DeadObjectException
import android.os.IBinder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

/** Android refuses an app its 51st display, and each session leaves one open. */
class AppSessionCountTest {
    private val count = AppSessionCount(limit = 3)

    /** An app's car app service, in a process that can end. */
    private class App(dead: Boolean = false) {
        private val watchers = ArrayList<IBinder.DeathRecipient>()
        val binder = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IBinder::class.java)) { _, method, args ->
            if (method.name == "linkToDeath") {
                if (dead) throw DeadObjectException()
                watchers += args[0] as IBinder.DeathRecipient
            }
            null
        } as IBinder
        fun end() = watchers.forEach { it.binderDied() }
    }

    @Test
    fun restartsStopAtTheLimit() {
        assertTrue(count.mayRestart("map"))
        repeat(2) { count.started("map", App().binder) }
        assertTrue(count.mayRestart("map"))
        count.started("map", App().binder)
        assertFalse(count.mayRestart("map"))
        assertTrue("another app has its own", count.mayRestart("other"))
    }

    @Test
    fun aNewProcessHasNoDisplaysYet() {
        val app = App()
        repeat(5) { count.started("map", app.binder) }
        app.end()
        assertTrue(count.mayRestart("map"))
        count.started("map", App().binder)
        assertTrue(count.mayRestart("map"))
    }

    /** It ended between its answer and the count: nothing would say so later. */
    @Test
    fun aProcessAlreadyGoneIsNotCounted() {
        repeat(5) { count.started("map", App(dead = true).binder) }
        assertTrue(count.mayRestart("map"))
    }

    /** The 10 left are for connections, and for the sessions before AARE's own process started. */
    @Test
    fun theRealLimitStaysBelowAndroids() {
        val real = AppSessionCount()
        val app = App()
        repeat(40) { real.started("map", app.binder) }
        assertFalse(real.mayRestart("map"))
    }
}
