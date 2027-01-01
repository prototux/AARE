package net.prototux.aare.host

import net.prototux.aare.ui.car.CarAppKind
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which entries hiding a package on the phone takes off the car's app list (CarRuntime.inAppList). */
class StandaloneListingTest {
    private val pkg = "com.example.music"
    private val native = listOf(CarAppKind.TEMPLATED, CarAppKind.NAVIGATION, CarAppKind.ASSISTANT, CarAppKind.MEDIA, CarAppKind.MESSAGING)

    @Test
    fun aStandalonePickShowsEvenWhenItsPackageIsHidden() {
        assertTrue(CarRuntime.inAppList(pkg, CarAppKind.STANDALONE, hidden = setOf(pkg)))
    }

    @Test
    fun hidingAPackageStillTakesItsNativeEntriesOff() {
        // Also when the same package is picked as a standalone app: that pick doesn't bring them back.
        native.forEach { assertFalse("$it", CarRuntime.inAppList(pkg, it, hidden = setOf(pkg))) }
    }

    @Test
    fun aVisiblePackageKeepsItsNativeEntriesNextToItsStandalonePick() {
        // The standalone version is parked-only by default: the native media entry is what keeps
        // working while driving, so a pick never replaces it.
        native.forEach { assertTrue("$it", CarRuntime.inAppList(pkg, it, hidden = emptySet())) }
        assertTrue(CarRuntime.inAppList(pkg, CarAppKind.STANDALONE, hidden = emptySet()))
    }

    @Test
    fun hidingAnotherPackageChangesNothing() {
        (native + CarAppKind.STANDALONE).forEach { assertTrue("$it", CarRuntime.inAppList(pkg, it, hidden = setOf("com.example.other"))) }
    }
}
