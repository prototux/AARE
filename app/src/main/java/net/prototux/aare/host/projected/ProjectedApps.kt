package net.prototux.aare.host.projected

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.drawable.toBitmap
import net.prototux.aare.setup.ShizukuSetup

/** An installed app with an Android Auto screen of its own, drawn through the private `ICarProjection` protocol ([ProjectedLauncher]). */
data class ProjectedApp(
    val service: ComponentName,
    val label: String,
    val icon: Bitmap?,
) {
    val packageName: String get() = service.packageName
}

/** Such apps can't be found by an intent: the service is exported, but names no action. So the known ones are listed. */
object ProjectedApps {
    /** The service of each by its package. Navigation apps, all of them. */
    private val KNOWN = mapOf(
        "com.google.android.apps.maps" to "com.google.android.apps.gmm.car.GmmCarProjectionService",
    )

    fun known(packageName: String): Boolean = packageName in KNOWN

    /**
     * These apps load a part of their car screen from the Android Auto app's code, and end at once where that is missing.
     * A disabled Android Auto has it.
     */
    fun androidAutoIsThere(context: Context): Boolean =
        isWhole(runCatching { context.packageManager.getPackageInfo(ShizukuSetup.ANDROID_AUTO, 0).versionName }.getOrNull())

    /** Phones come with a stub of Android Auto, which has none of its code until its first update. */
    internal fun isWhole(androidAuto: String?): Boolean = androidAuto != null && !androidAuto.endsWith("-stub")

    /** Those on this phone. */
    fun installed(context: Context, iconSizePx: Int = 128): List<ProjectedApp> = KNOWN.keys.mapNotNull { find(context, it, iconSizePx) }

    fun find(context: Context, packageName: String, iconSizePx: Int = 128): ProjectedApp? {
        val service = ComponentName(packageName, KNOWN[packageName] ?: return null)
        val pm = context.packageManager
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= 33) pm.getServiceInfo(service, PackageManager.ComponentInfoFlags.of(0))
            else @Suppress("DEPRECATION") pm.getServiceInfo(service, 0)
        }.getOrNull() ?: return null
        if (!info.exported || !info.applicationInfo.enabled || !androidAutoIsThere(context)) return null
        return ProjectedApp(service, info.applicationInfo.loadLabel(pm).toString(),
            runCatching { info.applicationInfo.loadIcon(pm).toBitmap(iconSizePx, iconSizePx) }.getOrNull())
    }
}
