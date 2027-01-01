package net.prototux.aare.host

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A setting the car's screen applies is also one it listens to. Without that a choice is saved, but
 * shows only once some other setting changes. Reads the source text (relative to the app module).
 */
class ScreenSettingsTest {
    private val runtime = File("src/main/java/net/prototux/aare/host/CarRuntime.kt").readText()
    private val settings = File("src/main/java/net/prototux/aare/Settings.kt").readText()

    /** Changed only by the car's screen, which sets its own state with it. */
    private val ownChanges = setOf("minimizedBefore")

    @Test
    fun everySettingTheScreenAppliesIsListenedTo() {
        val applied = runtime.between("private fun applyScreenSettings()", "\n    }\n")
        val used = Regex("""\bsettings\.(\w+)""").findAll(applied).map { it.groupValues[1] }.toSet() - ownChanges
        assertTrue("found no settings: has applyScreenSettings moved?", used.size > 20)
        val heard = runtime.between("private val settingsListener", "\n    }\n")
        val unheard = used.filter { "\"${keyOf(it)}\"" !in heard }
        assertEquals("applied but not listened to: add each one's key to settingsListener in CarRuntime.kt", emptyList<String>(), unheard)
    }

    /** The first key a setting's property reads. */
    private fun keyOf(property: String): String {
        val at = Regex("""\bva[lr] $property\b""").find(settings) ?: error("no setting $property in Settings.kt")
        return Regex("""\b(?:get\w+|contains)\(\s*"([a-z0-9_]+)"""").find(settings, at.range.last)!!.groupValues[1]
    }

    private fun String.between(start: String, end: String): String {
        val from = indexOf(start)
        assertTrue("no \"$start\" in the source", from >= 0)
        return substring(from, indexOf(end, from))
    }
}
