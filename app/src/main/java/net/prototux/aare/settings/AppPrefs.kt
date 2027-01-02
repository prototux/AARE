package net.prototux.aare.settings

import android.content.SharedPreferences
import androidx.core.content.edit

/** AARE itself: updates, certificates, permissions and logs. */
class AppPrefs internal constructor(private val prefs: SharedPreferences) {
    /**
     * The user allowed root, for the whole app (see Root). It was root_audio, which only the car
     * audio screen set: still read until the first write, which drops it.
     */
    var rootAllowed: Boolean
        get() = prefs.getBoolean("root_allowed", prefs.getBoolean("root_audio", false))
        set(v) = prefs.edit { putBoolean("root_allowed", v); remove("root_audio") }

    /** Runtime permissions setup has asked for at least once, to tell a dismissed dialog from a refusal for good. */
    var requestedPermissions: Set<String> by prefs.texts("requested_permissions")

    /** Check GitHub for a newer release and warn on the home screen. Off never touches the network. */
    var checkUpdates: Boolean by prefs.boolean("check_updates", true)

    // Update-check cache (see UpdateChecker): the latest release seen and its page, when we last
    // asked, and the version the user dismissed. Versions are stored without a leading "v".
    var updateLatestVersion: String? by prefs.textOrNull("update_latest_version")
    var updateLatestUrl: String? by prefs.textOrNull("update_latest_url")
    var updateLastCheckMs: Long by prefs.long("update_last_check_ms", 0)
    var updateDismissedVersion: String? by prefs.textOrNull("update_dismissed_version")

    /**
     * Replace the downloaded certificate when a newer one is published (see CertificateUpdates).
     * Off by default: it means a daily request to a third-party repository.
     */
    var certAutoUpdate: Boolean by prefs.boolean("cert_auto_update", false)

    /** The setup's certificate step was skipped: not asked again there (About still offers the download). */
    var certStepSkipped: Boolean by prefs.boolean("cert_step_skipped", false)

    // Certificate-update state (see CertificateUpdates): when the repository was last asked, and
    // the expiry warning already notified and the one dismissed, as "name|expired" keys.
    var certUpdateLastCheckMs: Long by prefs.long("cert_update_last_check_ms", 0)
    var certExpiryNotified: String? by prefs.textOrNull("cert_expiry_notified")
    var certExpiryDismissed: String? by prefs.textOrNull("cert_expiry_dismissed")

    /** Show the settings for testers and unusual cars too (`ExpertPart`). Off on a new install ([net.prototux.aare.Settings.settleDefaults]). */
    var expertSettings: Boolean by prefs.boolean("expert_settings", true)

    /** Copy everything AARE logs to text files (see [net.prototux.aare.devlog.DevLog]); off deletes them. */
    var developerMode: Boolean by prefs.boolean("developer_mode", false)

    /** Mask personal data in the developer log's files. */
    var developerLogPrivacy: Boolean by prefs.boolean("developer_log_privacy", true)

    /** Write the protocol frame trace to the in-app connection log too, to capture it without adb. */
    var verboseProtocolLog: Boolean by prefs.boolean("verbose_protocol_log", false)

    /** "Don't show again" on the Android 6/7 notice (MainActivity). OK alone shows it again next launch. */
    var oldAndroidNoticeDismissed: Boolean by prefs.boolean("old_android_notice_dismissed", false)

    /** The same for the legacy version's notice: that it is best effort. */
    var legacyNoticeDismissed: Boolean by prefs.boolean("legacy_notice_dismissed", false)
}
