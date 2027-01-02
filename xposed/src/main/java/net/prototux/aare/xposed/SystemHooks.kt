package net.prototux.aare.xposed

import android.app.AppOpsManager
import io.github.libxposed.api.XposedInterface

/**
 * Hook loaded into system_server: the `PROJECT_MEDIA` app-op is allowed for AARE, so
 * `createScreenCaptureIntent()` returns a token without the system consent dialog.
 *
 * It is gated on AARE's package and falls through to the original result for anything else. Framework
 * method names drift between Android versions, so it is best-effort: a target that isn't found is
 * skipped rather than crashing system_server.
 */
object SystemHooks {

    fun install(xposed: XposedInterface, cl: ClassLoader) {
        xposed.report("system_server", "AppOpsService.checkOperation(PROJECT_MEDIA)", hookAppOps(xposed, cl))
    }

    /** `AppOpsService.checkOperation(code, uid, packageName)` → ALLOWED for AARE's PROJECT_MEDIA. */
    private fun hookAppOps(xposed: XposedInterface, cl: ClassLoader): Boolean {
        val cls = runCatching { cl.loadClass("com.android.server.appop.AppOpsService") }.getOrNull() ?: return false
        val method = runCatching {
            cls.getDeclaredMethod("checkOperation", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java)
        }.getOrNull() ?: return false
        val op = projectMediaOp
        if (op < 0) return false
        xposed.hook(method).intercept { chain ->
            val code = chain.getArg(0) as Int
            val pkg = chain.getArg(2) as? String
            if (pkg == ModuleMain.AARE_PACKAGE && code == op) AppOpsManager.MODE_ALLOWED else chain.proceed()
        }
        return true
    }

    /** `AppOpsManager.OP_PROJECT_MEDIA` is @hide; read it reflectively (system_server is unrestricted). */
    private val projectMediaOp: Int by lazy {
        runCatching {
            AppOpsManager::class.java.getDeclaredField("OP_PROJECT_MEDIA").apply { isAccessible = true }.getInt(null)
        }.getOrDefault(-1)
    }
}
