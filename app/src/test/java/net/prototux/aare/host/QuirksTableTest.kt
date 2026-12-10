package net.prototux.aare.host

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Every package a template or surface quirk lists, and the answer it gets at each version: the
 * lowest a versionCode can be (it is a plain, possibly negative, int on older systems), a
 * negative one, zero, one in the middle, the newest and one that can't be read (null).
 */
class QuirksTableTest {
    private val versions = listOf(Long.MIN_VALUE, -1L, 0L, MIDDLE, Long.MAX_VALUE, null)

    /** One package's answers; [mapHeader] is per version, in the order of [versions]. */
    private class Expected(
        val packageName: String,
        val timedActions: Boolean = false,
        val mapSizedOnce: Boolean = false,
        val mapHeader: List<Boolean> = NEVER,
        val surfaceGone: Boolean = false,
    )

    private val table = listOf(
        Expected("androidx.car.app.sample.showcase", timedActions = true, mapHeader = WHEN_READABLE),
        Expected("androidx.car.app.sample.navigation", timedActions = true, mapHeader = WHEN_READABLE),
        Expected("com.waze", timedActions = true, mapHeader = listOf(false, false, false, true, true, false)),
        Expected("com.ubercab.driver", timedActions = true),
        Expected("com.ubercab.driver.exo", timedActions = true),
        Expected("com.ubercab.driver.debug", timedActions = true),
        Expected("com.ubercab.driver.internal", timedActions = true),
        Expected("net.osmand", mapSizedOnce = true),
        Expected("net.osmand.plus", mapSizedOnce = true),
        Expected("net.osmand.dev", mapSizedOnce = true),
        Expected("com.tomtom.gplay.navapp", mapSizedOnce = true),
        Expected("app.vela", surfaceGone = true),
        Expected("com.example.app"),
        Expected("com.waze.beta"),
        Expected("net.osmand.plus.huawei"),
    )

    @Test
    fun timedActionsWhateverTheVersion() {
        for (row in table) assertEquals(row.packageName, row.timedActions, TemplateQuirks.timedActionParams(row.packageName))
    }

    @Test
    fun mapSizedOnceAtEveryVersionAndWithoutOne() {
        for (row in table) for (version in versions)
            assertEquals("${row.packageName} at $version", row.mapSizedOnce, TemplateQuirks.mapSizedOnce(row.packageName, version))
    }

    @Test
    fun mapHeaderOnlyWithAReadableVersion() {
        for (row in table) versions.forEachIndexed { i, version ->
            assertEquals("${row.packageName} at $version", row.mapHeader[i], TemplateQuirks.mapHeaderStartsScreen(row.packageName, version))
        }
    }

    @Test
    fun surfaceGoneWhenHiddenWhateverTheVersion() {
        for (row in table) assertEquals(row.packageName, row.surfaceGone, row.packageName in AppQuirks.SURFACE_GONE_WHEN_HIDDEN)
    }

    @Test
    fun wazeMapHeaderStartsAtItsListedVersion() {
        assertEquals(false, TemplateQuirks.mapHeaderStartsScreen("com.waze", 1030422))
        assertEquals(true, TemplateQuirks.mapHeaderStartsScreen("com.waze", 1030423))
    }

    @Test
    fun aBoundedEntryStopsAboveItsBound() {
        val fixedLater = AppList.of("net.osmand::5000")
        assertEquals(true, TemplateQuirks.mapSizedOnce("net.osmand", 5000, fixedLater))
        assertEquals(false, TemplateQuirks.mapSizedOnce("net.osmand", 5001, fixedLater))
        // Unreadable: it can't be told whether the app is past the bound, so the rule still holds.
        assertEquals(true, TemplateQuirks.mapSizedOnce("net.osmand", null, fixedLater))
        assertEquals(false, TemplateQuirks.mapSizedOnce("net.osmand.plus", null, fixedLater))
    }

    /** Today's state, not a rule: the first app fixed gets a bound, and its entry leaves this test. */
    @Test
    fun noListedQuirkHasAnUpperBound() {
        val lists = listOf(AppQuirks.TIMED_ACTION_PARAMS, AppQuirks.MAP_SIZED_ONCE, AppQuirks.MAP_HEADER_STARTS_SCREEN, AppQuirks.SURFACE_GONE_WHEN_HIDDEN)
        for (entry in lists.flatMap { it.entries }) assertEquals(entry.packageName, Long.MAX_VALUE, entry.maxVersion)
    }

    private companion object {
        const val MIDDLE = 2_000_000_000L
        val NEVER = List(6) { false }
        val WHEN_READABLE = listOf(true, true, true, true, true, false)
    }
}
