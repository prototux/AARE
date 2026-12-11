package net.prototux.aare.launch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LockedAppsTest {
    @Test fun offLeavesTheUserRulesAlone() {
        val user = mapOf("com.example" to StandaloneDrivingRule.AUDIO_ONLY)
        assertEquals(user, LockedApps.withDefaults(user, enabled = false))
        assertNull(LockedApps.withDefaults(emptyMap(), enabled = false)["com.waze"])
    }

    @Test fun lockedAppsGetTheirDefaults() {
        val rules = LockedApps.withDefaults(emptyMap(), enabled = true)
        assertEquals(StandaloneDrivingRule.NAVIGATION, rules["com.waze"])
        assertEquals(StandaloneDrivingRule.NAVIGATION, rules["com.google.android.apps.maps"])
        assertEquals(StandaloneDrivingRule.AUDIO_ONLY, rules["com.spotify.music"])
    }

    @Test fun theUsersOwnRuleWins() {
        val rules = LockedApps.withDefaults(mapOf("com.waze" to StandaloneDrivingRule.PARKED_ONLY), enabled = true)
        assertEquals(StandaloneDrivingRule.PARKED_ONLY, rules["com.waze"])
    }

    @Test fun wazeIsShownWhileDriving() {
        val rules = LockedApps.withDefaults(emptyMap(), enabled = true)
        assertEquals(StandaloneDisplay.SHOWN, standaloneDisplay(rules["com.waze"], drivingRestricted = true, navigation = true))
        assertEquals(StandaloneDisplay.AUDIO_ONLY, standaloneDisplay(rules["com.spotify.music"], drivingRestricted = true, navigation = false))
    }
}
