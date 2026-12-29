package net.prototux.aare.privileged

import android.os.Build

/**
 * What AARE may do with elevated rights at one moment: Shizuku (running, and allowing AARE) and
 * root (allowed by the user), and the gate of each feature that uses them. Pure, so the gates are
 * tested on the JVM; [Privileged] reads the phone and keeps the current state.
 *
 * Each gate is the one its feature checked before they were gathered here, unchanged: some look
 * stricter than they need to be (noted below), and loosening one is a change of its own.
 */
data class PrivilegedState(
    /** The phone's Android version (Build.VERSION.SDK_INT). */
    val sdk: Int,
    /** Shizuku's binder answers and it is version 11 or later (the user services AARE binds). */
    val shizukuRunning: Boolean,
    /** Whether Shizuku allows AARE; null when Shizuku doesn't run or its answer couldn't be read. */
    val shizukuPermission: Boolean?,
    /** The user allowed root and su granted it (see Root.ask): the stored setting. */
    val rootAllowed: Boolean,
    /** An su binary is there (Root.found): a hint for the setup screens, root is used only once [rootAllowed]. */
    val rootFound: Boolean,
    /**
     * su refused AARE in this run (the root manager said no, or su is gone), although [rootAllowed]:
     * root counts as unavailable until the user asks for it again or AARE starts again. Not stored.
     */
    val rootRefused: Boolean = false,
) {
    /** Root can be used now: allowed, and not refused since. Every root gate starts from this. */
    val rootUsable: Boolean get() = rootAllowed && !rootRefused

    /** Shizuku runs and allows AARE, whatever the Android version: each feature adds its own gate. */
    val shizukuReady: Boolean get() = shizukuRunning && shizukuPermission == true

    /** Shizuku runs but hasn't allowed AARE yet. */
    val shizukuNeedsPermission: Boolean get() = shizukuRunning && shizukuPermission == false

    /** Car audio through Shizuku: Android 12+, where the shell can attribute the recording. */
    val audioShizuku: Boolean get() = sdk >= Build.VERSION_CODES.S && shizukuReady

    /** Car audio through root: Android 12+, where the helper can record as the shell. */
    val audioRoot: Boolean get() = sdk >= Build.VERSION_CODES.S && rootUsable

    /** The Shizuku audio helper itself, for whichever feature: no version gate, its callers have theirs. */
    val shellAudioHelper: Boolean get() = shizukuReady

    /** The car's mic for phone apps through Shizuku: Android 10+ (the recording details the shell needs). */
    val carMicShizuku: Boolean get() = sdk >= Build.VERSION_CODES.Q && shizukuReady

    /**
     * The car's mic for phone apps through root: the root audio helper, so [audioRoot]'s Android 12+,
     * stricter than the Shizuku path's 10+ (the mic injection may not need the attribution that the
     * capture needs).
     */
    val carMicRoot: Boolean get() = audioRoot

    /** The car's mic for phone apps, by either path. */
    val carMic: Boolean get() = carMicShizuku || carMicRoot

    /**
     * The app launcher (phone apps and the assistant on the car screen) through Shizuku. It shares
     * [audioShizuku]'s Android 12+ gate, which looks stricter than needed: hosting an app has
     * nothing to do with audio attribution.
     */
    val launcherShizuku: Boolean get() = audioShizuku

    /** The app launcher through root: [audioRoot]'s Android 12+, likewise stricter than it looks needed. */
    val launcherRoot: Boolean get() = audioRoot

    /** The app launcher by either path. */
    val appLauncher: Boolean get() = launcherShizuku || launcherRoot

    /** Switching the phone's location on and off for a drive: it runs in the launcher's helper, so its gate. */
    val locationSwitch: Boolean get() = appLauncher

    /**
     * Starting the location bridge for car apps (LocationBridgeService) at a drive's start: a fixed
     * command of the launcher's helper, so its gate. Android 11 brought the rule it works around
     * (no while-in-use location for a foreground service started from the background).
     */
    val locationBridge: Boolean get() = appLauncher

    /** Switching the phone's 2G off and on, to have it look for a better network: it runs in the launcher's helper, so its gate. */
    val networkSwitch: Boolean get() = appLauncher

    /** Opening the assistant's voice session on the phone through the launcher's helper, which works with AARE in the background. */
    val voiceSession: Boolean get() = appLauncher

    /** Approving the car's Wi-Fi network through Shizuku: [audioShizuku]'s Android 12+, stricter than it looks needed. */
    val wifiApproval: Boolean get() = audioShizuku

    /** Answering the car's Bluetooth pairing through Shizuku: [audioShizuku]'s Android 12+, stricter than it looks needed. */
    val bluetoothPairing: Boolean get() = audioShizuku

    /** The setup grants through Shizuku (AARE's permissions, notification access, the other projection app): any version. */
    val setupGrants: Boolean get() = shizukuReady

    companion object {
        /**
         * The state from Shizuku's answers: [running] (binder alive, version 11+) is asked first, and
         * [allows] only when it runs, as Shizuku's permission check needs its binder. A call that
         * throws reads as "no" for [running] and as unknown for [allows].
         */
        fun read(
            sdk: Int,
            running: () -> Boolean,
            allows: () -> Boolean,
            rootAllowed: Boolean,
            rootFound: Boolean,
            rootRefused: Boolean = false,
        ): PrivilegedState {
            val up = runCatching(running).getOrDefault(false)
            return PrivilegedState(
                sdk = sdk,
                shizukuRunning = up,
                shizukuPermission = if (up) runCatching(allows).getOrNull() else null,
                rootAllowed = rootAllowed,
                rootFound = rootFound,
                rootRefused = rootRefused,
            )
        }
    }
}
