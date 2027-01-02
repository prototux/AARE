package net.prototux.aare.xposed

import android.content.pm.ApplicationInfo
import io.github.libxposed.api.XposedInterface

/**
 * Keeps Android from killing AARE, and the car apps it hosts, in the middle of a drive.
 *
 * When memory runs out, Android kills the apps with the highest `oom_adj` first, and never one below
 * 0. AARE's foreground service has 200, so it can be killed. This makes it -700, as for Bluetooth and
 * other services the system can't do without. It closes nothing itself.
 */
object KillProtection {

    private const val PERCEPTIBLE = 200 // ProcessList.PERCEPTIBLE_APP_ADJ
    private const val PERSISTENT_SERVICE = -700 // ProcessList.PERSISTENT_SERVICE_ADJ

    /**
     * `OomAdjuster.setIntermediateAdjLSP(app, adj, …)` stores every priority Android works out. The
     * apps AARE is bound to (Vela, Spotify) get theirs from AARE's, so they are protected too.
     */
    fun install(xposed: XposedInterface, cl: ClassLoader): Boolean = runCatching {
        val setAdj = cl.loadClass("com.android.server.am.OomAdjuster").declaredMethods.first { it.name == "setIntermediateAdjLSP" }
        val info = cl.loadClass("com.android.server.am.ProcessRecord").getDeclaredField("info").apply { isAccessible = true }
        check(setAdj.parameterTypes[1] == Int::class.javaPrimitiveType)
        xposed.hook(setAdj).intercept { chain ->
            // Above 200 AARE is idle in the background: then it's an app like any other.
            val protect = chain.getArg(1) as Int in 0..PERCEPTIBLE &&
                (info.get(chain.getArg(0)) as ApplicationInfo).packageName == ModuleMain.AARE_PACKAGE
            if (protect) chain.proceed(chain.args.toTypedArray().also { it[1] = PERSISTENT_SERVICE }) else chain.proceed()
        }
    }.isSuccess
}
