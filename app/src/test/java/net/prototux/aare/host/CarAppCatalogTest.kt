package net.prototux.aare.host

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarAppCatalogTest {
    private val navTemplates = CarAppInfo.PERMISSION_NAVIGATION_TEMPLATES
    private val accessSurface = CarAppInfo.PERMISSION_ACCESS_SURFACE
    private val navCategory = setOf(CarAppInfo.CATEGORY_NAVIGATION)

    @Test
    fun categoryAndPermissionMakeItANavigationApp() {
        assertTrue(decideIsNavigation(navCategory, setOf(navTemplates, accessSurface)))
    }

    @Test
    fun categoryAloneIsNotEnough() {
        // Any app can declare the category in its manifest; only the permission request proves it.
        assertFalse(decideIsNavigation(navCategory, emptySet()))
        assertFalse(decideIsNavigation(navCategory, setOf(accessSurface)))
    }

    @Test
    fun permissionAloneWithoutTheCategoryIsNotEnough() {
        assertFalse(decideIsNavigation(emptySet(), setOf(navTemplates, accessSurface)))
    }

    @Test
    fun neitherMeansNotNavigation() {
        assertFalse(decideIsNavigation(emptySet(), emptySet()))
    }

    @Test
    fun otherCategoriesDoNotMatter() {
        val categories = setOf(CarAppInfo.CATEGORY_POI, CarAppInfo.CATEGORY_IOT)
        assertFalse(decideIsNavigation(categories, setOf(navTemplates)))
    }
}

class CarAppListingTest {
    private val service = "com.example.CarService"

    @Test
    fun ordinaryAppsAreListed() {
        assertTrue(listedAsCarApp("com.example", service, setOf(CarAppInfo.CATEGORY_NAVIGATION)))
        assertTrue(listedAsCarApp("com.example", service, emptySet()))
    }

    @Test
    fun hiddenServicesAreNeverListed() {
        assertFalse(listedAsCarApp("us.zoom.videomeetings", "com.zipow.videobox.auto.ZmAutoMeetingService", emptySet()))
        // Google Messages' car screen crashes outside Google's own host: AARE's own screen instead.
        assertFalse(listedAsCarApp("com.google.android.apps.messaging", "com.google.android.apps.messaging.auto.MessagingTemplateScreenServiceModule",
            setOf(CarAppInfo.CATEGORY_MESSAGING)))
        assertFalse(listedAsCarApp("us.zoom.videomeetingsforgood", "com.zipow.videobox.auto.ZmAutoMeetingServiceV2", emptySet()))
        // What Google's Android Auto is made of isn't an app, its games and calendar are.
        val gearhead = "com.google.android.projection.gearhead"
        assertFalse(listedAsCarApp(gearhead, "com.google.android.apps.auto.components.system.applauncher.LauncherCarAppService", emptySet()))
        assertTrue(listedAsCarApp(gearhead, "com.google.android.apps.auto.components.gearsnacks.GearSnacksService", emptySet()))
        // Another service of the same app is.
        assertTrue(listedAsCarApp("us.zoom.videomeetings", "com.zipow.videobox.auto.OtherService", emptySet()))
    }

    @Test
    fun settingsScreensAreNotApps() {
        assertFalse(listedAsCarApp("com.example", service, setOf(CarAppInfo.CATEGORY_SETTINGS)))
    }

    @Test
    fun aSettingsScreenThatIsAlsoAnAppIsListed() {
        assertTrue(listedAsCarApp("com.example", service, setOf(CarAppInfo.CATEGORY_SETTINGS, CarAppInfo.CATEGORY_POI)))
        assertTrue(listedAsCarApp("com.example", service, setOf(CarAppInfo.CATEGORY_SETTINGS, CarAppInfo.CATEGORY_NAVIGATION)))
        // A feature (the cluster) or a non-Car-App category doesn't make a settings screen an app.
        assertFalse(listedAsCarApp("com.example", service, setOf(CarAppInfo.CATEGORY_SETTINGS, CarAppInfo.CATEGORY_CLUSTER)))
        assertFalse(listedAsCarApp("com.example", service, setOf(CarAppInfo.CATEGORY_SETTINGS, "android.intent.category.DEFAULT")))
    }

    @Test
    fun messagingAppsAreListedWithoutTheGoogleApp() {
        // AARE runs on phones without the Google app.
        assertTrue(listedAsCarApp("com.example", service, setOf(CarAppInfo.CATEGORY_MESSAGING)))
    }

    @Test
    fun aServiceOnlyGooglesCarAppMayBindIsSkipped() {
        // Google's Assistant: its car service needs gearhead's START_PROJECTED_ACTIVITY.
        assertFalse(CarAppCatalog.canBind("com.google.android.gms.permission.START_PROJECTED_ACTIVITY") { false })
        assertTrue(CarAppCatalog.canBind("some.permission.AARE.holds") { true })
        assertTrue(CarAppCatalog.canBind(null) { false })
    }
}
