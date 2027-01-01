package net.prototux.aare.launch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HelperNameTest {
    private val packages = listOf(
        "com.a", "com.b", "a.b_c", "a_b.c", "a.b.c", "a_b_c", "org.wisso.newpipematerial", "com.android.calculator2",
        "com.google.android.deskclock", "x1.y2_z3.w4", "A.B", "a.b", "n" + ".very_long_part9".repeat(16),
        "n" + ".very_long_part9".repeat(16) + "x", "com.\u00e9.x", "com.e.x", "a-b", "a\$b",
    )
    private val keys = packages.flatMap { listOf(AppLauncher.appKey(it), AppLauncher.videoKey(it)) }

    @Test
    fun aKeyOfLettersAndDigitsIsItsOwnName() {
        for (key in listOf(AppLauncher.KEY_ASSISTANT, AppLauncher.KEY_LOCATION, AppLauncher.KEY_COMMAND)) {
            assertEquals(key, AppLauncher.helperName(key))
        }
    }

    @Test
    fun anAppsKeyBecomesAPlainName() {
        val name = AppLauncher.helperName(AppLauncher.videoKey("org.wisso.newpipematerial"))
        assertTrue(name, Regex("video_org_wisso_newpipematerial_[0-9a-f]{8}").matches(name))
    }

    @Test
    fun everyNameIsALegalProcessSuffixOfBoundedLength() {
        for (key in keys) {
            val name = AppLauncher.helperName(key)
            assertTrue(name, Regex("[A-Za-z0-9_]+").matches(name))
            assertTrue(name, name.length <= AppLauncher.NAME_LENGTH + AppLauncher.HASH_LENGTH)
        }
    }

    // Pinned: the name must not change from one run, or one build, to the next.
    @Test
    fun aNameIsTheSameEachTime() {
        assertEquals("launch_com_a_0396d9b3", AppLauncher.helperName("launch:com.a"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun anEmptyKeyHasNoName() {
        AppLauncher.helperName("")
    }

    @Test
    fun noTwoAppsShareAKeyOrAName() {
        assertEquals(keys.size, keys.toSet().size)
        assertEquals(keys.size, keys.map(AppLauncher::helperName).toSet().size)
    }

    @Test
    fun packagesThatDifferOnlyInReplacedCharactersGetDifferentNames() {
        assertNotEquals(AppLauncher.helperName(AppLauncher.appKey("a.b_c")), AppLauncher.helperName(AppLauncher.appKey("a_b.c")))
        assertNotEquals(AppLauncher.helperName(AppLauncher.appKey("a.b")), AppLauncher.helperName(AppLauncher.appKey("a_b")))
    }

    @Test
    fun anAppsLaunchAndVideoHelpersDiffer() {
        for (pkg in packages) {
            assertNotEquals(AppLauncher.appKey(pkg), AppLauncher.videoKey(pkg))
            assertNotEquals(AppLauncher.helperName(AppLauncher.appKey(pkg)), AppLauncher.helperName(AppLauncher.videoKey(pkg)))
        }
    }

    @Test
    fun aKeyNamesItsRoleAndPackage() {
        assertEquals("launch:com.a", AppLauncher.appKey("com.a"))
        assertEquals("video:com.a", AppLauncher.videoKey("com.a"))
    }
}
