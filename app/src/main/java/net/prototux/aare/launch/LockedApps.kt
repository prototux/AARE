package net.prototux.aare.launch

/**
 * Apps that support Android Auto but refuse any host that isn't Google's (see README, "Running the
 * apps Google locks to Android Auto"): without root they never open in AARE as car apps. With a
 * launcher (Shizuku or root) AARE can still put their ordinary phone app on the car screen, which
 * is what [Settings.lockedAppsAsPhoneApps] does, with these driving rules by default:
 *
 *  - navigation apps run as launched apps with the navigation rule (their native car entry,
 *    which only ever showed "Google only", gives way to them);
 *  - media apps keep their media entry (now playing and the transport keys, from their session),
 *    and open their own app on that screen, audio only while driving (see MediaVideoScreen).
 */
object LockedApps {
    val NAVIGATION: Set<String> = setOf(
        "com.waze",
        "com.google.android.apps.maps",
        "ru.dublgis.dgismobile",
        "ru.yandex.yandexmaps",
        "ru.yandex.yandexnavi",
        "net.easypark.android",
    )

    val MEDIA: Set<String> = setOf(
        "com.spotify.music",
        "com.google.android.apps.youtube.music",
        "com.soundcloud.android",
        "com.aspiro.tidal",
    )

    fun isLockedNavigation(pkg: String) = pkg in NAVIGATION
    fun isLockedMedia(pkg: String) = pkg in MEDIA

    /**
     * The driving rules in effect: these apps' defaults when [enabled], under the user's own [rules]
     * (a rule the user picked for one of them wins).
     */
    fun withDefaults(rules: Map<String, StandaloneDrivingRule>, enabled: Boolean): Map<String, StandaloneDrivingRule> {
        if (!enabled) return rules
        return NAVIGATION.associateWith { StandaloneDrivingRule.NAVIGATION } +
            MEDIA.associateWith { StandaloneDrivingRule.AUDIO_ONLY } + rules
    }
}
