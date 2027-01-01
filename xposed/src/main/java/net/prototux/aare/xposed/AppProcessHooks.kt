package net.prototux.aare.xposed

import android.os.Binder
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam

/**
 * Hooks loaded into a projection client app (anything in scope that isn't AARE or the system).
 *
 * Two kinds of app refuse a non-Google host, each with its own gate and one hook:
 *
 *  - **Car App Library apps** (Waze, and any `androidx.car.app` app with a host allowlist) reject a
 *    host whose signing certificate isn't on their list, in `HostValidator.isValidHost`.
 *  - **Google Maps** uses the private `ICarProjection` protocol and checks `CAPTURE_VIDEO_OUTPUT`
 *    (a signature permission an ordinary app can't hold) on the binding host, inside its own
 *    process, on every projection transaction.
 *
 * Each hook is scoped to AARE as the host and falls through to the original otherwise, so a real
 * Google Android Auto session is never affected.
 */
object AppProcessHooks {

    /** Google Maps: the app that uses the private ICarProjection protocol. */
    private const val MAPS_PACKAGE = "com.google.android.apps.maps"

    private const val CAPTURE_VIDEO_OUTPUT = "android.permission.CAPTURE_VIDEO_OUTPUT"
    private const val PERMISSION_GRANTED = 0 // PackageManager.PERMISSION_GRANTED

    fun install(xposed: XposedInterface, param: PackageLoadedParam) {
        val cl = param.defaultClassLoader
        xposed.report(param.packageName, "HostValidator.isValidHost", hookHostValidator(xposed, cl))
        if (param.packageName == MAPS_PACKAGE) {
            xposed.report(param.packageName, "CAPTURE_VIDEO_OUTPUT check", hookCaptureVideoOutput(xposed, cl))
        }
    }

    /**
     * `HostValidator.isValidHost(HostInfo)` → true when the host is AARE, so a Car App Library app
     * accepts AARE despite its non-Google signing certificate. (Waze's rejection is exactly this.)
     * Some builds rename the class (Spotify), but `CarAppBinder.getHostValidator()` still returns it.
     */
    private fun hookHostValidator(xposed: XposedInterface, cl: ClassLoader): Boolean {
        val validator = runCatching { cl.loadClass("androidx.car.app.validation.HostValidator") }
            .recoverCatching { cl.loadClass("androidx.car.app.CarAppBinder").getDeclaredMethod("getHostValidator").returnType }
            .getOrNull() ?: return false
        // Method names can be renamed too. Only the host checks take one argument and return a boolean.
        val checks = validator.declaredMethods.filter { it.returnType == Boolean::class.javaPrimitiveType && it.parameterCount == 1 }
        checks.forEach { check ->
            xposed.hook(check).intercept { chain -> if (isAare(chain.getArg(0))) true else chain.proceed() }
        }
        return checks.isNotEmpty()
    }

    /**
     * `ContextImpl.checkCallingPermission(CAPTURE_VIDEO_OUTPUT)` → granted when the IPC caller is
     * AARE. Google Maps runs this check on the host that binds its projection service; granting it
     * only for AARE's uid lets AARE host Maps' projected activity, and leaves every other caller and
     * every other permission untouched.
     */
    private fun hookCaptureVideoOutput(xposed: XposedInterface, cl: ClassLoader): Boolean {
        val contextImpl = runCatching { cl.loadClass("android.app.ContextImpl") }.getOrNull() ?: return false
        val method = runCatching {
            contextImpl.getDeclaredMethod("checkCallingPermission", String::class.java)
        }.getOrNull() ?: return false
        xposed.hook(method).intercept { chain ->
            if (chain.getArg(0) == CAPTURE_VIDEO_OUTPUT && Binder.getCallingUid() == aareUid) {
                PERMISSION_GRANTED
            } else {
                chain.proceed()
            }
        }
        return true
    }

    /** Whether a `HostInfo` is AARE. Its only int is the uid, whatever the field is called. */
    private fun isAare(hostInfo: Any?): Boolean = runCatching {
        val field = hostInfo!!.javaClass.declaredFields.single { it.type == Int::class.javaPrimitiveType }
        field.isAccessible = true
        field.getInt(hostInfo) == aareUid
    }.getOrDefault(false)

    /**
     * AARE's app uid, or null while this app can't see AARE. Android hides it until AARE first binds the
     * app, which can be long after the hooks went in (a reboot), so it is looked up when a check needs it.
     */
    internal var aareUid: Int? = null
        get() {
            if (field == null) field = runCatching {
                val ctx = Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null) as android.content.Context
                ctx.packageManager.getApplicationInfo(ModuleMain.AARE_PACKAGE, 0).uid
            }.getOrNull()
            return field
        }
        private set
}
