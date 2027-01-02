package net.prototux.aare.permissions

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import net.prototux.aare.mirror.MirrorTouchService
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.service.ProjectionService
import net.prototux.aare.setup.SetupPermissions
import net.prototux.aare.transport.wireless.CarCompanion

/**
 * Every permission and right AARE checks before it uses one: the check ([granted]), the Android
 * versions where it exists ([appliesOn]), the screen that fixes it ([fixIntent]) and whether the
 * Shizuku setup can grant it ([shizukuGrant]). Each check is written here once; screens and
 * features read it from here.
 *
 * [granted] is what the user or Android allowed. Whether a service runs now is another question:
 * the notification listener can be allowed but not bound yet (CarNotificationListener.instance),
 * the touch service enabled but not connected yet (MirrorTouchService.instance). Code about to use
 * the service asks it, where it does.
 */
enum class Capability(
    /** The first Android version where it exists and can be asked for. */
    private val since: Int,
    /** How the Shizuku setup grants it (ShizukuSetup's commands), or null when it can't. */
    val shizukuGrant: ShizukuGrant? = null,
) {
    /** The runtime permissions the setup asks for ([SetupPermissions.forSdk]); asked for in AARE. */
    RUNTIME_PERMISSIONS(Build.VERSION_CODES.M, ShizukuGrant.PERMISSIONS) {
        override fun granted(context: Context) =
            SetupPermissions.forSdk(Build.VERSION.SDK_INT).all { hasPermission(context, it) }
    },

    /** Notification access: messages, the caller and the phone's turn-by-turn. */
    NOTIFICATION_LISTENER(Build.VERSION_CODES.M, ShizukuGrant.NOTIFICATION_LISTENER) {
        override fun granted(context: Context) =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        override fun fixIntent(context: Context) = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    },

    /** Do Not Disturb access (notification policy), to turn it on while driving. */
    DO_NOT_DISTURB(Build.VERSION_CODES.M) {
        override fun granted(context: Context) =
            context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

        override fun fixIntent(context: Context) = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
    },

    /** The accessibility service that touches the phone's screen from the car (MirrorTouchService) is enabled. */
    ACCESSIBILITY_TOUCH(Build.VERSION_CODES.M) {
        override fun granted(context: Context) =
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':').any { ComponentName.unflattenFromString(it) == ComponentName(context, MirrorTouchService::class.java) }

        override fun fixIntent(context: Context) = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
    },

    /** AARE is the phone's mock location app (Developer options > Select mock location app), to feed it the car's GPS. */
    MOCK_LOCATION(Build.VERSION_CODES.M) {
        override fun granted(context: Context) = runCatching {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName)
                else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_MOCK_LOCATION, Process.myUid(), context.packageName)
            mode == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)

        override fun fixIntent(context: Context) = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
    },

    /**
     * Location all the time (Android 10+; before, the foreground permission includes it). Opt-in:
     * only the user can grant it, in AARE's app settings (Location > Allow all the time).
     */
    BACKGROUND_LOCATION(Build.VERSION_CODES.Q) {
        override fun granted(context: Context) = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            hasPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

        override fun fixIntent(context: Context) = appDetails(context)
    },

    /**
     * A screen-capture consent is held (by ProjectionService, for the car audio and the phone's
     * screen). [fixIntent] is Android's consent dialog, started for its result.
     */
    SCREEN_CAPTURE(Build.VERSION_CODES.M) {
        override fun granted(context: Context) = ProjectionService.state.value.audioCapture

        override fun fixIntent(context: Context): Intent? {
            val mpm = context.getSystemService(MediaProjectionManager::class.java) ?: return null
            // Audio capture takes whatever app is shared: the shared app only picks the video, which
            // car audio doesn't use. "A single app" avoids Android's screen-share protections, which
            // mute notifications while the entire screen is shared; the phone screen needs the
            // entire screen.
            return when {
                Build.VERSION.SDK_INT < 34 -> mpm.createScreenCaptureIntent()
                net.prototux.aare.Settings(context).sound.keepNotificationsWhileCapturing ->
                    mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForUserChoice())
                else -> mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            }
        }
    },

    /**
     * At least one car associated as a companion device (Android 13+, on phones with the feature:
     * [CarCompanion.supported]). Each car is associated in AARE, through Android's dialog.
     */
    COMPANION_DEVICE(Build.VERSION_CODES.TIRAMISU) {
        override fun granted(context: Context) = CarCompanion.cars(context).isNotEmpty()
    },

    /** Shizuku runs and allows AARE (Shizuku's own floor is Android 7); asked for in AARE, through Shizuku. */
    SHIZUKU(Build.VERSION_CODES.N) {
        override fun granted(context: Context) = Privileged.now(context).shizukuReady
    },

    /** Root allowed by the user and not refused by su since; asked for in AARE (Root.ask). */
    ROOT(Build.VERSION_CODES.M) {
        override fun granted(context: Context) = Privileged.now(context).rootUsable
    },

    /** AARE installed as a privileged system app (MODIFY_AUDIO_ROUTING): the audio policy capture. Nothing to open. */
    PRIVILEGED_AUDIO(Build.VERSION_CODES.M) {
        override fun granted(context: Context) = hasPermission(context, "android.permission.MODIFY_AUDIO_ROUTING")
    };

    /** Whether it is granted now. Reads the phone; any thread. */
    abstract fun granted(context: Context): Boolean

    /** Whether it exists on Android [sdk] (Build.VERSION.SDK_INT): a screen shows it only there. */
    fun appliesOn(sdk: Int): Boolean = sdk >= since

    /**
     * The system screen (or dialog) that grants it, or null when AARE asks for it itself (a runtime
     * request, Shizuku's or su's prompt, the companion dialog) or nothing can. A screen starts it
     * with AARE's app settings as the fallback: some phones lack a settings screen.
     */
    open fun fixIntent(context: Context): Intent? = null

    /** How the Shizuku setup grants a capability: only these, with ShizukuSetup's commands. */
    enum class ShizukuGrant {
        /** `pm grant` for each missing runtime permission (ShizukuSetup.grant). */
        PERMISSIONS,

        /** `cmd notification allow_listener` (ShizukuSetup.allowListener). */
        NOTIFICATION_LISTENER,
    }

    companion object {
        /** The one runtime-permission check: whether AARE holds [permission]. */
        fun hasPermission(context: Context, permission: String): Boolean =
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

        /** AARE's own page in the system settings: permissions, and the fallback of every [fixIntent]. */
        fun appDetails(context: Context) =
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    }
}
