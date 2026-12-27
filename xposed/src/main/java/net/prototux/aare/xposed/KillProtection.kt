package net.prototux.aare.xposed

import android.content.pm.ApplicationInfo
import io.github.libxposed.api.XposedInterface

/**
 * Keeps Android from killing AARE, and the car apps it hosts, in the middle of a drive.
 *
 * When memory runs out, Android kills the apps with the highest `oom_adj` first. AARE's foreground
 * service has 200, the same as a music player in the background. This makes it 100, as for an app
 * that is visible on the phone, so other apps go first. AARE can still be killed after them.
 */
object KillProtection {

    private const val PERCEPTIBLE = 200 // ProcessList.PERCEPTIBLE_APP_ADJ
    private const val VISIBLE = 100 // ProcessList.VISIBLE_APP_ADJ

    /**
     * `OomAdjuster.setIntermediateAdjLSP(app, adj, …)` stores every priority Android works out. The
     * apps AARE is bound to (Vela, Spotify) get theirs from AARE's, so they are protected too.
     */
    fun install(xposed: XposedInterface, cl: ClassLoader): Boolean = runCatching {
        val setAdj = cl.loadClass("com.android.server.am.OomAdjuster").declaredMethods.first { it.name == "setIntermediateAdjLSP" }
        val info = cl.loadClass("com.android.server.am.ProcessRecord").getDeclaredField("info").apply { isAccessible = true }
        check(setAdj.parameterTypes[1] == Int::class.javaPrimitiveType)
        xposed.hook(setAdj).intercept { chain ->
            // Only while its service runs (200): idle in the background, AARE is an app like any other.
            val protect = chain.getArg(1) as Int in VISIBLE..PERCEPTIBLE &&
                (info.get(chain.getArg(0)) as ApplicationInfo).packageName == ModuleMain.AARE_PACKAGE
            if (protect) chain.proceed(chain.args.toTypedArray().also { it[1] = VISIBLE }) else chain.proceed()
        }
    }.isSuccess
}
