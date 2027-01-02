package net.prototux.aare.host

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.prototux.aare.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Lets the voice assistant act on the car (Lapin and any assistant that adopts it), through
 * `ContentResolver.call` on `content://net.prototux.aare.car`:
 *
 * - `call("tools")` returns `{"json": <JSON array of tool specs>}`, empty when no car is connected;
 * - `call("run", <tool name>, {"args": <JSON object>})` returns `{"result": <JSON object>}`.
 *
 * Only the app chosen as the car's voice assistant (or else the phone's default digital assistant
 * setting, never a guess) may call it.
 */
class CarControlProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val context = context ?: return null
        val caller = callingPackage
        val allowed = Assistants.authorized(context, Settings(context).assistant.assistantPackage)
        if (caller == null || caller != allowed) throw SecurityException("Only the car's voice assistant (${allowed ?: "none chosen"}) may control the car")
        return when (method) {
            "tools" -> Bundle().apply { putString("json", onMain { if (CarRuntime.active != null) CarTools.specs() else JSONArray() }.toString()) }
            "run" -> {
                val name = arg ?: return null
                val args = runCatching { JSONObject(extras?.getString("args") ?: "{}") }.getOrDefault(JSONObject())
                val result = onMain(RUN_TIMEOUT_S) {
                    val rt = CarRuntime.active ?: return@onMain CarTools.error("the car isn't connected")
                    CarTools.run(rt, name, args)
                }
                Bundle().apply { putString("result", result.toString()) }
            }
            else -> null
        }
    }

    /**
     * The car runtime lives on the main thread; provider calls arrive on binder threads, where waiting
     * for [block] holds up nobody but the assistant that asked.
     */
    private fun <T> onMain(timeoutS: Long = TIMEOUT_S, block: suspend () -> T): T {
        check(Looper.myLooper() != Looper.getMainLooper()) { "the car tools can't be called from the main thread" }
        var result: Result<T>? = null
        val done = CountDownLatch(1)
        val job = CoroutineScope(Dispatchers.Main).launch { result = runCatching { block() }; done.countDown() }
        if (!done.await(timeoutS, TimeUnit.SECONDS)) {
            job.cancel()
            throw IllegalStateException("the car screen is busy")
        }
        return result!!.getOrThrow()
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    private companion object {
        const val TIMEOUT_S = 10L
        /** A player may have to start (10 s), search (3 s) and load (8 s) first. */
        const val RUN_TIMEOUT_S = 25L
    }
}
