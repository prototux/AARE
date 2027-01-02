package net.prototux.aare.root

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import net.prototux.aare.Settings
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.privileged.runFixed

/**
 * Root, as one permission for the whole app: car audio, phone apps and the assistant on the car
 * screen, the phone's location switch. AARE never runs su before the user allows it ([ask]): until
 * then it only looks for it ([found]).
 */
object Root {
    /** Where root managers put su (Magisk, KernelSU, APatch…), besides PATH. */
    private val KNOWN_DIRS = listOf("/system/bin", "/system/xbin", "/sbin", "/su/bin", "/product/bin", "/debug_ramdisk")

    /** How long [ask] waits for su, the root manager's prompt included. */
    // Longer than a root manager's own prompt (Magisk: 10 s by default), so the user's answer is what we read.
    private const val ASK_TIMEOUT_MS = 30_000L

    /**
     * Whether an su binary is there, without running it. Only a hint: a root manager may hide it
     * from apps, so asking stays possible either way.
     */
    fun found(path: String? = System.getenv("PATH"), exists: (String) -> Boolean = { File(it).exists() }): Boolean =
        (path.orEmpty().split(':') + KNOWN_DIRS).filter { it.isNotBlank() }.distinct().any { exists("$it/su") }

    /** The user allowed root, and su granted it: the stored setting ([Privileged] adds whether su refused since). */
    fun allowed(context: Context): Boolean = Settings(context).app.rootAllowed

    /**
     * Runs `su -c id` once, off the main thread (the root manager asks the user), and allows root if
     * it answers as uid 0. A clear no (su gone, or it answered as anyone else) marks root refused for
     * this run ([Privileged.rootRefused]); a yes lifts that. [onResult] runs on the main thread.
     */
    fun ask(context: Context, onResult: (Boolean) -> Unit) {
        val app = context.applicationContext
        val settings = Settings(app)
        Thread {
            val r = runFixed(listOf("su", "-c", "id"), ASK_TIMEOUT_MS)
            val granted = r.output.contains("uid=0")
            if (granted) settings.app.rootAllowed = true
            when {
                granted -> Privileged.rootGranted(app)
                // No answer in time (a prompt left open) is no answer: not a refusal.
                r.timedOut -> Privileged.refresh(app)
                else -> Privileged.rootRefused(app)
            }
            Handler(Looper.getMainLooper()).post { onResult(granted) }
        }.apply { isDaemon = true }.start()
    }

    /** No more root: nothing starts a root helper from now on. */
    fun forbid(context: Context) {
        Settings(context).app.rootAllowed = false
        Privileged.refresh(context)
    }
}
