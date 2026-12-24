package net.prototux.aare.root

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.system.exitProcess
import net.prototux.aare.BuildConfig
import net.prototux.aare.privileged.Privileged
import net.prototux.aare.privileged.endedWithin

/**
 * How a root helper of AARE's own (`su` + `app_process`, the scrcpy way) hands its binder to the
 * app. A pipe can't carry a live binder, so the helper broadcasts it, targeted at AARE. AARE's
 * receiver has to be exported (the helper runs as another uid), so any installed app could send it
 * a binder of its own as well: each start makes a one-time [newToken], written to the helper's
 * stdin, and a broadcast without it is dropped. Only AARE and the helper see the token: it isn't on
 * the command line, nor in the root manager's log.
 *
 * The helper also ends when its stdin does ([exitWithApp]): AARE closes it, or dies. Killing the su
 * process alone may not reach the helper.
 */
object RootHandover {
    private const val TAG = "AareRootHandover"
    const val EXTRA_TOKEN = "token"
    const val EXTRA_BUNDLE = "bundle"
    const val EXTRA_BINDER = "binder"
    private const val TOKEN_BYTES = 32
    /** How long a helper that gave no binder gets to show whether it ended by itself. */
    private const val END_WAIT_MS = 200L
    /** How much of su's and the helper's output is kept to explain a failure. */
    private const val KEPT_OUTPUT = 500
    /** su's exit code when the root manager denies the request (EACCES). */
    private const val SU_DENIED_EXIT = 13

    fun newToken(random: SecureRandom = SecureRandom()): String =
        ByteArray(TOKEN_BYTES).also(random::nextBytes).joinToString("") { "%02x".format(it) }

    /** Whether a broadcast's [sent] token is this start's [expected] one (in constant time). */
    fun matches(expected: String, sent: String?): Boolean =
        sent != null && MessageDigest.isEqual(expected.toByteArray(), sent.toByteArray())

    /**
     * The line su's shell runs to start [mainClass] from [apk] with [args]: every one of them
     * quoted ([quote]), so none can end the command or start another.
     */
    fun command(apk: String, mainClass: String, args: List<String>): String =
        (listOf("CLASSPATH=" + quote(apk), "app_process", "/", quote(mainClass)) + args.map(::quote)).joinToString(" ")

    /** [s] as one word for a POSIX shell, taken as it is: in single quotes, each ' written as '\''. */
    fun quote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /** A running helper: [binder] is what it handed back. */
    class Helper(private val process: Process, val binder: IBinder) {
        /** Ends the helper: its stdin closes, so it exits; the su process goes too. */
        fun stop() {
            runCatching { process.outputStream.close() }
            runCatching { process.destroy() }
        }
    }

    /**
     * Starts [mainClass] (in AARE's APK) as root with [args], and waits up to [timeoutS] seconds for
     * its binder, sent as [action]. Null if su refused, the helper failed, or nothing came in time;
     * su refusing (or gone) also marks root refused for this run ([Privileged.rootRefused]).
     * Blocks: call it off the main thread.
     */
    fun start(context: Context, mainClass: String, action: String, args: List<String>, timeoutS: Long = 8): Helper? {
        val token = newToken()
        val binder = AtomicReference<IBinder?>()
        val got = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                // Any app can send this broadcast, with extras AARE can't read: reading those throws.
                val sent = runCatching { intent?.getStringExtra(EXTRA_TOKEN) }.getOrNull()
                if (!matches(token, sent)) {
                    Log.w(TAG, "dropped a $action broadcast without this start's token")
                    return
                }
                binder.set(intent?.getBundleExtra(EXTRA_BUNDLE)?.getBinder(EXTRA_BINDER))
                got.countDown()
            }
        }
        val filter = IntentFilter(action)
        // The broadcast comes from the root process (another uid), so it must be exported.
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else @Suppress("UnspecifiedRegisterReceiverFlag") context.registerReceiver(receiver, filter)
        try {
            val cmd = command(context.applicationInfo.sourceDir, mainClass, args)
            val p = try {
                // stdout and stderr together: one drain empties both.
                ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
            } catch (e: IOException) {
                // No su to run any more: root was taken away.
                Log.w(TAG, "su launch failed", e)
                Privileged.rootRefused(context)
                return null
            }
            val said = StringBuilder()
            val reader = drain(p, said)
            val sent = try {
                p.outputStream.write("$token\n".toByteArray())
                p.outputStream.flush()
                true
            } catch (e: IOException) {
                Log.w(TAG, "the helper's stdin closed before the token", e)
                false
            }
            val handed = if (sent && awaitWhileAlive(got, p, timeoutS)) binder.get() else null
            if (handed == null) {
                // Ended by itself (su said no, or the helper failed), or still running (no answer in time).
                val exit = runCatching { if (p.endedWithin(END_WAIT_MS)) p.exitValue() else null }.getOrNull()
                runCatching { p.outputStream.close() }
                p.destroy()
                // Ended: its output ends with it, so let the reader catch up before reading why.
                if (exit != null) runCatching { reader.join(END_WAIT_MS) }
                val output = synchronized(said) { said.toString().trim() }
                if (exit != null && suRefused(exit, output)) {
                    Log.w(TAG, "su refused $mainClass (exit $exit): $output")
                    Privileged.rootRefused(context)
                } else {
                    Log.w(TAG, "no binder from $mainClass (${exit?.let { "exit $it" } ?: "no answer in time"})${if (output.isEmpty()) "" else ": $output"}")
                }
                return null
            }
            return Helper(p, handed)
        } finally {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    /**
     * Reads what su and the helper print (stdout and stderr together) on a thread of its own, so a
     * chatty helper can't fill a pipe and stall; logged in debug builds. The start of it is kept in
     * [kept] (lock it to read), to tell su refusing from the helper failing.
     */
    private fun drain(p: Process, kept: StringBuilder): Thread =
        Thread {
            runCatching {
                p.inputStream.bufferedReader().forEachLine { line ->
                    if (BuildConfig.DEBUG) Log.d(TAG, "su: $line")
                    synchronized(kept) { if (kept.length < KEPT_OUTPUT) kept.append(line.take(KEPT_OUTPUT - kept.length)).append('\n') }
                }
            }
        }.apply { isDaemon = true; start() }

    /**
     * Whether su itself refused, from how it ended before any binder came ([exit], and the start
     * of what it printed): the exit code root managers give for a denial (EACCES), or "Permission
     * denied" as the first thing said. A helper that started and failed (an exception, any other
     * exit) is not a refusal, nor is no answer in time (a prompt left open).
     */
    fun suRefused(exit: Int, output: String): Boolean {
        val first = output.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
        return exit == SU_DENIED_EXIT || first.endsWith("permission denied", ignoreCase = true)
    }

    /**
     * Waits for [got] up to [timeoutS] seconds, but no longer than [p] lives: su refused, or the
     * helper died, ends the wait at once rather than after the whole timeout.
     */
    private fun awaitWhileAlive(got: CountDownLatch, p: Process, timeoutS: Long): Boolean {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutS)
        while (System.nanoTime() < deadline) {
            if (got.await(100, TimeUnit.MILLISECONDS)) return true
            // One more look: the broadcast may have come just as it ended.
            if (p.endedWithin(0)) return got.await(100, TimeUnit.MILLISECONDS)
        }
        return false
    }

    // ------------------------------------------------------------------ in the helper

    /** The token AARE wrote first on stdin; read a byte at a time, so nothing past its line is taken. */
    fun readToken(): String? {
        val b = StringBuilder()
        while (true) {
            val c = System.`in`.read()
            if (c < 0) return null
            if (c == '\n'.code) return b.toString()
            if (b.length >= 2 * TOKEN_BYTES) return null
            b.append(c.toChar())
        }
    }

    /** Sends [binder] to [appPackage] only, with [token]; false if Android refused the broadcast. */
    fun handBack(context: Context, action: String, appPackage: String, token: String, binder: IBinder): Boolean = runCatching {
        val bundle = Bundle().apply { putBinder(EXTRA_BINDER, binder) }
        context.sendBroadcast(Intent(action).setPackage(appPackage).putExtra(EXTRA_TOKEN, token).putExtra(EXTRA_BUNDLE, bundle))
    }.onFailure { Log.w(TAG, "could not hand the binder back", it) }.isSuccess

    /** Ends this process once stdin ends (AARE closed it, or died), so no root helper is left behind. */
    fun exitWithApp() {
        Thread {
            runCatching { while (System.`in`.read() >= 0) Unit }
            exitProcess(0)
        }.apply { isDaemon = true }.start()
    }
}
